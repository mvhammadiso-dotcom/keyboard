package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min

/**
 * ☰ menyu — klaviaturaning o'zidagi sozlamalar (ilovaga kirmasdan).
 * Ochish: yuqoridagi ☰ tugmasi yoki emoji (stiker) tugmasini bosib turish.
 * Ikonkalar — Noto 3D emoji rasmlari.
 */
class MenuPanelView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        val prefs: Prefs
        /** Sozlama o'zgardi — klaviatura darhol qo'llashi uchun */
        fun onMenuChanged(what: String)
        fun onMenuFeedback()
        fun onOpenApp()
        /** Hozirgi ilovada game rejimi yoqiqmi */
        val gameActive: Boolean
        /** Shu ilova uchun game rejimini qo'lda tanlash mumkinmi */
        val canSetGameHere: Boolean
        fun setGameHere(on: Boolean)
        /** WMS rejimi: 0 o'chiq, 1 shu ilovada, 2 hamma joyda */
        val wmsState: Int
        fun setWms(state: Int)
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var preferredHeight = 0
    private val scroll = DragScroller(context, this, false)

    // ================= elementlar =================
    private sealed class Item {
        val rect = RectF()
    }

    private class Header(val title: String) : Item()
    private class Toggle(val icon: String, val title: String, val get: () -> Boolean, val set: (Boolean) -> Unit, val what: String) : Item()
    private class Segment(
        val icon: String, val title: String, val options: List<String>, val get: () -> Int,
        val canSelect: (Int) -> Boolean, val set: (Int) -> Unit, val what: String,
    ) : Item()

    private class Stepper(
        val icon: String, val title: String, val get: () -> Int, val set: (Int) -> Unit,
        val min: Int, val maxV: Int, val step: Int, val unit: String, val what: String,
    ) : Item()

    private class Action(val icon: String, val title: String, val sub: String?, val run: () -> Unit) : Item()

    /** Tayyor mavzular: rangli doirachalar to'ri */
    private class Swatches(val ids: List<String>) : Item() {
        val cells = ArrayList<RectF>()
    }

    private val items = ArrayList<Item>()
    private var contentH = 0f

    private val headerH get() = dp(30f)
    private val rowH get() = dp(50f)
    private val gap get() = dp(6f)
    private val padX get() = dp(8f)

    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(15f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(11.5f) }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(11.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private val segPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(12.5f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()
    private val tmp2 = RectF()

    fun rebuild() {
        val p = host.prefs
        items.clear()
        items.add(Header("TEZKOR"))
        items.add(Action("✂️", "Matn tahrirlash", "Belgilash, nusxa, kesish, qoʻyish, strelkalar") {
            host.onMenuChanged("edit")
        })
        items.add(Action(if (p.clearBg) "🎨" else "🧊", if (p.clearBg) "Orqa fonni qaytarish" else "Orqa fonni olish",
            if (p.clearBg) "Fon rangi qaytadi" else "Klaviatura shaffof shisha boʻladi — orqasi koʻrinadi") {
            p.clearBg = !p.clearBg
            host.onMenuChanged("theme")
            rebuild()
        })
        if (p.clearBg) {
            items.add(Stepper("🌫️", "Parda", { p.clearBgVeil }, { p.clearBgVeil = it }, 0, 90, 10, "%", "theme"))
        }
        items.add(Header("REJIMLAR"))
        items.add(Toggle("🪟", "Suzuvchi klaviatura", { p.floating }, { p.floating = it }, "floating"))
        items.add(Segment("🎮", "Game rejimi", listOf("Avto", "Doim", "Oʻchiq"), { p.gameMode }, { true },
            { p.gameMode = it }, "game"))
        if (host.canSetGameHere) {
            items.add(Toggle("🕹️", "Shu ilovada game", { host.gameActive }, { host.setGameHere(it) }, "game"))
        }
        items.add(Toggle("📐", "Game: ixcham klaviatura", { p.gameCompact }, { p.gameCompact = it }, "gamesize"))
        items.add(Segment("🤚", "Bir qoʻlda", listOf("Oʻchiq", "Chap", "Oʻng"), { p.oneHand }, { true },
            { p.oneHand = it }, "onehand"))
        items.add(Toggle("🕶️", "Inkognito", { p.incognito }, { p.incognito = it }, "incognito"))
        items.add(Segment("📦", "WMS rejimi", listOf("Oʻchiq", "Bu ilova", "Hammasi"), { host.wmsState }, { i ->
            if (i == 1 && !host.canSetGameHere) {
                toast("Bu yerda “Bu ilova” ishlamaydi — “Hammasi”ni tanlang")
                false
            } else true
        }, {
            host.setWms(it)
            toast(when (it) {
                1 -> "WMS: shu ilovada faqat KATTA harflar yoziladi"
                2 -> "WMS: hamma joyda faqat KATTA harflar yoziladi"
                else -> "WMS oʻchirildi"
            })
        }, "wms"))
        items.add(Header("MAVZULAR"))
        items.add(Segment("🎉", "Bayram mavzusi", Festive.MODE_LABELS, { p.festiveMode }, { true },
            { p.festiveMode = it }, "theme"))
        items.add(Toggle("🌦️", "Ob-havo effekti", { p.weatherOn }, { on ->
            if (on && p.weatherCity.isEmpty()) toast("Avval MROS ilovasida shaharni tanlang: Ob-havo effekti → Shahar")
            else p.weatherOn = on
        }, "weather"))
        items.add(Toggle("🐱", "Klaviatura mushugi", { p.petOn }, { p.petOn = it }, "pet"))
        items.add(Swatches(listOf("") + Themes.all.map { it.id }))
        items.add(Toggle("🌈", "RGB tugmalar", { p.rgbKeys }, { p.rgbKeys = it; rebuild() }, "theme"))
        if (p.rgbKeys) {
            items.add(Segment("💫", "RGB effekti", listOf("Statik", "Toʻlqin", "Nafas", "Tarqalish"), { p.rgbMode }, { true },
                { p.rgbMode = it }, "theme"))
        }
        items.add(Header("KOʻRINISH"))
        if (p.themePreset.isEmpty()) {
            items.add(Segment("🎨", "Mavzu", listOf("Tizim", "Oq", "Qora"), { p.theme }, { true }, { p.theme = it }, "theme"))
        }
        items.add(Action("🔳", "Burchaklar", Corners.label(p.cornerStyle) + "  ·  bosing — keyingisi") {
            p.cornerStyle = (p.cornerStyle + 1) % Corners.LABELS.size
            host.onMenuChanged("theme")
            rebuild()
        })
        items.add(Action("🔤", "Chiroyli shrift", FancyText.apply(p.fancyStyle, FancyText.nameOf(p.fancyStyle)) + "  ·  bosing — keyingisi") {
            p.fancyStyle = (p.fancyStyle + 1) % FancyText.styles.size
            host.onMenuChanged("fancy")
            rebuild()
        })
        items.add(Segment("😀", "Emoji", listOf("3D Noto", "Tizim", "Shaxsiy"), { p.emojiStyle }, { i ->
            if (i == 2 && !CustomFont.exists(context)) {
                toast("Shaxsiy shrift yuklanmagan — ilovada TTF faylni tanlang")
                false
            } else true
        }, { p.emojiStyle = it }, "emoji"))
        items.add(Segment("✋", "Teri rangi", listOf("✋", "✋🏻", "✋🏼", "✋🏽", "✋🏾", "✋🏿"), { p.defaultTone }, { true },
            { p.setAllTones(it) }, "emoji"))
        items.add(Toggle("💡", "Emoji takliflari", { p.emojiSuggest }, { p.emojiSuggest = it }, "suggest"))
        items.add(Toggle("💳", "Karta / telefon raqami", { p.numberFormat }, { p.numberFormat = it }, "suggest"))
        items.add(Toggle("✨", "Suyuq effektlar", { p.liquidEffects }, { p.liquidEffects = it }, "liquid"))
        items.add(Toggle("🔠", "Tugma baloni", { p.keyPopup }, { p.keyPopup = it }, "popup"))
        items.add(Toggle("🔢", "Raqamlar qatori", { p.numberRow }, { p.numberRow = it }, "size"))
        items.add(Stepper("📏", "Balandlik", { p.heightPercent }, { p.heightPercent = it }, 80, 140, 5, "%", "size"))
        if (KeyboardBackground.exists(context) && p.bgStamp != 0L) {
            items.add(Stepper("🌗", "Fon pardasi", { p.bgDim }, { p.bgDim = it }, 0, 80, 10, "%", "background"))
            items.add(Toggle("💧", "Fonni xiralashtirish", { p.bgBlur }, { p.bgBlur = it }, "background"))
        }
        items.add(Action("🖼️", "Fon rasmi", "Ilovada rasm tanlang", host::onOpenApp))

        items.add(Header("TOVUSH VA TEBRANISH"))
        items.add(Toggle("🔊", "Tugma ovozi", { p.sound }, { p.sound = it }, "sound"))
        items.add(Action("⌨️", "Ovoz turi", KeySynth.NAMES[p.soundPack.coerceIn(0, KeySynth.NAMES.size - 1)] + "  ·  bosing — keyingisi") {
            p.soundPack = (p.soundPack + 1) % KeySynth.NAMES.size
            if (!p.sound) p.sound = true
            host.onMenuChanged("sound")
            rebuild()
        })
        items.add(Stepper("🔉", "Ovoz balandligi", { p.soundVolume }, { p.soundVolume = it }, 10, 100, 10, "%", "sound"))
        items.add(Toggle("📳", "Tugma tebranishi", { p.vibrate }, { p.vibrate = it }, "vibrate"))
        items.add(Segment("💪", "Kuchi", listOf("Yengil", "Oʻrta", "Kuchli"), { p.vibrateStrength }, { true },
            { p.vibrateStrength = it }, "vibrate"))

        items.add(Header("YOZISH"))
        items.add(Segment("🎤", "Ovozli yozish", listOf("Klaviatura", "Google"), { p.voiceMode }, { true },
            { p.voiceMode = it }, "voice"))
        items.add(Toggle("💡", "Soʻz takliflari", { p.suggestions }, { p.suggestions = it }, "suggest"))
        items.add(Toggle("🧠", "Soʻzlarni oʻrganish", { p.learnWords }, { p.learnWords = it }, "suggest"))
        items.add(Toggle("🅰️", "Avtomatik bosh harf", { p.autoCap }, { p.autoCap = it }, "typing"))
        items.add(Toggle("⏺️", "Ikki boʻshliq = nuqta", { p.doubleSpacePeriod }, { p.doubleSpacePeriod = it }, "typing"))
        items.add(Toggle("🧮", "Kalkulyator (5+7= → 12)", { p.calculator }, { p.calculator = it }, "calc"))
        items.add(Segment("✏️", "Tutuq", listOf("oʻ gʻ", "o' g'"), { p.apostropheStyle }, { true },
            { p.apostropheStyle = it }, "layout"))

        items.add(Header("TILLAR"))
        for (l in Lang.values()) {
            items.add(Toggle(l.flag, l.title, { l in p.languages }, { on ->
                val list = p.languages.toMutableList()
                if (on) {
                    if (l !in list) list.add(l)
                } else if (list.size > 1) list.remove(l) else toast("Kamida bitta til qolishi kerak")
                p.languages = Lang.values().filter { it in list }
            }, "lang"))
        }

        items.add(Header("BOSHQA"))
        items.add(Action("🔄", "Yangilanish va shrift", "Ilova oynasida", host::onOpenApp))
        layoutItems()
        invalidate()
    }

    private fun toast(s: String) {
        try {
            Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private val swatchCell get() = dp(46f)

    private fun layoutItems() {
        var y = gap
        val w = width.toFloat()
        for (it in items) {
            val h = when (it) {
                is Header -> headerH
                is Swatches -> {
                    val cols = ((w - 2 * padX - dp(12f)) / swatchCell).toInt().coerceAtLeast(1)
                    val rows = (it.ids.size + cols - 1) / cols
                    val cw = (w - 2 * padX - dp(12f)) / cols
                    it.cells.clear()
                    for (i in it.ids.indices) {
                        val l = padX + dp(6f) + (i % cols) * cw
                        val t = y + dp(6f) + (i / cols) * swatchCell
                        it.cells.add(RectF(l, t, l + cw, t + swatchCell))
                    }
                    rows * swatchCell + dp(12f)
                }
                else -> rowH
            }
            it.rect.set(padX, y, w - padX, y + h)
            y += h + (if (it is Header) 0f else gap)
        }
        contentH = y + gap
        scroll.max = max(0f, contentH - height)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (preferredHeight > 0) preferredHeight else dp(216f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutItems()
    }

    private val onImages: () -> Unit = { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        EmojiImages.addListener(onImages)
    }

    override fun onDetachedFromWindow() {
        EmojiImages.removeListener(onImages)
        super.onDetachedFromWindow()
    }

    // ================= chizish =================

    private fun cy(p: Paint, y: Float) = y - (p.descent() + p.ascent()) / 2f

    override fun onDraw(c: Canvas) {
        val g = host.glass
        val animating = scroll.update()
        val off = -scroll.pos
        c.save()
        c.translate(0f, off)
        for (it in items) {
            val r = it.rect
            if (r.bottom + off < 0 || r.top + off > height) continue
            when (it) {
                is Header -> {
                    headerPaint.color = g.textSecondary
                    c.drawText(it.title, r.left + dp(10f), r.bottom - dp(9f), headerPaint)
                }
                else -> {
                    val pressed = if (it === pressedItem && !scroll.dragging) 1f else 0f
                    g.drawGlass(c, r, dp(14f), GlassTheme.Fill.CHAR, pressed)
                    drawRow(c, it, g)
                }
            }
        }
        c.restore()
        if (animating) postInvalidateOnAnimation()
    }

    private fun drawIcon(c: Canvas, icon: String, r: RectF) {
        val s = dp(26f)
        emojiPaint.textSize = s * 0.82f
        EmojiImages.draw(c, icon, r.left + dp(12f) + s / 2f, r.centerY(), s, emojiPaint, true)
    }

    private fun drawTitle(c: Canvas, title: String, sub: String?, r: RectF, maxW: Float, g: GlassTheme) {
        val x = r.left + dp(48f)
        titlePaint.color = g.text
        val t = TextUtils.ellipsize(title, titlePaint, maxW, TextUtils.TruncateAt.END).toString()
        if (sub == null) {
            c.drawText(t, x, cy(titlePaint, r.centerY()), titlePaint)
        } else {
            c.drawText(t, x, cy(titlePaint, r.centerY() - dp(8f)), titlePaint)
            subPaint.color = g.textSecondary
            c.drawText(sub, x, cy(subPaint, r.centerY() + dp(10f)), subPaint)
        }
    }

    /** Boshqaruv elementi egallaydigan joy (o'ng tomonda) */
    private fun controlRect(it: Item, out: RectF) {
        val r = it.rect
        when (it) {
            is Toggle -> out.set(r.right - dp(12f) - dp(50f), r.centerY() - dp(15f), r.right - dp(12f), r.centerY() + dp(15f))
            is Segment -> {
                val w = min(r.width() * 0.58f, dp(64f) * it.options.size)
                out.set(r.right - dp(7f) - w, r.top + dp(7f), r.right - dp(7f), r.bottom - dp(7f))
            }
            is Stepper -> out.set(r.right - dp(7f) - dp(132f), r.top + dp(7f), r.right - dp(7f), r.bottom - dp(7f))
            else -> out.set(r.right, r.top, r.right, r.bottom)
        }
    }

    private fun drawRow(c: Canvas, it: Item, g: GlassTheme) {
        val r = it.rect
        controlRect(it, tmp)
        val titleMax = tmp.left - (r.left + dp(48f)) - dp(8f)
        when (it) {
            is Toggle -> {
                drawIcon(c, it.icon, r)
                drawTitle(c, it.title, null, r, titleMax, g)
                drawSwitch(c, tmp, it.get(), g)
            }
            is Segment -> {
                drawIcon(c, it.icon, r)
                drawTitle(c, it.title, null, r, titleMax, g)
                drawSegments(c, tmp, it.options, it.get(), g)
            }
            is Stepper -> {
                drawIcon(c, it.icon, r)
                drawTitle(c, it.title, null, r, titleMax, g)
                val bw = tmp.height() * 1.15f
                tmp2.set(tmp.left, tmp.top, tmp.left + bw, tmp.bottom)
                g.drawGlass(c, tmp2, tmp2.height() / 2f, GlassTheme.Fill.FUNC, 0f, withShadow = false)
                segPaint.color = g.text
                segPaint.textSize = dp(20f)
                c.drawText("−", tmp2.centerX(), cy(segPaint, tmp2.centerY()), segPaint)
                tmp2.set(tmp.right - bw, tmp.top, tmp.right, tmp.bottom)
                g.drawGlass(c, tmp2, tmp2.height() / 2f, GlassTheme.Fill.FUNC, 0f, withShadow = false)
                c.drawText("+", tmp2.centerX(), cy(segPaint, tmp2.centerY()), segPaint)
                segPaint.textSize = dp(14f)
                c.drawText("${it.get()}${it.unit}", tmp.centerX(), cy(segPaint, tmp.centerY()), segPaint)
                segPaint.textSize = dp(12.5f)
            }
            is Swatches -> drawSwatches(c, it, g)
            is Action -> {
                drawIcon(c, it.icon, r)
                drawTitle(c, it.title, it.sub, r, r.width() - dp(80f), g)
                segPaint.color = g.textSecondary
                segPaint.textSize = dp(22f)
                c.drawText("›", r.right - dp(20f), cy(segPaint, r.centerY()), segPaint)
                segPaint.textSize = dp(12.5f)
            }
            is Header -> {}
        }
    }

    private val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun drawSwatches(c: Canvas, it: Swatches, g: GlassTheme) {
        val cur = host.prefs.themePreset
        val rad = min(dp(17f), swatchCell * 0.37f)
        for ((i, id) in it.ids.withIndex()) {
            val cell = it.cells.getOrNull(i) ?: continue
            val cx = cell.centerX()
            val cyy = cell.centerY()
            val preset = Themes.byId(id)
            swatchPaint.style = Paint.Style.FILL
            if (preset == null) {
                // standart: yarmi oq, yarmi qora
                tmp2.set(cx - rad, cyy - rad, cx + rad, cyy + rad)
                swatchPaint.shader = null
                swatchPaint.color = 0xFFF3F4F7.toInt()
                c.drawArc(tmp2, 90f, 180f, true, swatchPaint)
                swatchPaint.color = 0xFF000000.toInt()
                c.drawArc(tmp2, -90f, 180f, true, swatchPaint)
            } else {
                swatchPaint.shader = android.graphics.LinearGradient(cx - rad, cyy - rad, cx + rad * 0.4f, cyy + rad,
                    preset.bg, null, android.graphics.Shader.TileMode.CLAMP)
                c.drawCircle(cx, cyy, rad, swatchPaint)
                swatchPaint.shader = null
                // urg'u rangi — kichik nuqta
                swatchPaint.color = preset.accentBottom
                c.drawCircle(cx + rad * 0.45f, cyy + rad * 0.45f, rad * 0.28f, swatchPaint)
            }
            swatchPaint.style = Paint.Style.STROKE
            swatchPaint.strokeWidth = dp(1f)
            swatchPaint.color = g.divider
            c.drawCircle(cx, cyy, rad, swatchPaint)
            if (id == cur) {
                swatchPaint.strokeWidth = dp(2.4f)
                swatchPaint.color = g.accent
                c.drawCircle(cx, cyy, rad + dp(3.5f), swatchPaint)
            }
            swatchPaint.style = Paint.Style.FILL
        }
    }

    private fun drawSwitch(c: Canvas, r: RectF, on: Boolean, g: GlassTheme) {
        if (on) {
            g.drawGlass(c, r, r.height() / 2f, GlassTheme.Fill.ACCENT, 0f, withShadow = false)
        } else {
            g.fillRound(c, r, r.height() / 2f, g.divider)
        }
        val kr = r.height() / 2f - dp(2.5f)
        val kx = if (on) r.right - dp(2.5f) - kr else r.left + dp(2.5f) + kr
        knobPaint.color = g.shadow
        c.drawCircle(kx, r.centerY() + dp(1.2f), kr, knobPaint)
        knobPaint.color = 0xFFFFFFFF.toInt()
        c.drawCircle(kx, r.centerY(), kr, knobPaint)
    }

    private fun drawSegments(c: Canvas, r: RectF, options: List<String>, sel: Int, g: GlassTheme) {
        g.fillRound(c, r, dp(11f), g.divider)
        val w = r.width() / options.size
        options.forEachIndexed { i, o ->
            tmp2.set(r.left + i * w + dp(2f), r.top + dp(2f), r.left + (i + 1) * w - dp(2f), r.bottom - dp(2f))
            if (i == sel) g.drawGlass(c, tmp2, dp(9f), GlassTheme.Fill.ACCENT, 0f, withShadow = false)
            segPaint.color = if (i == sel) g.textAccent else g.text
            val t = TextUtils.ellipsize(o, segPaint, tmp2.width() - dp(4f), TextUtils.TruncateAt.END).toString()
            c.drawText(t, tmp2.centerX(), cy(segPaint, tmp2.centerY()), segPaint)
        }
    }

    // ================= bosish =================
    private var pressedItem: Item? = null
    private var lastTouchY = 0f

    private fun itemAt(x: Float, y: Float): Item? {
        val yy = y + scroll.pos
        return items.firstOrNull { it !is Header && it.rect.contains(x, yy) }
    }

    private fun activate(it: Item, x: Float) {
        when (it) {
            is Toggle -> {
                it.set(!it.get())
                host.onMenuChanged(it.what)
            }
            is Segment -> {
                controlRect(it, tmp)
                val i = if (x < tmp.left) (it.get() + 1) % it.options.size
                else ((x - tmp.left) / (tmp.width() / it.options.size)).toInt().coerceIn(0, it.options.size - 1)
                if (i != it.get() && it.canSelect(i)) {
                    it.set(i)
                    host.onMenuChanged(it.what)
                }
            }
            is Stepper -> {
                controlRect(it, tmp)
                val dir = when {
                    x < tmp.left + tmp.width() * 0.4f -> -1
                    x > tmp.right - tmp.width() * 0.4f -> 1
                    else -> 0
                }
                if (dir != 0) {
                    val v = (it.get() + dir * it.step).coerceIn(it.min, it.maxV)
                    if (v != it.get()) {
                        it.set(v)
                        host.onMenuChanged(it.what)
                    }
                }
            }
            is Action -> it.run()
            is Swatches -> {
                val yy = lastTouchY + scroll.pos
                val i = it.cells.indexOfFirst { cell -> cell.contains(x, yy) }
                val id = it.ids.getOrNull(i)
                val festiveOn = Festive.active(host.prefs.festiveMode) != null
                if (id != null && (id != host.prefs.themePreset || festiveOn)) {
                    host.prefs.themePreset = id
                    // bayram mavzusi ustidan tanlansa — bayram mavzusi o'chadi (aks holda tanlov ko'rinmasdi)
                    if (festiveOn) {
                        host.prefs.festiveMode = 1
                        toast("Bayram mavzusi oʻchirildi")
                    }
                    host.onMenuChanged("theme")
                    rebuild()
                }
            }
            is Header -> {}
        }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroll.onTouch(e)
                pressedItem = if (scroll.stoppedFling) null else itemAt(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                scroll.onTouch(e)
                if (scroll.dragging && pressedItem != null) {
                    pressedItem = null
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                lastTouchY = e.y
                val wasDrag = scroll.dragging
                scroll.onTouch(e)
                val p = pressedItem
                pressedItem = null
                if (!wasDrag && p != null && p === itemAt(e.x, e.y)) {
                    host.onMenuFeedback()
                    activate(p, e.x)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                scroll.onTouch(e)
                pressedItem = null
                invalidate()
            }
        }
        return true
    }
}
