package uz.mros.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** iOS uslubidagi o'chirgich (switch), shisha tutqich bilan. */
class IosSwitch(context: Context, private val dark: Boolean) : View(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var isOn = false
        private set
    var onChange: ((Boolean) -> Unit)? = null

    private var progress = 0f
    private var lastFrame = 0L
    private val track = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knobShadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setChecked(v: Boolean, animate: Boolean) {
        isOn = v
        if (!animate) progress = if (v) 1f else 0f
        lastFrame = 0L
        invalidate()
    }

    fun toggle() {
        setChecked(!isOn, true)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onChange?.invoke(isOn)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(51f).toInt(), dp(31f).toInt())
    }

    override fun onDraw(c: Canvas) {
        val target = if (isOn) 1f else 0f
        val now = SystemClock.uptimeMillis()
        if (abs(progress - target) > 0.001f) {
            val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f)
            lastFrame = now
            val step = dt / 0.22f
            progress = if (progress < target) minOf(target, progress + step) else maxOf(target, progress - step)
            postInvalidateOnAnimation()
        } else {
            progress = target
            lastFrame = 0L
        }
        val w = width.toFloat()
        val h = height.toFloat()
        track.set(0f, 0f, w, h)
        val off = if (dark) 0x52787880 else 0x29787880
        paint.color = Glass.blend(off, 0xFF34C759.toInt(), progress)
        c.drawRoundRect(track, h / 2f, h / 2f, paint)
        // trekdagi yaltirash (shisha)
        gloss.shader = LinearGradient(0f, 0f, 0f, h, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRoundRect(track, h / 2f, h / 2f, gloss)
        val r = h / 2f - dp(2f)
        val ease = progress * progress * (3f - 2f * progress)
        val cx = dp(2f) + r + (w - 2 * dp(2f) - 2 * r) * ease
        knobShadow.color = 0x2E000000
        c.drawCircle(cx, h / 2f + dp(1.5f), r, knobShadow)
        paint.color = 0xFFFFFFFF.toInt()
        c.drawCircle(cx, h / 2f, r, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) toggle()
        return true
    }
}

/** Umumiy yordamchilar: rasm keshi, rang aralashtirish, egri chiziqli harakat (easing). */
object Glass {
    private val cache = HashMap<Int, Bitmap?>()

    fun bitmap(context: Context, res: Int): Bitmap? = cache.getOrPut(res) {
        try {
            BitmapFactory.decodeResource(context.resources, res)
        } catch (_: Exception) {
            null
        }
    }

    fun blend(a: Int, b: Int, t: Float): Int {
        val ia = 1f - t
        val aa = ((a ushr 24) * ia + (b ushr 24) * t).toInt()
        val r = (((a shr 16) and 255) * ia + ((b shr 16) and 255) * t).toInt()
        val g = (((a shr 8) and 255) * ia + ((b shr 8) and 255) * t).toInt()
        val bl = ((a and 255) * ia + (b and 255) * t).toInt()
        return (aa shl 24) or (r shl 16) or (g shl 8) or bl
    }

    fun alpha(c: Int, a: Float): Int = (c and 0x00FFFFFF) or ((((c ushr 24) * a).toInt().coerceIn(0, 255)) shl 24)

    /** CSS cubic-bezier(x1, y1, x2, y2) */
    class Bezier(private val x1: Float, private val y1: Float, private val x2: Float, private val y2: Float) {
        private fun bx(t: Float) = 3 * (1 - t) * (1 - t) * t * x1 + 3 * (1 - t) * t * t * x2 + t * t * t
        private fun by(t: Float) = 3 * (1 - t) * (1 - t) * t * y1 + 3 * (1 - t) * t * t * y2 + t * t * t
        fun at(x: Float): Float {
            if (x <= 0f) return 0f
            if (x >= 1f) return 1f
            var lo = 0f
            var hi = 1f
            var t = x
            repeat(22) {
                t = (lo + hi) / 2f
                if (bx(t) < x) lo = t else hi = t
            }
            return by(t)
        }
    }

    val easeInOut = Bezier(0.42f, 0f, 0.58f, 1f)

