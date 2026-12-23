package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View

/**
 * Bufer (clipboard) tarixi.
 * Bosish — joylash. Bosib turish (yoki o'ngdagi ⋯) — amallar: qadash, tahrirlash, o'chirish.
 * Qadalganlar ro'yxat boshida turadi va "tozalash"da o'chmaydi.
 * Tepada — rasmlar (nusxa olingan va galereyadagi oxirgi rasm): bosish — qo'yish, bosib turish — o'chirish.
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
        fun clipImageList(): List<ClipImages.Img>
        fun onClipImagePaste(img: ClipImages.Img)
        fun onClipImageDelete(img: ClipImages.Img)
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var preferredHeight = 0
    private val scroll = DragScroller(context, this, false)
    private var items: List<MrosKeyboardService.Clip> = emptyList()
    private var images: List<ClipImages.Img> = emptyList()
    /** O'chirish belgisi ochilgan rasm (-1 — yo'q) */
    private var imgSel = -1
    private var pressedImg = -1
    private val imgCols get() = maxOf(3, ((width - dp(16f)) / dp(84f)).toInt())
    private val cellW get() = (width - dp(16f) - (imgCols - 1) * gap) / imgCols
    private val cellH get() = cellW * 0.8f
    private val imgBlockH: Float
        get() = if (images.isEmpty()) 0f else ((images.size + imgCols - 1) / imgCols) * (cellH + gap)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clipRound = Path()
    private val srcRect = Rect()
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
        images = host.clipImageList()
        imgSel = -1
        selected = -1
        scroll.reset()
        updateMax()
        invalidate()
    }

    private fun reload() {
        items = host.clipEntries()
        images = host.clipImageList()
        if (imgSel !in images.indices) imgSel = -1
        if (selected !in items.indices) selected = -1
        updateMax()
        invalidate()
    }

    private fun updateMax() {
        scroll.max = imgBlockH + items.size * (rowH + gap) + gap - height
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (preferredHeight > 0) preferredHeight else dp(216f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMax()
    }

    private fun rowRect(i: Int, out: RectF) {
        val top = gap - scroll.pos + imgBlockH + i * (rowH + gap)
        out.set(dp(8f), top, width - dp(8f), top + rowH)
    }

    private fun imgRect(i: Int, out: RectF) {
        val col = i % imgCols
        val row = i / imgCols
        val left = dp(8f) + col * (cellW + gap)
        val top = gap - scroll.pos + row * (cellH + gap)
        out.set(left, top, left + cellW, top + cellH)
    }

    /** O'chirish tugmasi (rasmning o'ng yuqori burchagida) */
    private fun imgDeleteRect(cell: RectF, out: RectF) {
        val s = dp(30f)
        out.set(cell.right - s - dp(4f), cell.top + dp(4f), cell.right - dp(4f), cell.top + dp(4f) + s)
    }

    private fun imageAt(x: Float, y: Float): Int {
        for (i in images.indices) {
            imgRect(i, tmp)
            if (tmp.contains(x, y)) return i
        }
        return -1
    }

    private fun drawImages(c: Canvas, g: GlassTheme) {
        val r = dp(12f)
        for (i in images.indices) {
            imgRect(i, tmp)
            if (tmp.top > height || tmp.bottom < 0) continue
            g.drawGlass(c, tmp, r, GlassTheme.Fill.FUNC, if (i == pressedImg && !scroll.dragging) 1f else 0f)
            val bmp = ClipImages.thumb(images[i], (cellW * 1.5f).toInt()) { invalidate() }
            if (bmp != null) {
                // markazdan kesib (center-crop) yumaloq burchakli qilib chizamiz
                val scale = maxOf(tmp.width() / bmp.width, tmp.height() / bmp.height)
                val sw = (tmp.width() / scale).toInt()
                val sh = (tmp.height() / scale).toInt()
                val sx = (bmp.width - sw) / 2
                val sy = (bmp.height - sh) / 2
                srcRect.set(sx, sy, sx + sw, sy + sh)
                c.save()
                clipRound.reset()
                clipRound.addRoundRect(tmp, r, r, Path.Direction.CW)
                c.clipPath(clipRound)
                c.drawBitmap(bmp, srcRect, tmp, bmpPaint)
                if (i == pressedImg && !scroll.dragging) {
                    iconPaint.style = Paint.Style.FILL
                    iconPaint.color = 0x33000000
                    c.drawRect(tmp, iconPaint)
                }
                c.restore()
            }
            if (i == imgSel) {
                c.save()
                clipRound.reset()
                clipRound.addRoundRect(tmp, r, r, Path.Direction.CW)
                c.clipPath(clipRound)
                iconPaint.style = Paint.Style.FILL
                iconPaint.color = 0x66000000
                c.drawRect(tmp, iconPaint)
                c.restore()
                imgDeleteRect(tmp, btn)
                g.drawGlass(c, btn, btn.height() / 2f, GlassTheme.Fill.ACCENT, 0f, withShadow = false)
                iconPaint.color = g.textAccent
                Icons.trash(c, btn.centerX(), btn.centerY(), dp(15f), iconPaint)
            }
        }
        iconPaint.style = Paint.Style.FILL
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
        if (items.isEmpty() && images.isEmpty()) {
            emptyPaint.color = g.textSecondary
            c.drawText("Bufer boʻsh", width / 2f, height / 2f - dp(8f), emptyPaint)
            c.drawText("Nusxa olingan matn va rasmlar shu yerda chiqadi", width / 2f, height / 2f + dp(14f), emptyPaint)
            return
        }
        drawImages(c, g)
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
    private var longImgFired = false
    private val longPressImg = Runnable {
        val i = pressedImg
        if (i in images.indices && !scroll.dragging) {
            longImgFired = true
            host.onClipFeedback()
            imgSel = if (imgSel == i) -1 else i
            // pressedImg qoladi: barmoq ko'tarilganda belgini yopib qo'ymaslik uchun (longImgFired)
            invalidate()
        }
    }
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
        val rel = y + scroll.pos - gap - imgBlockH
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
                longImgFired = false
                pressedImg = if (scroll.stoppedFling) -1 else imageAt(e.x, e.y)
                if (pressedImg >= 0) {
                    pressedIndex = -1
                    pressedAction = -1
                    postDelayed(longPressImg, 450L)
                    invalidate()
                    return true
                }
                pressedIndex = if (scroll.stoppedFling) -1 else indexAt(e.y)
                pressedAction = if (pressedIndex >= 0) actionAt(pressedIndex, e.x, e.y) else -1
                if (pressedIndex >= 0 && pressedAction == -1) postDelayed(longPress, 450L)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                scroll.onTouch(e)
                if (scroll.dragging) {
                    removeCallbacks(longPress)
                    removeCallbacks(longPressImg)
                    pressedIndex = -1
                    pressedImg = -1
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                removeCallbacks(longPressImg)
                val wasDrag = scroll.dragging
                scroll.onTouch(e)
                val pi = pressedImg
                if (pi >= 0) {
                    pressedImg = -1
                    if (!wasDrag && !longImgFired && pi in images.indices) {
                        if (imgSel == pi) {
                            imgRect(pi, tmp)
                            imgDeleteRect(tmp, btn)
                            if (btn.contains(e.x, e.y)) {
                                host.onClipFeedback()
                                host.onClipImageDelete(images[pi])
                            }
                            imgSel = -1
                            reload()
                        } else if (imgSel >= 0 || selected >= 0) {
                            imgSel = -1
                            selected = -1
                        } else {
                            host.onClipFeedback()
                            host.onClipImagePaste(images[pi])
                        }
                    }
                    invalidate()
                    return true
                }
                if (imgSel >= 0 && !wasDrag) {
                    imgSel = -1
                    pressedIndex = -1
                    invalidate()
                    return true
                }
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
                removeCallbacks(longPressImg)
                pressedImg = -1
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
        removeCallbacks(longPressImg)
        super.onDetachedFromWindow()
    }
}
