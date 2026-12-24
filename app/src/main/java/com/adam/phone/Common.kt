package com.adam.phone

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.text.SpannableString
import android.text.format.DateUtils
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

const val GREEN = 0xFF34C759.toInt()
const val RED = 0xFFFF3B30.toInt()
const val BLUE = 0xFF007AFF.toInt()
const val GRAY = 0xFF8E8E93.toInt()

fun Context.t(ar: String, en: String) = if (resources.configuration.locales[0].language == "ar") ar else en
val Context.prefs get() = getSharedPreferences("p", 0)
val Context.dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
val Context.fg get() = if (dark) Color.WHITE else Color.BLACK
val Context.bg get() = if (dark) Color.BLACK else Color.WHITE
fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

fun Context.localized(): Context {
    val c = Configuration(resources.configuration)
    prefs.getString("lang", null)?.let { val l = Locale(it); c.setLocale(l); c.setLayoutDirection(l) }
    val theme = prefs.getInt("theme", 0)
    if (theme > 0) c.uiMode = (c.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        (if (theme == 2) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    return createConfigurationContext(c)
}

fun Context.label(s: CharSequence, size: Float = 17f, color: Int = fg) = TextView(this).apply {
    text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER; setPadding(dp(8), dp(4), dp(8), dp(4))
}
// الأرقام تتعرض دايماً من الشمال لليمين (حتى في الواجهة العربية) عشان ما تتعكسش
fun TextView.ltrIfNumber(): TextView {
    if (text.isNotEmpty() && text.all { it.isDigit() || it in "+-() *#\u00A0" }) textDirection = View.TEXT_DIRECTION_LTR
    return this
}
fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
fun Context.row() = LinearLayout(this).apply { gravity = Gravity.CENTER }

fun Context.circle(s: CharSequence, color: Int, textColor: Int = Color.WHITE, size: Int = 76, click: () -> Unit) =
    label(s, if (s.length > 2 && s !is SpannableString) 14f else 28f, textColor).apply {
        background = glassOval(color)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(12), dp(5), dp(12), dp(5)) }
        includeFontPadding = false
        setOnClickListener { click() }
        pressGrow()
    }

// زر زجاجي: تعبئة + حافة لامعة
fun Context.glassOval(color: Int) = android.graphics.drawable.LayerDrawable(arrayOf(
    GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }, LensDrawable(this, false)))
fun View.glassColor(color: Int) { ((background as? android.graphics.drawable.LayerDrawable)?.getDrawable(0) as? GradientDrawable)?.setColor(color) }
fun Context.tinted(id: Int, color: Int) = getDrawable(id)!!.mutate().apply { setTint(color) }

fun Context.menu(title: String, items: List<Pair<String, () -> Unit>>) {
    AlertDialog.Builder(this).setTitle(title)
        .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()
}

fun Context.keypad(color: Int, textColor: Int, longZero: (() -> Unit)?, longOne: (() -> Unit)? = null, press: (Char) -> Unit): LinearLayout {
    val letters = mapOf('2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '0' to "+")
    val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val size = if (land) ((resources.configuration.screenHeightDp - 170) / 4).coerceIn(40, 60) else minOf(76, (resources.configuration.screenHeightDp - 320) / 4).coerceAtLeast(52)
    val pad = column().apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
    "123456789*0#".chunked(3).forEach { line ->
        val r = row()
        line.forEach { k ->
            val text = SpannableString("$k" + (letters[k]?.let { "\n$it" } ?: ""))
            if (text.length > 1) {
                // حروف صغيرة سميكة مثل الآيفون تحت الرقم
                text.setSpan(RelativeSizeSpan(0.27f), 1, text.length, 0)
                text.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 1, text.length, 0)
            }
            val key = circle(text, color, textColor, size) { press(k) }.apply {
                // أرقام كبيرة رفيعة مثل الآيفون
                textSize = 34f
                typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
                setLineSpacing(0f, 0.85f)
            }
            key.iosPress(color, k, when (k) { '0' -> longZero; '1' -> longOne; else -> null }, press)
            r.addView(key)
        }
        pad.addView(r)
    }
    return pad
}

