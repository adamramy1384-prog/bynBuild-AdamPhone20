package com.adam.phone

import android.app.Activity
import android.content.*
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.graphics.Paint
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import android.provider.ContactsContract.AggregationExceptions
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.RawContacts
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ListView
import kotlin.concurrent.thread
import kotlin.math.abs

private fun Activity.safely(f: () -> Unit) {
    try { f() } catch (e: Exception) { toast(t("تعذّرت العملية. تأكد أن التطبيق هو الافتراضي والأذونات ممنوحة", "Failed. Check default app and permissions")) }
}

fun Context.isBlocked(n: String) = try { BlockedNumberContract.isBlocked(this, n) } catch (e: Exception) { false }

fun Activity.toggleBlock(n: String) = safely {
    if (isBlocked(n)) { BlockedNumberContract.unblock(this, n); toast(t("تم إلغاء الحظر", "Unblocked")) }
    else {
        contentResolver.insert(BlockedNumbers.CONTENT_URI, ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n) })
        toast(t("تم الحظر", "Blocked"))
    }
}

fun Activity.blockedList() = safely {
    val out = mutableListOf<String>()
    contentResolver.query(BlockedNumbers.CONTENT_URI, arrayOf(BlockedNumbers.COLUMN_ORIGINAL_NUMBER), null, null, null)
        ?.use { while (it.moveToNext()) out.add(it.getString(0)) }
    if (out.isEmpty()) toast(t("لا توجد أرقام محظورة", "No blocked numbers"))
    else menu(t("اضغط لإلغاء الحظر", "Tap to unblock"), out.map { n -> n to { toggleBlock(n) } })
}

fun Activity.shareContact(lookup: String) = safely {
    val uri = Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, lookup)
    val send = Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("vcf", uri)
    startActivity(Intent.createChooser(send, t("مشاركة جهة الاتصال", "Share contact")))
}

fun Activity.pickExport() = safely {
    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("text/x-vcard").putExtra(Intent.EXTRA_TITLE, "contacts.vcf"), 36)
}

fun Activity.pickImport() = safely {
    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/x-vcard", "text/vcard")), 37)
}

fun Activity.exportTo(target: Uri) {
    thread {
        var count = 0
        val ok = try {
            contentResolver.openOutputStream(target, "wt")!!.use { out ->
                contentResolver.query(Contacts.CONTENT_URI, arrayOf(Contacts.LOOKUP_KEY), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        contentResolver.openInputStream(Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, c.getString(0)))
                            ?.use { it.copyTo(out); count++ }
                    }
                }
            }
            true
        } catch (e: Exception) { false }
        runOnUiThread { toast(if (ok) t("تم تصدير $count", "Exported $count") else t("فشل التصدير", "Export failed")) }
    }
}

// الاستيراد يتم عبر تطبيق جهات الاتصال في النظام
fun Activity.importFrom(source: Uri) = safely {
    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(source, "text/x-vcard").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

fun Activity.mergeDuplicates(done: () -> Unit) = safely {
    val rows = mutableListOf<Triple<String, Long, Long>>()
    contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.DISPLAY_NAME_PRIMARY, RawContacts._ID, RawContacts.CONTACT_ID),
        RawContacts.DELETED + "=0", null, null)?.use {
        while (it.moveToNext()) rows.add(Triple(it.getString(0)?.trim() ?: "", it.getLong(1), it.getLong(2)))
    }
    val groups = rows.filter { it.first.isNotEmpty() }.groupBy { it.first.lowercase() }.values
        .filter { g -> g.distinctBy { it.third }.size > 1 }
    if (groups.isEmpty()) toast(t("لا توجد أسماء مكررة", "No duplicates"))
    else android.app.AlertDialog.Builder(this)
        .setTitle(t("دمج ${groups.size} اسم مكرر؟", "Merge ${groups.size} duplicate names?"))
        .setMessage(groups.take(15).joinToString("\n") { it[0].first })
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok) { _, _ -> safely {
            groups.forEach { g ->
                val ops = ArrayList(g.drop(1).map {
                    ContentProviderOperation.newUpdate(AggregationExceptions.CONTENT_URI)
                        .withValue(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_TOGETHER)
                        .withValue(AggregationExceptions.RAW_CONTACT_ID1, g[0].second)
                        .withValue(AggregationExceptions.RAW_CONTACT_ID2, it.second).build()
                })
                contentResolver.applyBatch(android.provider.ContactsContract.AUTHORITY, ops)
            }
            toast(t("تم الدمج", "Merged")); done()
        } }.show()
}

