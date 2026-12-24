package com.adam.phone

import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class CallActivity : Activity() {
    private class Ctl(val box: LinearLayout, val btn: TextView, val label: TextView, val icon: Drawable)

    private lateinit var bgPhoto: ImageView
    private lateinit var scrim: View
    private lateinit var avatar: FrameLayout
    private lateinit var name: TextView
    private lateinit var status: TextView
    private lateinit var other: TextView
    private lateinit var controls: LinearLayout
    private lateinit var row2: LinearLayout
    private lateinit var padBox: LinearLayout
    private lateinit var endBox: LinearLayout
    private lateinit var incoming: LinearLayout
    private lateinit var waiting: LinearLayout
    private lateinit var slide: SlideAnswer
    private lateinit var acceptCtl: Ctl
    private lateinit var mute: Ctl
    private lateinit var speaker: Ctl
    private lateinit var hold: Ctl
    private lateinit var swap: Ctl
    private lateinit var add: Ctl
    private lateinit var contactsCtl: Ctl
    private lateinit var merge: Ctl
    private lateinit var aurora: AuroraView
    private lateinit var rings: PulseRings
    private lateinit var avatarWrap: FrameLayout
    private var breathe: ValueAnimator? = null
    private var shake: ObjectAnimator? = null
    private var wasRinging = false
    private var padOn = false
    private var shown = ""
    private var mode = -1
    private var lock: PowerManager.WakeLock? = null
    private val dim = 0x33FFFFFF
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 1000) }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())

    private fun ctl(iconRes: Int, text: String, color: Int = dim, size: Int = 76, click: () -> Unit): Ctl {
        val icon = tinted(iconRes, Color.WHITE)
        val btn = circle("", color, Color.WHITE, size, click).apply { foreground = icon; foregroundGravity = Gravity.CENTER }
        val lab = label(text, 12f, Color.WHITE)
        val box = column()
        box.addView(btn)
        box.addView(lab)
        return Ctl(box, btn, lab, icon)
    }

    // حالة "مفعّل": زر أبيض وأيقونة سوداء مثل الآيفون
    private fun Ctl.set(on: Boolean) {
        btn.glassColor(if (on) 0xF2FFFFFF.toInt() else dim)
        icon.setTint(if (on) Color.BLACK else Color.WHITE)
        btn.invalidate()
    }

    private fun fillRow(r: LinearLayout, vararg items: Ctl) {
        r.removeAllViews()
        items.forEach { c ->
            (c.box.parent as? ViewGroup)?.removeView(c.box)
            r.addView(c.box, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun pill(text: String, color: Int, click: () -> Unit) = label(text, 17f, Color.WHITE).apply {
        background = glassTint(color)
        setOnClickListener { click() }
        pressGrow(1.04f)
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { setMargins(dp(28), dp(6), dp(28), dp(6)) }
    }

    private fun quickReply() {
        val c = Calls.current ?: return
        val msgs = listOf(t("مش هقدر أرد دلوقتي", "Can't talk right now"), t("هكلمك بعدين", "I'll call you back later"),
            t("في إيه؟", "What's up?"), t("ابعتلي رسالة", "Text me"))
        menu(t("رد برسالة", "Reply with message"), msgs.map { m -> m to { c.reject(true, m) } })
    }

    private fun route() {
        val s = Calls.service ?: return
        val state = s.callAudioState ?: return
        val mask = state.supportedRouteMask
        val opts = mutableListOf<Pair<String, () -> Unit>>()
        opts.add(t("السماعة / السماعة السلكية", "Phone / Headset") to { s.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE) })
        if (mask and CallAudioState.ROUTE_BLUETOOTH != 0) opts.add("Bluetooth" to { s.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH) })
        opts.add(t("مكبر الصوت", "Speaker") to { s.setAudioRoute(CallAudioState.ROUTE_SPEAKER) })
        if (opts.size == 2) {
            val on = state.route == CallAudioState.ROUTE_SPEAKER
            s.setAudioRoute(if (on) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
        } else menu(t("إخراج الصوت", "Audio output"), opts)
    }

    private fun openMain(tab: Int) = startActivity(Intent(this, MainActivity::class.java).putExtra("tab", tab))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val back = intArrayOf(Color.BLACK, 0xFF0A2A4A.toInt(), 0xFF0B3D2A.toInt())[prefs.getInt("callBg", 0).coerceIn(0, 2)]
        window.statusBarColor = back
        window.navigationBarColor = back

        val frame = FrameLayout(this).apply { setBackgroundColor(back) }
        bgPhoto = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE; scaleX = 1.25f; scaleY = 1.25f
            if (android.os.Build.VERSION.SDK_INT >= 31)
                setRenderEffect(android.graphics.RenderEffect.createBlurEffect(70f, 70f, android.graphics.Shader.TileMode.CLAMP))
        }
        scrim = View(this).apply { setBackgroundColor(0x77000000); visibility = View.GONE }
        frame.addView(bgPhoto, -1, -1)
        frame.addView(scrim, -1, -1)
        aurora = AuroraView(this).apply { alpha = 0f }
        frame.addView(aurora, -1, -1)

        val root = column().apply { setPadding(dp(8), dp(48), dp(8), dp(28)); clipChildren = false; clipToPadding = false }
        avatar = FrameLayout(this)
        avatarWrap = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        rings = PulseRings(this).apply { visibility = View.INVISIBLE }
        avatarWrap.addView(rings, FrameLayout.LayoutParams(dp(300), dp(300), Gravity.CENTER))
        avatarWrap.addView(avatar, FrameLayout.LayoutParams(-1, -1))
        root.addView(avatarWrap, dp(110), dp(110))
        name = label("", 32f, Color.WHITE).apply { maxLines = 2; paint.isFakeBoldText = true; setPadding(dp(8), dp(12), dp(8), dp(2)) }
        status = label("", 18f, 0xCCFFFFFF.toInt())
        other = label("", 15f, Color.WHITE).apply { background = glassTint(dim); visibility = View.GONE; setPadding(dp(16), dp(6), dp(16), dp(6)) }
        root.addView(name, -1, -2)
        root.addView(status, -1, -2)
        root.addView(other, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        // ---- أزرار المكالمة الجارية ----
        mute = ctl(R.drawable.ic_mic, t("كتم", "mute")) { Calls.service?.let { it.setMuted(it.callAudioState?.isMuted != true) } }
        val keys = ctl(R.drawable.ic_keypad, t("الأرقام", "keypad")) { padOn = true; render() }
        speaker = ctl(R.drawable.ic_volume, t("مكبر", "speaker")) { route() }
        add = ctl(R.drawable.ic_add, t("إضافة", "add call")) { openMain(3) }
        hold = ctl(R.drawable.ic_pause, t("انتظار", "hold")) { Calls.current?.let { if (it.state == Call.STATE_HOLDING) it.unhold() else it.hold() } }
        swap = ctl(R.drawable.ic_swap, t("تبديل", "swap")) { Calls.all.firstOrNull { it !== Calls.current }?.unhold() }
        contactsCtl = ctl(R.drawable.ic_person, t("الأسماء", "contacts")) { openMain(2) }
        merge = ctl(R.drawable.ic_merge, t("دمج", "merge")) {
            val a = Calls.current; val o = Calls.all.firstOrNull { it !== a }
            try {
                if (a != null && o != null) {
                    if (a.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) a.mergeConference() else a.conference(o)
                }
            } catch (e: Exception) { toast(t("الدمج غير متاح", "Merge unavailable")) }
        }
        controls = column()
        val row1 = row(); fillRow(row1, mute, keys, speaker)
        row2 = row()
        controls.addView(row1, -1, -2)
        controls.addView(row2, -1, -2)
        root.addView(controls, -1, -2)

        // ---- لوحة الأرقام أثناء المكالمة ----
        padBox = column().apply { visibility = View.GONE }
        val pad = keypad(dim, Color.WHITE, null) { c ->
            Calls.current?.let { call ->
                call.playDtmfTone(c)
                handler.postDelayed({ call.stopDtmfTone() }, 150)
            }
        }
        padBox.addView(pad)
        padBox.addView(label(t("إخفاء", "Hide"), 17f, Color.WHITE).apply { setOnClickListener { padOn = false; render() } })
        root.addView(padBox, -1, -2)

        // ---- زر الإنهاء ----
        val end = ctl(R.drawable.ic_phone, "", 0xFFFF3B30.toInt()) { Calls.current?.disconnect() }
        end.btn.rotation = 135f
        endBox = row().apply { setPadding(0, dp(18), 0, 0) }
        endBox.addView(end.box)
        root.addView(endBox, -1, -2)

        // ---- مكالمة واردة ----
        incoming = column().apply { visibility = View.GONE }
        val msg = ctl(R.drawable.ic_message, t("رسالة", "message")) { quickReply() }
        val decline = ctl(R.drawable.ic_phone, t("رفض", "decline"), 0xFFFF3B30.toInt()) { Calls.current?.reject(false, null) }
        decline.btn.rotation = 135f
        acceptCtl = ctl(R.drawable.ic_phone, t("رد", "accept"), GREEN) { Calls.current?.answer(VideoProfile.STATE_AUDIO_ONLY) }
        val inRow = row(); fillRow(inRow, msg, decline, acceptCtl)
        incoming.addView(inRow, -1, -2)
        slide = SlideAnswer(this, t("اسحب للرد", "slide to answer")) { Calls.current?.answer(VideoProfile.STATE_AUDIO_ONLY) }
        incoming.addView(slide, LinearLayout.LayoutParams(-1, dp(64)).apply { setMargins(dp(28), dp(18), dp(28), 0) })
        root.addView(incoming, -1, -2)

        // ---- مكالمة واردة أثناء مكالمة أخرى ----
        waiting = column().apply { visibility = View.GONE }
        waiting.addView(pill(t("إنهاء الحالية والرد", "End & Accept"), 0x66FF3B30) {
            val ringing = Calls.current
            Calls.all.firstOrNull { it !== ringing }?.disconnect()
            handler.postDelayed({ ringing?.answer(VideoProfile.STATE_AUDIO_ONLY) }, 500)
        })
        waiting.addView(pill(t("انتظار والرد", "Hold & Accept"), 0x6634C759) { Calls.current?.answer(VideoProfile.STATE_AUDIO_ONLY) })
        waiting.addView(pill(t("رفض", "Decline"), dim) { Calls.current?.reject(false, null) })
        root.addView(waiting, -1, -2)

        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        scroll.addView(root, -1, -2)
        frame.addView(scroll, -1, -1)
        setContentView(frame)

        val power = getSystemService(PowerManager::class.java)
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
            lock = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "adam:call")
    }

    override fun onResume() {
        super.onResume()
        Calls.changed = { runOnUiThread { render() } }
        if (lock?.isHeld == false) lock?.acquire(60 * 60 * 1000L)
        handler.post(tick)
    }

    override fun onPause() {
        if (wasRinging) { wasRinging = false; ringFx(false) }
        Calls.changed = null
        handler.removeCallbacks(tick)
        if (lock?.isHeld == true) lock?.release()
        super.onPause()
    }

    // مؤثرات الرنين على طراز iOS: أورورا متحركة، موجات حوالين الصورة، تنفّس الصورة، هز زر الرد، ودخول ناعم للعناصر
    private fun ringFx(on: Boolean) {
        rings.run(on)
        breathe?.cancel(); shake?.cancel(); breathe = null; shake = null
        if (on) {
            val withPhoto = bgPhoto.visibility == View.VISIBLE
            aurora.run(true)
            aurora.animate().alpha(if (withPhoto) 0.4f else 1f).setDuration(700).start()
            breathe = ValueAnimator.ofFloat(1f, 1.06f).apply {
                duration = 1300; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
                addUpdateListener { val s = it.animatedValue as Float; avatar.scaleX = s; avatar.scaleY = s }
                start()
            }
            shake = ObjectAnimator.ofPropertyValuesHolder(acceptCtl.btn, PropertyValuesHolder.ofKeyframe(View.ROTATION,
                Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(0.06f, -14f), Keyframe.ofFloat(0.12f, 14f), Keyframe.ofFloat(0.18f, -10f),
                Keyframe.ofFloat(0.24f, 10f), Keyframe.ofFloat(0.3f, 0f), Keyframe.ofFloat(1f, 0f))).apply {
                duration = 2400; repeatCount = ValueAnimator.INFINITE; start()
            }
            avatarWrap.scaleX = 0.6f; avatarWrap.scaleY = 0.6f; avatarWrap.alpha = 0f
            avatarWrap.animate().scaleX(1f).scaleY(1f).alpha(1f).setInterpolator(OvershootInterpolator(1.6f)).setDuration(520).start()
            listOf<View>(name, status).forEachIndexed { i, v ->
                v.alpha = 0f; v.translationY = dp(14).toFloat()
                v.animate().alpha(1f).translationY(0f).setStartDelay(120L + i * 80L).setDuration(380).start()
            }
            listOf<View>(incoming, waiting).forEach { v ->
                v.alpha = 0f; v.translationY = dp(60).toFloat()
                v.animate().alpha(1f).translationY(0f).setStartDelay(250).setInterpolator(OvershootInterpolator(0.9f)).setDuration(520).start()
            }
        } else {
            aurora.animate().alpha(0f).setDuration(500).withEndAction { aurora.run(false) }.start()
            avatar.scaleX = 1f; avatar.scaleY = 1f
            acceptCtl.btn.rotation = 0f
            avatarWrap.alpha = 1f; avatarWrap.scaleX = 1f; avatarWrap.scaleY = 1f
        }
    }

    private fun render() {
        val call = Calls.current
        if (call == null || call.state == Call.STATE_DISCONNECTED) { finishAndRemoveTask(); return }
        val ringing = call.state == Call.STATE_RINGING
        if (ringing != wasRinging) { wasRinging = ringing; ringFx(ringing) }
        val otherCall = Calls.all.firstOrNull { it !== call }
        val conf = call.details.hasProperty(Call.Details.PROPERTY_CONFERENCE)
        val number = call.details.handle?.schemeSpecificPart ?: ""
        val who: Pair<String?, String?> = if (conf) Pair(null, null) else person(number)
        val title = if (conf) t("مكالمة جماعية", "Conference") else who.first ?: number.ifBlank { t("رقم خاص", "Private number") }
        name.text = title

        val key = number + conf
        if (shown != key) {
            shown = key
            val hue = (Math.abs(title.hashCode()) % 360).toFloat()
            aurora.setColors(Color.HSVToColor(floatArrayOf(hue, 0.75f, 0.95f)), Color.HSVToColor(floatArrayOf((hue + 45f) % 360f, 0.7f, 0.9f)), Color.HSVToColor(floatArrayOf((hue + 200f) % 360f, 0.65f, 0.85f)))
            avatar.removeAllViews()
            avatar.addView(face(who.second, title, 55), -1, -1)
            if (who.second != null) {
                try { bgPhoto.setImageURI(Uri.parse(who.second)); bgPhoto.visibility = View.VISIBLE; scrim.visibility = View.VISIBLE }
                catch (e: Exception) { bgPhoto.visibility = View.GONE; scrim.visibility = View.GONE }
            } else { bgPhoto.visibility = View.GONE; scrim.visibility = View.GONE }
        }

        status.text = when (call.state) {
            Call.STATE_RINGING -> t("مكالمة واردة", "Incoming call")
            Call.STATE_HOLDING -> t("قيد الانتظار", "On hold")
            Call.STATE_ACTIVE -> {
                val start = call.details.connectTimeMillis
                if (start > 0) DateUtils.formatElapsedTime((System.currentTimeMillis() - start) / 1000) else ""
            }
            else -> t("جارٍ الاتصال…", "Calling…")
        }

        if (otherCall != null) {
            val on = otherCall.details.handle?.schemeSpecificPart ?: ""
            val oname = if (otherCall.details.hasProperty(Call.Details.PROPERTY_CONFERENCE)) t("مكالمة جماعية", "Conference") else person(on).first ?: on
            other.text = (if (otherCall.state == Call.STATE_HOLDING) t("قيد الانتظار: ", "On hold: ") else "") + oname
            other.setOnClickListener { if (otherCall.state == Call.STATE_HOLDING) otherCall.unhold() }
            other.visibility = View.VISIBLE
        } else other.visibility = View.GONE

        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        incoming.visibility = if (ringing && otherCall == null) View.VISIBLE else View.GONE
        waiting.visibility = if (ringing && otherCall != null) View.VISIBLE else View.GONE
        slide.visibility = if (locked) View.VISIBLE else View.GONE
        acceptCtl.box.visibility = if (locked) View.GONE else View.VISIBLE
        controls.visibility = if (!ringing && !padOn) View.VISIBLE else View.GONE
        padBox.visibility = if (!ringing && padOn) View.VISIBLE else View.GONE
        endBox.visibility = if (!ringing) View.VISIBLE else View.GONE

        val m = if (otherCall != null && !ringing) 1 else 0
        if (m != mode) {
            mode = m
            if (m == 1) fillRow(row2, add, swap, merge) else fillRow(row2, add, hold, contactsCtl)
        }
        val audio = Calls.service?.callAudioState
        mute.set(audio?.isMuted == true)
        val r = audio?.route
        speaker.set(r == CallAudioState.ROUTE_SPEAKER || r == CallAudioState.ROUTE_BLUETOOTH)
        speaker.label.text = when (r) {
            CallAudioState.ROUTE_BLUETOOTH -> "bluetooth"
            CallAudioState.ROUTE_SPEAKER -> t("مكبر", "speaker")
            else -> t("مكبر", "speaker")
        }
        hold.set(call.state == Call.STATE_HOLDING)
    }
}
