package com.adam.phone

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.concurrent.thread

// صفحة جهة الاتصال على طراز الآيفون: صورة كبيرة، أزرار زجاجية، وبطاقات
class ContactActivity : Activity() {
    private var id = 0L
    private var lookup = ""
    private var cname = ""
    private var photo: String? = null

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!dark) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        id = intent.getLongExtra("id", 0)
        lookup = intent.getStringExtra("lookup") ?: ""
        cname = intent.getStringExtra("cname") ?: ""
        photo = intent.getStringExtra("photo")
    }

    override fun onResume() { super.onResume(); build() }

    private fun starred(): Boolean = try {
        contentResolver.query(ContentUris.withAppendedId(Contacts.CONTENT_URI, id), arrayOf(Contacts.STARRED), null, null, null)
            ?.use { it.moveToFirst() && it.getInt(0) == 1 } ?: false
    } catch (e: Exception) { false }

    private fun emails(): List<String> = try {
        val out = mutableListOf<String>()
        contentResolver.query(Email.CONTENT_URI, arrayOf(Email.ADDRESS), "${Email.CONTACT_ID}=?", arrayOf("$id"), null)
            ?.use { while (it.moveToNext()) it.getString(0)?.let { a -> out.add(a) } }
        out.distinct()
    } catch (e: Exception) { emptyList() }

    private fun videoRow(): Pair<Long, String>? = try {
        contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.MIMETYPE), "${Data.CONTACT_ID}=? AND ${Data.MIMETYPE} LIKE ?",
            arrayOf("$id", "%video%"), null)?.use { if (it.moveToFirst()) Pair(it.getLong(0), it.getString(1)) else null }
    } catch (e: Exception) { null }

    private fun build() {
        val soft = if (dark) 0x33FFFFFF else 0x14000000
        val nums = numbers(id)
        val mails = emails()
        val fav = starred()
        val root = column().apply { setPadding(dp(16), dp(20), dp(16), dp(36)) }

        root.addView(label("‹ " + t("رجوع", "Back"), 17f, BLUE).apply { gravity = Gravity.START; setOnClickListener { finish() } }, -1, -2)
        // بطل الصفحة: صورة الشخص نفسها مطموسة كخلفية خلف الصورة والاسم، وتتلاشى لخلفية الصفحة
        val hero = android.widget.FrameLayout(this)
        val heroPhoto = photo
        if (heroPhoto != null) {
            hero.addView(android.widget.ImageView(this).apply {
                try { setImageURI(Uri.parse(heroPhoto)) } catch (e: Exception) {}
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; alpha = 0.55f; scaleX = 1.3f; scaleY = 1.3f
                if (android.os.Build.VERSION.SDK_INT >= 31)
                    setRenderEffect(android.graphics.RenderEffect.createBlurEffect(40f, 40f, android.graphics.Shader.TileMode.CLAMP))
            }, android.widget.FrameLayout.LayoutParams(-1, dp(230)))
            hero.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, bg))
            }, android.widget.FrameLayout.LayoutParams(-1, dp(100), Gravity.TOP).apply { topMargin = dp(130) })
        }
        val heroCol = column().apply { setPadding(0, dp(10), 0, 0) }
        heroCol.addView(face(photo, cname, 60), LinearLayout.LayoutParams(dp(120), dp(120)))
        heroCol.addView(label(cname, 30f).apply { paint.isFakeBoldText = true; setPadding(dp(8), dp(12), dp(8), dp(12)) }, -1, -2)
        hero.addView(heroCol, android.widget.FrameLayout.LayoutParams(-1, -2))
        root.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { setMargins(-dp(16), 0, -dp(16), 0) })

        fun act(icon: Int, text: String, enabled: Boolean, click: () -> Unit): LinearLayout {
            val box = column()
            val btn = circle("", soft, fg, 60) { if (enabled) click() }.apply {
                foreground = tinted(icon, if (enabled) BLUE else GRAY); foregroundGravity = Gravity.CENTER
            }
            box.addView(btn)
            box.addView(label(text, 12f, if (enabled) BLUE else GRAY))
            box.alpha = if (enabled) 1f else 0.5f
            return box
        }
        val first = nums.firstOrNull()
        val video = videoRow()
        val actions = row()
        listOf(
            act(R.drawable.ic_message, t("رسالة", "message"), first != null) { sms(first!!) },
            act(R.drawable.ic_phone, t("اتصال", "call"), first != null) { dial(first!!) },
            act(R.drawable.ic_video, t("فيديو", "video"), true) {
                if (video == null) toast(t("مفيش تطبيق مكالمات فيديو مربوط بالاسم ده", "No video-call app linked to this contact"))
                else try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(Data.CONTENT_URI, video.first), video.second)) }
                catch (e: Exception) { toast(t("تعذّر فتح مكالمة الفيديو", "Could not open video call")) }
            },
            act(R.drawable.ic_mail, t("بريد", "mail"), mails.isNotEmpty()) {
                try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", mails.first(), null))) } catch (e: Exception) { toast(t("لا يوجد تطبيق بريد", "No mail app")) }
            }
        ).forEach { actions.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        root.addView(actions, -1, -2)

        fun card(): LinearLayout = column().apply { background = glassTint(soft, 18); setPadding(dp(16), dp(4), dp(16), dp(4)) }
        fun addCard(c: LinearLayout) = root.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        fun line(c: LinearLayout, small: String, big: String, color: Int, click: () -> Unit, long: (() -> Unit)? = null) {
            val r = column().apply { setPadding(0, dp(8), 0, dp(8)) }
            if (small.isNotEmpty()) r.addView(label(small, 13f, GRAY).apply { gravity = Gravity.START; setPadding(0, 0, 0, 0) }, -1, -2)
            r.addView(label(big, 17f, color).apply { gravity = Gravity.START; setPadding(0, dp(2), 0, 0); ltrIfNumber() }, -1, -2)
            r.setOnClickListener { click() }
            if (long != null) r.setOnLongClickListener { long(); true }
            if (c.childCount > 0) c.addView(View(this).apply { setBackgroundColor(0x33888888) }, -1, 1)
            c.addView(r, -1, -2)
        }

        if (nums.isNotEmpty()) {
            val c = card()
            nums.forEach { n -> line(c, t("الهاتف", "phone"), n, BLUE, { dial(n) }, {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("number", n)); toast(t("تم النسخ", "Copied"))
            }) }
            addCard(c)
        }
        if (mails.isNotEmpty()) {
            val c = card()
            mails.forEach { m -> line(c, t("البريد", "email"), m, BLUE, {
                try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", m, null))) } catch (e: Exception) { toast(t("لا يوجد تطبيق بريد", "No mail app")) }
            }) }
            addCard(c)
        }

        val c = card()
        line(c, "", if (fav) t("إزالة من المفضلة", "Remove from favorites") else t("إضافة إلى المفضلة", "Add to favorites"), BLUE, {
            try {
                contentResolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, id), ContentValues().apply { put(Contacts.STARRED, if (fav) 0 else 1) }, null, null)
                thread { FavoritesWidget.refresh(applicationContext) }
            } catch (e: Exception) { toast(t("تعذّرت العملية، تحقق من الأذونات", "Failed, check permissions")) }
            build()
        })
        line(c, "", t("مشاركة جهة الاتصال", "Share contact"), BLUE, { shareContact(lookup) })
        line(c, "", t("تعديل / تغيير الصورة", "Edit / change photo"), BLUE, {
            try { startActivity(Intent(Intent.ACTION_EDIT).setDataAndType(Contacts.getLookupUri(id, lookup), Contacts.CONTENT_ITEM_TYPE)) } catch (e: Exception) { toast(t("تعذّر الفتح", "Could not open")) }
        })
        nums.forEach { n ->
            val blocked = isBlocked(n)
            line(c, "", (if (blocked) t("إلغاء حظر ", "Unblock ") else t("حظر ", "Block ")) + n, RED, { toggleBlock(n); build() })
        }
        addCard(c)

        val del = card()
        line(del, "", t("حذف جهة الاتصال", "Delete contact"), RED, {
            AlertDialog.Builder(this).setMessage(t("حذف ", "Delete ") + cname + "?")
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    try { contentResolver.delete(Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, lookup), null, null); finish() }
                    catch (e: Exception) { toast(t("تعذّر الحذف", "Delete failed")) }
                }.setNegativeButton(android.R.string.cancel, null).show()
        })
        addCard(del)

        val scroll = ScrollView(this).apply { setBackgroundColor(bg); isVerticalScrollBarEnabled = false }
        scroll.addView(root, -1, -2)
        setContentView(scroll)
    }

    private fun sms(n: String) {
        try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))) } catch (e: Exception) { toast(t("لا يوجد تطبيق رسائل", "No messaging app")) }
    }
}
