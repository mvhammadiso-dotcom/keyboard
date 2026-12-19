package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Bufer yozuvini tahrirlash: yuqorida [Bekor] Tahrirlash [Saqlash], ostida matn.
 * Uzun matn barmoq bilan yuqori-pastga suriladi; bosilgan joyga kursor qo'yiladi,
 * yozish/o'chirish kursor turgan joyda bo'ladi (bo'shliqni surib ham kursorni yurgizish mumkin).
 */
class ClipEditView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        fun onClipEditCancel()
        fun onClipEditSave(original: String, edited: String)
        fun onClipFeedback()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var original: String = ""
        private set
    var text: String = ""
        private set
    /** Kursor o'rni (belgilar indeksi) */
    var cursor: Int = 0
        private set

    private val headerH get() = dp(44f)
    private val boxRect = RectF()
    private val cancelRect = RectF()
    private val saveRect = RectF()
    private val tmp = RectF()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(15.5f) }
    private val headPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(15.5f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private var layout: StaticLayout? = null
    /** Matn qancha yuqoriga surilgan (px) */
    private var scroll = 0f
    private var blinkFrom = 0L
    private var keepCursorVisible = true

    fun start(t: String) {
        original = t
        text = t
        cursor = t.length
        scroll = 0f
        changed()
    }

    fun setText(t: String) {
        text = t
        cursor = cursor.coerceIn(0, t.length)
        changed()
    }

    /** Kursor turgan joyga matn qo'shish */
    fun insert(s: String) {
        if (s.isEmpty()) return
        val c = cursor.coerceIn(0, text.length)
        text = text.substring(0, c) + s + text.substring(c)
        cursor = c + s.length
        changed()
    }

    /** Kursordan oldingi bitta belgini (emoji bo'lsa — butunligicha) o'chirish */
    fun backspace() {
        val c = cursor.coerceIn(0, text.length)
        if (c == 0) return
        val prev = prevBoundary(c)
        text = text.substring(0, prev) + text.substring(c)
        cursor = prev
        changed()
    }

    fun moveCursor(dir: Int) {
        val c = cursor.coerceIn(0, text.length)
        val n = if (dir < 0) prevBoundary(c) else nextBoundary(c)
        if (n == c) return
        cursor = n
        keepCursorVisible = true
        blinkFrom = SystemClock.uptimeMillis()
        invalidate()
    }

    /** Kursorni bir qator tepaga / pastga (trackpad) */
    fun moveCursorLine(dir: Int) {
        if (width <= 0) return
        val l = buildLayout()
        val c = cursor.coerceIn(0, text.length)
        val target = l.getLineForOffset(c) + dir
        if (target < 0 || target >= l.lineCount) return
        cursor = l.getOffsetForHorizontal(target, l.getPrimaryHorizontal(c)).coerceIn(0, text.length)
        keepCursorVisible = true
        blinkFrom = SystemClock.uptimeMillis()
        invalidate()
    }

    private fun changed() {
        layout = null
        keepCursorVisible = true
        blinkFrom = SystemClock.uptimeMillis()
        invalidate()
    }

    private fun prevBoundary(c: Int): Int {
        if (c <= 0) return 0
        return try {
            val bi = BreakIterator.getCharacterInstance()
            bi.setText(text)
            val p = bi.preceding(c)
            if (p == BreakIterator.DONE || p < 0) c - 1 else p
        } catch (_: Exception) {
            if (c >= 2 && Character.isLowSurrogate(text[c - 1])) c - 2 else c - 1
        }
    }

    private fun nextBoundary(c: Int): Int {
        if (c >= text.length) return text.length
        return try {
            val bi = BreakIterator.getCharacterInstance()
            bi.setText(text)
            val n = bi.following(c)
            if (n == BreakIterator.DONE || n > text.length) c + 1 else n
        } catch (_: Exception) {
            if (c + 1 < text.length && Character.isHighSurrogate(text[c])) c + 2 else c + 1
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(150f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cancelRect.set(0f, 0f, dp(84f), headerH)
        saveRect.set(w - dp(96f), 0f, w.toFloat(), headerH)
        boxRect.set(dp(8f), headerH, w - dp(8f), h - dp(6f))
        layout = null
        keepCursorVisible = true
    }

    private val innerTop get() = boxRect.top + dp(8f)
    private val innerH get() = boxRect.height() - dp(16f)
    private val innerLeft get() = boxRect.left + dp(12f)

    private fun buildLayout(): StaticLayout {
        layout?.let { return it }
        val w = max(1, (boxRect.width() - dp(24f)).toInt())
        val l = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()
        layout = l
        return l
    }

    private fun maxScroll(l: StaticLayout) = max(0f, l.height - innerH)

    override fun onDraw(c: Canvas) {
        val g = host.glass
        headPaint.color = g.text
        c.drawText("Tahrirlash", width / 2f, headerH / 2f - (headPaint.descent() + headPaint.ascent()) / 2f, headPaint)
        headPaint.color = g.accent
        c.drawText("Bekor", cancelRect.centerX(), cancelRect.centerY() - (headPaint.descent() + headPaint.ascent()) / 2f, headPaint)
        tmp.set(saveRect.left + dp(6f), saveRect.top + dp(6f), saveRect.right - dp(8f), saveRect.bottom - dp(6f))
        g.drawGlass(c, tmp, tmp.height() / 2f, GlassTheme.Fill.ACCENT, if (pressed == 2) 1f else 0f, withShadow = false)
        headPaint.color = g.textAccent
        c.drawText("Saqlash", tmp.centerX(), tmp.centerY() - (headPaint.descent() + headPaint.ascent()) / 2f, headPaint)

        g.drawGlass(c, boxRect, dp(12f), GlassTheme.Fill.PILL, 0f, withShadow = false)
        textPaint.color = g.text
        val l = buildLayout()
        val cur = cursor.coerceIn(0, text.length)
        val line = l.getLineForOffset(cur)
        val lineTop = l.getLineTop(line).toFloat()
        val lineBottom = max(lineTop + textPaint.textSize, l.getLineBottom(line).toFloat())
        // tahrirdan keyin kursor ko'rinadigan joyga suramiz; qo'lda surilganda — tegmaymiz
        if (keepCursorVisible) {
            if (lineTop < scroll) scroll = lineTop
            if (lineBottom > scroll + innerH) scroll = lineBottom - innerH
            keepCursorVisible = false
        }
        scroll = scroll.coerceIn(0f, maxScroll(l))
        c.save()
        c.clipRect(boxRect.left, innerTop, boxRect.right, innerTop + innerH)
        c.translate(innerLeft, innerTop - scroll)
        l.draw(c)
        if (((SystemClock.uptimeMillis() - blinkFrom) / 530) % 2 == 0L) {
            val cx = if (text.isEmpty()) 0f else l.getPrimaryHorizontal(cur)
            tmp.set(cx - dp(1f), lineTop + dp(2f), cx + dp(1f), lineBottom - dp(1f))
            g.fillRound(c, tmp, dp(1f), g.accent)
        }
        c.restore()
        // uzun matn: o'ng chetda surish ko'rsatkichi
        val ms = maxScroll(l)
        if (ms > 0f) {
            val trackTop = innerTop + dp(2f)
            val trackH = innerH - dp(4f)
            val thumbH = max(dp(18f), trackH * innerH / l.height)
            val y = trackTop + (trackH - thumbH) * (scroll / ms)
            tmp.set(boxRect.right - dp(5f), y, boxRect.right - dp(2.5f), y + thumbH)
            g.fillRound(c, tmp, dp(1.5f), g.textSecondary)
        }
        postInvalidateDelayed(530L)
    }

    private var pressed = 0
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private fun placeCursor(x: Float, y: Float) {
        val l = buildLayout()
        val ly = (y - innerTop + scroll).coerceIn(0f, max(0f, l.height - 1f))
        val line = l.getLineForVertical(ly.toInt())
        cursor = l.getOffsetForHorizontal(line, x - innerLeft).coerceIn(0, text.length)
        blinkFrom = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                lastY = e.y
                dragging = false
                pressed = when {
                    cancelRect.contains(e.x, e.y) -> 1
                    saveRect.contains(e.x, e.y) -> 2
                    boxRect.contains(e.x, e.y) -> 3
                    else -> 0
                }
                if (pressed == 3) parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (pressed == 3) {
                if (!dragging && (abs(e.y - downY) > slop || abs(e.x - downX) > slop)) dragging = true
                if (dragging) {
                    scroll = (scroll - (e.y - lastY)).coerceIn(0f, maxScroll(buildLayout()))
                    invalidate()
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                pressed = 0
                invalidate()
                when {
                    p == 1 && cancelRect.contains(e.x, e.y) -> {
                        host.onClipFeedback()
                        host.onClipEditCancel()
                    }
                    p == 2 && saveRect.contains(e.x, e.y) -> {
                        host.onClipFeedback()
                        host.onClipEditSave(original, text)
                    }
                    p == 3 && !dragging -> placeCursor(min(max(e.x, innerLeft), boxRect.right), e.y)
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = 0
                dragging = false
                invalidate()
            }
        }
        return true
    }
}