// مثل الآيفون: الإضاءة والنغمة عند لمس الزر، ثم تلاشٍ ناعم عند رفع الإصبع
private fun View.iosPress(normal: Int, key: Char, long: (() -> Unit)?, press: (Char) -> Unit) {
    val shape = (background as android.graphics.drawable.LayerDrawable).getDrawable(0) as GradientDrawable
    val pressed = when {
        Color.alpha(normal) < 255 -> if (Color.red(normal) > 127) 0x99FFFFFF.toInt() else 0x40000000
        Color.luminance(normal) > 0.5f -> Color.rgb(Color.red(normal) * 8 / 10, Color.green(normal) * 8 / 10, Color.blue(normal) * 8 / 10)
        else -> Color.rgb(minOf(255, Color.red(normal) + 64), minOf(255, Color.green(normal) + 64), minOf(255, Color.blue(normal) + 64))
    }
    var fade: ValueAnimator? = null
    val hold = Runnable { long?.invoke(); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fade?.cancel()
                shape.setColor(pressed)
                v.animate().scaleX(1.07f).scaleY(1.07f).setInterpolator(android.view.animation.OvershootInterpolator(2f)).setDuration(160).start()
                v.glowPress(true)
                if (context.prefs.getBoolean("vibrate", true)) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                press(key)
                if (long != null) v.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.removeCallbacks(hold)
                v.animate().scaleX(1f).scaleY(1f).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).setDuration(260).start()
                v.glowPress(false)
                fade = ValueAnimator.ofArgb(pressed, normal).apply {
                    duration = 350
                    addUpdateListener { shape.setColor(it.animatedValue as Int) }
                    start()
                }
            }
        }
        true
    }
}

fun Activity.dial(number: String) {
    if (number.isBlank()) return
    val uri = Uri.fromParts("tel", number, null)
    val telecom = getSystemService(TelecomManager::class.java)
    val emergency = try { getSystemService(TelephonyManager::class.java).isEmergencyNumber(number) } catch (e: Exception) { false }
    try {
        if (emergency && telecom.defaultDialerPackage != packageName)
            startActivity(Intent(Intent.ACTION_DIAL, uri).setPackage(telecom.systemDialerPackage))
        else if (checkSelfPermission(Manifest.permission.CALL_PHONE) == 0) {
            val accounts = try { telecom.callCapablePhoneAccounts } catch (e: Exception) { emptyList<PhoneAccountHandle>() }
            val preset = try { telecom.getDefaultOutgoingPhoneAccount("tel") } catch (e: Exception) { null }
            // شريحتان ولا يوجد اختيار افتراضي في النظام: اسأل أي شريحة
            if (!emergency && accounts.size > 1 && preset == null) {
                menu(t("اختر الشريحة", "Choose SIM"), accounts.mapIndexed { i, h ->
                    val label = try { telecom.getPhoneAccount(h)?.label?.toString() } catch (e: Exception) { null }
                    ((if (label.isNullOrBlank()) "SIM ${i + 1}" else "$label  (SIM ${i + 1})")) to { place(telecom, uri, h) }
                })
            } else place(telecom, uri, null)
        }
        else requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 2)
    } catch (e: Exception) { toast(t("تعذّر إجراء الاتصال", "Call failed")) }
}

private fun Activity.place(tm: TelecomManager, uri: Uri, h: PhoneAccountHandle?) {
    try {
        tm.placeCall(uri, Bundle().apply { if (h != null) putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h) })
    } catch (e: Exception) { toast(t("تعذّر إجراء الاتصال", "Call failed")) }
}

fun Activity.dialVoicemail() {
    try { getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("voicemail", "", null), Bundle()) }
    catch (e: Exception) { toast(t("البريد الصوتي غير متاح", "Voicemail unavailable")) }
}

