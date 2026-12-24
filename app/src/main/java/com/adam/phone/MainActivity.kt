package com.adam.phone

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var tab = 1
    private lateinit var index: LetterIndex
    private val tone by lazy { try { android.media.ToneGenerator(android.media.AudioManager.STREAM_DTMF, 60) } catch (e: Exception) { null } }
    private var missedOnly = false
    private lateinit var favs: LinearLayout
    private lateinit var more: TextView
    private var number: String
        get() = if (::screen.isInitialized) screen.text.toString() else ""
        set(v) { if (::screen.isInitialized) { screen.setText(v); screen.setSelection(v.length) } }
    private lateinit var delete: View
    private lateinit var glassBar: GlassBar
    private lateinit var barRow: LinearLayout
    private lateinit var searchBtn: View
    private lateinit var bigTitle: TextView
    private var lastFirst = 0
    private var lastTop = 0
    private var compact = false
    private var titleShown = -1f
    private val order = listOf(4, 1, 2, 3)
    private val repeatDelete = object : Runnable {
        override fun run() { backspace(); if (screen.text.isNotEmpty()) delete.postDelayed(this, 70) }
    }
    private var items = listOf<Item>()
    private var load = 0
    private var book = listOf<Pair<String, String>>()
    private lateinit var hint: TextView
    private lateinit var header: TextView
    private lateinit var action: TextView
    private lateinit var banner: TextView
    private lateinit var search: EditText
    private lateinit var body: FrameLayout
    private lateinit var empty: TextView
    private lateinit var pad: LinearLayout
    private lateinit var screen: EditText
    private val tabs = mutableListOf<TextView>()
    private val role get() = getSystemService(RoleManager::class.java)

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(i: Int): Any = items[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val item = items[i]
            val r = row().apply { setPadding(dp(18), dp(8), dp(6), dp(8)) }
            r.addView(face(item.photo, item.title, 24), dp(48), dp(48))
            val text = column().apply { setPadding(dp(6), 0, 0, 0) }
            text.addView(label(item.title, 17f, if (item.missed) RED else fg).apply { gravity = Gravity.START; paint.isFakeBoldText = true; maxLines = 1 }, -1, -2)
            text.addView(label(item.sub, 14f, GRAY).apply { gravity = Gravity.START; ltrIfNumber() }, -1, -2)
            r.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
            if (tab == 1 || tab == 4) {
                r.addView(label(item.time, 14f, GRAY))
                r.addView(phoneButton(soft, BLUE, 42) { dial(item.number) }.apply { isFocusable = false })
            }
            return r
        }
    }

    private val soft get() = if (dark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
    private fun round(color: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(color); cornerRadius = dp(32).toFloat() }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!dark) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        tab = state?.getInt("tab") ?: 1
        val root = column().apply { setBackgroundColor(bg) }
        banner = label("", 15f, BLUE)
        root.addView(banner, -1, dp(40))
        val head = row().apply { setPadding(dp(12), 0, dp(12), dp(4)) }
        action = label("", 16f).apply { background = glassLens(); pressGrow() }
        head.addView(action, dp(72), dp(44))
        header = label("", 19f).apply { paint.isFakeBoldText = true }
        head.addView(header, LinearLayout.LayoutParams(0, -2, 1f))
        more = label("").apply { background = glassLens(); pressGrow(); foreground = icon(R.drawable.ic_more, fg); foregroundGravity = Gravity.CENTER }
        head.addView(more, dp(72), dp(44))
        root.addView(head, -1, -2)
        search = EditText(this).apply { hint = t("بحث بالاسم أو الرقم", "Search name or number"); setSingleLine() }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { show() }
        })
        search.apply {
            background = glassLens(); textSize = 16f; setTextColor(fg); setHintTextColor(GRAY)
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(14), dp(4), dp(14), dp(8)) })
        body = FrameLayout(this)
        val list = ListView(this)
        favs = column()
        bigTitle = label("", 34f).apply { gravity = Gravity.START; paint.isFakeBoldText = true; setPadding(dp(18), dp(2), dp(18), dp(8)) }
        list.addHeaderView(FrameLayout(this).apply { addView(bigTitle, -1, -2) }, null, false)
        list.addHeaderView(favs, null, false)
        empty = label("", 16f, GRAY)
        body.addView(list); body.addView(empty)
        list.adapter = adapter
        list.isVerticalScrollBarEnabled = false
        list.clipToPadding = false
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: android.widget.AbsListView?, s: Int) { refreshGlass() }
            override fun onScroll(v: android.widget.AbsListView?, f: Int, c: Int, t: Int) {
                refreshGlass()
                val top = v?.getChildAt(0)?.top ?: 0
                val dy = if (f == lastFirst) lastTop - top else if (f > lastFirst) 40 else -40
                lastFirst = f; lastTop = top
                if (c > 0 && tab != 3) {
                    if (f == 0 && top >= -dp(10)) setCompact(false)
                    else if (dy > 6) setCompact(true)
                    else if (dy < -6) setCompact(false)
                }
                updateTitle(v)
            }
        })
        list.swipe({ dial(it.number) }, { sms(it.number) })
        index = LetterIndex(this) { list.setSelection(it + list.headerViewsCount) }
        body.addView(index, FrameLayout.LayoutParams(dp(26), -1, Gravity.END).apply { bottomMargin = dp(80) })
        list.setOnItemClickListener { _, _, i, _ ->
            val item = items.getOrNull(i - list.headerViewsCount)
            if (item != null) { if (tab == 2 || tab == 4) details(item) else logMenu(item) }
        }
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        val land = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        pad = (if (land) row() else column()).apply { gravity = Gravity.CENTER }
        val left: LinearLayout = if (land) column().apply { gravity = Gravity.CENTER } else pad
        screen = EditText(this).apply {
            textSize = 38f; setTextColor(fg); gravity = Gravity.CENTER; background = null
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            setSingleLine()
            showSoftInputOnFocus = false
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(dp(8), 0, dp(8), 0)
            textCursorDrawable = android.graphics.drawable.GradientDrawable().apply { setColor(BLUE); setSize(dp(2), -1) }
            setAutoSizeTextTypeUniformWithConfiguration(20, 38, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        screen.setOnLongClickListener { clipboardMenu(); true }
        left.addView(screen, -1, dp(56))
        hint = label("", 17f, BLUE).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        left.addView(hint, -1, dp(36))
        screen.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                suggest()
                if (::delete.isInitialized) delete.visibility = if (s.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
            }
        })
        val keyColor = if (this.dark) 0x33FFFFFF else 0x1A000000
        val keys = keypad(keyColor, fg, { backspace(); type('+') }, { if (number == "1") { backspace(); dialVoicemail() } }) { type(it) }
        if (!land) left.addView(keys)
        val bottom = row().apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        bottom.addView(View(this), dp(88), 1)
        bottom.addView(phoneButton(GREEN, android.graphics.Color.WHITE, 72) { if (number.isEmpty()) toast(t("أدخل رقمًا أو الصقه", "Enter or paste a number")) else dial(number) })
        delete = label("").apply {
            foreground = icon(R.drawable.ic_delete, fg); foregroundGravity = Gravity.CENTER
            visibility = View.INVISIBLE
            contentDescription = t("مسح", "Delete")
        }
        // مثل الآيفون: ضغطة = يمسح الرقم عند المؤشر، والضغط المستمر يكرر المسح
        delete.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.alpha = 0.4f
                    if (prefs.getBoolean("vibrate", true)) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    backspace()
                    v.postDelayed(repeatDelete, 450)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.alpha = 1f; v.removeCallbacks(repeatDelete) }
            }
            true
        }
        bottom.addView(delete, dp(88), dp(64))
        left.addView(bottom)
        left.addView(label(t("لصق", "Paste"), 15f, BLUE).apply { setOnClickListener { paste() } })
        if (land) { pad.addView(left, LinearLayout.LayoutParams(0, -2, 1f)); pad.addView(keys) }
        root.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = row().apply { setPadding(dp(10), dp(4), dp(10), dp(8)) }
        barRow = bar
        glassBar = GlassBar(this, order.map { listOf("", t("المكالمات", "Calls"), t("الأسماء", "Contacts"), t("الأرقام", "Keypad"), t("المفضلة", "Favorites"))[it] },
            order.map { listOf(0, R.drawable.ic_clock, R.drawable.ic_person, R.drawable.ic_keypad, R.drawable.ic_star)[it] }) { open(order[it]) }
        glassBar.backdrop = body
        tabs.addAll(glassBar.tabs)
        bar.addView(glassBar, LinearLayout.LayoutParams(0, dp(64), 1f))
        searchBtn = circle("", soft, fg, 60) {
            open(2); search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(search, 0)
        }.apply { background = BlurGlass(this, { body }, true); elevation = dp(6).toFloat(); foreground = icon(R.drawable.ic_search, fg); foregroundGravity = Gravity.CENTER }
        bar.addView(searchBtn)
        bar.clipChildren = false; root.clipChildren = false
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        if (state == null) {
            handle(intent); askPermissions()
            if (!Settings.canDrawOverlays(this)) confirm(t("لإظهار بانر المكالمة الواردة، اسمح بالظهور فوق التطبيقات. فتح الإعداد؟", "Allow display over other apps for the incoming call banner?")) { overlay() }
        }
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab); out.putString("n", number) }
    override fun onRestoreInstanceState(s: Bundle) { super.onRestoreInstanceState(s); number = s.getString("n") ?: "" }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i); show() }
    override fun onResume() { super.onResume(); loadBook(); show(); thread { FavoritesWidget.refresh(applicationContext) } }
    override fun onActivityResult(c: Int, r: Int, d: Intent?) {
        super.onActivityResult(c, r, d)
        val uri = d?.data ?: return
        if (r == RESULT_OK && c == 36) exportTo(uri)
        if (r == RESULT_OK && c == 37) importFrom(uri)
    }
    private fun icon(id: Int, color: Int) = getDrawable(id)!!.mutate().apply { setTint(color) }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { loadBook(); show() }

    private fun handle(i: Intent) {
        if (i.data?.scheme == "tel") { number = i.data?.schemeSpecificPart ?: ""; tab = 3 }
        if (i.hasExtra("tab")) tab = i.getIntExtra("tab", 1)
    }

    private fun askPermissions() {
        val p = mutableListOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS)
        if (android.os.Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(p.toTypedArray(), 2)
    }

    private fun setCompact(on: Boolean) {
        if (compact == on) return
        compact = on
        glassBar.setCompact(on)
        searchBtn.animate().scaleX(if (on) 0.8f else 1f).scaleY(if (on) 0.8f else 1f).setDuration(240).start()
    }

    // العنوان الكبير بيسكرول مع القائمة، والعنوان الصغير بيظهر في الشريط لما الكبير يختفي
    private fun updateTitle(v: android.widget.AbsListView?) {
        val big = tab == 1 || tab == 4
        bigTitle.visibility = if (big) View.VISIBLE else View.GONE
        val collapsed = !big || (v?.firstVisiblePosition ?: 0) > 0 || (v?.getChildAt(0)?.top ?: 0) < -dp(28)
        val target = if (collapsed) 1f else 0f
        if (titleShown != target) { titleShown = target; header.animate().alpha(target).setDuration(180).start() }
    }

    private fun refreshGlass() {
        if (::glassBar.isInitialized) glassBar.invalidate()
        if (::searchBtn.isInitialized) searchBtn.invalidate()
    }

    private fun open(i: Int) {
        tab = i; items = emptyList(); adapter.notifyDataSetChanged(); favs.removeAllViews()
        setCompact(false)
        body.alpha = 0f; body.animate().alpha(1f).setUpdateListener { refreshGlass() }; show()
    }

    private fun overlay() = startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    private fun favorites(list: List<Item>) {
        favs.removeAllViews()
        if (tab != 1) return
        list.chunked(4).forEach { line ->
            val r = row().apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
            line.forEach { f ->
                val cell = column().apply { setPadding(dp(5), 0, dp(5), 0) }
                cell.addView(face(f.photo, f.title, 30), -1, dp(112))
                val caption = row()
                caption.addView(ImageView(this).apply { setImageDrawable(icon(R.drawable.ic_phone, GRAY)) }, dp(12), dp(12))
                caption.addView(label(f.title.substringBefore(' '), 13f, GRAY).apply { maxLines = 1 })
                cell.addView(caption)
                cell.setOnClickListener { dial(f.number) }
                cell.setOnLongClickListener { details(f); true }
                r.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            repeat(4 - line.size) { r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            favs.addView(r, -1, -2)
        }
        favs.addView(label(t("الأخيرة", "Recents"), 22f).apply { gravity = Gravity.START; paint.isFakeBoldText = true; setPadding(dp(18), dp(10), dp(18), dp(4)) }, -1, -2)
    }

    private fun editCalls() = menu(t("تعديل", "Edit"), listOf(
        t("إزالة من المفضلة", "Remove a favorite") to {
            attempt {
                menu(t("اختر", "Choose"), contacts("").filter { it.starred }.map { f ->
                    f.title to {
                        attempt { contentResolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, f.id), ContentValues().apply { put(Contacts.STARRED, 0) }, null, null) }
                    }
                })
            }
        },
        t("إضافة إلى المفضلة", "Add a favorite") to { open(2); toast(t("اختر الاسم ثم أضفه للمفضلة", "Pick a contact, then add to favorites")) },
        t("مسح سجل المكالمات", "Clear call history") to {
            confirm(t("حذف سجل المكالمات كله؟", "Delete all call history?")) { contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null) }
        }
    ))

    private fun show() {
        header.text = listOf("", t("المكالمات", "Calls"), t("جهات الاتصال", "Contacts"), t("الهاتف", "Phone"), t("المفضلة", "Favorites"))[tab]
        bigTitle.text = header.text
        updateTitle(body.getChildAt(0) as? android.widget.AbsListView)
        tabs.forEachIndexed { i, v -> v.setTextColor(if (order[i] == tab) BLUE else fg); v.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(if (order[i] == tab) BLUE else fg) }
        glassBar.moveTo(order.indexOf(tab))
        (barRow.layoutParams as LinearLayout.LayoutParams).topMargin = if (tab == 3) 0 else -dp(76)
        barRow.requestLayout()
        search.visibility = if (tab == 2) View.VISIBLE else View.GONE
        body.visibility = if (tab == 3) View.GONE else View.VISIBLE
        pad.visibility = if (tab == 3) View.VISIBLE else View.GONE
        if (tab == 3) screen.requestFocus()
        action.visibility = if (tab == 3) View.INVISIBLE else View.VISIBLE
        action.text = if (tab == 1) t("تعديل", "Edit") else "＋"
        action.setOnClickListener { if (tab == 2) addContact("") else if (tab == 4) { open(2); toast(t("اختر الاسم ثم أضفه للمفضلة", "Pick a contact, then add to favorites")) } else editCalls() }
        more.setOnClickListener {
            if (tab != 1) settings() else menu("", listOf(
                t("كل المكالمات", "All calls") to { missedOnly = false; show() },
                t("الفائتة فقط", "Missed only") to { missedOnly = true; show() },
                t("الإعدادات", "Settings") to { settings() }))
        }
        val inCall = Calls.current != null
        val isDefault = role.isRoleHeld(RoleManager.ROLE_DIALER)
        banner.visibility = if (inCall || !isDefault) View.VISIBLE else View.GONE
        banner.text = if (inCall) t("العودة إلى المكالمة", "Return to call") else t("اضبطه كتطبيق الهاتف الافتراضي", "Set as default phone app")
        banner.setOnClickListener { if (inCall) startActivity(Intent(this, CallActivity::class.java)) else requestRole() }
        index.visibility = View.GONE
        if (tab == 3) return
        val current = tab
        val query = search.text.toString()
        val id = ++load
        if (checkSelfPermission(if (current == 1) Manifest.permission.READ_CALL_LOG else Manifest.permission.READ_CONTACTS) != 0) {
            items = emptyList(); adapter.notifyDataSetChanged()
            empty.visibility = View.VISIBLE
            empty.text = t("الإذن مطلوب. اضغط هنا لمنحه", "Permission needed. Tap to grant")
            empty.setOnClickListener { appSettings() }
            return
        }
        empty.setOnClickListener(null)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        empty.text = t("جارٍ التحميل…", "Loading…")
        thread {
            val result = try { if (current == 1) recents().filter { !missedOnly || it.missed } else if (current == 4) contacts("").filter { it.starred } else contacts(query) } catch (e: Exception) { null }
            val stars = try {
                if (current == 1) contacts("").filter { it.starred }.take(8).map { it.copy(photo = person(it.number).second) } else emptyList()
            } catch (e: Exception) { emptyList<Item>() }
            runOnUiThread {
                if (id == load) {
                    items = result ?: emptyList()
                    favorites(stars)
                    empty.text = if (result == null) t("تعذّر التحميل", "Could not load") else t("لا توجد عناصر", "Nothing here yet")
                    empty.visibility = if (items.isEmpty() && stars.isEmpty()) View.VISIBLE else View.GONE
                    adapter.notifyDataSetChanged()
                    body.post { refreshGlass() }
                    index.visibility = if (current == 2 && query.isBlank()) View.VISIBLE else View.GONE
                    (body.getChildAt(0) as ListView).setPaddingRelative(0, 0, if (index.visibility == View.VISIBLE) dp(26) else 0, dp(84))
                    index.set(items.map { it.title })
                }
            }
        }
    }

    private fun loadBook() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != 0) return
        thread {
            val result = try {
                val out = mutableListOf<Pair<String, String>>()
                contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { c ->
                    while (c.moveToNext()) out.add(Pair(c.getString(0) ?: "", c.getString(1) ?: ""))
                }
                out.distinctBy { it.first + digits(it.second) }
            } catch (e: Exception) { emptyList<Pair<String, String>>() }
            runOnUiThread { book = result; suggest() }
        }
    }

    private fun digits(s: String) = s.filter { it.isDigit() }.map { Character.digit(it, 10) }.joinToString("")

    private fun t9(s: String) = s.lowercase().mapNotNull {
        when (it) {
            in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'; in 'j'..'l' -> '5'
            in 'm'..'o' -> '6'; in 'p'..'s' -> '7'; in 't'..'v' -> '8'; in 'w'..'z' -> '9'; else -> null
        }
    }.joinToString("")

    private fun matches(): List<Pair<String, String>> {
        val q = digits(number)
        if (q.length < 2) return emptyList()
        return book.mapNotNull { p ->
            val d = digits(p.second)
            var i = d.indexOf(q)
            // 010... يطابق أيضًا الرقم المحفوظ بمفتاح الدولة مثل +2010...
            if (q.startsWith("0") && (p.second.startsWith("+") || p.second.startsWith("00")) && d.indexOf(q.drop(1)) in 1..5) i = 0
            // بحث بالحروف مثل الآيفون: 2-6-6 = Ahmed
            if (i < 0 && (t9(p.first).startsWith(q) || p.first.split(' ', '-', '.').any { t9(it).startsWith(q) })) i = 100
            if (i < 0) null else Pair(i, p)
        }.sortedBy { it.first }.map { it.second }
    }

    private fun suggest() {
        val found = matches()
        val first = found.firstOrNull()
        hint.text = if (first != null) first.second + "  " + first.first + (if (found.size > 1) "  (+${found.size - 1})" else "")
            else if (number.isNotEmpty()) t("إضافة إلى جهات الاتصال", "Add to contacts") else ""
        hint.setOnClickListener {
            if (found.size > 1) menu(t("الأرقام المطابقة", "Matches"), found.take(30).map { p -> "${p.first}\n${p.second}" to { fill(p.second) } })
            else if (first != null) fill(first.second)
            else if (number.isNotEmpty()) addContact(number)
        }
    }

    private fun fill(n: String) { number = n }

    private fun cursor(): Pair<Int, Int> {
        val len = screen.text.length
        val a = screen.selectionStart.let { if (it < 0) len else it }
        val b = screen.selectionEnd.let { if (it < 0) len else it }
        return Pair(minOf(a, b), maxOf(a, b))
    }
    // يمسح الرقم الذي قبل المؤشر (أو المحدد) وليس آخر رقم فقط
    private fun backspace() {
        val (a, b) = cursor()
        if (a != b) screen.text.delete(a, b) else if (a > 0) screen.text.delete(a - 1, a)
    }
    private fun type(c: Char) {
        val (a, b) = cursor()
        screen.text.replace(a, b, c.toString())
        screen.setSelection(a + 1)
        if (getSystemService(android.media.AudioManager::class.java).ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL)
            tone?.startTone("0123456789*#".indexOf(c).let { if (it < 0) return else it }, 120)
    }
    private fun attempt(f: () -> Unit) {
        try { f(); show(); thread { FavoritesWidget.refresh(applicationContext) } } catch (e: Exception) { toast(t("تعذّرت العملية، تحقق من الأذونات", "Failed, check permissions")) }
    }
    private fun confirm(q: String, f: () -> Unit) {
        AlertDialog.Builder(this).setMessage(q).setPositiveButton(android.R.string.ok) { _, _ -> attempt(f) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun addContact(n: String) = attempt {
        startActivity(Intent(Intent.ACTION_INSERT, Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.PHONE, n))
    }
    private fun sms(n: String) = attempt { startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))) }
    private fun copy(n: String) = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("number", n))
    private fun paste() {
        val s = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        val clean = s.mapNotNull { if (it.isDigit()) Character.digit(it, 10).toString() else if (it in "+*#") it.toString() else null }.joinToString("")
        if (clean.isEmpty()) toast(t("لا يوجد رقم في الحافظة", "No number in clipboard")) else number = clean
    }
    private fun clipboardMenu() = menu(number, listOf(t("نسخ", "Copy") to { copy(number); Unit }, t("لصق", "Paste") to { paste() }))

    private fun details(item: Item) = attempt {
        startActivity(Intent(this, ContactActivity::class.java).putExtra("id", item.id).putExtra("lookup", item.lookup)
            .putExtra("cname", item.title).putExtra("photo", item.photo))
    }

    private fun logMenu(item: Item) {
        val n = item.number
        menu(item.title + "\n" + n + "\n" + item.detail, listOf(
            t("اتصال", "Call") to { dial(n) },
            t("رسالة", "Message") to { sms(n) },
            t("إضافة إلى جهات الاتصال", "Add to contacts") to { addContact(n) },
            t("نسخ الرقم", "Copy number") to { copy(n) },
            (if (isBlocked(n)) t("إلغاء الحظر", "Unblock") else t("حظر الرقم", "Block number")) to { toggleBlock(n) },
            t("حذف من السجل", "Delete entry") to { attempt { contentResolver.delete(CallLog.Calls.CONTENT_URI, "_id=?", arrayOf("${item.id}")) } }
        ))
    }

    private fun requestRole() {
        if (role.isRoleHeld(RoleManager.ROLE_DIALER)) toast(t("هو التطبيق الافتراضي بالفعل", "Already default"))
        else if (role.isRoleAvailable(RoleManager.ROLE_DIALER)) startActivityForResult(role.createRequestRoleIntent(RoleManager.ROLE_DIALER), 1)
        else toast(t("جهازك لا يدعم تغيير تطبيق الهاتف", "Not supported on this device"))
    }

    private fun appSettings() = attempt { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }

    private fun choose(key: String, names: List<String>) = menu("", names.mapIndexed { i, s -> s to { prefs.edit().putInt(key, i).apply(); recreate() } })

    private fun info(s: String) { AlertDialog.Builder(this).setMessage(s).setPositiveButton(android.R.string.ok, null).show() }

    private fun flip(key: String, def: Boolean, ar: String, en: String) {
        val on = !prefs.getBoolean(key, def); prefs.edit().putBoolean(key, on).apply()
        toast(t(ar, en) + ": " + if (on) t("مفعّل", "On") else t("متوقف", "Off"))
        refreshGlass()
    }

    private fun glassSettings() = menu(t("تأثيرات الزجاج", "Glass effects"), listOf(
        t("طمس الخلفية (blur): تشغيل/إيقاف", "Background blur: on/off") to { flip("blur", true, "طمس الخلفية", "Background blur") },
        t("انكسار العدسة (أندرويد 13+): تشغيل/إيقاف", "Lens refraction (Android 13+): on/off") to { flip("refract", true, "انكسار العدسة", "Lens refraction") },
        t("تقليل الشفافية: تشغيل/إيقاف", "Reduce transparency: on/off") to { flip("opaque", false, "تقليل الشفافية", "Reduce transparency") },
        t("قوة الطمس", "Blur strength") to { choose("blurLevel", listOf(t("خفيف", "Light"), t("متوسط", "Medium"), t("قوي", "Strong"))) }
    ))

    private fun settings() = menu(t("الإعدادات", "Settings"), listOf(
        t("تطبيق الهاتف الافتراضي", "Default phone app") to { requestRole() },
        t("الأرقام المحظورة", "Blocked numbers") to { blockedList() },
        t("دمج الأسماء المكررة", "Merge duplicates") to { mergeDuplicates { show() } },
        t("تصدير الأسماء (VCF)", "Export contacts (VCF)") to { pickExport() },
        t("استيراد الأسماء (VCF)", "Import contacts (VCF)") to { pickImport() },
        t("تأثيرات الزجاج", "Glass effects") to { glassSettings() },
        t("المظهر", "Appearance") to { choose("theme", listOf(t("حسب النظام", "System"), t("فاتح", "Light"), t("داكن", "Dark"))) },
        t("اللغة", "Language") to { menu("", listOf("العربية" to "ar", "English" to "en").map { (s, l) -> s to { prefs.edit().putString("lang", l).apply(); recreate() } }) },
        t("لون شاشة المكالمة", "Call screen color") to { choose("callBg", listOf(t("أسود", "Black"), t("أزرق", "Blue"), t("أخضر", "Green"))) },
        t("نطق اسم المتصل: تشغيل/إيقاف", "Announce caller name: on/off") to {
            val on = !prefs.getBoolean("speak", true); prefs.edit().putBoolean("speak", on).apply()
            toast(if (on) t("مفعّل", "On") else t("متوقف", "Off"))
        },
        t("اهتزاز لوحة الأرقام: تشغيل/إيقاف", "Keypad vibration: on/off") to {
            val on = !prefs.getBoolean("vibrate", true); prefs.edit().putBoolean("vibrate", on).apply()
            toast(if (on) t("مفعّل", "On") else t("متوقف", "Off"))
        },
        t("الإشعارات", "Notifications") to { attempt { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } },
        t("الرنين واهتزاز المكالمات", "Ringtone and call vibration") to { attempt { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } },
        t("الأذونات", "Permissions") to { appSettings() },
        t("بانر المكالمة الواردة", "Incoming call banner") to { attempt { overlay() } },
        t("نغمة الرنين", "Ringtone") to { choose("ring", listOf(t("نغمتي", "My tone"), t("نغمة النظام", "System tone"))) },
        t("تسجيل المكالمات", "Call recording") to { info(t("غير متاح: أندرويد 10 وأحدث يمنع التطبيقات العادية من تسجيل صوت المكالمة.", "Unavailable: Android 10+ blocks regular apps from recording call audio.")) },
        t("حول التطبيق", "About") to { info("Adam Phone Pro 2.0") }
    ))
}
