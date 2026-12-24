package com.adam.phone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

// خلفية زجاجية (كبسولة أو دائرة) على طراز iOS 26
fun Context.glass(oval: Boolean = false, radius: Int = 100, color: Int? = null): GradientDrawable = GradientDrawable().apply {
    shape = if (oval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
    cornerRadius = dp(radius).toFloat()
    setColor(color ?: if (dark) 0xFF262628.toInt() else 0xFFEDEDF2.toInt())
    setStroke(dp(1), if (color != null) 0x40FFFFFF else if (dark) 0x33FFFFFF else 0x1A000000)
}

// كبسولة زجاجية + حافة لامعة (لخانة البحث وأزرار الأعلى)
fun Context.glassLens(radius: Int = 100): Drawable = LayerDrawable(arrayOf(
    GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(if (dark) 0xFF1C1C1E.toInt() else 0xFFEDEDF2.toInt()) },
    LensDrawable(this, false)))

// خلفية بلون شفاف + حافة لامعة (أزرار شاشة المكالمة والكروت)
fun Context.glassTint(color: Int, radius: Int = 100): Drawable = LayerDrawable(arrayOf(
    GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color) },
    LensDrawable(this, false, radius)))

// العدسة: زجاج شفاف مثل Control Center في iOS. الحافة اللامعة تتحرك مع اتجاه الضوء، وتزيد لمعاناً عند الضغط.
// تدعم الوضع الفاتح (حافة داكنة رفيعة + تعبئة بيضاء) والداكن (حافة بيضاء شفافة).
class LensDrawable(private val ctx: Context, private val withFill: Boolean = true, private val cornerDp: Int = -1) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val dark = ctx.dark
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d }
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var level = 0.7f
    private var angle = Math.toRadians(-135.0).toFloat()
    private var anim: ValueAnimator? = null

    // اتجاه الضوء حسب موضع العدسة أفقياً (0 = يسار، 1 = يمين)
    fun light(xFraction: Float) {
        angle = Math.toRadians(-150.0 + 120.0 * xFraction.coerceIn(0f, 1f)).toFloat()
        invalidateSelf()
    }
    fun setLevel(v: Float) { level = v.coerceIn(0f, 1f); invalidateSelf() }
    fun press(on: Boolean) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(level, if (on) 1f else 0.7f).apply {
            duration = 220
            addUpdateListener { level = it.animatedValue as Float; invalidateSelf() }
            start()
        }
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        r.set(b.left + d, b.top + d, b.right - d, b.bottom - d)
        val rad = if (cornerDp >= 0) minOf(cornerDp * d, r.height() / 2) else r.height() / 2
        val cx = r.centerX(); val cy = r.centerY()
        val half = maxOf(r.width(), r.height()) / 2
        val lx = Math.cos(angle.toDouble()).toFloat(); val ly = Math.sin(angle.toDouble()).toFloat()
        if (withFill) {
            fill.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
                if (dark) intArrayOf(0x30FFFFFF, 0x1AFFFFFF, 0x26FFFFFF) else intArrayOf(0xB3FFFFFF.toInt(), 0x80FFFFFF.toInt(), 0x99FFFFFF.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            fill.alpha = (255 * (0.55f + 0.45f * level)).toInt().coerceIn(0, 255)
            c.drawRoundRect(r, rad, rad, fill)
        }
        // لمعة علوية تظهر عند الضغط
        val sheen = ((level - 0.7f) / 0.3f).coerceIn(0f, 1f)
        if (withFill && sheen > 0f) {
            gloss.shader = LinearGradient(0f, r.top, 0f, r.top + r.height() * 0.55f,
                intArrayOf(if (dark) 0x40FFFFFF else 0x99FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            gloss.alpha = (255 * sheen).toInt()
            c.drawRoundRect(r, rad, rad, gloss)
        }
        rim.shader = LinearGradient(cx + lx * half, cy + ly * half, cx - lx * half, cy - ly * half,
            if (dark) intArrayOf(if (withFill) 0x80FFFFFF.toInt() else 0x66FFFFFF, 0x26FFFFFF, if (withFill) 0x4DFFFFFF else 0x40FFFFFF)
            else intArrayOf(0xF2FFFFFF.toInt(), 0x1F000000, 0x38000000),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        rim.alpha = (255 * (0.6f + 0.4f * level)).toInt().coerceIn(0, 255)
        c.drawRoundRect(r, rad, rad, rim)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("deprecated in API") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// زجاج حقيقي: يلتقط المحتوى الذي تحته (القائمة) ويطمسه (blur) ثم يضع عليه صبغة شفافة وحافة لامعة.
// الـ blur الحقيقي من أندرويد 12 وما فوق؛ في الأقدم يرجع لخلفية شبه معتمة بنفس الشكل.
@SuppressLint("NewApi")
class BlurGlass(private val host: View, private val source: () -> View?, private val oval: Boolean = false) : Drawable() {
    private val ctx = host.context
    private val dark = ctx.dark
    private val node: RenderNode? = if (Build.VERSION.SDK_INT >= 31) RenderNode("blurGlass") else null
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()
    private val loc = IntArray(2)
    private val loc2 = IntArray(2)
    private val lens = LensDrawable(ctx, false)
    private var effectReady = false
    private var lastSigma = -1f

    fun press(on: Boolean) = lens.press(on)

    private fun radius(b: Rect) = if (oval) minOf(b.width(), b.height()) / 2f else b.height() / 2f

    override fun onBoundsChange(b: Rect) { lens.setBounds(b) }

    override fun getOutline(outline: android.graphics.Outline) {
        val b = bounds
        outline.setRoundRect(b, radius(b))
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        r.set(b)
        val rad = radius(b)
        path.reset(); path.addRoundRect(r, rad, rad, Path.Direction.CW)
        var blurred = false
        val src = source()
        val nd = node
        val allow = ctx.prefs.getBoolean("blur", true) && !ctx.prefs.getBoolean("opaque", false)
        val sigma = floatArrayOf(14f, 26f, 40f)[ctx.prefs.getInt("blurLevel", 1).coerceIn(0, 2)]
        if (allow && nd != null && src != null && src.visibility == View.VISIBLE && src.width > 0 && c.isHardwareAccelerated && host.isAttachedToWindow && Build.VERSION.SDK_INT >= 31) {
            try {
                host.getLocationInWindow(loc); src.getLocationInWindow(loc2)
                if (!effectReady || sigma != lastSigma) { nd.setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP)); effectReady = true; lastSigma = sigma }
                nd.setPosition(b.left, b.top, b.right, b.bottom)
                val rc = nd.beginRecording(b.width(), b.height())
                try {
                    rc.translate((loc2[0] - loc[0] - b.left).toFloat(), (loc2[1] - loc[1] - b.top).toFloat())
                    src.draw(rc)
                } finally { nd.endRecording() }
                c.save(); c.clipPath(path); c.drawRenderNode(nd); c.restore()
                blurred = true
            } catch (e: Throwable) { blurred = false }
        }
        tint.color = if (blurred) (if (dark) 0x8C1C1C1E.toInt() else 0x99F2F2F7.toInt()) else (if (dark) 0xF2262628.toInt() else 0xF2EDEDF2.toInt())
        c.drawPath(path, tint)
        lens.draw(c)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("deprecated in API") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// مثل iOS: الزر الزجاجي يكبر قليلاً بنطّة ويزيد لمعانه وهو مضغوط. لا يستهلك اللمسة فالضغط العادي يشتغل.
@SuppressLint("ClickableViewAccessibility")
fun View.pressGrow(scale: Float = 1.08f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.animate().scaleX(scale).scaleY(scale).setInterpolator(OvershootInterpolator(2f)).setDuration(200).start(); v.glowPress(true) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.6f)).setDuration(260).start(); v.glowPress(false) }
        }
        false
    }
}

