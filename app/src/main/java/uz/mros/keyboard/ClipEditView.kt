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
import kotlin.math.max

/**
 * Bufer yozuvini tahrirlash: yuqorida [Bekor] Tahrirlash [Saqlash], ostida matn (oxirgi qatorlar ko'rinadi).
 * Matn pastdagi klaviatura bilan yoziladi; kursor doim oxirida.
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

    fun start(t: String) {
        original = t
        setText(t)
    }

    fun setText(t: String) {
        text = t
        layout = null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(132f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cancelRect.set(0f, 0f, dp(84f), headerH)
        saveRect.set(w - dp(96f), 0f, w.toFloat(), headerH)
        boxRect.set(dp(8f), headerH, w - dp(8f), h - dp(6f))
        layout = null
    }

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
        val innerTop = boxRect.top + dp(8f)
        val innerH = boxRect.height() - dp(16f)
        // matn sig'masa — oxiri (kursor) ko'rinsin
        val shift = max(0f, l.height - innerH)
        c.save()
        c.clipRect(boxRect.left, innerTop, boxRect.right, innerTop + innerH)
        c.translate(boxRect.left + dp(12f), innerTop - shift)
        l.draw(c)
        if ((SystemClock.uptimeMillis() / 530) % 2 == 0L) {
            val line = max(0, l.lineCount - 1)
            val cx = if (text.isEmpty()) 0f else l.getLineRight(line)
            val top = l.getLineTop(line).toFloat()
            val bottom = max(top + textPaint.textSize, l.getLineBottom(line).toFloat())
            tmp.set(cx + dp(1f), top + dp(2f), cx + dp(3f), bottom - dp(1f))
            g.fillRound(c, tmp, dp(1f), g.accent)
        }
        c.restore()
        postInvalidateDelayed(530L)
    }

    private var pressed = 0

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = when {
                    cancelRect.contains(e.x, e.y) -> 1
                    saveRect.contains(e.x, e.y) -> 2
                    else -> 0
                }
                invalidate()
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
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = 0
                invalidate()
            }
        }
        return true
    }
}
