package com.adam.phone

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.telecom.Call
import android.telecom.VideoProfile
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout

object Banner {
    private var view: View? = null
    val shown get() = view != null

    fun show(s: CallService, call: Call): Boolean {
        if (!Settings.canDrawOverlays(s) || s.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        if (view != null) return true
        val c = s.localized()
        val number = call.details.handle?.schemeSpecificPart ?: ""
        val (name, photo) = c.person(number)
        fun open() = s.startActivity(Intent(s, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val box = c.row().apply {
            setPadding(c.dp(12), c.dp(10), c.dp(4), c.dp(10))
            background = android.graphics.drawable.LayerDrawable(arrayOf(
                GradientDrawable().apply { setColor(0xEB1C1C1E.toInt()); cornerRadius = c.dp(40).toFloat() },
                LensDrawable(c, false, 40)))
            setOnClickListener { open() }
        }
        box.addView(c.face(photo, name ?: number, 26), c.dp(52), c.dp(52))
        val text = c.column()
        text.addView(c.label(name ?: number, 17f, Color.WHITE).apply { gravity = Gravity.START; maxLines = 1 }, -1, -2)
        text.addView(c.label(if (name != null) number else c.t("مكالمة واردة", "Incoming call"), 12f, Color.LTGRAY).apply { gravity = Gravity.START }, -1, -2)
        box.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        fun button(title: String, color: Int, angle: Float, click: () -> Unit) {
            val col = c.column()
            col.addView(c.phoneButton(color, Color.WHITE, 48, click).apply { rotation = angle })
            col.addView(c.label(title, 11f, Color.WHITE))
            box.addView(col, -2, -2)
        }
        button(c.t("رفض", "Ignore"), RED, 135f) { call.reject(false, null) }
        button(c.t("رد", "Reply"), GREEN, 0f) { call.answer(VideoProfile.STATE_AUDIO_ONLY); open() }
        val wrap = FrameLayout(c).apply { setPadding(c.dp(8), 0, c.dp(8), 0); addView(box) }
        val params = WindowManager.LayoutParams(-1, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.TOP
        params.y = c.dp(32)
        return try {
            s.getSystemService(WindowManager::class.java).addView(wrap, params); view = wrap
            // ينزل من فوق بنطّة زي إشعار iOS
            wrap.translationY = -c.dp(140).toFloat(); wrap.alpha = 0f
            wrap.animate().translationY(0f).alpha(1f).setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).setDuration(520).start()
            true
        } catch (e: Exception) { false }
    }

    fun hide() {
        val v = view
        view = null
        v?.let { w ->
            fun remove() { try { w.context.getSystemService(WindowManager::class.java).removeView(w) } catch (e: Exception) { w.visibility = View.GONE } }
            // يطلع لفوق بسلاسة ثم يتشال
            w.animate().translationY(-w.context.dp(140).toFloat()).alpha(0f).setDuration(240).withEndAction { remove() }.start()
        }
    }
}

object Ringer {
    private var active = false
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    fun start(c: Context) {
        if (active) return
        active = true
        if (c.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_SILENT) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
        vibrator = c.getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createWaveform(
            longArrayOf(0, 70, 90, 70, 90, 140, 1000), intArrayOf(0, 255, 0, 200, 0, 255, 0), 0), attrs)
        if (c.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        try {
            val p = MediaPlayer()
            player = p
            p.setAudioAttributes(attrs)
            if (c.prefs.getInt("ring", 0) == 0) c.resources.openRawResourceFd(R.raw.ring).use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            else p.setDataSource(c, RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE)!!)
            p.isLooping = true
            p.prepare()
            p.start()
        } catch (e: Exception) { player?.release(); player = null }
    }
    fun duck(on: Boolean) { try { val v = if (on) 0.12f else 1f; player?.setVolume(v, v) } catch (e: Exception) {} }
    fun silence() { player?.release(); player = null; vibrator?.cancel(); vibrator = null }
    fun stop() { silence(); active = false }
}
