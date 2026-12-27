package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * "Liquid Glass" uslubidagi ranglar va chizish yordamchilari.
 * Tugmalar shaffof shisha: orqadagi rangli yorug'lik ular orqali ko'rinadi,
 * yuqori va pastki qirralari yaltiraydi (shisha qalinligi), ustida diagonal yaltirash bor.
 */
class GlassTheme(
    val dark: Boolean,
    val density: Float,
    val photo: Boolean = false,
    /** Tayyor mavzu (null — standart oq/qora) */
    val preset: ThemePreset? = null,
    /** Tugmalar atrofida RGB (kamalak) yorug'lik */
    val rgb: Boolean = false,
    /** Kamalak gradienti eni (ekran kengligi, px) */
    rgbSpan: Float = 1080f,
    /** RGB effekti: 0 statik, 1 to'lqin, 2 nafas, 3 tarqalish */
    val rgbMode: Int = 0,
    /** Bayram mavzusi (Festive.NEWYEAR / NAVRUZ / RAMADAN) yoki null */
    val festive: String? = null,
) {

    /** Fon rasmi bo'lsa tugmalar biroz shaffof — rasm ular orqali ham ko'rinadi */
    private fun keyAlpha(c: Int, a: Int): Int = when {
        !photo -> c
        // tayyor mavzuning shaffof tugmalari o'zicha qoladi (aks holda rasm ustida oppoq bo'lib ketardi)
        preset != null && (c ushr 24) < 0xFF -> c
        else -> (c and 0x00FFFFFF) or (a shl 24)
    }

    fun dp(v: Float) = v * density

    // --- Orqa fon ---
    // Qorongʻi: AMOLED — toza qora fon (piksellar oʻchadi), grafit tugmalar.
    // Yorugʻ: oddiy oq — oppoq tugmalar, ostida yumshoq soya (3D).
    // Tayyor mavzu: o'z gradienti.
    val bgColors: IntArray = preset?.bg?.copyOf()
        ?: if (dark) intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt()) else intArrayOf(0xFFF3F4F7.toInt(), 0xFFEBEDF1.toInt())
    val bgTop: Int = bgColors.first()
    val bgBottom: Int = bgColors.last()
    /** Xiralashtirish (blur) yoqilganda shaffof tus */
    val blurTint: Int = (bgColors[bgColors.size / 2] and 0x00FFFFFF) or (0xE6 shl 24)
    // rangli dog'lar yo'q — toza, premium fon
    private val blobCyan = 0
    private val blobViolet = 0
    private val blobWhite = 0
    private val glowColors = if (dark) intArrayOf(0x8C5AC8FA.toInt(), 0x809B7BFF.toInt(), 0x8064D2FF.toInt())
    else intArrayOf(0x593FB6F5, 0x4D8E6CFF, 0x4D4FC3F7)

    // --- Tugmalar ---
    private val charTop = keyAlpha(preset?.char ?: if (dark) 0xFF2B2B2F.toInt() else 0xFFFFFFFF.toInt(), if (dark) 0xB8 else 0xD9)
    private val charBottom = keyAlpha(preset?.let { Themes.blend(it.char, if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), 0.06f) }
        ?: if (dark) 0xFF1F1F22.toInt() else 0xFFFAFAFC.toInt(), if (dark) 0xB8 else 0xD9)
    private val funcTop = keyAlpha(preset?.func ?: if (dark) 0xFF18181B.toInt() else 0xFFE2E5EA.toInt(), if (dark) 0x99 else 0xB3)
    private val funcBottom = keyAlpha(preset?.let { Themes.blend(it.func, 0xFF000000.toInt(), 0.05f) }
        ?: if (dark) 0xFF111113.toInt() else 0xFFD8DBE1.toInt(), if (dark) 0x99 else 0xB3)
    private val accentTop = preset?.accentTop ?: 0xFF4FB0FF.toInt()
    private val accentBottom = preset?.accentBottom ?: 0xFF0A6CFF.toInt()
    private val rimTop = if (dark) 0x40FFFFFF else 0xFFFFFFFF.toInt()
    private val rimMid = if (dark) 0x0AFFFFFF else 0x00FFFFFF
    private val rimBottom = if (dark) 0x14FFFFFF else 0x12000000
    private val highlight = if (dark) 0x14FFFFFF else 0x00FFFFFF
    val shadow: Int = when {
        preset != null -> if (dark) 0x59000000 else 0x241A1030
        dark -> 0xFF000000.toInt()
        else -> 0x2E2A3140
    }
    val pressedChar: Int = if (dark) 0x2EFFFFFF else 0x1A000000
    val pressedFunc: Int = if (dark) 0x33FFFFFF else 0x14000000

    val text: Int = preset?.text ?: if (dark) 0xFFF5F5F7.toInt() else 0xFF111214.toInt()
    val textSecondary: Int = (text and 0x00FFFFFF) or ((if (dark) 0x8C else 0x80) shl 24)
    val textAccent: Int = 0xFFFFFFFF.toInt()
    val accent: Int = preset?.accentBottom ?: 0xFF0A84FF.toInt()
    /** Raqam ostidagi harflar (telefon teruvchisi kabi yashil-kulrang) */
    val subAccent: Int = if (dark) 0xFF9CC7A9.toInt() else 0xFF7FA98C.toInt()
    val divider: Int = if (preset != null) (text and 0x00FFFFFF) or ((if (dark) 0x26 else 0x1F) shl 24)
    else if (dark) 0x26FFFFFF else 0x1F000000
    val icon: Int = (text and 0x00FFFFFF) or ((if (dark) 0xEB else 0xE0) shl 24)
    val rippleColor: Int = if (dark) 0x8CFFFFFF.toInt() else 0x664FB8F5

    // --- Popup / balon ---
    private val bubbleTop = preset?.let { if (dark) Themes.blend(it.bg[it.bg.size / 2] or 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.2f) else 0xFFFFFFFF.toInt() }
        ?: if (dark) 0xFF3A3A3F.toInt() else 0xFFFFFFFF.toInt()
    private val bubbleBottom = preset?.let { if (dark) Themes.blend(it.bg[it.bg.size / 2] or 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.12f) else 0xFFF6F7F9.toInt() }
        ?: if (dark) 0xFF2C2C31.toInt() else 0xFFF6F7F9.toInt()

    // --- RGB qirralar ---
    private val rgbSpanPx = rgbSpan.coerceAtLeast(1f)
    private val rgbShader: Shader? = if (rgb) LinearGradient(0f, 0f, rgbSpanPx, 0f, Themes.RAINBOW, null, Shader.TileMode.MIRROR) else null
    private val rgbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.5f
        shader = rgbShader
    }
    private val rgbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 4f
        shader = rgbShader
        alpha = if (dark) 0x59 else 0x40
    }

    // --- RGB effektlari (to'lqin / nafas): qirralar har kadrda qayta chiziladi ---
    /** Qirralar harakatlanadimi (to'lqin yoki nafas) */
    val rgbAnimated: Boolean get() = rgb && (rgbMode == 1 || rgbMode == 2)
    private val animShader: Shader? =
        if (rgb) LinearGradient(0f, 0f, rgbSpanPx, 0f, Themes.RAINBOW, null, Shader.TileMode.REPEAT) else null
    private val animMatrix = android.graphics.Matrix()
    private val animGlowBase = if (dark) 0x66 else 0x48
    private val animRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.6f
        shader = animShader
    }
    private val animGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 2.4f
        shader = animShader
        alpha = animGlowBase
    }
    private var animOffset = 0f
    private var animOn = false

    /**
     * Kadr vaqti: to'lqin — kamalak tugmalar bo'ylab oqadi, nafas — sekin yonib-o'chadi.
     * [active] = false — effekt to'xtatilgan (game rejimi), qirralar statik.
     */
    fun setRgbFrame(timeMs: Long, active: Boolean) {
        animOn = active && rgbAnimated && animShader != null
        if (!animOn) return
        var level = 1f
        when (rgbMode) {
            1 -> animOffset = (timeMs % 3200L) / 3200f * rgbSpanPx
            2 -> {
                animOffset = (timeMs % 24000L) / 24000f * rgbSpanPx
                val t = (timeMs % 3000L) / 3000f
                level = 0.18f + 0.82f * (0.5f - 0.5f * kotlin.math.cos(t * 2f * Math.PI.toFloat()))
            }
        }
        animMatrix.setTranslate(animOffset, 0f)
        animShader!!.setLocalMatrix(animMatrix)
        animRim.alpha = (255 * level).toInt()
        animGlow.alpha = (animGlowBase * level).toInt()
    }

    /** Harakatdagi RGB qirra (tugma foni keshda qirrasiz turadi) */
    fun drawRgbRim(c: Canvas, r: RectF, radius: Float) {
        // nur faqat tashqariga (asl usulda u tugma ostida chizilardi)
        val o = animGlow.strokeWidth / 2f
        tmp.set(r.left - o, r.top - o, r.right + o, r.bottom + o)
        c.drawRoundRect(tmp, radius + o, radius + o, animGlow)
        val inset = animRim.strokeWidth / 2f
        tmp.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
        c.drawRoundRect(tmp, radius, radius, animRim)
    }

    // --- Bayram chiroqlari: Yangi yil — archa chiroqlari kabi miltillash, Ramazon — oltin to'lqin ---
    val festiveLights: Boolean get() = festive == Festive.NEWYEAR || festive == Festive.RAMADAN
    private val festRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.5f
    }
    private val festGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 2.6f
    }

    fun drawFestiveLight(c: Canvas, r: RectF, radius: Float, index: Int, timeMs: Long) {
        val color: Int
        val level: Float
        if (festive == Festive.NEWYEAR) {
            color = Festive.GARLAND[index % Festive.GARLAND.size]
            val tw = 0.5f + 0.5f * kotlin.math.sin(timeMs / 1000f * 4.4f + index * 1.9f)
            level = 0.22f + 0.78f * tw * tw
        } else {
            color = Festive.GOLD
            val wave = 0.5f + 0.5f * kotlin.math.sin(timeMs / 1000f * 1.6f - r.centerX() / rgbSpanPx * 6.28f)
            level = 0.18f + 0.6f * wave
        }
        val rgb = color and 0x00FFFFFF
        val o = festGlow.strokeWidth / 2f
        festGlow.color = rgb or (((if (dark) 0x6A else 0x4A) * level).toInt() shl 24)
        tmp.set(r.left - o, r.top - o, r.right + o, r.bottom + o)
        c.drawRoundRect(tmp, radius + o, radius + o, festGlow)
        festRim.color = rgb or ((255 * level).toInt() shl 24)
        val inset = festRim.strokeWidth / 2f
        tmp.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
        c.drawRoundRect(tmp, radius, radius, festRim)
    }

    enum class Fill { CHAR, FUNC, ACCENT, BUBBLE, PILL }

    private fun vGrad(top: Int, bottom: Int) =
        LinearGradient(0f, 0f, 0f, 1f, top, bottom, Shader.TileMode.CLAMP)

    private val shaders = mapOf(
        Fill.CHAR to vGrad(charTop, charBottom),
        Fill.FUNC to vGrad(funcTop, funcBottom),
        Fill.ACCENT to vGrad(accentTop, accentBottom),
        Fill.BUBBLE to vGrad(bubbleTop, bubbleBottom),
        Fill.PILL to vGrad(funcTop, funcBottom),
    )
    // qirra: tepada yorqin, o'rtada deyarli yo'q, pastda yana yaltiraydi (shisha qalinligi)
    private val rimShader = LinearGradient(
        0f, 0f, 0f, 1f, intArrayOf(rimTop, rimMid, rimMid, rimBottom), floatArrayOf(0f, 0.35f, 0.7f, 1f),
        Shader.TileMode.CLAMP
    )
    private val accentRimShader = LinearGradient(
        0f, 0f, 0f, 1f, intArrayOf(0xE6FFFFFF.toInt(), 0x22FFFFFF, 0x66B5DCFF), floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    private val highlightShader = LinearGradient(
        0f, 0f, 0f, 1f, intArrayOf(highlight, 0x00FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    // diagonal yaltirash (chap yuqori burchakdan)
    private val glareShader = LinearGradient(
        0f, 0f, 1f, 1f, intArrayOf(if (dark) 0x0FFFFFFF else 0x00FFFFFF, 0x00FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.38f, 1f),
        Shader.TileMode.CLAMP
    )

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = maxOf(1f, density * 1.1f)
    }
    private val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val tmp = RectF()

    private fun bindV(shader: Shader, r: RectF) {
        matrix.reset()
        matrix.setScale(1f, r.height().coerceAtLeast(1f))
        matrix.postTranslate(0f, r.top)
        shader.setLocalMatrix(matrix)
    }

    private fun bindBox(shader: Shader, r: RectF) {
        matrix.reset()
        matrix.setScale(r.width().coerceAtLeast(1f), r.height().coerceAtLeast(1f))
        matrix.postTranslate(r.left, r.top)
        shader.setLocalMatrix(matrix)
    }

    /** Bitta shisha tugma: soya + shaffof to'ldirish + yaltirash + ikki tomonlama yorqin qirra. */
    fun drawGlass(c: Canvas, r: RectF, radius: Float, fill: Fill, pressed: Float = 0f, withShadow: Boolean = true, rgbRim: Boolean = true) {
        if (withShadow) {
            solidPaint.color = shadow
            tmp.set(r.left, r.top + dp(1.2f), r.right, r.bottom + dp(1.2f))
            c.drawRoundRect(tmp, radius, radius, solidPaint)
        }
        if (rgbShader != null && rgbRim) c.drawRoundRect(r, radius, radius, rgbGlowPaint)
        val sh = shaders.getValue(fill)
        bindV(sh, r)
        fillPaint.shader = sh
        c.drawRoundRect(r, radius, radius, fillPaint)

        bindV(highlightShader, r)
        fillPaint.shader = highlightShader
        c.drawRoundRect(r, radius, radius, fillPaint)

        if (fill != Fill.ACCENT) {
            bindBox(glareShader, r)
            fillPaint.shader = glareShader
            c.drawRoundRect(r, radius, radius, fillPaint)
        }
        fillPaint.shader = null

        if (pressed > 0f) {
            val base = if (fill == Fill.CHAR || fill == Fill.BUBBLE) pressedChar else pressedFunc
            solidPaint.color = scaleAlpha(base, pressed)
            c.drawRoundRect(r, radius, radius, solidPaint)
        }

        if (rgbShader != null) {
            if (!rgbRim) return
            val inset = rgbPaint.strokeWidth / 2f
            tmp.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
            c.drawRoundRect(tmp, radius, radius, rgbPaint)
            return
        }
        val rs = if (fill == Fill.ACCENT) accentRimShader else rimShader
        bindV(rs, r)
        rimPaint.shader = rs
        val inset = rimPaint.strokeWidth / 2f
        tmp.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
        c.drawRoundRect(tmp, radius, radius, rimPaint)
        rimPaint.shader = null
    }

    /** Ixtiyoriy shakl (balon) uchun shisha. */
    fun drawGlassPath(c: Canvas, path: Path, bounds: RectF, fill: Fill) {
        solidPaint.color = shadow
        c.save()
        c.translate(0f, dp(2f))
        c.drawPath(path, solidPaint)
        c.restore()
        val sh = shaders.getValue(fill)
        bindV(sh, bounds)
        fillPaint.shader = sh
        c.drawPath(path, fillPaint)
        bindV(highlightShader, bounds)
        fillPaint.shader = highlightShader
        c.drawPath(path, fillPaint)
        bindBox(glareShader, bounds)
        fillPaint.shader = glareShader
        c.drawPath(path, fillPaint)
        fillPaint.shader = null
        bindV(rimShader, bounds)
        rimPaint.shader = rimShader
        c.drawPath(path, rimPaint)
        rimPaint.shader = null
    }

    fun fillRound(c: Canvas, r: RectF, radius: Float, color: Int) {
        solidPaint.shader = null
        solidPaint.color = color
        c.drawRoundRect(r, radius, radius, solidPaint)
    }

    // --- Klaviatura orqa foni: rangli "suyuq" dog'lar ---
    private var bgW = 0
    private var bgH = 0
    private var bgShader: Shader? = null
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blobW = 0
    private var blobH = 0
    private var blobShaders: Array<Shader>? = null
    private var blobSpecs = FloatArray(9)

    /** phase: 0..1 sekin harakat (dog'lar suzib yuradi) */
    /** [rim] = false — yuqori qirrani chaqiruvchi o'zi chizadi (yumaloq burchak bo'ylab) */
    fun drawBackground(c: Canvas, w: Int, h: Int, translucent: Boolean, phase: Float, rim: Boolean = true) {
        if (w <= 0 || h <= 0) return
        val fw = w.toFloat()
        val fh = h.toFloat()
        if (!translucent) {
            if (w != bgW || h != bgH || bgShader == null) {
                bgW = w; bgH = h
                // tayyor mavzu: biroz qiya gradient (chap yuqoridan o'ng pastga)
                bgShader = LinearGradient(0f, 0f, if (preset != null) fw * 0.35f else 0f, fh, bgColors, null, Shader.TileMode.CLAMP)
            }
            bgPaint.shader = bgShader
            c.drawRect(0f, 0f, fw, fh, bgPaint)
            bgPaint.shader = null
        }
        // dog'lar keshlanadi — har kadrda yangi gradient yaratilmaydi
        if (w != blobW || h != blobH || blobShaders == null) {
            blobW = w; blobH = h
            val a = phase * 2f * Math.PI.toFloat()
            blobSpecs = floatArrayOf(
                fw * (0.12f + 0.06f * kotlin.math.sin(a)), fh * (0.2f + 0.1f * kotlin.math.cos(a)), fw * 0.55f,
                fw * (0.88f - 0.07f * kotlin.math.cos(a)), fh * (0.85f + 0.08f * kotlin.math.sin(a)), fw * 0.5f,
                fw * (0.5f + 0.12f * kotlin.math.sin(a * 0.5f)), fh * 0.05f, fw * 0.45f,
            )
            val cols = intArrayOf(blobCyan, blobViolet, blobWhite)
            blobShaders = Array(3) { i ->
                val sp = blobSpecs
                RadialGradient(sp[i * 3], sp[i * 3 + 1], sp[i * 3 + 2], cols[i], cols[i] and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        }
        val shs = blobShaders
        if (shs != null && (blobCyan or blobViolet or blobWhite) != 0) {
            for (i in 0 until 3) {
                glowPaint.shader = shs[i]
                c.drawCircle(blobSpecs[i * 3], blobSpecs[i * 3 + 1], blobSpecs[i * 3 + 2], glowPaint)
            }
            glowPaint.shader = null
        }
        // yuqori yaltiroq chiziq (shisha qirrasi)
        if (!rim) return
        bgPaint.color = rimColor
        c.drawRect(0f, 0f, fw, rimWidth, bgPaint)
    }

    /** Shisha qirrasi (klaviatura tepasidagi ingichka yaltiroq chiziq) */
    val rimColor: Int get() = if (dark) 0x1FFFFFFF else 0x14000000
    val rimWidth: Float get() = maxOf(1f, density * 0.9f)

    // Yorug'lik/to'lqin gradientlari bir marta yaratiladi (radius = U), keyin matritsa bilan
    // joyiga suriladi va kattalashtiriladi — har kadrda yangi obyekt yaratilmaydi (GC to'xtashlari yo'q).
    private val U = 100f
    private val glowShaders = Array(glowColors.size) { i ->
        RadialGradient(0f, 0f, U, glowColors[i], glowColors[i] and 0x00FFFFFF, Shader.TileMode.CLAMP)
    }
    private val dropShader = RadialGradient(0f, 0f, U, rippleColor, rippleColor and 0x00FFFFFF, Shader.TileMode.CLAMP)
    private val ringShader = RadialGradient(
        0f, 0f, U,
        intArrayOf(scaleAlpha(rippleColor, 0.1f), scaleAlpha(rippleColor, 0.18f), rippleColor, rippleColor and 0x00FFFFFF),
        floatArrayOf(0f, 0.68f, 0.9f, 1f), Shader.TileMode.CLAMP
    )
    private val fxMatrix = Matrix()

    private fun drawRadial(c: Canvas, sh: Shader, x: Float, y: Float, radius: Float, alpha: Float) {
        fxMatrix.setScale(radius / U, radius / U)
        fxMatrix.postTranslate(x, y)
        sh.setLocalMatrix(fxMatrix)
        glowPaint.shader = sh
        glowPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        c.drawCircle(x, y, radius, glowPaint)
        glowPaint.shader = null
        glowPaint.alpha = 255
    }

    /** Bosilgan joyda tarqaladigan yorug'lik (tugmalar orqasida). */
    fun drawGlow(c: Canvas, x: Float, y: Float, radius: Float, colorIndex: Int, alpha: Float) {
        if (alpha <= 0f || radius <= 1f) return
        drawRadial(c, glowShaders[colorIndex % glowShaders.size], x, y, radius, alpha)
    }

    /** Shakl ichida yumshoq oq yorug'lik (suv tomchisi markazi). */
    fun drawGlowClipped(c: Canvas, clip: Path, x: Float, y: Float, radius: Float, alpha: Float) {
        if (alpha <= 0f || radius <= 1f) return
        c.save()
        c.clipPath(clip)
        drawRadial(c, dropShader, x, y, radius, alpha)
        c.restore()
    }

    /** Tugma ichida tarqaladigan suv to'lqini (halqa). */
    fun drawRipple(c: Canvas, clip: Path, x: Float, y: Float, radius: Float, alpha: Float) {
        if (alpha <= 0f || radius <= 1f) return
        c.save()
        c.clipPath(clip)
        drawRadial(c, ringShader, x, y, radius, alpha)
        c.restore()
    }

    // --- RGB: bosilgan tugma o'z rangida yonadi (geymer klaviaturalari kabi) ---

    /** Tugma qirrasining rangi (kamalak gradientidagi shu x nuqta) */
    fun rgbColorAt(x: Float): Int {
        if (animOn) {
            // harakatdagi kamalak (REPEAT): hozir shu nuqtadagi rang
            var u = ((x - animOffset) / rgbSpanPx) % 1f
            if (u < 0f) u += 1f
            return rainbowAt(u)
        }
        var t = (x / rgbSpanPx) % 2f
        if (t < 0f) t += 2f
        if (t > 1f) t = 2f - t   // MIRROR — gradient bilan bir xil
        return rainbowAt(t)
    }

    private fun rainbowAt(t: Float): Int {
        val n = Themes.RAINBOW.size - 1
        val f = t * n
        val i = f.toInt().coerceIn(0, n - 1)
        return Themes.blend(Themes.RAINBOW[i], Themes.RAINBOW[i + 1], f - i)
    }

    private val hsv = FloatArray(3)

    /** Rang tusini (hue) aylantirish — bosib turilganda ranglar almashadi */
    fun hueShift(color: Int, degrees: Float): Int {
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[0] = ((hsv[0] + degrees) % 360f + 360f) % 360f
        hsv[1] = maxOf(hsv[1], 0.75f)
        hsv[2] = maxOf(hsv[2], 0.95f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    private val whiteGlow = RadialGradient(0f, 0f, U, 0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
    private var glowFilterColor = 0
    private var glowFilter: android.graphics.ColorFilter? = null

    /** Istalgan rangdagi yorug'lik (RGB rejimida — bosilgan tugmaning rangi) */
    fun drawGlowColor(c: Canvas, x: Float, y: Float, radius: Float, color: Int, alpha: Float) {
        if (alpha <= 0f || radius <= 1f) return
        val opaque = color or (0xFF shl 24)
        if (glowFilter == null || glowFilterColor != opaque) {
            glowFilterColor = opaque
            glowFilter = android.graphics.PorterDuffColorFilter(opaque, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        glowPaint.colorFilter = glowFilter
        drawRadial(c, whiteGlow, x, y, radius, alpha * (if (dark) 0.6f else 0.45f))
        glowPaint.colorFilter = null
    }

    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lightFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightRect = RectF()

    /**
     * Tugma chirog'i: atrofida yumshoq nur, ichida rangli tus va yorqin qirra.
     * intensity 0..1 (qo'yib yuborilgach so'nadi), flash — bosilgan zahoti qisqa chaqnash.
     */
    fun drawKeyLight(c: Canvas, r: RectF, radius: Float, color: Int, intensity: Float, flash: Float = 0f) {
        val k = intensity.coerceIn(0f, 1f)
        if (k <= 0f) return
        val rgbOnly = color and 0x00FFFFFF
        fun a(v: Float) = (v.coerceIn(0f, 255f)).toInt() shl 24
        // tashqi nur: keng va xira → tor va yorqinroq
        for (i in 3 downTo 1) {
            lightPaint.strokeWidth = density * (2f + i * 2.6f)
            lightPaint.color = rgbOnly or a((0x50 / i) * k * (1f + flash * 0.8f))
            c.drawRoundRect(r, radius, radius, lightPaint)
        }
        // ichki tus
        lightFill.color = rgbOnly or a((if (dark) 0x5C else 0x47) * k * (1f + flash * 0.6f))
        c.drawRoundRect(r, radius, radius, lightFill)
        // yorqin qirra
        lightPaint.strokeWidth = density * 2f
        lightPaint.color = rgbOnly or a(255f * k)
        val inset = density
        lightRect.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
        c.drawRoundRect(lightRect, radius, radius, lightPaint)
    }

    companion object {
        fun scaleAlpha(color: Int, f: Float): Int {
            val a = ((color ushr 24) * f.coerceIn(0f, 1f)).toInt()
            return (a shl 24) or (color and 0x00FFFFFF)
        }
    }
}