data class Item(val id: Long, val title: String, val number: String, val sub: String, val photo: String?,
                val lookup: String = "", val starred: Boolean = false, val missed: Boolean = false,
                val time: String = "", val detail: String = "")

fun Context.person(number: String): Pair<String?, String?> = try {
    contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
        arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI), null, null, null)
        ?.use { if (it.moveToFirst()) Pair<String?, String?>(it.getString(0), it.getString(1)) else null } ?: Pair(null, null)
} catch (e: Exception) { Pair(null, null) }

fun Context.contacts(q: String): List<Item> {
    val uri = if (q.isBlank()) Phone.CONTENT_URI else Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(q))
    val out = LinkedHashMap<Long, Item>()
    contentResolver.query(uri, arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI, Phone.LOOKUP_KEY, Phone.STARRED),
        null, null, Phone.DISPLAY_NAME + " COLLATE LOCALIZED")?.use { c ->
        while (c.moveToNext()) out.getOrPut(c.getLong(0)) {
            Item(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(2) ?: "", c.getString(3), c.getString(4) ?: "", c.getInt(5) == 1)
        }
    }
    return out.values.toList()
}

fun Context.numbers(id: Long): List<String> {
    val out = mutableListOf<String>()
    contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER), "${Phone.CONTACT_ID}=?", arrayOf("$id"), null)
        ?.use { while (it.moveToNext()) it.getString(0)?.let { n -> out.add(n) } }
    return out.distinct()
}

fun Context.recents(): List<Item> {
    val out = mutableListOf<Item>()
    val cache = HashMap<String, Pair<String?, String?>>()
    contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
        null, null, CallLog.Calls.DATE + " DESC")?.use { c ->
        while (out.size < 300 && c.moveToNext()) {
            val n = c.getString(1) ?: ""
            val p = cache.getOrPut(n) { person(n) }
            val type = c.getInt(2)
            val kind = when (type) {
                1 -> t("واردة", "Incoming"); 2 -> t("صادرة", "Outgoing"); 3 -> t("فائتة", "Missed")
                5 -> t("مرفوضة", "Declined"); 6 -> t("محظورة", "Blocked"); else -> t("مكالمة", "Call")
            }
            var sub = kind + " • " + DateUtils.formatDateTime(this, c.getLong(3), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
            if (c.getLong(4) > 0) sub += " • " + DateUtils.formatElapsedTime(c.getLong(4))
            val date = c.getLong(3)
            val time = if (DateUtils.isToday(date)) DateUtils.formatDateTime(this, date, DateUtils.FORMAT_SHOW_TIME)
                else if (DateUtils.isToday(date + DateUtils.DAY_IN_MILLIS)) t("أمس", "Yesterday")
                else DateUtils.formatDateTime(this, date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
            val line = (if (type == 2) "↗ " else "↙ ") + if (p.first != null) n else kind
            out.add(Item(c.getLong(0), p.first ?: n.ifBlank { t("رقم خاص", "Private") }, n, line, p.second, missed = type == 3, time = time, detail = sub))
        }
    }
    return out
}

fun Context.face(photo: String?, name: String, radius: Int): View {
    val v: View = if (photo != null) android.widget.ImageView(this).apply { setImageURI(Uri.parse(photo)); scaleType = android.widget.ImageView.ScaleType.CENTER_CROP }
        else label(name.take(1), 24f, Color.WHITE).apply {
            // صورة افتراضية بتدرج رمادي ناعم مثل iOS بدل لون مسطح
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFA6A9B6.toInt(), 0xFF7F838F.toInt()))
        }
    v.outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setRoundRect(0, 0, view.width, view.height, dp(radius).toFloat()) }
    }
    v.clipToOutline = true
    return v
}

fun Context.phoneButton(back: Int, tint: Int, size: Int, click: () -> Unit) = circle("", back, size = size, click = click).apply {
    foreground = getDrawable(R.drawable.ic_phone)!!.mutate().apply { setTint(tint) }
    foregroundGravity = Gravity.CENTER
}
