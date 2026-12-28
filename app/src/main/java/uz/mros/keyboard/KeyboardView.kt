package uz.mros.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class EnterAction { NEWLINE, SEARCH, SEND, GO, NEXT, DONE, PREVIOUS }

/**
 * Tugmalarni chizadigan va bosishlarni (multi-touch) qayta ishlaydigan asosiy view.
 * Balon (preview) va popup'lar root view ustida chiziladi: drawOverlay().
 * Suyuq effektlar: jele (spring) kattalashish, tugma ichida suv to'lqini, balonning "pop" animatsiyasi.
 */
class KeyboardView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        val liquidEffects: Boolean
        fun onKeyFeedback(key: Key)
        fun onChar(text: String, key: Key)
        fun onFunctionKey(key: Key)
        fun onBackspace(repeat: Boolean)
        fun onCursorMove(dir: Int)
        /** Kursorni bir qator tepaga (-1) yoki pastga (1) */
        fun onCursorLine(dir: Int)
        /** Bo'shliqni bosib turganda — iOS kabi trackpad (aks holda tillar ro'yxati) */
        val spaceTrackpad: Boolean
        /** RGB effektlari (to'lqin, nafas, tarqalish) ishlasinmi — game rejimida yo'q */
        val rgbEffectsAllowed: Boolean

        /** Bayram chiroqlari vaqti va hozir harakatdami */
        val fxClock: Long
        val fxRunning: Boolean
        fun onKeyLongPress(key: Key)
        fun onTouchGlow(x: Float, y: Float)
        /** Bo'shliqni bosib turganda chiqadigan tillar ro'yxati (1 ta bo'lsa — bo'sh) */
        fun languageItems(): List<String>
        fun currentLanguageIndex(): Int
        fun onLanguagePicked(index: Int)
        fun requestOverlayRedraw()
        /** Klaviatura ustida qancha joy bor (root ichida) */
        fun overlaySpaceAbove(): Float
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var layout: KeyboardLayout? = null
        set(v) {
            cancelAll()
            springs.clear()
            ripples.clear()
            field = v
            cacheValid = false
            computeRects()
            invalidate()
        }

    /** Bo'sh joy tugmasida yashovchi mushuk (null — o'chiq) */
    var pet: KeyboardCat? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 0 o'chiq, 1 bir martalik, 2 CAPS */
    var shiftState = 0
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    /** Orqa fon olinganda harflar har qanday fonda o'qilsin — yengil soya (0 — soyasiz) */
    var labelShadow = 0
        set(v) {
            if (field == v) return
            field = v
            val r = dp(2.6f)
            for (p in arrayOf(labelPaint, hintPaint, iconPaint)) {
                if (v == 0) p.clearShadowLayer() else p.setShadowLayer(r, 0f, dp(0.6f), v)
            }
            invalidate()
        }

    /** WMS rejimi: harflar doim KATTA (Shift qulflangan ko'rinadi) */
    var forceCaps = false
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    /** Amaldagi Shift holati (WMS rejimida — doim CAPS) */
    private val effShift: Int get() = if (forceCaps) 2 else shiftState

    var enterAction = EnterAction.NEWLINE
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    var spaceLabel = ""
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    var showPreviews = true
    var preferredHeight = 0

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val normalFace = Typeface.create("sans-serif", Typeface.NORMAL)
    private val boldFace = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.04f
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.7f) }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private var keyRadius = dp(9f)
    private var letterSize = dp(23f)
    private var labelSize = dp(15f)
    private var hintSize = dp(10f)
    private var iconSize = dp(22f)

    // ================= animatsiyalar =================

    /** Prujina (spring): jele kabi tebranib joyiga qaytadi */
    private class Spring(var x: Float = 1f, var v: Float = 0f, var target: Float = 1f) {
        fun step(dt: Float, k: Float = 520f, c: Float = 17f) {
            val a = -k * (x - target) - c * v
            v += a * dt
            x += v * dt
        }

        val settled: Boolean get() = abs(x - target) < 0.0015f && abs(v) < 0.02f
    }

    private class Ripple(val key: Key, val x: Float, val y: Float, val start: Long)

    /** RGB chirog'i: bosilgan vaqt va qo'yib yuborilgan vaqt (0 — hali bosib turilibdi) */
    private class Lit(val start: Long, var released: Long = 0L)

    /** RGB "tarqalish": bosilgan tugmadan yoyiladigan rangli halqa */
    private class Wave(val x: Float, val y: Float, val start: Long, val color: Int)
    private val waves = ArrayList<Wave>()

    private val springs = HashMap<Key, Spring>()
    private val ripples = ArrayList<Ripple>()
    private val lit = HashMap<Key, Lit>()
    private val pressedKeys = HashSet<Key>()
    private var lastFrame = 0L
    private val clipPath = Path()

    /** Trackpad rejimi: tugmalardagi harflar ko'rinmaydi (iOS kabi) */
    private var trackpadOn = false

    private fun setTrackpad(on: Boolean) {
        if (trackpadOn == on) return
        trackpadOn = on
        invalidate()
    }

    private fun pressVisual(k: Key, x: Float, y: Float) {
        pressedKeys.add(k)
        pet?.onKey(k.type, k.rect.centerX(), k.rect.centerY(), SystemClock.uptimeMillis())
        val g0 = host.glass
        if (g0.rgb && k.type != KeyType.SPACER) {
            val now = SystemClock.uptimeMillis()
            lit[k] = Lit(now)
            if (g0.rgbMode == 3 && host.rgbEffectsAllowed) {
                waves.add(Wave(k.rect.centerX(), k.rect.centerY(), now, g0.rgbColorAt(k.rect.centerX())))
                if (waves.size > 6) waves.removeAt(0)
            }
        }
        if (host.liquidEffects) {
            val s = springs.getOrPut(k) { Spring() }
            val previewed = showPreviews && k.type == KeyType.CHAR && layout?.kind?.isPad != true
            // keng tugmalar (bo'shliq) kamroq kattalashadi — qo'shnisiga tegmasin
            s.target = if (previewed) 1.0f else 1f + min(0.12f, dp(9f) / max(1f, k.rect.width()))
            if (previewed) s.v -= 1.2f // kichik "cho'kish"
            ripples.add(Ripple(k, x, y, SystemClock.uptimeMillis()))
            if (ripples.size > 12) ripples.removeAt(0)
            host.onTouchGlow(x, y)
        }
        invalidate()
    }

    private fun releaseVisual(k: Key?) {
        if (k == null) return
        pressedKeys.remove(k)
        lit[k]?.let { if (it.released == 0L) it.released = SystemClock.uptimeMillis() }
        springs[k]?.let {
            it.target = 1f
            it.v -= 1.5f
        }
        invalidate()
    }

    // ================= o'lchamlar =================

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (preferredHeight > 0) preferredHeight else dp(216f).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeRects()
    }

    private fun computeRects() {
        val L = layout ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val padX = dp(3f)
        val padTop = dp(5f)
        val padBottom = dp(3f)
        val rowH = (h - padTop - padBottom) / L.rows.size
        val normalRows = L.rows.filter { !it.fill }
        val maxUnits = max(1f, (if (normalRows.isEmpty()) L.rows else normalRows).maxOf { it.units })
        val avail = w - 2 * padX
        val unitW = avail / maxUnits
        val gapH = min(dp(6f), unitW * 0.16f)
        val gapV = rowH * (if (L.kind.isPad) 0.12f else 0.22f)
        L.rows.forEachIndexed { ri, row ->
            val top = padTop + ri * rowH
            val total = row.units
            val uw = if (row.fill) avail / total else unitW
            var x = if (row.fill) padX else padX + (avail - total * uw) / 2f
            for (k in row.keys) {
                val kw = k.width * uw
                k.rect.set(x + gapH / 2f, top + gapV / 2f, x + kw - gapH / 2f, top + rowH - gapV / 2f)
                x += kw
            }
        }
        val keyH = rowH - gapV
        cacheValid = false
        keyRadius = min(dp(11f), keyH * 0.27f)
        letterSize = min(dp(if (L.kind.isPad) 27f else 25f), keyH * (if (L.kind.isPad) 0.5f else 0.54f))
        labelSize = min(dp(15.5f), keyH * 0.35f)
        hintSize = min(dp(10.5f), keyH * 0.23f)
        iconSize = min(dp(24f), keyH * 0.52f)
    }

    // ================= chizish =================

    override fun onDraw(c: Canvas) {
        val L = layout ?: return
        val g = host.glass
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.034f)
        lastFrame = now
        var animating = false

        val iter = springs.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            e.value.step(dt)
            if (e.value.settled) {
                if (e.key !in pressedKeys) iter.remove()
            } else {
                animating = true
            }
        }
        ripples.removeAll { now - it.start > RIPPLE_MS }
        if (ripples.isNotEmpty()) animating = true
        val animRims = g.rgbAnimated && host.rgbEffectsAllowed
        g.setRgbFrame(now, animRims)
        // bayram chiroqlari (RGB yoqilgan bo'lsa — RGB qoladi)
        val festLights = g.festiveLights && !g.rgb && host.rgbEffectsAllowed
        if (waves.isNotEmpty()) {
            waves.removeAll { now - it.start > WAVE_MS }
            if (waves.isNotEmpty()) animating = true
        }
        if (lit.isNotEmpty()) {
            val li = lit.entries.iterator()
            while (li.hasNext()) {
                val rel = li.next().value.released
                if (rel != 0L && now - rel > LIGHT_FADE_MS) li.remove()
            }
            if (lit.isNotEmpty()) animating = true
        }

        // 1) o'zgarmaydigan tugma fonlari — tayyor rasmdan (harakatdagi tugmalar joyi kesib qo'yiladi)
        ensureKeyCache(L, g, animRims)
        animatedKeys.clear()
        animatedKeys.addAll(pressedKeys)
        animatedKeys.addAll(springs.keys)
        animatedKeys.addAll(lit.keys)
        for (r in ripples) animatedKeys.add(r.key)
        val pk = previewKey
        if (pk != null && popup == null) animatedKeys.add(pk)
        val cache = keyCache
        if (cache != null) {
            c.save()
            val pad = dp(3f)
            for (k in animatedKeys) c.clipOutRect(k.rect.left - pad, k.rect.top - pad, k.rect.right + pad, k.rect.bottom + pad)
            c.drawBitmap(cache, 0f, 0f, null)
            c.restore()
        }

        // 2) harflar (arzon) va harakatdagi tugmalar (to'liq)
        var petDelay = -1L
        val petNow = pet
        var keyIndex = -1
        for (k in L.allKeys) {
            keyIndex++
            if (k.type == KeyType.SPACER) continue
            if (k !in animatedKeys) {
                if (cache == null || !isCached(k)) g.drawGlass(c, k.rect, keyRadius, fillFor(k), 0f, rgbRim = !animRims)
                if (animRims) g.drawRgbRim(c, k.rect, keyRadius)
                if (festLights) g.drawFestiveLight(c, k.rect, keyRadius, keyIndex, host.fxClock)
                if (waves.isNotEmpty()) drawWaveLight(c, g, k, now)
                if (petNow != null && k.type == KeyType.SPACE && !trackpadOn) petDelay = drawPet(c, petNow, k, g, now)
                if (!trackpadOn) drawLabel(c, k, g)
                continue
            }
            val pressed = if (k in pressedKeys) 1f else 0f
            val s = springs[k]?.x ?: 1f
            val scaled = abs(s - 1f) > 0.001f
            if (scaled) {
                c.save()
                // jele: eniga ko'proq, bo'yiga kamroq cho'ziladi
                c.scale(s, 1f + (s - 1f) * 0.55f, k.rect.centerX(), k.rect.centerY())
            }
            g.drawGlass(c, k.rect, keyRadius, fillFor(k), pressed, rgbRim = !animRims)
            if (animRims) g.drawRgbRim(c, k.rect, keyRadius)
            if (festLights) g.drawFestiveLight(c, k.rect, keyRadius, keyIndex, host.fxClock)
            for (r in ripples) {
                if (r.key !== k) continue
                val t = (now - r.start) / RIPPLE_MS.toFloat()
                clipPath.reset()
                clipPath.addRoundRect(k.rect, keyRadius, keyRadius, Path.Direction.CW)
                drawWaterDrop(c, g, clipPath, r.x, r.y, k.rect.height(), t)
            }
            if (waves.isNotEmpty()) drawWaveLight(c, g, k, now)
            lit[k]?.let { drawLight(c, g, k, it, now) }
            if (petNow != null && k.type == KeyType.SPACE && !trackpadOn) petDelay = drawPet(c, petNow, k, g, now)
            // balon ochiq bo'lsa, tugma ostidagi harfni chizmaymiz (iOS kabi)
            if (!(k === previewKey && popup == null) && !trackpadOn) drawLabel(c, k, g)
            if (scaled) c.restore()
        }
        if (animating) {
            postInvalidateOnAnimation()
        } else {
            lastFrame = 0L
            // to'lqin / nafas / bayram chiroqlari: ~30 kadr/s yetarli (batareya tejaladi)
            if (animRims || festLights && host.fxRunning) postInvalidateDelayed(33L)
            else if (petDelay > 0L) postInvalidateDelayed(petDelay)
        }
    }

    /** Mushuk bo'sh joy yozuvini to'smasligi uchun yozuv kengligini beramiz */
    private fun drawPet(c: Canvas, p: KeyboardCat, k: Key, g: GlassTheme, now: Long): Long {
        labelPaint.textSize = labelSize * 0.9f
        val half = if (spaceLabel.isEmpty()) 0f else labelPaint.measureText(spaceLabel) / 2f
        return p.draw(c, k.rect, half, g.dark, now, host.rgbEffectsAllowed)
    }

    /** RGB "tarqalish": halqa yetib kelgan tugma qisqa yonadi, rang masofaga qarab kamalak bo'ylab o'zgaradi */
    private fun drawWaveLight(c: Canvas, g: GlassTheme, k: Key, now: Long) {
        if (k.type == KeyType.SPACER) return
        var best = 0f
        var bestColor = 0
        var bestD = 0f
        val band = dp(34f)
        for (w in waves) {
            val el = (now - w.start).toFloat()
            val ringR = el * dp(0.75f)
            val d = hypot(k.rect.centerX() - w.x, k.rect.centerY() - w.y)
            if (d < dp(6f)) continue   // bosilgan tugmaning o'zi — o'z chirog'i bor
            val i = (1f - abs(d - ringR) / band).coerceIn(0f, 1f) * (1f - el / WAVE_MS)
            if (i > best) {
                best = i
                bestColor = w.color
                bestD = d
            }
        }
        if (best < 0.04f) return
        g.drawKeyLight(c, k.rect, keyRadius, g.hueShift(bestColor, bestD / density * 0.45f), best * 0.75f)
    }

    /**
     * RGB: tugma o'z qirrasi rangida yonadi; bosib turilsa — ranglar kamalak bo'ylab aylanadi,
     * qo'yib yuborilgach sekin so'nadi.
     */
    private fun drawLight(c: Canvas, g: GlassTheme, k: Key, l: Lit, now: Long) {
        val end = if (l.released != 0L) l.released else now
        val held = (end - l.start).toFloat()
        val deg = if (held > LIGHT_HOLD_MS) (held - LIGHT_HOLD_MS) * 0.3f else 0f
        val color = g.hueShift(g.rgbColorAt(k.rect.centerX()), deg)
        var intensity = 1f
        if (l.released != 0L) {
            val t = ((now - l.released) / LIGHT_FADE_MS.toFloat()).coerceIn(0f, 1f)
            intensity = (1f - t) * (1f - t)
        }
        val flash = (1f - (now - l.start) / 180f).coerceIn(0f, 1f)
        g.drawKeyLight(c, k.rect, keyRadius, color, intensity, flash)
    }

    // ================= tugma fonlari keshi =================
    private var keyCache: Bitmap? = null
    private var cacheValid = false
    private var cacheGlass: GlassTheme? = null
    private val animatedKeys = HashSet<Key>()

    /** Shift va Enter holatiga qarab rangi o'zgaradi — ular keshga kirmaydi */
    private fun isCached(k: Key) = k.type != KeyType.SHIFT && k.type != KeyType.ENTER && k.type != KeyType.SPACER

    /** Keshdagi tugmalar qirrasiz chizilganmi (RGB to'lqin/nafas — qirra har kadrda) */
    private var cacheNoRim = false

    private fun ensureKeyCache(L: KeyboardLayout, g: GlassTheme, noRim: Boolean) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val old = keyCache
        if (cacheValid && cacheGlass === g && cacheNoRim == noRim && old != null && old.width == w && old.height == h) return
        try {
            // har safar yangi rasm: eskisini chizish oqimi (RenderThread) hali ishlatayotgan bo'lishi mumkin
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val bc = Canvas(bmp)
            for (k in L.allKeys) if (isCached(k)) g.drawGlass(bc, k.rect, keyRadius, fillFor(k), 0f, rgbRim = !noRim)
            keyCache = bmp
            cacheGlass = g
            cacheNoRim = noRim
            cacheValid = true
        } catch (_: OutOfMemoryError) {
            keyCache = null
            cacheValid = false
        }
    }

    /** Suv tomchisi: yorqin markaz + tarqaluvchi halqa */
    private fun drawWaterDrop(c: Canvas, g: GlassTheme, clip: Path, x: Float, y: Float, h: Float, t: Float, spread: Float = 1.9f) {
        val ease = 1f - (1f - t).pow(2.6f)
        g.drawRipple(c, clip, x, y, h * (0.25f + spread * ease), (1f - t).pow(1.1f))
        g.drawGlowClipped(c, clip, x, y, h * (0.45f + 0.25f * t), (1f - t).pow(2f) * 0.75f)
    }

    private fun isAccentEnter() = enterAction != EnterAction.NEWLINE

    private fun fillFor(k: Key): GlassTheme.Fill = when (k.type) {
        KeyType.CHAR, KeyType.SPACE -> GlassTheme.Fill.CHAR
        KeyType.ENTER -> if (isAccentEnter()) GlassTheme.Fill.ACCENT else GlassTheme.Fill.FUNC
        KeyType.SHIFT -> if (effShift > 0) GlassTheme.Fill.CHAR else GlassTheme.Fill.FUNC
        else -> GlassTheme.Fill.FUNC
    }

    fun labelFor(k: Key): String = if (k.isLetter && effShift > 0) k.label.uppercase() else k.label

    fun textFor(k: Key): String = if (k.isLetter && effShift > 0) k.output.uppercase() else k.output

    private fun centerY(p: Paint, cy: Float) = cy - (p.descent() + p.ascent()) / 2f

    private fun drawLabel(c: Canvas, k: Key, g: GlassTheme) {
        val cx = k.rect.centerX()
        val cy = k.rect.centerY()
        when (k.type) {
            KeyType.CHAR -> {
                val t = labelFor(k)
                letterPaint.color = g.text
                letterPaint.textSize = when {
                    t.length >= 3 -> letterSize * 0.62f
                    t.length == 2 && !k.isLetter -> letterSize * 0.8f
                    else -> letterSize
                }
                val sub = k.sub
                if (sub != null && k.rect.height() > dp(30f)) {
                    // telefon teruvchisi: katta raqam, ostida kichik harflar
                    letterPaint.typeface = boldFace
                    val subSize = min(hintSize * 1.05f, k.rect.height() * 0.2f)
                    val digitY = cy - subSize * 0.45f
                    c.drawText(t, cx, centerY(letterPaint, digitY), letterPaint)
                    letterPaint.typeface = normalFace
                    subPaint.color = g.subAccent
                    subPaint.textSize = subSize
                    c.drawText(sub, cx, digitY + letterSize * 0.38f + subSize * 1.05f, subPaint)
                } else {
                    c.drawText(t, cx, centerY(letterPaint, cy - dp(0.5f)), letterPaint)
                }
                val hint = k.hint
                if (hint != null) {
                    hintPaint.color = g.textSecondary
                    hintPaint.textSize = hintSize
                    c.drawText(hint, k.rect.right - hintSize * 0.8f, k.rect.top + hintSize * 1.1f, hintPaint)
                }
            }
            KeyType.SPACE -> {
                labelPaint.color = g.textSecondary
                labelPaint.textSize = labelSize * 0.9f
                if (spaceLabel.isNotEmpty()) c.drawText(spaceLabel, cx, centerY(labelPaint, cy), labelPaint)
            }
            KeyType.SHIFT -> {
                iconPaint.color = g.text
                Icons.shift(c, cx, cy, iconSize * 0.92f, iconPaint, effShift)
            }
            KeyType.BACKSPACE -> {
                iconPaint.color = g.text
                Icons.backspace(c, cx, cy, iconSize, iconPaint)
            }
            KeyType.ENTER -> {
                iconPaint.color = if (isAccentEnter()) g.textAccent else g.text
                val s = iconSize * 0.9f
                when (enterAction) {
                    EnterAction.SEARCH -> Icons.search(c, cx, cy, s, iconPaint)
                    EnterAction.SEND -> Icons.arrowUp(c, cx, cy, s, iconPaint)
                    EnterAction.GO, EnterAction.NEXT -> Icons.arrowRight(c, cx, cy, s, iconPaint)
                    EnterAction.DONE -> Icons.check(c, cx, cy, s, iconPaint)
                    EnterAction.PREVIOUS -> {
                        c.save(); c.scale(-1f, 1f, cx, cy)
                        Icons.arrowRight(c, cx, cy, s, iconPaint)
                        c.restore()
                    }
                    EnterAction.NEWLINE -> Icons.enter(c, cx, cy, s, iconPaint)
                }
            }
            KeyType.SYMBOLS, KeyType.SYMBOLS2, KeyType.LETTERS, KeyType.NUMBERS -> {
                labelPaint.color = g.text
                labelPaint.textSize = labelSize
                c.drawText(k.label, cx, centerY(labelPaint, cy), labelPaint)
            }
            KeyType.EMOJI -> {
                iconPaint.color = g.text
                Icons.smiley(c, cx, cy, iconSize, iconPaint)
                // bosib turilsa — sozlamalar menyusi (kichik belgi)
                iconPaint.color = g.textSecondary
                val ms = hintSize * 0.95f
                Icons.menu(c, k.rect.right - ms * 0.95f, k.rect.top + ms * 0.95f, ms, iconPaint)
            }
            KeyType.GLOBE -> {
                iconPaint.color = g.text
                Icons.globe(c, cx, cy, iconSize, iconPaint)
            }
            KeyType.SPACER -> {}
        }
    }

    // ================= balon va popup (root ustida) =================
    private var previewKey: Key? = null
    private var previewText = ""
    private val bubbleSpring = Spring(1f, 0f, 1f)
    private var overlayFrame = 0L

    /** Bosib turilganda chiqadigan variantlar. Bir nechta qator bo'lishi mumkin: 0-qator — barmoqqa eng yaqin (pastki). */
    private class AltPopup(
        val key: Key, val items: List<String>, val rowStart: IntArray, val rowSize: IntArray,
        val rect: RectF, val rowH: Float, val reversed: Boolean, val isLanguage: Boolean,
    ) {
        var selected = 0
        fun rowOf(i: Int): Int {
            var r = rowStart.size - 1
            while (r > 0 && rowStart[r] > i) r--
            return r
        }
    }

    private var popup: AltPopup? = null
    private val bubblePath = Path()
    private val bubbleBounds = RectF()
    private val tmpRect = RectF()

    private fun showPreview(k: Key) {
        if (!showPreviews || layout?.kind?.isPad == true) return
        if (k.type != KeyType.CHAR) return
        previewKey = k
        previewText = labelFor(k)
        if (host.liquidEffects) {
            bubbleSpring.x = 0.55f
            bubbleSpring.v = 0f
            bubbleSpring.target = 1f
            overlayFrame = 0L
        } else {
            bubbleSpring.x = 1f
            bubbleSpring.v = 0f
        }
        host.requestOverlayRedraw()
    }

    private fun hidePreview(k: Key? = null) {
        if (previewKey == null) return
        if (k != null && previewKey !== k) return
        previewKey = null
        host.requestOverlayRedraw()
    }

    fun drawOverlay(c: Canvas) {
        val g = host.glass
        val pk = previewKey
        if (pk != null && popup == null) {
            val now = SystemClock.uptimeMillis()
            val dt = if (overlayFrame == 0L) 0.016f else ((now - overlayFrame) / 1000f).coerceIn(0.001f, 0.034f)
            overlayFrame = now
            bubbleSpring.step(dt, 700f, 22f)
            val s = bubbleSpring.x
            c.save()
            c.scale(s, s, pk.rect.centerX(), pk.rect.bottom)
            drawBubble(c, pk, g)
            c.restore()
            if (!bubbleSpring.settled) host.requestOverlayRedraw() else overlayFrame = 0L
        }
        val pp = popup
        if (pp != null) drawPopup(c, pp, g)
    }

    private fun drawBubble(c: Canvas, k: Key, g: GlassTheme) {
        val r = k.rect
        // keng tugmalarda (yonbosh holat) balon haddan tashqari kengayib ketmasin
        val ext = ((dp(60f) - r.width()) / 2f).coerceIn(0f, min(r.width() * 0.3f, dp(11f)))
        val bw = r.width() + 2 * ext
        val bh = r.height() * 1.08f
        val limitTop = -host.overlaySpaceAbove() + dp(2f)
        var bl = r.centerX() - bw / 2f
        bl = bl.coerceIn(dp(1f), max(dp(1f), width - dp(1f) - bw))
        val y0 = r.top - dp(5f)
        val bt = max(limitTop, y0 - bh)
        val br = min(dp(13f), bw * 0.3f)
        val kr = keyRadius
        val y1 = r.top + dp(8f)
        val midY = (y0 + y1) / 2f
        val bRight = bl + bw
        bubblePath.reset()
        bubblePath.moveTo(r.left + kr, r.bottom)
        bubblePath.quadTo(r.left, r.bottom, r.left, r.bottom - kr)
        bubblePath.lineTo(r.left, y1)
        bubblePath.cubicTo(r.left, midY, bl, midY, bl, y0)
        bubblePath.lineTo(bl, bt + br)
        bubblePath.quadTo(bl, bt, bl + br, bt)
        bubblePath.lineTo(bRight - br, bt)
        bubblePath.quadTo(bRight, bt, bRight, bt + br)
        bubblePath.lineTo(bRight, y0)
        bubblePath.cubicTo(bRight, midY, r.right, midY, r.right, y1)
        bubblePath.lineTo(r.right, r.bottom - kr)
        bubblePath.quadTo(r.right, r.bottom, r.right - kr, r.bottom)
        bubblePath.close()
        bubbleBounds.set(bl, bt, bRight, r.bottom)
        g.drawGlassPath(c, bubblePath, bubbleBounds, GlassTheme.Fill.BUBBLE)
        if (host.liquidEffects) {
            val now = SystemClock.uptimeMillis()
            for (rp in ripples) {
                if (rp.key !== k) continue
                val t = ((now - rp.start) / RIPPLE_MS.toFloat()).coerceIn(0f, 1f)
                drawWaterDrop(c, g, bubblePath, bl + bw / 2f, bt + (y0 - bt) * 0.62f, bh, t, 0.75f)
                if (t < 1f) host.requestOverlayRedraw()
            }
        }
        bubblePaint.color = g.text
        bubblePaint.textSize = letterSize * (if (previewText.length > 2) 0.9f else 1.45f)
        c.drawText(previewText, bl + bw / 2f, centerY(bubblePaint, bt + (y0 - bt) / 2f), bubblePaint)
    }

    private fun popupCell(p: AltPopup, i: Int, out: RectF) {
        val r = p.rowOf(i)
        val n = p.rowSize[r]
        val col = i - p.rowStart[r]
        val cw = p.rect.width() / n
        val slot = if (p.reversed) n - 1 - col else col
        val left = p.rect.left + slot * cw
        val bottom = p.rect.bottom - r * p.rowH
        out.set(left + dp(3f), bottom - p.rowH + dp(4f), left + cw - dp(3f), bottom - dp(4f))
    }

    private fun popupTextSize(t: String, isLanguage: Boolean): Float = when {
        isLanguage -> labelSize
        t.length > 5 -> letterSize * 0.52f
        t.length > 2 -> letterSize * 0.6f
        else -> letterSize * 0.95f
    }

    private fun drawPopup(c: Canvas, p: AltPopup, g: GlassTheme) {
        g.drawGlass(c, p.rect, keyRadius * 1.25f, GlassTheme.Fill.BUBBLE)
        if (p.rowSize.size > 1) {
            // qatorlar orasida nozik ajratuvchi chiziq
            bubblePaint.color = g.divider
            for (r in 1 until p.rowSize.size) {
                val y = p.rect.bottom - r * p.rowH
                c.drawRect(p.rect.left + dp(10f), y - dp(0.5f), p.rect.right - dp(10f), y + dp(0.5f), bubblePaint)
            }
        }
        for (i in p.items.indices) {
            popupCell(p, i, tmpRect)
            if (i == p.selected) g.fillRound(c, tmpRect, keyRadius, g.accent)
            bubblePaint.color = if (i == p.selected) g.textAccent else g.text
            val t = p.items[i]
            bubblePaint.textSize = popupTextSize(t, p.isLanguage)
            val avail = tmpRect.width() - dp(4f)
            val tw = bubblePaint.measureText(t)
            if (tw > avail && avail > 0f) bubblePaint.textSize *= avail / tw
            c.drawText(t, tmpRect.centerX(), centerY(bubblePaint, tmpRect.centerY()), bubblePaint)
        }
    }

    /** Variantlar qatorlarga bo'lingan: Layouts'da "\n" — yangi qator belgisi. */
    private fun alternatesFor(k: Key): List<List<String>> {
        if (k.alternates.isEmpty()) return emptyList()
        val up = k.isLetter && effShift > 0
        val rows = ArrayList<List<String>>()
        var cur = ArrayList<String>()
        for (a in k.alternates) {
            if (a == ROW_BREAK) {
                if (cur.isNotEmpty()) rows.add(cur)
                cur = ArrayList()
            } else cur.add(if (up) a.uppercase() else a)
        }
        if (cur.isNotEmpty()) rows.add(cur)
        return rows
    }

    private fun openPopup(k: Key, rows: List<List<String>>, isLanguage: Boolean, selected: Int) {
        if (rows.isEmpty()) return
        val maxW = width - dp(4f)
        var totalW = 0f
        for (row in rows) {
            var cw = max(k.rect.width(), dp(34f))
            for (t in row) {
                bubblePaint.textSize = popupTextSize(t, isLanguage)
                if (isLanguage || t.length > 1) cw = max(cw, bubblePaint.measureText(t) + dp(if (isLanguage) 26f else 18f))
            }
            totalW = max(totalW, cw * row.size)
        }
        totalW = min(totalW, maxW)
        val growLeft = !isLanguage && k.rect.centerX() > width / 2f
        var left = when {
            isLanguage -> k.rect.centerX() - totalW / 2f
            growLeft -> k.rect.right - totalW
            else -> k.rect.left
        }
        left = left.coerceIn(dp(2f), max(dp(2f), width - dp(2f) - totalW))
        var rh = if (isLanguage) dp(46f) else k.rect.height() * (if (rows.size > 1) 0.92f else 1.05f)
        val limitTop = -host.overlaySpaceAbove() + dp(2f)
        val bottom = k.rect.top - dp(6f)
        if (bottom - rh * rows.size < limitTop) rh = max(dp(30f), (bottom - limitTop) / rows.size)
        val top = max(limitTop, bottom - rh * rows.size)
        val items = ArrayList<String>()
        val starts = IntArray(rows.size)
        val sizes = IntArray(rows.size)
        rows.forEachIndexed { r, row ->
            starts[r] = items.size
            sizes[r] = row.size
            items.addAll(row)
        }
        val p = AltPopup(k, items, starts, sizes, RectF(left, top, left + totalW, top + rh * rows.size), rh, growLeft, isLanguage)
        p.selected = selected.coerceIn(0, items.size - 1)
        popup = p
        previewKey = null
        host.requestOverlayRedraw()
    }

    private fun updatePopup(x: Float, y: Float) {
        val p = popup ?: return
        val r = ((p.rect.bottom - y) / p.rowH).toInt().coerceIn(0, p.rowSize.size - 1)
        val n = p.rowSize[r]
        val slot = ((x - p.rect.left) / (p.rect.width() / n)).toInt().coerceIn(0, n - 1)
        val col = if (p.reversed) n - 1 - slot else slot
        val idx = p.rowStart[r] + col
        if (idx != p.selected) {
            p.selected = idx
            host.requestOverlayRedraw()
        }
    }

    private fun closePopup(): AltPopup? {
        val p = popup ?: return null
        popup = null
        host.requestOverlayRedraw()
        return p
    }

    // ================= touch =================
    private inner class Ptr(val id: Int) {
        var key: Key? = null
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var curX = 0f
        var curY = 0f
        /** Bo'shliq bosib turilgan — klaviatura trackpad bo'ldi */
        var trackpad = false
        var consumed = false
        var popupActive = false
        var cursorMode = false
        var longPressed = false
        var repeats = 0

        val longPress = Runnable { onLongPress(this) }
        val repeat: Runnable = object : Runnable {
            override fun run() {
                if (ptrs[id] !== this@Ptr || consumed) return
                repeats++
                host.onBackspace(true)
                postDelayed(this, if (repeats > 12) 28L else 55L)
            }
        }
    }

    private val ptrs = HashMap<Int, Ptr>()

    private fun findKey(x: Float, y: Float): Key? {
        val L = layout ?: return null
        var best: Key? = null
        var bestD = Float.MAX_VALUE
        for (k in L.allKeys) {
            if (k.type == KeyType.SPACER) continue
            val r = k.rect
            val dx = if (x < r.left) r.left - x else if (x > r.right) x - r.right else 0f
            val dy = if (y < r.top) r.top - y else if (y > r.bottom) y - r.bottom else 0f
            if (dx == 0f && dy == 0f) return k
            val d = hypot(dx, dy)
            if (d < bestD) {
                bestD = d
                best = k
            }
        }
        return if (bestD < dp(30f)) best else null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (layout == null) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val id = e.getPointerId(idx)
                val x = e.getX(idx)
                val y = e.getY(idx)
                // Tez yozishda avvalgi barmoqning tugmasini darhol yuboramiz (tartib buzilmasin)
                for (p in ptrs.values) {
                    val k = p.key ?: continue
                    if (p.consumed || p.popupActive) continue
                    if (k.type == KeyType.CHAR) {
                        removeCallbacks(p.longPress)
                        host.onChar(textFor(k), k)
                        p.consumed = true
                        releaseVisual(k)
                        hidePreview(k)
                    } else if (k.type == KeyType.SPACE && !p.cursorMode) {
                        removeCallbacks(p.longPress)
                        host.onFunctionKey(k)
                        p.consumed = true
                        releaseVisual(k)
                    }
                }
                val p = Ptr(id)
                p.downX = x
                p.downY = y
                p.lastX = x
                p.lastY = y
                p.curX = x
                p.curY = y
                p.key = findKey(x, y)
                ptrs[id] = p
                p.key?.let { onPress(p, it, x, y) }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val p = ptrs[e.getPointerId(i)] ?: continue
                    onMove(p, e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val idx = e.actionIndex
                val p = ptrs.remove(e.getPointerId(idx))
                if (p != null) onUp(p)
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun onPress(p: Ptr, k: Key, x: Float, y: Float) {
        host.onKeyFeedback(k)
        pressVisual(k, x, y)
        when (k.type) {
            KeyType.CHAR -> {
                showPreview(k)
                if (k.alternates.isNotEmpty()) postDelayed(p.longPress, LONG_PRESS_MS)
            }
            KeyType.BACKSPACE -> {
                host.onBackspace(false)
                postDelayed(p.repeat, 360L)
            }
            KeyType.SPACE, KeyType.GLOBE -> postDelayed(p.longPress, 450L)
            KeyType.EMOJI -> postDelayed(p.longPress, 380L)
            else -> {}
        }
    }

    private fun onMove(p: Ptr, x: Float, y: Float) {
        p.curX = x
        p.curY = y
        val k = p.key ?: return
        if (p.consumed) return
        if (p.popupActive) {
            updatePopup(x, y)
            return
        }
        when (k.type) {
            KeyType.SPACE -> {
                if (!p.cursorMode && abs(x - p.downX) > dp(18f)) {
                    p.cursorMode = true
                    removeCallbacks(p.longPress)
                    p.lastX = x
                    p.lastY = y
                }
                if (p.cursorMode) {
                    // o'ngga / chapga — belgi, tepaga / pastga — qator (iOS kabi)
                    val step = if (p.trackpad) dp(8f) else dp(10f)
                    while (x - p.lastX >= step) {
                        host.onCursorMove(1); p.lastX += step
                    }
                    while (p.lastX - x >= step) {
                        host.onCursorMove(-1); p.lastX -= step
                    }
                    val vStep = if (p.trackpad) dp(24f) else dp(32f)
                    while (y - p.lastY >= vStep) {
                        host.onCursorLine(1); p.lastY += vStep
                    }
                    while (p.lastY - y >= vStep) {
                        host.onCursorLine(-1); p.lastY -= vStep
                    }
                }
            }
            KeyType.CHAR -> {
                // barmoq qo'shni tugmaga aniq o'tgandagina almashtiramiz (tasodifiy qimirlash xato harf bermasin)
                val r = k.rect
                val m = dp(10f)
                if (x < r.left - m || x > r.right + m || y < r.top - m * 2 || y > r.bottom + m * 2) {
                    val nk = findKey(x, y)
                    if (nk != null && nk !== k && nk.type == KeyType.CHAR) {
                        removeCallbacks(p.longPress)
                        releaseVisual(k)
                        p.key = nk
                        pressVisual(nk, x, y)
                        showPreview(nk)
                        if (nk.alternates.isNotEmpty()) postDelayed(p.longPress, LONG_PRESS_MS)
                    }
                }
            }
            else -> {}
        }
    }

    private fun onUp(p: Ptr) {
        removeCallbacks(p.longPress)
        removeCallbacks(p.repeat)
        val k = p.key
        releaseVisual(k)
        if (p.trackpad) setTrackpad(false)
        if (p.popupActive) {
            p.popupActive = false
            val pp = closePopup()
            if (pp != null && k != null && !p.consumed) {
                if (pp.isLanguage) host.onLanguagePicked(pp.selected)
                else pp.items.getOrNull(pp.selected)?.let { host.onChar(it, k) }
            }
            return
        }
        if (k != null) hidePreview(k)
        if (p.consumed || k == null) return
        when (k.type) {
            KeyType.CHAR -> host.onChar(textFor(k), k)
            KeyType.SPACE -> if (!p.cursorMode && !p.longPressed) host.onFunctionKey(k)
            KeyType.GLOBE -> if (!p.longPressed) host.onFunctionKey(k)
            KeyType.BACKSPACE, KeyType.SPACER -> {}
            else -> host.onFunctionKey(k)
        }
    }

    private fun onLongPress(p: Ptr) {
        if (p.consumed || ptrs[p.id] !== p) return
        val k = p.key ?: return
        p.longPressed = true
        when (k.type) {
            KeyType.CHAR -> {
                val alts = alternatesFor(k)
                if (alts.isNotEmpty()) {
                    p.popupActive = true
                    openPopup(k, alts, false, 0)
                    host.onKeyFeedback(k)
                }
            }
            KeyType.SPACE -> if (!p.cursorMode) {
                val langs = host.languageItems()
                if (host.spaceTrackpad) {
                    // iOS kabi: harflar yo'qoladi, barmoq qayerga sursa — kursor o'sha tomonga
                    p.cursorMode = true
                    p.trackpad = true
                    p.lastX = p.curX
                    p.lastY = p.curY
                    host.onKeyFeedback(k)
                    setTrackpad(true)
                } else if (langs.size > 1) {
                    p.popupActive = true
                    openPopup(k, listOf(langs + "⌨"), true, host.currentLanguageIndex())
                    host.onKeyFeedback(k)
                } else {
                    p.consumed = true
                    host.onKeyLongPress(k)
                }
            }
            KeyType.GLOBE, KeyType.EMOJI -> {
                p.consumed = true
                host.onKeyFeedback(k)
                host.onKeyLongPress(k)
            }
            else -> {}
        }
    }

    fun cancelAll() {
        for (p in ptrs.values) {
            removeCallbacks(p.longPress)
            removeCallbacks(p.repeat)
            releaseVisual(p.key)
        }
        ptrs.clear()
        pressedKeys.clear()
        lit.clear()
        waves.clear()
        setTrackpad(false)
        if (popup != null) closePopup()
        hidePreview()
    }

    override fun onDetachedFromWindow() {
        cancelAll()
        keyCache = null
        cacheValid = false
        super.onDetachedFromWindow()
    }

    companion object {
        private const val RIPPLE_MS = 620L
        /** RGB: shuncha vaqt bosib turilgach ranglar aylana boshlaydi */
        private const val LIGHT_HOLD_MS = 180L
        /** RGB: qo'yib yuborilgach chiroq so'nish vaqti */
        private const val LIGHT_FADE_MS = 420L
        /** RGB "tarqalish" halqasi davomiyligi */
        private const val WAVE_MS = 900L
        private const val LONG_PRESS_MS = 420L
        const val ROW_BREAK = "\n"
    }
}
