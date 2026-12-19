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
import kotlin.math.min

/**
 * Matn tahrirlash paneli: kursorni surish, belgilash, hammasini belgilash, nusxa olish,
 * kesish, qo'yish, orqaga qaytarish (undo/redo) va o'chirish. Strelkalar va ⌫ bosib turilsa takrorlanadi.
 */
class EditPanelView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        /** Belgilash rejimi yoqiq — strelkalar matnni belgilaydi */
        val editSelecting: Boolean
        fun onEditAction(action: Int)
        fun onEditFeedback()
    }

    companion object {
        const val LEFT = 1
        const val RIGHT = 2
        const val UP = 3
        const val DOWN = 4
        const val LINE_START = 5
        const val LINE_END = 6
        const val DOC_START = 7
        const val DOC_END = 8
        const val SELECT = 9
        const val SELECT_ALL = 10
        const val COPY = 11
        const val CUT = 12
        const val PASTE = 13
        const val UNDO = 14
        const val REDO = 15
        const val BACKSPACE = 16

        private val REPEATABLE = setOf(LEFT, RIGHT, UP, DOWN, BACKSPACE, UNDO, REDO)
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var preferredHeight = 0

    private class Btn(val action: Int, val caption: String?) {
        val rect = RectF()
    }

    private val buttons = listOf(
        Btn(LINE_START, "Qator boshi"), Btn(UP, null), Btn(LINE_END, "Qator oxiri"),
        Btn(LEFT, null), Btn(SELECT, "Belgilash"), Btn(RIGHT, null),
        Btn(DOC_START, "Matn boshi"), Btn(DOWN, null), Btn(DOC_END, "Matn oxiri"),
        Btn(UNDO, "Bekor"), Btn(REDO, "Qaytarish"), Btn(BACKSPACE, null),
        // o'ng ustun
        Btn(SELECT_ALL, "Hammasi"), Btn(COPY, "Nusxa"), Btn(CUT, "Kesish"), Btn(PASTE, "Qoʻyish"),
    )

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.8f) }
    private val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val sidePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(14.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private var pressed: Btn? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (preferredHeight > 0) preferredHeight else dp(216f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutButtons()
    }

    private fun layoutButtons() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val pad = dp(5f)
        val gap = dp(6f)
        val top = dp(4f)
        val bottom = h - dp(4f)
        val leftW = (w - 2 * pad) * 0.66f
        val colW = (leftW - 2 * gap) / 3f
        val rowH = (bottom - top - 3 * gap) / 4f
        for (i in 0 until 12) {
            val r = i / 3
            val c = i % 3
            val l = pad + c * (colW + gap)
            val t = top + r * (rowH + gap)
            buttons[i].rect.set(l, t, l + colW, t + rowH)
        }
        val sideL = pad + leftW + gap
        val sideR = w - pad
        for (i in 0 until 4) {
            val t = top + i * (rowH + gap)
            buttons[12 + i].rect.set(sideL, t, sideR, t + rowH)
        }
    }

    private fun cy(p: Paint, y: Float) = y - (p.descent() + p.ascent()) / 2f

    override fun onDraw(c: Canvas) {
        val g = host.glass
        val radius = dp(12f)
        for (b in buttons) {
            val r = b.rect
            val selectOn = b.action == SELECT && host.editSelecting
            val fill = when {
                selectOn -> GlassTheme.Fill.ACCENT
                b.action in intArrayOf(LEFT, RIGHT, UP, DOWN) -> GlassTheme.Fill.CHAR
                else -> GlassTheme.Fill.FUNC
            }
            g.drawGlass(c, r, radius, fill, if (b === pressed) 1f else 0f)
            val color = if (selectOn) g.textAccent else g.icon
            iconPaint.color = color
            if (b.action in intArrayOf(SELECT_ALL, COPY, CUT, PASTE)) {
                // o'ng ustun: ikonka + yozuv yonma-yon
                val s = min(dp(20f), r.height() * 0.42f)
                sidePaint.color = g.text
                val label = b.caption ?: ""
                val tw = min(sidePaint.measureText(label), r.width() - s - dp(22f))
                val total = s + dp(8f) + tw
                val x0 = r.centerX() - total / 2f
                drawIcon(c, b.action, x0 + s / 2f, r.centerY(), s)
                val t = TextUtils.ellipsize(label, sidePaint, r.width() - s - dp(22f), TextUtils.TruncateAt.END).toString()
                c.drawText(t, x0 + s + dp(8f), cy(sidePaint, r.centerY()), sidePaint)
                continue
            }
            val s = min(dp(22f), r.height() * 0.4f)
            val cap = b.caption
            if (cap != null && r.height() > dp(40f)) {
                val iy = r.centerY() - dp(7f)
                drawIcon(c, b.action, r.centerX(), iy, s * 0.92f)
                captionPaint.color = if (selectOn) g.textAccent else g.textSecondary
                val t = TextUtils.ellipsize(cap, captionPaint, r.width() - dp(6f), TextUtils.TruncateAt.END).toString()
                c.drawText(t, r.centerX(), cy(captionPaint, r.centerY() + dp(12f)), captionPaint)
            } else {
                drawIcon(c, b.action, r.centerX(), r.centerY(), s)
            }
        }
    }

    private fun drawIcon(c: Canvas, action: Int, cx: Float, cy: Float, s: Float) {
        val p = iconPaint
        when (action) {
            LEFT -> {
                c.save(); c.rotate(180f, cx, cy); Icons.arrowRight(c, cx, cy, s, p); c.restore()
            }
            RIGHT -> Icons.arrowRight(c, cx, cy, s, p)
            UP -> Icons.arrowUp(c, cx, cy, s, p)
            DOWN -> {
                c.save(); c.rotate(180f, cx, cy); Icons.arrowUp(c, cx, cy, s, p); c.restore()
            }
            LINE_START -> Icons.arrowToBar(c, cx, cy, s, p, -1)
            LINE_END -> Icons.arrowToBar(c, cx, cy, s, p, 1)
            DOC_START -> {
                c.save(); c.rotate(-90f, cx, cy); Icons.arrowToBar(c, cx, cy, s, p, 1); c.restore()
            }
            DOC_END -> {
                c.save(); c.rotate(90f, cx, cy); Icons.arrowToBar(c, cx, cy, s, p, 1); c.restore()
            }
            SELECT -> Icons.textCursor(c, cx, cy, s, p)
            SELECT_ALL -> Icons.selectAll(c, cx, cy, s, p)
            COPY -> Icons.copy(c, cx, cy, s, p)
            CUT -> Icons.cut(c, cx, cy, s, p)
            PASTE -> Icons.paste(c, cx, cy, s, p)
            UNDO -> Icons.undo(c, cx, cy, s, p)
            REDO -> Icons.undo(c, cx, cy, s, p, mirror = true)
            BACKSPACE -> Icons.backspace(c, cx, cy, s, p)
        }
    }

    // ================= bosish (bosib turilsa — takrorlanadi) =================
    private var repeats = 0
    private val repeater = object : Runnable {
        override fun run() {
            val b = pressed ?: return
            repeats++
            host.onEditAction(b.action)
            if (repeats % 3 == 0) host.onEditFeedback()
            postDelayed(this, if (repeats > 12) 35L else 70L)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val b = buttons.firstOrNull { it.rect.contains(e.x, e.y) }
                pressed = b
                if (b != null) {
                    host.onEditFeedback()
                    if (b.action in REPEATABLE) {
                        repeats = 0
                        host.onEditAction(b.action)
                        postDelayed(repeater, 420L)
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val b = pressed
                if (b != null && !b.rect.contains(e.x, e.y)) {
                    removeCallbacks(repeater)
                    pressed = null
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(repeater)
                val b = pressed
                pressed = null
                if (b != null && b.action !in REPEATABLE && b.rect.contains(e.x, e.y)) host.onEditAction(b.action)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(repeater)
                pressed = null
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(repeater)
        super.onDetachedFromWindow()
    }
}