fun View.glowPress(on: Boolean) {
    fun apply(d: Drawable?) {
        when (d) {
            is LensDrawable -> d.press(on)
            is BlurGlass -> d.press(on)
            is LayerDrawable -> for (i in 0 until d.numberOfLayers) apply(d.getDrawable(i))
        }
    }
    apply(background)
}

// أكواد AGSL: تشوّه الانكسار داخل العدسة (تكبير في المنتصف يخف تدريجياً نحو الحواف)
private const val REFRACT = """
uniform shader content;
uniform float4 rect;
uniform float strength;
half4 main(float2 p) {
    float2 c = rect.xy + rect.zw * 0.5;
    float2 uv = (p - c) / (rect.zw * 0.5);
    float r2 = clamp(dot(uv, uv), 0.0, 1.0);
    float f = 1.0 - strength * (1.0 - r2);
    return content.eval(c + (p - c) * f);
}
"""

// شريط تبويبات زجاجي: عدسة تنزلق على التبويب المختار وتكبّر الأيقونات اللي تحتها (مع انكسار على أندرويد 13+)،
// وتتمدد وتتبع الإصبع عند الضغط والسحب، وتتغير لمعة حافتها مع موضعها.
@SuppressLint("NewApi")
class GlassBar(c: Context, names: List<String>, icons: List<Int>, private val select: (Int) -> Unit) : FrameLayout(c) {
    val tabs = mutableListOf<TextView>()
    var backdrop: View? = null
    private val row = LinearLayout(c)
    private val n = names.size
    private var index = 0
    private var lastVisual = -1
    private var lensX = 0f
    private var pressAmt = 0f
    private var xAnim: ValueAnimator? = null
    private var pAnim: ValueAnimator? = null
    private val lensGlass = LensDrawable(c)
    private val path = Path()
    private val rect = RectF()
    private var node: RenderNode? = null
    private var shader: Any? = null
    private var broken = false
    private var compact = false
    private val fullNames = names

