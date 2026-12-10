package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View

/**
 * Bufer (clipboard) tarixi.
 * Bosish — joylash. Bosib turish (yoki o'ngdagi ⋯) — amallar: qadash, tahrirlash, o'chirish.
 * Qadalganlar ro'yxat boshida turadi va "tozalash"da o'chmaydi.
 */
class ClipboardPanelView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        fun clipEntries(): List<MrosKeyboardService.Clip>
        fun onClipPaste(text: String)
        fun onClipDelete(text: String)
        fun onClipPin(text: String, pin: Boolean)
        fun onClipEdit(text: String)
        fun onClipFeedback()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var preferredHeight = 0
    private val scroll = DragScroller(context, this, false)
    private var items: List<MrosKeyboardService.Clip> = emptyList()
    private val rowH get() = dp(52f)
    private val gap get() = dp(8f)

    /** Amallar ochilgan yozuv (-1 — yo'q) */
    private var selected = -1

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(15f) }
    private val emptyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(14.5f)
        textAlign = Paint.Align.CENTER
    }
    private val actionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(13f)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.6f) }
    private val tmp = RectF()
    private val btn = RectF()

    fun refresh() {
        items = host.clipEntries()
        selected = -1
        scroll.reset()
        updateMax()
        invalidate()
    }

    private fun reload() {
        items = host.clipEntries()
        if (selected !in items.indices) selected = -1
        updateMax()
        invalidate()
    }

    private fun updateMax() {
        scroll.max = items.size * (rowH + gap) + gap - height
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (preferredHeight > 0) preferredHeight else dp(216f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMax()
    }

    private fun rowRect(i: Int, out: RectF) {
        val top = gap - scroll.pos + i * (rowH + gap)
        out.set(dp(8f), top, width - dp(8f), top + rowH)
    }

    /** Amal tugmasi: 0 qadash, 1 tahrirlash, 2 o'chirish (o'ngdan chapga joylashadi) */
    private fun actionRect(row: RectF, a: Int, out: RectF) {
        val w = dp(70f)
        val right = row.right - dp(6f) - (2 - a) * (w + dp(4f))
        out.set(right - w, row.top + dp(7f), right, row.bottom - dp(7f))
    }

    private val actionLabels = arrayOf("Qadash", "Tahrir", "Oʻchir")

    override fun onDraw(c: Canvas) {
        val g = host.glass
        val animating = scroll.update()
        if (items.isEmpty()) {
            emptyPaint.color = g.textSecondary
            c.drawText("Bufer boʻsh", width / 2f, height / 2f - dp(8f), emptyPaint)
            c.drawText("Nusxa olingan matnlar shu yerda chiqadi", width / 2f, height / 2f + dp(14f), emptyPaint)
            return
        }
        for (i in items.indices) {
            rowRect(i, tmp)
            if (tmp.top > height || tmp.bottom < 0) continue
            val item = items[i]
            val pressedRow = i == pressedIndex && pressedAction < 0 && !scroll.dragging
            g.drawGlass(c, tmp, dp(12f), GlassTheme.Fill.CHAR, if (pressedRow) 1f else 0f)
            var textRight = tmp.right - dp(12f)
            iconPaint.color = g.textSecondary
            if (i == selected) {
                // amallar
                for (a in 0..2) {
                    actionRect(tmp, a, btn)
                    val danger = a == 2
                    g.drawGlass(c, btn, btn.height() / 2f, if (danger) GlassTheme.Fill.ACCENT else GlassTheme.Fill.FUNC,
                        if (i == pressedIndex && pressedAction == a) 1f else 0f, withShadow = false)
                    val col = if (danger) g.textAccent else g.text
                    iconPaint.color = col
                    actionPaint.color = col
                    val label = if (a == 0 && item.pinned) "Yechish" else actionLabels[a]
                    val iconX = btn.left + dp(14f)
                    when (a) {
                        0 -> Icons.pin(c, iconX, btn.centerY(), dp(14f), iconPaint, item.pinned)
                        1 -> Icons.pencil(c, iconX, btn.centerY(), dp(14f), iconPaint)
                        else -> Icons.trash(c, iconX, btn.centerY(), dp(14f), iconPaint)
                    }
                    val lw = btn.right - iconX - dp(12f)
                    val t = TextUtils.ellipsize(label, actionPaint, lw, TextUtils.TruncateAt.END).toString()
                    c.drawText(t, iconX + dp(10f), btn.centerY() - (actionPaint.descent() + actionPaint.ascent()) / 2f, actionPaint)
                }
                actionRect(tmp, 0, btn)
                textRight = btn.left - dp(8f)
            } else {
                // ⋯ (amallar) va qadalgan belgisi
                Icons.menu(c, tmp.right - dp(20f), tmp.centerY(), dp(14f), iconPaint)
                textRight = tmp.right - dp(38f)
                if (item.pinned) {
                    iconPaint.color = g.accent
                    Icons.pin(c, textRight - dp(4f), tmp.centerY(), dp(14f), iconPaint, true)
                    textRight -= dp(22f)
                }
            }
            textPaint.color = g.text
            val one = item.text.replace('\n', ' ').trim()
            val avail = textRight - (tmp.left + dp(12f))
            if (avail > dp(16f)) {
                val t = TextUtils.ellipsize(one, textPaint, avail, TextUtils.TruncateAt.END).toString()
                c.drawText(t, tmp.left + dp(12f), tmp.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
            }
        }
        if (animating) postInvalidateOnAnimation()
    }

    private var pressedIndex = -1
    /** Bosilgan amal tugmasi (-1 — yozuvning o'zi, -2 — ⋯) */
    private var pressedAction = -1
    private var longFired = false
    private val longPress = Runnable {
        val i = pressedIndex
        if (i in items.indices && !scroll.dragging && pressedAction == -1) {
            longFired = true
            host.onClipFeedback()
            selected = if (selected == i) -1 else i
            invalidate()
        }
    }

    private fun indexAt(y: Float): Int {
        val rel = y + scroll.pos - gap
        if (rel < 0) return -1
        val i = (rel / (rowH + gap)).toInt()
        val within = rel - i * (rowH + gap)
        return if (within <= rowH && i in items.indices) i else -1
    }

    private fun actionAt(i: Int, x: Float, y: Float): Int {
        rowRect(i, tmp)
        if (i == selected) {
            for (a in 0..2) {
                actionRect(tmp, a, btn)
                if (btn.contains(x, y)) return a
            }
        } else if (x > tmp.right - dp(44f)) {
            return -2
        }
        return -1
    }

    private fun runAction(i: Int, a: Int) {
        val item = items.getOrNull(i) ?: return
        host.onClipFeedback()
        when (a) {
            -2 -> selected = if (selected == i) -1 else i
            0 -> {
                host.onClipPin(item.text, !item.pinned)
                selected = -1
                reload()
            }
            1 -> {
                selected = -1
                host.onClipEdit(item.text)
            }
            2 -> {
                host.onClipDelete(item.text)
                selected = -1
                reload()
            }
        }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroll.onTouch(e)
                longFired = false
                pressedIndex = if (scroll.stoppedFling) -1 else indexAt(e.y)
                pressedAction = if (pressedIndex >= 0) actionAt(pressedIndex, e.x, e.y) else -1
                if (pressedIndex >= 0 && pressedAction == -1) postDelayed(longPress, 450L)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                scroll.onTouch(e)
                if (scroll.dragging) {
                    removeCallbacks(longPress)
                    pressedIndex = -1
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                val wasDrag = scroll.dragging
                scroll.onTouch(e)
                val i = pressedIndex
                if (!wasDrag && !longFired && i in items.indices) {
                    when {
                        pressedAction != -1 -> runAction(i, pressedAction)
                        selected >= 0 -> {
                            // amallar ochiq — boshqa joy bosilsa yopiladi
                            selected = -1
                        }
                        else -> {
                            host.onClipFeedback()
                            host.onClipPaste(items[i].text)
                        }
                    }
                } else if (!wasDrag && i < 0 && selected >= 0) {
                    selected = -1
                }
                pressedIndex = -1
                pressedAction = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                scroll.onTouch(e)
                pressedIndex = -1
                pressedAction = -1
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }
}
