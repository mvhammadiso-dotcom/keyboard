package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Suzuvchi klaviaturaning pastki tutqichi:
 * [⤓ joyiga qaytarish]  ━━ (surib ko'chirish) ━━  [⤢ burchakdan cho'zib kattalashtirish/kichiklashtirish]
 */
class FloatBarView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        fun onFloatMoveStart()
        /** dx, dy — barmoq boshlang'ich nuqtadan qancha surilgani (ekran koordinatalari) */
        fun onFloatMove(dx: Float, dy: Float)
        fun onFloatMoveEnd()
        fun onFloatResizeStart()
        fun onFloatResize(dx: Float, dy: Float)
        fun onFloatResizeEnd()
        fun onFloatDock()
        fun onFloatFeedback()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.7f) }
    private val dockRect = RectF()
    private val resizeRect = RectF()
    private val tmp = RectF()

    private var mode = 0 // 1 — ko'chirish, 2 — o'lcham, 3 — joyiga qaytarish
    private var downX = 0f
    private var downY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(28f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dockRect.set(0f, 0f, dp(48f), h.toFloat())
        resizeRect.set(w - dp(52f), 0f, w.toFloat(), h.toFloat())
    }

    override fun onDraw(c: Canvas) {
        val g = host.glass
        val cy = height / 2f
        // tutqich
        val gw = if (mode == 1) dp(56f) else dp(44f)
        tmp.set(width / 2f - gw / 2f, cy - dp(2.5f), width / 2f + gw / 2f, cy + dp(2.5f))
        g.fillRound(c, tmp, dp(2.5f), if (mode == 1) g.accent else g.textSecondary)
        if (mode == 3) {
            tmp.set(dockRect.left + dp(8f), cy - dp(12f), dockRect.right - dp(8f), cy + dp(12f))
            g.fillRound(c, tmp, dp(12f), g.pressedFunc)
        }
        iconPaint.color = g.icon
        Icons.dock(c, dockRect.centerX(), cy, dp(16f), iconPaint)
        iconPaint.color = if (mode == 2) g.accent else g.icon
        Icons.resize(c, resizeRect.centerX() + dp(6f), cy, dp(15f), iconPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                mode = when {
                    dockRect.contains(e.x, e.y) -> 3
                    resizeRect.contains(e.x, e.y) -> 2
                    else -> 1
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                when (mode) {
                    1 -> host.onFloatMoveStart()
                    2 -> host.onFloatResizeStart()
                }
                host.onFloatFeedback()
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> when (mode) {
                1 -> host.onFloatMove(e.rawX - downX, e.rawY - downY)
                2 -> host.onFloatResize(e.rawX - downX, e.rawY - downY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val m = mode
                mode = 0
                invalidate()
                when (m) {
                    1 -> host.onFloatMoveEnd()
                    2 -> host.onFloatResizeEnd()
                    3 -> if (e.actionMasked == MotionEvent.ACTION_UP && dockRect.contains(e.x, e.y)) host.onFloatDock()
                }
            }
        }
        return true
    }
}
