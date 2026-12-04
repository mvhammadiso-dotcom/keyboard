package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Tarjimon rejimi: yuqorida til tanlash (qaysi tildan → qaysi tilga), ostida yozilayotgan matn.
 * Tarjima matn maydoniga darhol tushadi (yozish davomida yangilanib boradi).
 * Til tugmasi bosilsa — klaviatura o'rnida tillar ro'yxati ochiladi.
 */
class TranslateView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        val prefs: Prefs
        fun onTranslateClose()
        fun onTranslateLangChanged()
        fun onTranslatePicking(picking: Boolean)
        fun onTranslateClear()
        fun onTranslateFeedback()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    /** Tillar ro'yxati uchun joy (klaviatura balandligi) */
    var pickAreaHeight = 0
        set(v) {
            if (field != v) {
                field = v
                if (picking != 0) requestLayout()
            }
        }

    var text: String = ""
        private set
    var status: String? = null
        set(v) {
            field = v
            invalidate()
        }
    var busy = false
        set(v) {
            field = v
            invalidate()
        }

    /** 0 — yo'q, 1 — "qaysi tildan", 2 — "qaysi tilga" */
    private var picking = 0
    private val scroll = DragScroller(context, this, false)

    private val backRect = RectF()
    private val fromRect = RectF()
    private val swapRect = RectF()
    private val toRect = RectF()
    private val pillRect = RectF()
    private val clearRect = RectF()
    private val gridRect = RectF()
    private val tmp = RectF()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(16f) }
    private val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(12f) }
    private val chipPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(14.5f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.7f) }

    private val headerH get() = dp(46f)
    private val normalH get() = dp(96f)
    private val cellH get() = dp(46f)
    private val cols = 3

    private fun options(): List<String> {
        val all = Translator.languages.map { it.code }
        return if (picking == 1) listOf(Translator.AUTO) + all else all
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = if (picking != 0) headerH + pickAreaHeight else normalH
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h.toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutRects()
    }

    private fun layoutRects() {
        val w = width.toFloat()
        val cy = headerH / 2f
        backRect.set(0f, 0f, dp(46f), headerH)
        val chipW = min(dp(118f), (w - dp(46f) - dp(40f) - dp(70f)) / 2f)
        fromRect.set(backRect.right + dp(4f), cy - dp(16f), backRect.right + dp(4f) + chipW, cy + dp(16f))
        swapRect.set(fromRect.right, 0f, fromRect.right + dp(40f), headerH)
        toRect.set(swapRect.right, fromRect.top, swapRect.right + chipW, fromRect.bottom)
        pillRect.set(dp(8f), dp(50f), w - dp(8f), dp(90f))
        clearRect.set(pillRect.right - dp(40f), pillRect.top, pillRect.right, pillRect.bottom)
        gridRect.set(0f, headerH, w, height.toFloat())
        val rows = ceil(options().size / cols.toFloat()).toInt()
        scroll.max = rows * cellH + dp(8f) - gridRect.height()
    }

    fun setText(t: String) {
        text = t
        invalidate()
    }

    fun closePicker(): Boolean {
        if (picking == 0) return false
        picking = 0
        host.onTranslatePicking(false)
        requestLayout()
        invalidate()
        return true
    }

    private fun openPicker(which: Int) {
        picking = which
        scroll.reset()
        layoutRects()
        host.onTranslatePicking(true)
        requestLayout()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val g = host.glass
        val p = host.prefs
        strokePaint.color = g.icon
        val cy = headerH / 2f
        Icons.chevronLeft(c, backRect.centerX(), cy, dp(20f), strokePaint)

        if (picking != 0) {
            chipPaint.color = g.text
            chipPaint.textAlign = Paint.Align.LEFT
            val title = if (picking == 1) "Qaysi tildan" else "Qaysi tilga tarjima"
            c.drawText(title, backRect.right + dp(4f), cy - (chipPaint.descent() + chipPaint.ascent()) / 2f, chipPaint)
            chipPaint.textAlign = Paint.Align.CENTER
            drawGrid(c, g, if (picking == 1) p.translateFrom else p.translateTo)
            return
        }

        // til tugmalari: [Avto] ⇄ [EN]
        drawChip(c, g, fromRect, Translator.shortOf(p.translateFrom), pressed == 2)
        drawChip(c, g, toRect, Translator.shortOf(p.translateTo), pressed == 4, accent = true)
        if (pressed == 3) {
            tmp.set(swapRect.centerX() - dp(16f), cy - dp(16f), swapRect.centerX() + dp(16f), cy + dp(16f))
            g.drawGlass(c, tmp, dp(16f), GlassTheme.Fill.PILL, 0f, withShadow = false)
        }
        strokePaint.color = if (p.translateFrom == Translator.AUTO) g.textSecondary else g.icon
        Icons.arrowRight(c, swapRect.centerX(), cy - dp(4f), dp(14f), strokePaint)
        c.save()
        c.rotate(180f, swapRect.centerX(), cy + dp(4f))
        Icons.arrowRight(c, swapRect.centerX(), cy + dp(4f), dp(14f), strokePaint)
        c.restore()

        // holat (o'ng tomonda)
        val st = when {
            busy -> "Tarjima…"
            status != null -> status
            else -> null
        }
        if (st != null) {
            smallPaint.color = g.textSecondary
            smallPaint.textAlign = Paint.Align.RIGHT
            val maxW = width - toRect.right - dp(14f)
            if (maxW > dp(20f)) {
                val s = TextUtils.ellipsize(st, smallPaint, maxW, TextUtils.TruncateAt.END).toString()
                c.drawText(s, width - dp(10f), cy - (smallPaint.descent() + smallPaint.ascent()) / 2f, smallPaint)
            }
            smallPaint.textAlign = Paint.Align.LEFT
        }

        // yozilayotgan matn
        g.drawGlass(c, pillRect, dp(14f), GlassTheme.Fill.PILL, 0f, withShadow = false)
        val tx = pillRect.left + dp(14f)
        val baseY = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        val maxW = clearRect.left - tx
        if (text.isEmpty()) {
            textPaint.color = g.textSecondary
            val hint = "Yozing — tarjima maydonga tushadi"
            c.drawText(TextUtils.ellipsize(hint, textPaint, maxW, TextUtils.TruncateAt.END).toString(), tx, baseY, textPaint)
        } else {
            textPaint.color = g.text
            val shown = TextUtils.ellipsize(text, textPaint, maxW, TextUtils.TruncateAt.START).toString()
            c.drawText(shown, tx, baseY, textPaint)
            strokePaint.color = g.textSecondary
            Icons.close(c, clearRect.centerX(), clearRect.centerY(), dp(14f), strokePaint)
        }
        if ((SystemClock.uptimeMillis() / 530) % 2 == 0L) {
            val cw = if (text.isEmpty()) 0f else min(maxW, textPaint.measureText(text))
            tmp.set(tx + cw + dp(1f), pillRect.top + dp(10f), tx + cw + dp(3f), pillRect.bottom - dp(10f))
            g.fillRound(c, tmp, dp(1f), g.accent)
        }
        postInvalidateDelayed(530L)
    }

    private fun drawChip(c: Canvas, g: GlassTheme, r: RectF, label: String, isPressed: Boolean, accent: Boolean = false) {
        g.drawGlass(c, r, r.height() / 2f, if (accent) GlassTheme.Fill.ACCENT else GlassTheme.Fill.CHAR, if (isPressed) 1f else 0f, withShadow = false)
        chipPaint.color = if (accent) g.textAccent else g.text
        chipPaint.textAlign = Paint.Align.CENTER
        val cx = r.centerX() - dp(6f)
        c.drawText(label, cx, r.centerY() - (chipPaint.descent() + chipPaint.ascent()) / 2f, chipPaint)
        strokePaint.color = chipPaint.color
        Icons.chevronDown(c, r.right - dp(16f), r.centerY() + dp(1f), dp(10f), strokePaint)
    }

    private fun drawGrid(c: Canvas, g: GlassTheme, selected: String) {
        val animating = scroll.update()
        val opts = options()
        val cw = width / cols.toFloat()
        c.save()
        c.clipRect(gridRect)
        val off = gridRect.top - scroll.pos + dp(4f)
        for ((i, code) in opts.withIndex()) {
            val col = i % cols
            val row = i / cols
            val top = off + row * cellH
            if (top + cellH < gridRect.top || top > gridRect.bottom) continue
            tmp.set(col * cw + dp(4f), top + dp(3f), (col + 1) * cw - dp(4f), top + cellH - dp(3f))
            val sel = code == selected
            g.drawGlass(c, tmp, dp(10f), if (sel) GlassTheme.Fill.ACCENT else GlassTheme.Fill.CHAR,
                if (i == pressedIndex && !scroll.dragging) 1f else 0f)
            chipPaint.color = if (sel) g.textAccent else g.text
            val name = TextUtils.ellipsize(Translator.nameOf(code), chipPaint, tmp.width() - dp(10f), TextUtils.TruncateAt.END).toString()
            c.drawText(name, tmp.centerX(), tmp.centerY() - (chipPaint.descent() + chipPaint.ascent()) / 2f, chipPaint)
        }
        c.restore()
        if (animating) postInvalidateOnAnimation()
    }

    // ================= bosishlar =================

    /** 1 orqaga, 2 dan, 3 almashtirish, 4 ga, 5 tozalash, 6 ro'yxat */
    private var pressed = 0
    private var pressedIndex = -1

    private fun zoneAt(x: Float, y: Float): Int = when {
        backRect.contains(x, y) -> 1
        picking != 0 && gridRect.contains(x, y) -> 6
        picking != 0 -> 0
        fromRect.contains(x, y) -> 2
        swapRect.contains(x, y) -> 3
        toRect.contains(x, y) -> 4
        text.isNotEmpty() && clearRect.contains(x, y) -> 5
        else -> 0
    }

    private fun indexAt(x: Float, y: Float): Int {
        val cw = width / cols.toFloat()
        val row = ((y - gridRect.top + scroll.pos - dp(4f)) / cellH).toInt()
        val col = (x / cw).toInt().coerceIn(0, cols - 1)
        val i = row * cols + col
        return if (row >= 0 && i in options().indices) i else -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = zoneAt(e.x, e.y)
                if (pressed == 6) {
                    scroll.onTouch(e)
                    pressedIndex = if (!scroll.stoppedFling) indexAt(e.x, e.y) else -1
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (pressed == 6) {
                scroll.onTouch(e)
                if (scroll.dragging) pressedIndex = -1
            }
            MotionEvent.ACTION_UP -> {
                val z = pressed
                val inside = z != 0 && zoneAt(e.x, e.y) == z
                if (z == 6) {
                    val wasDrag = scroll.dragging
                    scroll.onTouch(e)
                    val i = pressedIndex
                    if (!wasDrag && i >= 0) pick(options()[i])
                } else if (inside) {
                    host.onTranslateFeedback()
                    when (z) {
                        1 -> if (!closePicker()) host.onTranslateClose()
                        2 -> openPicker(1)
                        4 -> openPicker(2)
                        3 -> swap()
                        5 -> host.onTranslateClear()
                    }
                }
                pressed = 0
                pressedIndex = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pressed == 6) scroll.onTouch(e)
                pressed = 0
                pressedIndex = -1
                invalidate()
            }
        }
        return true
    }

    private fun pick(code: String) {
        host.onTranslateFeedback()
        val p = host.prefs
        if (picking == 1) {
            if (code == p.translateTo && p.translateFrom != Translator.AUTO) p.translateTo = p.translateFrom
            p.translateFrom = code
        } else {
            if (code == p.translateFrom) p.translateFrom = if (p.translateTo == code) Translator.AUTO else p.translateTo
            p.translateTo = code
        }
        closePicker()
        host.onTranslateLangChanged()
    }

    private fun swap() {
        val p = host.prefs
        if (p.translateFrom == Translator.AUTO) {
            status = "Avval tilni tanlang"
            return
        }
        val f = p.translateFrom
        p.translateFrom = p.translateTo
        p.translateTo = f
        host.onTranslateLangChanged()
    }
}