    /** Kalit kadrlar bo'yicha qiymat (motion "keyframes" kabi): har bir oraliqqa alohida easing */
    fun keyframes(t: Float, values: FloatArray, times: FloatArray, ease: Bezier): Float {
        if (t <= times[0]) return values[0]
        for (i in 0 until times.size - 1) {
            if (t <= times[i + 1]) {
                val u = (t - times[i]) / max(1e-4f, times[i + 1] - times[i])
                return values[i] + (values[i + 1] - values[i]) * ease.at(u)
            }
        }
        return values.last()
    }
}

/**
 * 3D shisha ikonka (gi_*.webp: rangli yaltiroq plastinka + Material Symbols belgisi).
 * draw — plastinka ustiga qo'shimcha chizish (masalan "UZ" matni yoki aylanuvchi belgi).
 */
class GlassIcon(
    context: Context,
    private val res: Int,
    private val sizeDp: Float = 40f,
    private val draw: ((Canvas, Float, Float, Float, Paint) -> Unit)? = null,
    private val spin: Boolean = false,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        setShadowLayer(2f * resources.displayMetrics.density, 0f, 1f * resources.displayMetrics.density, 0x40000000)
    }
    private val dst = RectF()
    private var angle = 0f
    private var last = 0L
    /** tez aylanish (tekshirish/yuklash paytida) */
    var fast = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (sizeDp * density).toInt()
        setMeasuredDimension(s, s)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val b = Glass.bitmap(context, res)
        if (b != null) {
            dst.set(0f, 0f, w, w)
            c.drawBitmap(b, null, dst, bmpPaint)
        }
        val d = draw ?: return
        // plastinka markazi: rasmning yuqori qismida (pastda soya uchun joy bor)
        val cx = w / 2f
        val cy = w * (0.07f + 0.40f)
        val s = w * 0.46f
        glyph.strokeWidth = w * 0.05f
        if (spin) {
            val now = SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceIn(0f, 0.05f)
            last = now
            angle = (angle + dt * (if (fast) 420f else 60f)) % 360f
            c.save()
            c.rotate(angle, cx, cy)
            d(c, cx, cy, s, glyph)
            c.restore()
            postInvalidateOnAnimation()
        } else d(c, cx, cy, s, glyph)
    }
}

/**
 * Sozlamalar oynasi orqa foni: yumshoq gradient va xira rangli nurlar (shisha kartalar ostida ko'rinadi).
 * ScrollView'ning ota-onasiga qo'yiladi — surilganda qimirlamaydi.
 */