private fun Context.reveal(isCall: Boolean): LayerDrawable {
    val icon = getDrawable(if (isCall) R.drawable.ic_phone else R.drawable.ic_message)!!.mutate().apply { setTint(Color.WHITE) }
    return LayerDrawable(arrayOf(ColorDrawable(if (isCall) GREEN else BLUE), icon)).apply {
        setLayerSize(1, dp(26), dp(26))
        setLayerGravity(1, (if (isCall) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL)
        setLayerInset(1, dp(24), 0, dp(24), 0)
    }
}

// سحب لليمين = اتصال، لليسار = رسالة
fun ListView.swipe(call: (Item) -> Unit, message: (Item) -> Unit) {
    var x = 0f; var y = 0f; var row: View? = null; var item: Item? = null; var active = false
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = e.x; y = e.y; active = false
                val p = pointToPosition(e.x.toInt(), e.y.toInt())
                item = if (p >= headerViewsCount) adapter.getItem(p) as? Item else null
                row = if (item != null) getChildAt(p - firstVisiblePosition) else null
                false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x
                if (!active && row != null && abs(dx) > slop && abs(dx) > 2 * abs(e.y - y)) {
                    active = true
                    parent.requestDisallowInterceptTouchEvent(true)
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    onTouchEvent(cancel); cancel.recycle()
                }
                if (active) (row as? ViewGroup)?.let { r ->
                    for (i in 0 until r.childCount) r.getChildAt(i).translationX = dx
                    r.background = context.reveal(dx > 0)
                }
                active
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = active
                if (was) {
                    (row as? ViewGroup)?.let { r ->
                        for (i in 0 until r.childCount) r.getChildAt(i).animate().translationX(0f).setDuration(200)
                        r.postDelayed({ r.background = null }, 200)
                    }
                    val dx = e.x - x
                    if (e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > width / 4) item?.let { if (dx > 0) call(it) else message(it) }
                }
                active = false; row = null
                was
            }
            else -> active
        }
    }
}

// فهرس الحروف الجانبي
class LetterIndex(context: Context, val jump: (Int) -> Unit) : View(context) {
    private var letters = listOf<Pair<String, Int>>()
    // حروف رمادية هادئة مثل iOS، والحرف اللي تحت الإصبع يتلون ويكبر
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GRAY; textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }
    private var active = -1

    fun set(names: List<String>) {
        letters = names.mapIndexed { i, n ->
            val c = n.trim().firstOrNull() ?: '#'
            val l = if (!c.isLetter()) '#' else if (c in "أإآ") 'ا' else c.uppercaseChar()
            l.toString() to i
        }.distinctBy { it.first }
        invalidate()
    }
    private var last = -1
    private fun step() = minOf(height.toFloat() / maxOf(letters.size, 1), context.dp(18).toFloat())
    private fun top() = (height - step() * letters.size) / 2
    override fun onDraw(c: Canvas) {
        letters.forEachIndexed { i, l ->
            val on = i == active
            paint.color = if (on) BLUE else GRAY
            paint.isFakeBoldText = on
            paint.textSize = step() * (if (on) 0.95f else 0.62f)
            c.drawText(l.first, width / 2f, top() + step() * (i + 0.78f), paint)
        }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (letters.isEmpty()) return false
        parent.requestDisallowInterceptTouchEvent(true)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            active = -1; last = -1; invalidate(); return true
        }
        val i = ((e.y - top()) / step()).toInt().coerceIn(0, letters.size - 1)
        if (e.actionMasked == MotionEvent.ACTION_DOWN || i != last) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            jump(letters[i].second)
            last = i
            active = i
            invalidate()
        }
        return true
    }
}
