package com.adam.phone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

// خلفية "أورورا": 3 بقع ألوان ناعمة بتتحرك ببطء مثل شاشة الاتصال في iOS
class AuroraView(c: Context) : View(c) {
    private val paints = Array(3) { Paint(Paint.ANTI_ALIAS_FLAG) }
    private var colors = intArrayOf(0xFF2F6BFF.toInt(), 0xFF9B3DFF.toInt(), 0xFF00C2A8.toInt())
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
        duration = 16000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }

    fun setColors(a: Int, b: Int, c: Int) { colors = intArrayOf(a, b, c); invalidate() }
    fun run(on: Boolean) { if (on) { if (!anim.isRunning) anim.start() } else anim.cancel() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = maxOf(w, h) * 0.7f
        for (i in 0..2) {
            val ph = t * (1f + i * 0.35f) + i * 2.1f
            val cx = w * (0.5f + 0.42f * cos(ph))
            val cy = h * (0.28f + 0.2f * i + 0.18f * sin(ph * 0.8f))
            paints[i].shader = RadialGradient(cx, cy, r, (colors[i] and 0x00FFFFFF) or 0xB0000000.toInt(), colors[i] and 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paints[i])
        }
    }
}

// موجات بتتوسع حوالين الصورة وقت الرنين
class PulseRings(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = c.dp(2).toFloat() }
    private var p = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2600; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { p = it.animatedValue as Float; invalidate() }
    }

    fun run(on: Boolean) {
        if (on) { if (!anim.isRunning) anim.start(); visibility = VISIBLE } else { anim.cancel(); visibility = INVISIBLE }
    }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val from = context.dp(55).toFloat(); val to = minOf(width, height) / 2f
        for (i in 0..2) {
            val q = (p + i / 3f) % 1f
            paint.color = Color.WHITE
            paint.alpha = ((1f - q) * 120).toInt().coerceIn(0, 255)
            c.drawCircle(cx, cy, from + (to - from) * q, paint)
        }
    }
}
