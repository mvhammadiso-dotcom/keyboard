package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Kaomoji paneli: tepada bo'limlar (surib ko'riladi), o'rtada 3 ustunli ro'yxat,
 * pastda ABC / emoji / o'chirish. Ochish: emoji panelidagi "ツ" tugmasi.
 */
class KaomojiPanelView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        val prefs: Prefs
        fun onKaomoji(text: String)
        fun onKaomojiBackspace()
        fun onKaomojiAbc()
        fun onKaomojiEmoji()
        fun onKaomojiFeedback()
        fun abcLabel(): String
    }

    private class Category(val title: String, val items: List<String>)

    companion object {
        private val CATEGORIES = listOf(
            Category("Xursand", listOf(
                "(◕‿◕)", "(＾▽＾)", "(≧◡≦)", "ヽ(•‿•)ノ", "(ᵔᴥᵔ)", "٩(◕‿◕)۶", "(✿◠‿◠)", "(￣▽￣)",
                "＼(^o^)／", "(•‿•)", "(^_^)", "(*^▽^*)", "(o^▽^o)", "ᕕ( ᐛ )ᕗ", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(☆▽☆)",
                "ʘ‿ʘ", "(⌒‿⌒)", "(｡◕‿◕｡)", "(◠‿◠)", "＼(★^∀^★)／", "(ﾉ´ヮ`)ﾉ*: ･ﾟ", "(๑˃ᴗ˂)ﻭ", "(っ＾▿＾)",
            )),
            Category("Sevgi", listOf(
                "(♥ω♥*)", "(｡♥‿♥｡)", "(づ｡◕‿‿◕｡)づ", "(´｡• ᵕ •｡`) ♡", "(*˘︶˘*).｡.:*♡", "(っ˘з(˘⌣˘ ) ♡",
                "( ˘ ³˘)♥", "(◍•ᴗ•◍)❤", "(灬º‿º灬)♡", "❤(ɔˆз(ˆ⌣ˆc)", "♡〜٩( ˃▿˂ )۶〜♡", "(´ ε ` )♡",
                "(￣ε￣＠)", "(ღ˘⌣˘ღ)", "♡( ◡‿◡ )", "(⺣◡⺣)♡*", "(´,,•ω•,,)♡", "(*♡∀♡)",
            )),
            Category("Gʻamgin", listOf(
                "(╥﹏╥)", "(ಥ﹏ಥ)", "(T_T)", "(；︵；)", "(っ˘̩╭╮˘̩)っ", "(´；ω；`)", "(╯︵╰,)", "( ╥ω╥ )",
                "(ノ_<。)", "(｡•́︿•̀｡)", "ಥ_ಥ", "(ー_ー゛)", "(｡ŏ﹏ŏ)", "(個_個)", "(;´д｀)", "o(TヘTo)",
            )),
            Category("Jahl", listOf(
                "(╬ Ò﹏Ó)", "(ノಠ益ಠ)ノ彡┻━┻", "(╯°□°）╯︵ ┻━┻", "(¬_¬)", "ಠ_ಠ", "(｀Д´)", "(≖_≖ )",
                "ヽ(`⌒´メ)ノ", "(눈_눈)", "(҂ `з´ )", "(ò_óˇ)", "٩(╬ʘ益ʘ╬)۶", "(ᗒᗣᗕ)՞", "(#`皿´)",
            )),
            Category("Hayron", listOf(
                "(⊙_⊙)", "(°ロ°)", "Σ(°△°|||)", "(O_O)", "(⊙ˍ⊙)", "¯\\_(ツ)_/¯", "┐(￣ヘ￣)┌", "(・・?",
                "( ͡° ͜ʖ ͡°)", "(¬‿¬)", "(；￣Д￣)", "(°o°)", "(・_・ヾ", "(＠_＠;)", "ლ(ಠ_ಠლ)", "(◎_◎;)",
            )),
            Category("Hayvonlar", listOf(
                "ʕ•ᴥ•ʔ", "(=^･ω･^=)", "ฅ^•ﻌ•^ฅ", "(U・ᴥ・U)", "ʕ ꈍᴥꈍʔ", "(•ㅅ•)", "~(=^‥^)ノ", "(・θ・)",
                "くコ:彡", "><((((º>", "/ᐠ｡ꞈ｡ᐟ\\", "(•ө•)♡", "ʕっ•ᴥ•ʔっ", "(=①ω①=)", "∪･ω･∪", "Ƹ̵̡Ӝ̵̨̄Ʒ",
            )),
            Category("Harakat", listOf(
                "(ง •̀_•́)ง", "ᕦ(ò_óˇ)ᕤ", "(☞ﾟヮﾟ)☞", "☜(ﾟヮﾟ☜)", "( ˘▽˘)っ♨", "( ・_・)ノ⌒●", "┬─┬ノ( º _ ºノ)",
                "(⌐■_■)", "( •_•)>⌐■-■", "(｡◕‿◕｡)━☆ﾟ.*･｡ﾟ", "♪～(￣ε￣)", "(～￣▽￣)～", "ヾ(⌐■_■)ノ♪", "(っ•﹏•)っ ✴",
                "(￣o￣) zzZZ", "(－_－) zzZ", "(∪｡∪)｡｡｡zzZ", "(*￣▽￣)b",
            )),
            Category("Belgilar", listOf(
                "★彡", "☆*:.｡.o(≧▽≦)o.｡.:*☆", "✧･ﾟ: *✧･ﾟ:*", "♡♡♡", "→_→", "←_←", "♪♫", "✿✿✿",
                "【 】", "『 』", "「 」", "〖 〗", "•°•°•", "━━━━━", "✦ ✧ ✦", "∞",
            )),
        )
        private const val RECENT = "Soʻnggi"
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var preferredHeight = 0

    private var categories: List<Category> = CATEGORIES
    private var selected = 0
    private val tabScroll = DragScroller(context, this, true)
    private val gridScroll = DragScroller(context, this, false)

    private val tabRect = RectF()
    private val gridRect = RectF()
    private val barRect = RectF()
    private val tabRects = ArrayList<RectF>()
    private val cellRects = ArrayList<RectF>()
    private val barAbc = RectF()
    private val barEmoji = RectF()
    private val barDel = RectF()

    private val tabPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(13.5f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.7f) }
    private val tmp = RectF()

    fun rebuild() {
        val recents = host.prefs.recentKaomoji
        categories = if (recents.isNotEmpty()) listOf(Category(RECENT, recents)) + CATEGORIES else CATEGORIES
        if (selected >= categories.size) selected = 0
        layoutAll()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (preferredHeight > 0) preferredHeight else dp(260f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutAll()
    }

    private fun layoutAll() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val tabH = dp(44f)
        val barH = dp(44f)
        tabRect.set(0f, 0f, w, tabH)
        barRect.set(0f, h - barH, w, h)
        gridRect.set(0f, tabH, w, h - barH)

        // bo'limlar qatori
        tabRects.clear()
        var x = dp(8f)
        for (cat in categories) {
            val tw = tabPaint.measureText(cat.title) + dp(26f)
            tabRects.add(RectF(x, dp(7f), x + tw, tabH - dp(5f)))
            x += tw + dp(6f)
        }
        tabScroll.max = x + dp(2f) - w

        // ro'yxat
        cellRects.clear()
        val items = categories[selected].items
        val cols = if (w < dp(300f)) 2 else 3
        val pad = dp(6f)
        val gap = dp(6f)
        val cw = (w - 2 * pad - (cols - 1) * gap) / cols
        val ch = dp(44f)
        for (i in items.indices) {
            val r = i / cols
            val c = i % cols
            val l = pad + c * (cw + gap)
            val t = gridRect.top + dp(4f) + r * (ch + gap)
            cellRects.add(RectF(l, t, l + cw, t + ch))
        }
        val rows = ceil(items.size / cols.toFloat()).toInt()
        gridScroll.max = max(0f, dp(4f) + rows * (ch + gap) + dp(4f) - gridRect.height())

        val side = dp(56f)
        barAbc.set(dp(4f), barRect.top, dp(4f) + side, barRect.bottom)
        barEmoji.set(barAbc.right + dp(4f), barRect.top, barAbc.right + dp(4f) + side, barRect.bottom)
        barDel.set(w - dp(4f) - side, barRect.top, w - dp(4f), barRect.bottom)
    }

    private fun cy(p: Paint, y: Float) = y - (p.descent() + p.ascent()) / 2f

    override fun onDraw(c: Canvas) {
        val g = host.glass
        var animating = tabScroll.update()
        if (gridScroll.update()) animating = true

        // bo'limlar
        c.save()
        c.clipRect(tabRect)
        c.translate(-tabScroll.pos, 0f)
        categories.forEachIndexed { i, cat ->
            val r = tabRects.getOrNull(i) ?: return@forEachIndexed
            if (i == selected) {
                g.drawGlass(c, r, r.height() / 2f, GlassTheme.Fill.ACCENT, 0f, withShadow = false)
                tabPaint.color = g.textAccent
            } else {
                g.drawGlass(c, r, r.height() / 2f, GlassTheme.Fill.PILL, 0f, withShadow = false)
                tabPaint.color = g.text
            }
            c.drawText(cat.title, r.centerX(), cy(tabPaint, r.centerY()), tabPaint)
        }
        c.restore()

        // ro'yxat
        val items = categories[selected].items
        c.save()
        c.clipRect(gridRect)
        c.translate(0f, -gridScroll.pos)
        for (i in items.indices) {
            val r = cellRects.getOrNull(i) ?: continue
            if (r.bottom - gridScroll.pos < gridRect.top || r.top - gridScroll.pos > gridRect.bottom) continue
            g.drawGlass(c, r, dp(12f), GlassTheme.Fill.CHAR, if (i == pressedCell && !gridScroll.dragging) 1f else 0f)
            val t = items[i]
            cellPaint.color = g.text
            cellPaint.textSize = dp(15f)
            val maxW = r.width() - dp(10f)
            val tw = cellPaint.measureText(t)
            if (tw > maxW) cellPaint.textSize = max(dp(9f), dp(15f) * maxW / tw)
            c.drawText(t, r.centerX(), cy(cellPaint, r.centerY()), cellPaint)
        }
        c.restore()

        // pastki qator
        tabPaint.color = g.text
        tabPaint.textSize = dp(15f)
        c.drawText(host.abcLabel(), barAbc.centerX(), cy(tabPaint, barAbc.centerY()), tabPaint)
        tabPaint.textSize = dp(13.5f)
        iconPaint.color = g.icon
        Icons.smiley(c, barEmoji.centerX(), barEmoji.centerY(), dp(21f), iconPaint)
        Icons.backspace(c, barDel.centerX(), barDel.centerY(), dp(22f), iconPaint)
        val hint = "Kaomoji"
        tabPaint.color = g.textSecondary
        c.drawText(hint, (barEmoji.right + barDel.left) / 2f, cy(tabPaint, barRect.centerY()), tabPaint)

        if (animating) postInvalidateOnAnimation()
    }

    // ================= bosish =================
    private enum class Zone { NONE, TABS, GRID, BAR }

    private var zone = Zone.NONE
    private var pressedCell = -1
    private var pressedTab = -1
    private var barDown: RectF? = null
    private var delRepeats = 0
    private val deleteRepeat = object : Runnable {
        override fun run() {
            delRepeats++
            host.onKaomojiBackspace()
            postDelayed(this, if (delRepeats > 10) 40L else 80L)
        }
    }

    private fun cellAt(x: Float, y: Float): Int {
        val yy = y + gridScroll.pos
        return cellRects.indexOfFirst { it.contains(x, yy) }
    }

    private fun tabAt(x: Float, y: Float): Int {
        val xx = x + tabScroll.pos
        return tabRects.indexOfFirst { it.contains(xx, y) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                zone = when {
                    y < gridRect.top -> Zone.TABS
                    y >= barRect.top -> Zone.BAR
                    else -> Zone.GRID
                }
                when (zone) {
                    Zone.TABS -> {
                        tabScroll.onTouch(e)
                        pressedTab = if (tabScroll.stoppedFling) -1 else tabAt(x, y)
                    }
                    Zone.GRID -> {
                        gridScroll.onTouch(e)
                        pressedCell = if (gridScroll.stoppedFling) -1 else cellAt(x, y)
                    }
                    Zone.BAR -> {
                        barDown = listOf(barAbc, barEmoji, barDel).firstOrNull { it.contains(x, y) }
                        if (barDown != null) host.onKaomojiFeedback()
                        if (barDown === barDel) {
                            delRepeats = 0
                            host.onKaomojiBackspace()
                            postDelayed(deleteRepeat, 420L)
                        }
                    }
                    Zone.NONE -> {}
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                when (zone) {
                    Zone.TABS -> {
                        tabScroll.onTouch(e)
                        if (tabScroll.dragging) pressedTab = -1
                        invalidate()
                    }
                    Zone.GRID -> {
                        gridScroll.onTouch(e)
                        if (gridScroll.dragging && pressedCell >= 0) {
                            pressedCell = -1
                            invalidate()
                        }
                    }
                    else -> {}
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(deleteRepeat)
                when (zone) {
                    Zone.TABS -> {
                        val wasDrag = tabScroll.dragging
                        tabScroll.onTouch(e)
                        val t = pressedTab
                        if (!wasDrag && t >= 0 && t == tabAt(x, y) && t != selected) {
                            host.onKaomojiFeedback()
                            selected = t
                            gridScroll.scrollTo(0f, false)
                            layoutAll()
                        }
                    }
                    Zone.GRID -> {
                        val wasDrag = gridScroll.dragging
                        gridScroll.onTouch(e)
                        val i = pressedCell
                        val items = categories[selected].items
                        if (!wasDrag && i >= 0 && i == cellAt(x, y) && i < items.size) {
                            host.onKaomojiFeedback()
                            host.onKaomoji(items[i])
                        }
                    }
                    Zone.BAR -> {
                        val b = barDown
                        if (b != null && b.contains(x, y)) {
                            when (b) {
                                barAbc -> host.onKaomojiAbc()
                                barEmoji -> host.onKaomojiEmoji()
                            }
                        }
                    }
                    Zone.NONE -> {}
                }
                pressedCell = -1
                pressedTab = -1
                barDown = null
                zone = Zone.NONE
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(deleteRepeat)
                tabScroll.onTouch(e)
                gridScroll.onTouch(e)
                pressedCell = -1
                pressedTab = -1
                barDown = null
                zone = Zone.NONE
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(deleteRepeat)
        super.onDetachedFromWindow()
    }
}