    init {
        background = BlurGlass(this, { backdrop }, false)
        elevation = c.dp(6).toFloat()
        clipChildren = false
        clipToPadding = false
        setPadding(c.dp(4), c.dp(3), c.dp(4), c.dp(3))
        names.forEachIndexed { i, name ->
            val v = c.label(name, if (names.size > 3) 11f else 12f).apply { setPadding(c.dp(2), c.dp(4), c.dp(2), c.dp(4)); maxLines = 1; setCompoundDrawablesWithIntrinsicBounds(0, icons[i], 0, 0) }
            tabs.add(v)
            row.addView(v, LinearLayout.LayoutParams(0, -1, 1f))
        }
        addView(row, LayoutParams(-1, -1))
        if (Build.VERSION.SDK_INT >= 33) {
            try { shader = RuntimeShader(REFRACT); node = RenderNode("lens") } catch (e: Throwable) { shader = null; node = null }
        }
    }

    private fun rtl() = layoutDirection == LAYOUT_DIRECTION_RTL
    private fun tabW() = (width - paddingLeft - paddingRight) / n.toFloat()
    private fun innerH() = (height - paddingTop - paddingBottom).toFloat()
    private fun visual(i: Int) = if (rtl()) n - 1 - i else i
    private fun logical(v: Int) = if (rtl()) n - 1 - v else v

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        lensX = visual(index) * tabW()
    }

    private fun lensRect(): RectF {
        val tw = tabW(); val h = innerH()
        val sx = 1f + 0.30f * pressAmt
        val sy = 1f + 0.22f * pressAmt
        val cx = paddingLeft + lensX + tw / 2
        val cy = paddingTop + h / 2
        rect.set(cx - tw * sx / 2, cy - h * sy / 2, cx + tw * sx / 2, cy + h * sy / 2)
        return rect
    }

    override fun dispatchDraw(c: Canvas) {
        if (width == 0 || n == 0) { super.dispatchDraw(c); return }
        val lr = lensRect()
        val rad = lr.height() / 2
        path.reset(); path.addRoundRect(lr, rad, rad, Path.Direction.CW)
        // 1) الصف بدون منطقة العدسة (العدسة بترسم نسخة مكبّرة منه)
        c.save(); c.clipOutPath(path); super.dispatchDraw(c); c.restore()
        // 2) النسخة المكبّرة داخل العدسة، مع انكسار على أندرويد 13+
        val mag = 1.12f + 0.2f * pressAmt
        val cx = lr.centerX(); val cy = lr.centerY()
        val t = AnimationUtils.currentAnimationTimeMillis()
        c.save(); c.clipPath(path)
        var done = false
        val sh = shader; val nd = node
        if (sh != null && nd != null && !broken && c.isHardwareAccelerated && Build.VERSION.SDK_INT >= 33 && context.prefs.getBoolean("refract", true)) {
            try {
                val s = sh as RuntimeShader
                s.setFloatUniform("rect", lr.left, lr.top, lr.width(), lr.height())
                s.setFloatUniform("strength", 0.12f + 0.16f * pressAmt)
                nd.setPosition(0, 0, width, height)
                nd.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"))
                val rc = nd.beginRecording(width, height)
                try {
                    rc.translate(cx, cy); rc.scale(mag, mag); rc.translate(-cx, -cy)
                    drawChild(rc, row, t)
                } finally { nd.endRecording() }
                c.drawRenderNode(nd)
                done = true
            } catch (e: Throwable) { broken = true }
        }
        if (!done) { c.translate(cx, cy); c.scale(mag, mag); c.translate(-cx, -cy); drawChild(c, row, t) }
        c.restore()
        // 3) الزجاج فوق الكل: تعبئة + حافة بلمعة حسب اتجاه الضوء
        lensGlass.setBounds(lr.left.toInt(), lr.top.toInt(), lr.right.toInt(), lr.bottom.toInt())
        lensGlass.light(cx / width)
        lensGlass.setLevel(0.7f + 0.3f * pressAmt)
        lensGlass.draw(c)
    }

    // مثل iOS 26: الشريط يصغر ويخفي الكلمات وانت بتنزل في القائمة، ويرجع لما تطلع
    fun setCompact(on: Boolean) {
        if (compact == on) return
        compact = on
        val base = if (n > 3) 11f else 12f
        tabs.forEachIndexed { i, v -> v.text = if (on) "" else fullNames[i]; v.textSize = if (on) 1f else base }
        val lp = layoutParams ?: return
        val to = context.dp(if (on) 46 else 64)
        ValueAnimator.ofInt(lp.height, to).apply {
            duration = 260
            addUpdateListener { lp.height = it.animatedValue as Int; layoutParams = lp; invalidate() }
            start()
        }
    }

    private fun animateX(to: Float) {
        xAnim?.cancel()
        xAnim = ValueAnimator.ofFloat(lensX, to).apply {
            duration = 380; interpolator = OvershootInterpolator(0.9f)
            addUpdateListener { lensX = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun animatePress(to: Float) {
        pAnim?.cancel()
        pAnim = ValueAnimator.ofFloat(pressAmt, to).apply {
            duration = if (to > 0f) 260 else 380
            interpolator = OvershootInterpolator(if (to > 0f) 1.4f else 0.9f)
            addUpdateListener { pressAmt = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun moveTo(i: Int) {
        val target = visual(i) * tabW()
        if (index == i && Math.abs(lensX - target) < 1f && pressAmt == 0f) return
        index = i
        animateX(target)
        animatePress(0f)
        tabs.forEachIndexed { k, v -> v.animate().scaleX(if (k == i) 1.1f else 1f).scaleY(if (k == i) 1.1f else 1f).setDuration(200).start() }
    }

    private fun visualAt(x: Float) = ((x - paddingLeft) / tabW()).toInt().coerceIn(0, n - 1)

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                xAnim?.cancel()
                animatePress(1f)
                lastVisual = visualAt(e.x)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                follow(e.x)
            }
            MotionEvent.ACTION_MOVE -> {
                follow(e.x)
                val v = visualAt(e.x)
                if (v != lastVisual) { lastVisual = v; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
            }
            MotionEvent.ACTION_UP -> {
                val i = logical(visualAt(e.x))
                val changed = i != index
                moveTo(i)
                if (changed) select(i)
            }
            MotionEvent.ACTION_CANCEL -> moveTo(index)
        }
        return true
    }

    private fun follow(x: Float) {
        val tw = tabW()
        lensX = (x - paddingLeft - tw / 2).coerceIn(0f, tw * (n - 1))
        invalidate()
    }
}

// شريط "اسحب للرد" الزجاجي لشاشة القفل
class SlideAnswer(c: Context, text: String, private val done: () -> Unit) : FrameLayout(c) {
    private val knob = c.phoneButton(GREEN, android.graphics.Color.WHITE, 56) {}
    private val hint = c.label(text, 18f, android.graphics.Color.WHITE)
    private var startX = 0f
    private var grabbed = false
    private var shine: LinearGradient? = null
    private val shimmer = ValueAnimator.ofFloat(-0.7f, 1.5f).apply {
        duration = 1900; repeatCount = ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { sweep(it.animatedValue as Float) }
    }

    // لمعة تعدي على نص "اسحب للرد" مثل الآيفون
    private fun sweep(p: Float) {
        val w = hint.width.toFloat()
        if (w <= 0f) return
        val g = shine ?: LinearGradient(0f, 0f, w * 0.55f, 0f, intArrayOf(0x66FFFFFF, 0xFFFFFFFF.toInt(), 0x66FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP).also { shine = it }
        val m = android.graphics.Matrix(); m.setTranslate(w * p, 0f); g.setLocalMatrix(m)
        hint.paint.shader = g
        hint.invalidate()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); shimmer.start() }
    override fun onDetachedFromWindow() { shimmer.cancel(); super.onDetachedFromWindow() }

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        background = c.glass(color = 0x33FFFFFF)
        addView(hint, LayoutParams(-1, -1))
        addView(knob, LayoutParams(c.dp(56), c.dp(56), android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.LEFT).apply { leftMargin = c.dp(4) })
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val max = (width - knob.width - context.dp(8)).toFloat()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                grabbed = e.x < knob.width + context.dp(12)
                startX = e.x
                if (grabbed) parent.requestDisallowInterceptTouchEvent(true)
                return grabbed
            }
            MotionEvent.ACTION_MOVE -> if (grabbed) {
                val x = (e.x - startX).coerceIn(0f, max)
                knob.translationX = x
                hint.alpha = 1f - x / max
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (grabbed) {
                grabbed = false
                if (e.actionMasked == MotionEvent.ACTION_UP && knob.translationX > max * 0.8f) {
                    knob.animate().translationX(max).setDuration(120).withEndAction { done() }.start()
                } else {
                    knob.animate().translationX(0f).setDuration(250).start()
                    hint.animate().alpha(1f).setDuration(250).start()
                }
            }
        }
        return true
    }
}