class GlassBackdrop(private val dark: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var built: Rect? = null
    private var base: Shader? = null
    private var blobs: Array<RadialGradient> = emptyArray()

    private fun build(b: Rect) {
        built = Rect(b)
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        base = if (dark) LinearGradient(0f, 0f, 0f, h, 0xFF05060A.toInt(), 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, 0f, h, 0xFFEEF2FB.toInt(), 0xFFF5F3FA.toInt(), Shader.TileMode.CLAMP)
        val spec = if (dark) arrayOf(
            floatArrayOf(0.10f, 0.06f, 0.85f) to 0x663A3BD6,
            floatArrayOf(0.95f, 0.30f, 0.70f) to 0x40169DB8,
            floatArrayOf(0.15f, 0.75f, 0.80f) to 0x33A043D8,
        ) else arrayOf(
            floatArrayOf(0.08f, 0.05f, 0.80f) to 0x665AC8FA,
            floatArrayOf(0.98f, 0.32f, 0.70f) to 0x40AF52DE,
            floatArrayOf(0.10f, 0.78f, 0.80f) to 0x33FF7AA8,
        )
        blobs = Array(spec.size) { i ->
            val (p, c) = spec[i]
            RadialGradient(w * p[0], h * p[1] * 0.9f, w * p[2], c, c and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        if (built != b) build(b)
        paint.shader = base
        canvas.drawRect(b, paint)
        for (s in blobs) {
            paint.shader = s
            canvas.drawRect(b, paint)
        }
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Shisha karta: shaffof oq/qora plastinka, tepasida yorqin, pastida nozik qirra. */
class GlassCard(private val dark: Boolean, private val radius: Float, private val density: Float) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()
    private var h = -1

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        r.set(b)
        if (h != b.height()) {
            h = b.height()
            val hh = b.height().toFloat()
            fill.shader = if (dark) LinearGradient(0f, b.top.toFloat(), 0f, b.top + hh, 0xB31C1C20.toInt(), 0x99141418.toInt(), Shader.TileMode.CLAMP)
            else LinearGradient(0f, b.top.toFloat(), 0f, b.top + hh, 0xD9FFFFFF.toInt(), 0xBFFFFFFF.toInt(), Shader.TileMode.CLAMP)
            val top = if (dark) 0x40FFFFFF else 0xFFFFFFFF.toInt()
            val bottom = if (dark) 0x0FFFFFFF else 0x66FFFFFF
            rim.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.top + min(hh, 120f * density), top, bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(r, radius, radius, fill)
        if (!dark) {
            outline.strokeWidth = density * 0.6f
            outline.color = 0x14000000
            canvas.drawRoundRect(r, radius, radius, outline)
        }
        rim.strokeWidth = density
        r.inset(density, density)
        canvas.drawRoundRect(r, radius - density, radius - density, rim)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Suyuq shisha qidiruv tugmasi: dumaloq 🔍 bosilganda "jele" kabi cho'zilib (oshib ketib, qaytib)
 * qidiruv maydoniga aylanadi; ✕ bosilganda yana yumaloqqa qaytadi.
 * Harakat kalit kadrlari va vaqtlari asl dizayndagi (GlassMorphButton) bilan bir xil.
 */
class GlassMorphSearch(context: Context, private val dark: Boolean, hint: String) : FrameLayout(context) {

    var onQuery: ((String) -> Unit)? = null
    /** 0 — yumaloq, 1 — to'liq ochiq (sarlavhani yashirish uchun) */
    var onProgress: ((Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val base = dp(50f)
    private val padR = dp(2f)
    private val padL = dp(2f)
    private val ease = Glass.Bezier(0.27f, 0.71f, 0.26f, 1f)
    private val fg = if (dark) 0xFFFFFFFF.toInt() else 0xFF111827.toInt()

    val edit = EditText(context).apply {
        this.hint = hint
        background = null
        setTextColor(fg)
        setHintTextColor(Glass.alpha(fg, 0.5f))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setPadding(0, 0, 0, 0)
        gravity = Gravity.CENTER_VERTICAL
        visibility = INVISIBLE
        pivotX = 0f
    }

    var isOpen = false
        private set

    // animatsiya holati
    private var start = 0L
    private var fromW = base
    private var fromH = base
    private var curW = base
    private var curH = base
    private var glyphA = 1f
    private var glyphS = 1f
    private var titleA = 0f
    private var titleSX = 0.7f
    private var hazeA = 0f
    private var hazeS = 1f
    private var fromGlyphA = 1f
    private var fromTitleA = 0f
    private var pressS = 1f
    private var pressTarget = 1f
    private var lastFrame = 0L

    private val pill = RectF()
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haze = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val chip = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()
    private val glyphPath = Path()
    private val closeRect = RectF()
    private var lastBlur = -1f

    init {
        setWillNotDraw(false)
        clipChildren = false
        addView(edit, LayoutParams(1, LayoutParams.MATCH_PARENT))
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onQuery?.invoke(s?.toString() ?: "")
            }
        })
        edit.setOnEditorActionListener { v, _, _ ->
            (context.getSystemService(InputMethodManager::class.java))?.hideSoftInputFromWindow(v.windowToken, 0)
            true
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = dp(64f).toInt()
        // matn maydoni — ochiq holatdagi joyida (harakat translationX bilan)
        val ew = max(1, (openW(w) - base - dp(16f) - dp(44f)).toInt())
        edit.measure(MeasureSpec.makeMeasureSpec(ew, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(40f).toInt(), MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        val l = (w - padR - openW(w) + dp(10f) + base * 0.88f).toInt()
        val t = ((h - dp(40f)) / 2f).toInt()
        edit.layout(l, t, l + edit.measuredWidth, t + edit.measuredHeight)
    }

    private fun openW(w: Int = width): Float = max(base, w - padL - padR)

    fun toggle() = if (isOpen) close() else open()

    fun open() {
        if (isOpen) return
        isOpen = true
        begin()
        edit.visibility = VISIBLE
        edit.requestFocus()
        postDelayed({
            if (isOpen) context.getSystemService(InputMethodManager::class.java)?.showSoftInput(edit, 0)
        }, 300L)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        begin()
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(edit.windowToken, 0)
        edit.clearFocus()
        if (edit.text.isNotEmpty()) edit.setText("")
    }

    private fun begin() {
        start = SystemClock.uptimeMillis()
        fromW = curW
        fromH = curH
        fromGlyphA = glyphA
        fromTitleA = titleA
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        invalidate()
    }

    /** Hozirgi kadrdagi barcha qiymatlarni hisoblaydi; true — animatsiya davom etmoqda */
    private fun step(): Boolean {
        val now = SystemClock.uptimeMillis()
        val ms = (now - start).toFloat()
        val ow = openW()
        var running = false
        if (start == 0L) {
            curW = if (isOpen) ow else base
            curH = base
        } else {
            val t = (ms / 680f).coerceIn(0f, 1f)
            val k = base / 76f
            if (isOpen) {
                curW = Glass.keyframes(t, floatArrayOf(fromW, base, ow * 296f / 282f, ow), floatArrayOf(0f, 0.25f, 0.78f, 1f), ease)
                curH = Glass.keyframes(t, floatArrayOf(fromH, 84f * k, 71f * k, base), floatArrayOf(0f, 0.25f, 0.78f, 1f), ease)
                hazeA = Glass.keyframes(t, floatArrayOf(0f, 0.9f, 0.8f, 0f), floatArrayOf(0f, 0.22f, 0.55f, 1f), Glass.easeInOut)
                hazeS = Glass.keyframes(t, floatArrayOf(0.76f, 1f, 1.16f, 1.27f), floatArrayOf(0f, 0.22f, 0.55f, 1f), Glass.easeInOut)
                // 🔍 so'nadi (0 → 310ms), sarlavha paydo bo'ladi (290ms kechikish, 350ms)
                val g = Glass.easeInOut.at((ms / 310f).coerceIn(0f, 1f))
                glyphA = fromGlyphA * (1f - g)
                glyphS = 1f + 0.14f * g
                val tt = Glass.easeInOut.at(((ms - 290f) / 350f).coerceIn(0f, 1f))
                titleA = fromTitleA + (1f - fromTitleA) * tt
                titleSX = 0.7f + 0.3f * titleA
                running = ms < 680f
            } else {
                curW = Glass.keyframes(t, floatArrayOf(fromW, ow * 298f / 282f, 67f * k, base), floatArrayOf(0f, 0.22f, 0.82f, 1f), ease)
                curH = Glass.keyframes(t, floatArrayOf(fromH, 69f * k, 83f * k, base), floatArrayOf(0f, 0.22f, 0.82f, 1f), ease)
                hazeA = Glass.keyframes(t, floatArrayOf(0f, 0.76f, 0.63f, 0f), floatArrayOf(0f, 0.22f, 0.55f, 1f), Glass.easeInOut)
                hazeS = Glass.keyframes(t, floatArrayOf(1.27f, 1.08f, 1f, 0.8f), floatArrayOf(0f, 0.22f, 0.55f, 1f), Glass.easeInOut)
                val tt = Glass.easeInOut.at((ms / 240f).coerceIn(0f, 1f))
                titleA = fromTitleA * (1f - tt)
                titleSX = 0.7f + 0.3f * titleA
                val g = Glass.easeInOut.at(((ms - 230f) / 310f).coerceIn(0f, 1f))
                glyphA = fromGlyphA + (1f - fromGlyphA) * g
                glyphS = 1.14f - 0.14f * g
                running = ms < 680f
            }
            if (!running) {
                start = 0L
                if (!isOpen) edit.visibility = INVISIBLE
            }
        }
        // bosilganda kichrayish (whileTap: 0.94)
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f)
        lastFrame = now
        if (abs(pressS - pressTarget) > 0.001f) {
            val sp = dt / 0.12f * 0.06f
            pressS = if (pressS < pressTarget) min(pressTarget, pressS + sp) else max(pressTarget, pressS - sp)
            running = true
        } else lastFrame = 0L
        return running
    }

    override fun dispatchDraw(c: Canvas) {
        val running = step()
        val h = height.toFloat()
        val right = width - padR
        pill.set(right - curW, h / 2f - curH / 2f, right, h / 2f + curH / 2f)
        val r = pill.height() / 2f
        onProgress?.invoke(((curW - base) / max(1f, openW() - base)).coerceIn(0f, 1f))

        c.save()
        c.scale(pressS, pressS, pill.centerX(), pill.centerY())
        // soya
        shadow.color = if (dark) 0x40000000 else 0x14000000
        for (i in 3 downTo 1) {
            val e = dp(2f) * i
            tmp.set(pill.left - e * 0.5f, pill.top + e * 0.3f, pill.right + e * 0.5f, pill.bottom + e * 1.2f)
            c.drawRoundRect(tmp, r + e, r + e, shadow)
        }
        // shisha tanasi
        fill.shader = if (dark) LinearGradient(0f, pill.top, 0f, pill.bottom, 0x2EFFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP)
        else LinearGradient(0f, pill.top, 0f, pill.bottom, 0xCCFFFFFF.toInt(), 0x8CFFFFFF.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(pill, r, r, fill)
        tint.color = 0x1A071923
        c.drawRoundRect(pill, r, r, tint)

        path.reset()
        path.addRoundRect(pill, r, r, Path.Direction.CW)
        c.save()
        c.clipPath(path)
        // tuman (haze): ikki xira nur
        if (hazeA > 0.01f) {
            val w = pill.width() * hazeS
            val hh = pill.height() * hazeS
            val cx = pill.centerX()
            val cy = pill.centerY()
            c.save()
            c.scale(1f, hh / max(1f, w), cx, cy)
            // radial-gradient(ellipse at 35% 45%, #eefef8a1, transparent 64%) va (74% 56%, #e8f9fe94, 60%)
            val r1 = w * 0.42f + 1f
            haze.shader = RadialGradient(cx - w * 0.15f, cy - w * 0.05f, r1,
                Glass.alpha(0xA1EEFEF8.toInt(), hazeA), 0x00EEFEF8, Shader.TileMode.CLAMP)
            c.drawCircle(cx - w * 0.15f, cy - w * 0.05f, r1, haze)
            val r2 = w * 0.38f + 1f
            haze.shader = RadialGradient(cx + w * 0.24f, cy + w * 0.06f, r2,
                Glass.alpha(0x94E8F9FE.toInt(), hazeA), 0x00E8F9FE, Shader.TileMode.CLAMP)
            c.drawCircle(cx + w * 0.24f, cy + w * 0.06f, r2, haze)
            c.restore()
        }
        // qirra (bevel + edge highlight): tepa-chapda yorqin, pastda nozik
        rim.strokeWidth = dp(1.3f)
        rim.shader = LinearGradient(pill.left, pill.top, pill.left + pill.width() * 0.3f, pill.bottom,
            if (dark) 0x8CFFFFFF.toInt() else 0xFFFFFFFF.toInt(), if (dark) 0x14FFFFFF else 0x40FFFFFF, Shader.TileMode.CLAMP)
        tmp.set(pill)
        tmp.inset(dp(0.7f), dp(0.7f))
        c.drawRoundRect(tmp, r, r, rim)
        rim.strokeWidth = dp(2.5f)
        rim.shader = LinearGradient(0f, pill.bottom - dp(8f), 0f, pill.bottom, 0x00FFFFFF,
            if (dark) 0x26FFFFFF else 0x59FFFFFF, Shader.TileMode.CLAMP)
        tmp.inset(dp(1f), dp(1f))
        c.drawRoundRect(tmp, r - dp(1f), r - dp(1f), rim)

        // 🔍 belgisi (so'nib, kattalashib, xiralashib ketadi)
        if (glyphA > 0.01f) {
            val gs = dp(30f) * glyphS
            stroke.color = Glass.alpha(fg, glyphA)
            stroke.strokeWidth = gs * 2.25f / 32f
            stroke.maskFilter = if ((1f - glyphA) > 0.05f && Build.VERSION.SDK_INT >= 28)
                BlurMaskFilter(max(0.5f, dp(10f) * (1f - glyphA) * 0.5f), BlurMaskFilter.Blur.NORMAL) else null
            searchGlyph(c, pill.centerX(), pill.centerY(), gs)
            stroke.maskFilter = null
        }
        // sarlavha: chip (🔍) + matn maydoni + ✕
        if (titleA > 0.01f) {
            c.save()
            val ox = pill.left + dp(8f)
            c.scale(titleSX, 1f, ox, pill.centerY())
            val cs = dp(36f)
            tmp.set(ox, pill.centerY() - cs / 2f, ox + cs, pill.centerY() + cs / 2f)
            chip.style = Paint.Style.FILL
            chip.color = Glass.alpha(if (dark) 0x33D3FAE9 else 0x260A84FF, titleA)
            c.drawRoundRect(tmp, dp(13f), dp(13f), chip)
            chip.style = Paint.Style.STROKE
            chip.strokeWidth = dp(1f)
            chip.color = Glass.alpha(if (dark) 0x4DFFFFFF else 0x99FFFFFF.toInt(), titleA)
            c.drawRoundRect(tmp, dp(13f), dp(13f), chip)
            stroke.color = Glass.alpha(if (dark) fg else 0xFF0A84FF.toInt(), titleA)
            stroke.strokeWidth = dp(22f) * 2.25f / 32f
            searchGlyph(c, tmp.centerX(), tmp.centerY(), dp(22f))
            // ✕
            closeRect.set(pill.right - dp(44f), pill.top, pill.right, pill.bottom)
            stroke.color = Glass.alpha(fg, titleA * 0.75f)
            stroke.strokeWidth = dp(2f)
            val x = closeRect.centerX() - dp(2f)
            val y = closeRect.centerY()
            val s = dp(5.5f)
            c.drawLine(x - s, y - s, x + s, y + s, stroke)
            c.drawLine(x + s, y - s, x - s, y + s, stroke)
            c.restore()
        }
        // matn maydoni: shaffoflik, eni, xiralik (Android 12+)
        edit.alpha = titleA
        edit.scaleX = titleSX
        edit.translationX = (pill.left + dp(8f) + dp(44f)) - edit.left
        if (Build.VERSION.SDK_INT >= 31) {
            val blur = dp(9f) * (1f - titleA)
            if (abs(blur - lastBlur) > 0.3f) {
                lastBlur = blur
                edit.setRenderEffect(if (blur > 0.5f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL) else null)
            }
        }
        super.dispatchDraw(c)
        c.restore()
        c.restore()
        if (running) postInvalidateOnAnimation()
    }

    private fun searchGlyph(c: Canvas, cx: Float, cy: Float, size: Float) {
        // SVG: aylana (13,13) r=8 va dasta (19,19)→(27,27), 32×32 maydonda
        val k = size / 32f
        val ox = cx - 16f * k
        val oy = cy - 16f * k
        c.drawCircle(ox + 13f * k, oy + 13f * k, 8f * k, stroke)
        c.drawLine(ox + 19f * k, oy + 19f * k, ox + 27f * k, oy + 27f * k, stroke)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        // ochiq holatda ✕ ni o'zimiz ushlaymiz; qolgani — matn maydoniga
        return isOpen && e.actionMasked == MotionEvent.ACTION_DOWN && closeRect.contains(e.x, e.y)
    }

    private var downInside = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val inside = pill.contains(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!inside) return false
                downInside = true
                pressTarget = 0.94f
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                pressTarget = 1f
                invalidate()
                if (downInside && inside) {
                    if (isOpen) {
                        if (closeRect.contains(e.x, e.y)) close() else {
                            edit.requestFocus()
                            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(edit, 0)
                        }
                    } else open()
                }
                downInside = false
            }
            MotionEvent.ACTION_CANCEL -> {
                pressTarget = 1f
                downInside = false
                invalidate()
            }
        }
        return true
    }
}

/**
 * Mavzu namunasi: kichik klaviatura (haqiqiy GlassTheme bilan chiziladi — klaviaturada qanday bo'lsa, shunday).
 * preset = null — standart mavzu (darkDefault ga qarab oq yoki qora).
 */
class ThemePreview(
    context: Context,
    private val preset: ThemePreset?,
    private val darkDefault: Boolean,
    private val rgbOn: () -> Boolean,
) : View(context) {
    private val density = resources.displayMetrics.density
    private var theme: GlassTheme? = null
    private var themeKey = ""
    private val clip = Path()
    private val r = RectF()
    private val enterPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun glass(): GlassTheme {
        val rgb = rgbOn()
        val key = "$rgb|$width"
        val t = theme
        if (t != null && key == themeKey) return t
        val n = GlassTheme(preset?.dark ?: darkDefault, density * 0.55f, preset = preset, rgb = rgb, rgbSpan = width.toFloat())
        theme = n
        themeKey = key
        return n
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val g = glass()
        val rad = 12f * density
        clip.reset()
        clip.addRoundRect(0f, 0f, w, h, rad, rad, Path.Direction.CW)
        c.save()
        c.clipPath(clip)
        g.drawBackground(c, width, height, false, 0f)
        val padX = w * 0.04f
        val padY = h * 0.08f
        val rowH = (h - 2 * padY) / 4f
        val gap = rowH * 0.2f
        val unit = (w - 2 * padX) / 10f
        val kr = rowH * 0.22f
        // 1-2 qator: harflar
        for (row in 0..1) {
            val n = if (row == 0) 10 else 9
            val x0 = padX + (10 - n) * unit / 2f
            for (i in 0 until n) {
                r.set(x0 + i * unit + gap / 2f, padY + row * rowH + gap / 2f, x0 + (i + 1) * unit - gap / 2f, padY + (row + 1) * rowH - gap / 2f)
                g.drawGlass(c, r, kr, GlassTheme.Fill.CHAR, 0f, withShadow = false)
            }
        }
        // 3-qator: shift, 7 harf, o'chirish
        val y3 = padY + 2 * rowH
        r.set(padX + gap / 2f, y3 + gap / 2f, padX + unit * 1.5f - gap / 2f, y3 + rowH - gap / 2f)
        g.drawGlass(c, r, kr, GlassTheme.Fill.FUNC, 0f, withShadow = false)
        for (i in 0 until 7) {
            val l = padX + unit * 1.5f + i * unit
            r.set(l + gap / 2f, y3 + gap / 2f, l + unit - gap / 2f, y3 + rowH - gap / 2f)
            g.drawGlass(c, r, kr, GlassTheme.Fill.CHAR, 0f, withShadow = false)
        }
        r.set(padX + unit * 8.5f + gap / 2f, y3 + gap / 2f, w - padX - gap / 2f, y3 + rowH - gap / 2f)
        g.drawGlass(c, r, kr, GlassTheme.Fill.FUNC, 0f, withShadow = false)
        // 4-qator: bo'sh joy va Enter (urg'u rangi)
        val y4 = padY + 3 * rowH
        r.set(padX + gap / 2f, y4 + gap / 2f, padX + unit * 2f - gap / 2f, y4 + rowH - gap / 2f)
        g.drawGlass(c, r, kr, GlassTheme.Fill.FUNC, 0f, withShadow = false)
        r.set(padX + unit * 2f + gap / 2f, y4 + gap / 2f, padX + unit * 7.6f - gap / 2f, y4 + rowH - gap / 2f)
        g.drawGlass(c, r, kr, GlassTheme.Fill.CHAR, 0f, withShadow = false)
        r.set(padX + unit * 7.6f + gap / 2f, y4 + gap / 2f, w - padX - gap / 2f, y4 + rowH - gap / 2f)
        g.drawGlass(c, r, kr, GlassTheme.Fill.ACCENT, 0f, withShadow = false)
        c.restore()
    }
}
