package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.sin

/** Oddiy vektor ikonkalar (o'zimizniki), chiziq qalinligi paint'dan olinadi. */
object Icons {
    private val path = Path()
    private val oval = RectF()

    private inline fun stroke(p: Paint, block: () -> Unit) {
        val old = p.style
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        block()
        p.style = old
    }

    private inline fun fill(p: Paint, block: () -> Unit) {
        val old = p.style
        p.style = Paint.Style.FILL
        block()
        p.style = old
    }

    /** state: 0 o'chiq, 1 bir martalik, 2 qulflangan (CAPS) */
    fun shift(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, state: Int) {
        path.reset()
        path.moveTo(cx, cy - 0.44f * s)
        path.lineTo(cx + 0.42f * s, cy + 0.02f * s)
        path.lineTo(cx + 0.2f * s, cy + 0.02f * s)
        path.lineTo(cx + 0.2f * s, cy + 0.36f * s)
        path.lineTo(cx - 0.2f * s, cy + 0.36f * s)
        path.lineTo(cx - 0.2f * s, cy + 0.02f * s)
        path.lineTo(cx - 0.42f * s, cy + 0.02f * s)
        path.close()
        if (state == 0) stroke(p) { c.drawPath(path, p) } else fill(p) { c.drawPath(path, p) }
        if (state == 2) stroke(p) { c.drawLine(cx - 0.2f * s, cy + 0.5f * s, cx + 0.2f * s, cy + 0.5f * s, p) }
    }

    fun backspace(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        val ox = cx - 0.02f * s
        path.reset()
        path.moveTo(ox - 0.5f * s, cy)
        path.lineTo(ox - 0.2f * s, cy - 0.34f * s)
        path.lineTo(ox + 0.5f * s, cy - 0.34f * s)
        path.lineTo(ox + 0.5f * s, cy + 0.34f * s)
        path.lineTo(ox - 0.2f * s, cy + 0.34f * s)
        path.close()
        stroke(p) {
            c.drawPath(path, p)
            val x0 = ox + 0.02f * s
            val x1 = ox + 0.3f * s
            c.drawLine(x0, cy - 0.14f * s, x1, cy + 0.14f * s, p)
            c.drawLine(x1, cy - 0.14f * s, x0, cy + 0.14f * s, p)
        }
    }

    fun enter(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx + 0.4f * s, cy - 0.34f * s)
            path.lineTo(cx + 0.4f * s, cy + 0.1f * s)
            path.lineTo(cx - 0.38f * s, cy + 0.1f * s)
            c.drawPath(path, p)
            path.reset()
            path.moveTo(cx - 0.16f * s, cy - 0.12f * s)
            path.lineTo(cx - 0.38f * s, cy + 0.1f * s)
            path.lineTo(cx - 0.16f * s, cy + 0.32f * s)
            c.drawPath(path, p)
        }
    }

    fun search(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx - 0.08f * s, cy - 0.08f * s, 0.28f * s, p)
            c.drawLine(cx + 0.13f * s, cy + 0.13f * s, cx + 0.4f * s, cy + 0.4f * s, p)
        }
    }

    fun arrowRight(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.4f * s, cy, cx + 0.4f * s, cy, p)
            path.reset()
            path.moveTo(cx + 0.12f * s, cy - 0.28f * s)
            path.lineTo(cx + 0.4f * s, cy)
            path.lineTo(cx + 0.12f * s, cy + 0.28f * s)
            c.drawPath(path, p)
        }
    }

    fun arrowUp(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx, cy + 0.4f * s, cx, cy - 0.4f * s, p)
            path.reset()
            path.moveTo(cx - 0.28f * s, cy - 0.12f * s)
            path.lineTo(cx, cy - 0.4f * s)
            path.lineTo(cx + 0.28f * s, cy - 0.12f * s)
            c.drawPath(path, p)
        }
    }

    fun check(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.36f * s, cy + 0.02f * s)
            path.lineTo(cx - 0.1f * s, cy + 0.28f * s)
            path.lineTo(cx + 0.38f * s, cy - 0.28f * s)
            c.drawPath(path, p)
        }
    }

    fun globe(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            val r = 0.42f * s
            c.drawCircle(cx, cy, r, p)
            oval.set(cx - 0.18f * s, cy - r, cx + 0.18f * s, cy + r)
            c.drawOval(oval, p)
            c.drawLine(cx - r, cy, cx + r, cy, p)
            val hy = 0.21f * s
            val hx = 0.36f * s
            c.drawLine(cx - hx, cy - hy, cx + hx, cy - hy, p)
            c.drawLine(cx - hx, cy + hy, cx + hx, cy + hy, p)
        }
    }

    fun smiley(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx, cy, 0.42f * s, p)
            oval.set(cx - 0.24f * s, cy - 0.14f * s, cx + 0.24f * s, cy + 0.24f * s)
            c.drawArc(oval, 25f, 130f, false, p)
        }
        fill(p) {
            c.drawCircle(cx - 0.14f * s, cy - 0.1f * s, 0.055f * s, p)
            c.drawCircle(cx + 0.14f * s, cy - 0.1f * s, 0.055f * s, p)
        }
    }

    fun clipboard(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.32f * s, cy - 0.34f * s, cx + 0.32f * s, cy + 0.44f * s)
            c.drawRoundRect(oval, 0.08f * s, 0.08f * s, p)
            oval.set(cx - 0.14f * s, cy - 0.44f * s, cx + 0.14f * s, cy - 0.26f * s)
            c.drawRoundRect(oval, 0.05f * s, 0.05f * s, p)
            c.drawLine(cx - 0.16f * s, cy, cx + 0.16f * s, cy, p)
            c.drawLine(cx - 0.16f * s, cy + 0.18f * s, cx + 0.08f * s, cy + 0.18f * s, p)
        }
    }

    fun gear(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx, cy, 0.15f * s, p)
            c.drawCircle(cx, cy, 0.32f * s, p)
            for (i in 0 until 8) {
                val a = Math.PI * i / 4.0
                val x0 = cx + (0.32f * s) * cos(a).toFloat()
                val y0 = cy + (0.32f * s) * sin(a).toFloat()
                val x1 = cx + (0.45f * s) * cos(a).toFloat()
                val y1 = cy + (0.45f * s) * sin(a).toFloat()
                c.drawLine(x0, y0, x1, y1, p)
            }
        }
    }

    /** ☰ — uch chiziqli menyu */
    fun menu(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            for (i in -1..1) c.drawLine(cx - 0.36f * s, cy + i * 0.26f * s, cx + 0.36f * s, cy + i * 0.26f * s, p)
        }
    }

    fun chevronDown(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.32f * s, cy - 0.12f * s)
            path.lineTo(cx, cy + 0.18f * s)
            path.lineTo(cx + 0.32f * s, cy - 0.12f * s)
            c.drawPath(path, p)
        }
    }

    fun chevronLeft(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx + 0.14f * s, cy - 0.34f * s)
            path.lineTo(cx - 0.18f * s, cy)
            path.lineTo(cx + 0.14f * s, cy + 0.34f * s)
            c.drawPath(path, p)
        }
    }

    fun trash(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.38f * s, cy - 0.28f * s, cx + 0.38f * s, cy - 0.28f * s, p)
            path.reset()
            path.moveTo(cx - 0.12f * s, cy - 0.28f * s)
            path.lineTo(cx - 0.12f * s, cy - 0.4f * s)
            path.lineTo(cx + 0.12f * s, cy - 0.4f * s)
            path.lineTo(cx + 0.12f * s, cy - 0.28f * s)
            c.drawPath(path, p)
            path.reset()
            path.moveTo(cx - 0.29f * s, cy - 0.28f * s)
            path.lineTo(cx - 0.23f * s, cy + 0.42f * s)
            path.lineTo(cx + 0.23f * s, cy + 0.42f * s)
            path.lineTo(cx + 0.29f * s, cy - 0.28f * s)
            c.drawPath(path, p)
        }
    }

    fun close(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.28f * s, cy - 0.28f * s, cx + 0.28f * s, cy + 0.28f * s, p)
            c.drawLine(cx + 0.28f * s, cy - 0.28f * s, cx - 0.28f * s, cy + 0.28f * s, p)
        }
    }

    /** mode: 0 avto (yarim doira), 1 quyosh, 2 oy */
    fun theme(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, mode: Int) {
        when (mode) {
            1 -> {
                stroke(p) {
                    c.drawCircle(cx, cy, 0.18f * s, p)
                    for (i in 0 until 8) {
                        val a = Math.PI * i / 4.0
                        c.drawLine(
                            cx + 0.3f * s * cos(a).toFloat(), cy + 0.3f * s * sin(a).toFloat(),
                            cx + 0.43f * s * cos(a).toFloat(), cy + 0.43f * s * sin(a).toFloat(), p
                        )
                    }
                }
            }
            2 -> {
                path.reset()
                path.addCircle(cx, cy, 0.38f * s, Path.Direction.CW)
                val cut = Path()
                cut.addCircle(cx + 0.2f * s, cy - 0.16f * s, 0.32f * s, Path.Direction.CW)
                path.op(cut, Path.Op.DIFFERENCE)
                fill(p) { c.drawPath(path, p) }
            }
            else -> {
                stroke(p) { c.drawCircle(cx, cy, 0.38f * s, p) }
                oval.set(cx - 0.38f * s, cy - 0.38f * s, cx + 0.38f * s, cy + 0.38f * s)
                fill(p) { c.drawArc(oval, 90f, 180f, true, p) }
            }
        }
    }

    // ---------- emoji bo'limlari uchun ikonkalar (iOS kabi monoxrom) ----------

    fun clock(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx, cy, 0.4f * s, p)
            c.drawLine(cx, cy, cx, cy - 0.24f * s, p)
            c.drawLine(cx, cy, cx + 0.17f * s, cy + 0.1f * s, p)
        }
    }

    fun bear(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx, cy + 0.06f * s, 0.32f * s, p)
            c.drawCircle(cx - 0.27f * s, cy - 0.24f * s, 0.11f * s, p)
            c.drawCircle(cx + 0.27f * s, cy - 0.24f * s, 0.11f * s, p)
            oval.set(cx - 0.12f * s, cy + 0.08f * s, cx + 0.12f * s, cy + 0.26f * s)
            c.drawOval(oval, p)
        }
        fill(p) {
            c.drawCircle(cx - 0.12f * s, cy - 0.02f * s, 0.04f * s, p)
            c.drawCircle(cx + 0.12f * s, cy - 0.02f * s, 0.04f * s, p)
        }
    }

    fun food(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.38f * s, cy - 0.36f * s, cx + 0.38f * s, cy + 0.04f * s)
            c.drawArc(oval, 180f, 180f, false, p)
            c.drawLine(cx - 0.38f * s, cy - 0.16f * s, cx + 0.38f * s, cy - 0.16f * s, p)
            c.drawLine(cx - 0.4f * s, cy + 0.04f * s, cx + 0.4f * s, cy + 0.04f * s, p)
            oval.set(cx - 0.38f * s, cy + 0.1f * s, cx + 0.38f * s, cy + 0.36f * s)
            c.drawRoundRect(oval, 0.1f * s, 0.1f * s, p)
        }
    }

    fun ball(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            val r = 0.4f * s
            c.drawCircle(cx, cy, r, p)
            oval.set(cx - r * 1.6f, cy - r, cx - r * 0.35f, cy + r)
            c.drawArc(oval, -50f, 100f, false, p)
            oval.set(cx + r * 0.35f, cy - r, cx + r * 1.6f, cy + r)
            c.drawArc(oval, 130f, 100f, false, p)
        }
    }

    fun car(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.42f * s, cy + 0.14f * s)
            path.lineTo(cx - 0.42f * s, cy - 0.02f * s)
            path.lineTo(cx - 0.28f * s, cy - 0.06f * s)
            path.lineTo(cx - 0.18f * s, cy - 0.26f * s)
            path.lineTo(cx + 0.18f * s, cy - 0.26f * s)
            path.lineTo(cx + 0.3f * s, cy - 0.06f * s)
            path.lineTo(cx + 0.42f * s, cy - 0.02f * s)
            path.lineTo(cx + 0.42f * s, cy + 0.14f * s)
            path.close()
            c.drawPath(path, p)
            c.drawCircle(cx - 0.22f * s, cy + 0.18f * s, 0.09f * s, p)
            c.drawCircle(cx + 0.22f * s, cy + 0.18f * s, 0.09f * s, p)
        }
    }

    fun bulb(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.28f * s, cy - 0.44f * s, cx + 0.28f * s, cy + 0.1f * s)
            c.drawArc(oval, 135f, 270f, false, p)
            c.drawLine(cx - 0.18f * s, cy + 0.06f * s, cx - 0.12f * s, cy + 0.24f * s, p)
            c.drawLine(cx + 0.18f * s, cy + 0.06f * s, cx + 0.12f * s, cy + 0.24f * s, p)
            c.drawLine(cx - 0.13f * s, cy + 0.26f * s, cx + 0.13f * s, cy + 0.26f * s, p)
            c.drawLine(cx - 0.1f * s, cy + 0.38f * s, cx + 0.1f * s, cy + 0.38f * s, p)
        }
    }

    fun symbols(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            // yurak
            path.reset()
            val hx = cx - 0.18f * s
            val hy = cy - 0.12f * s
            path.moveTo(hx, hy + 0.2f * s)
            path.cubicTo(hx - 0.3f * s, hy - 0.02f * s, hx - 0.12f * s, hy - 0.3f * s, hx, hy - 0.1f * s)
            path.cubicTo(hx + 0.12f * s, hy - 0.3f * s, hx + 0.3f * s, hy - 0.02f * s, hx, hy + 0.2f * s)
            c.drawPath(path, p)
            // nota
            c.drawLine(cx + 0.28f * s, cy - 0.08f * s, cx + 0.28f * s, cy + 0.3f * s, p)
            c.drawLine(cx + 0.28f * s, cy - 0.08f * s, cx + 0.42f * s, cy - 0.02f * s, p)
        }
        fill(p) { c.drawCircle(cx + 0.2f * s, cy + 0.32f * s, 0.08f * s, p) }
    }

    fun flag(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.3f * s, cy - 0.42f * s, cx - 0.3f * s, cy + 0.44f * s, p)
            path.reset()
            path.moveTo(cx - 0.3f * s, cy - 0.38f * s)
            path.quadTo(cx - 0.05f * s, cy - 0.5f * s, cx + 0.12f * s, cy - 0.36f * s)
            path.quadTo(cx + 0.28f * s, cy - 0.24f * s, cx + 0.4f * s, cy - 0.34f * s)
            path.lineTo(cx + 0.4f * s, cy + 0.04f * s)
            path.quadTo(cx + 0.28f * s, cy + 0.14f * s, cx + 0.12f * s, cy + 0.02f * s)
            path.quadTo(cx - 0.05f * s, cy - 0.12f * s, cx - 0.3f * s, cy)
            c.drawPath(path, p)
        }
    }

    fun keyboard(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.44f * s, cy - 0.28f * s, cx + 0.44f * s, cy + 0.28f * s)
            c.drawRoundRect(oval, 0.08f * s, 0.08f * s, p)
            c.drawLine(cx - 0.2f * s, cy + 0.12f * s, cx + 0.2f * s, cy + 0.12f * s, p)
        }
        fill(p) {
            for (i in 0 until 5) c.drawCircle(cx - 0.28f * s + i * 0.14f * s, cy - 0.1f * s, 0.035f * s, p)
        }
    }

    fun speaker(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        fill(p) {
            path.reset()
            path.moveTo(cx - 0.38f * s, cy - 0.12f * s)
            path.lineTo(cx - 0.2f * s, cy - 0.12f * s)
            path.lineTo(cx + 0.02f * s, cy - 0.32f * s)
            path.lineTo(cx + 0.02f * s, cy + 0.32f * s)
            path.lineTo(cx - 0.2f * s, cy + 0.12f * s)
            path.lineTo(cx - 0.38f * s, cy + 0.12f * s)
            path.close()
            c.drawPath(path, p)
        }
        stroke(p) {
            oval.set(cx - 0.1f * s, cy - 0.22f * s, cx + 0.3f * s, cy + 0.22f * s)
            c.drawArc(oval, -50f, 100f, false, p)
            oval.set(cx - 0.12f * s, cy - 0.38f * s, cx + 0.46f * s, cy + 0.38f * s)
            c.drawArc(oval, -50f, 100f, false, p)
        }
    }

    fun vibrate(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.16f * s, cy - 0.34f * s, cx + 0.16f * s, cy + 0.34f * s)
            c.drawRoundRect(oval, 0.06f * s, 0.06f * s, p)
            c.drawLine(cx - 0.3f * s, cy - 0.16f * s, cx - 0.3f * s, cy + 0.16f * s, p)
            c.drawLine(cx + 0.3f * s, cy - 0.16f * s, cx + 0.3f * s, cy + 0.16f * s, p)
            c.drawLine(cx - 0.42f * s, cy - 0.08f * s, cx - 0.42f * s, cy + 0.08f * s, p)
            c.drawLine(cx + 0.42f * s, cy - 0.08f * s, cx + 0.42f * s, cy + 0.08f * s, p)
        }
    }

    fun drop(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        path.reset()
        path.moveTo(cx, cy - 0.42f * s)
        path.cubicTo(cx + 0.12f * s, cy - 0.22f * s, cx + 0.32f * s, cy - 0.02f * s, cx + 0.32f * s, cy + 0.12f * s)
        path.cubicTo(cx + 0.32f * s, cy + 0.32f * s, cx + 0.16f * s, cy + 0.42f * s, cx, cy + 0.42f * s)
        path.cubicTo(cx - 0.16f * s, cy + 0.42f * s, cx - 0.32f * s, cy + 0.32f * s, cx - 0.32f * s, cy + 0.12f * s)
        path.cubicTo(cx - 0.32f * s, cy - 0.02f * s, cx - 0.12f * s, cy - 0.22f * s, cx, cy - 0.42f * s)
        path.close()
        fill(p) { c.drawPath(path, p) }
    }

    fun arrowsVertical(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx, cy - 0.4f * s, cx, cy + 0.4f * s, p)
            path.reset()
            path.moveTo(cx - 0.2f * s, cy - 0.2f * s); path.lineTo(cx, cy - 0.4f * s); path.lineTo(cx + 0.2f * s, cy - 0.2f * s)
            c.drawPath(path, p)
            path.reset()
            path.moveTo(cx - 0.2f * s, cy + 0.2f * s); path.lineTo(cx, cy + 0.4f * s); path.lineTo(cx + 0.2f * s, cy + 0.2f * s)
            c.drawPath(path, p)
        }
    }

    fun star(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        path.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 0.44f * s else 0.19f * s
            val a = Math.PI / 2 + i * Math.PI / 5
            val x = cx + r * cos(a).toFloat()
            val y = cy - r * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fill(p) { c.drawPath(path, p) }
    }

    /** Aylanma strelkalar (yangilanish) */
    fun sync(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        val r = 0.34f * s
        stroke(p) {
            oval.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(oval, -70f, 160f, false, p)
            c.drawArc(oval, 110f, 160f, false, p)
            val h = 0.15f * s
            // 90° nuqtadagi o'q (chapga harakat)
            c.drawLine(cx, cy + r, cx + 0.82f * h, cy + r - 0.57f * h, p)
            c.drawLine(cx, cy + r, cx + 0.82f * h, cy + r + 0.57f * h, p)
            // 270° nuqtadagi o'q (o'ngga harakat)
            c.drawLine(cx, cy - r, cx - 0.82f * h, cy - r - 0.57f * h, p)
            c.drawLine(cx, cy - r, cx - 0.82f * h, cy - r + 0.57f * h, p)
        }
    }

    /** Qog'oz samolyot (yuborish) */
    fun plane(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        path.reset()
        path.moveTo(cx - 0.42f * s, cy - 0.02f * s)
        path.lineTo(cx + 0.4f * s, cy - 0.36f * s)
        path.lineTo(cx + 0.18f * s, cy + 0.38f * s)
        path.lineTo(cx - 0.02f * s, cy + 0.1f * s)
        path.close()
        fill(p) { c.drawPath(path, p) }
    }

    fun bell(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.32f * s, cy + 0.2f * s)
            path.lineTo(cx - 0.26f * s, cy - 0.04f * s)
            path.cubicTo(cx - 0.26f * s, cy - 0.42f * s, cx + 0.26f * s, cy - 0.42f * s, cx + 0.26f * s, cy - 0.04f * s)
            path.lineTo(cx + 0.32f * s, cy + 0.2f * s)
            path.close()
            c.drawPath(path, p)
            c.drawLine(cx - 0.08f * s, cy + 0.32f * s, cx + 0.08f * s, cy + 0.32f * s, p)
        }
    }

    fun info(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx, cy - 0.04f * s, cx, cy + 0.3f * s, p)
        }
        fill(p) { c.drawCircle(cx, cy - 0.24f * s, 0.06f * s, p) }
    }

    fun font(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.3f * s, cy + 0.36f * s, cx, cy - 0.36f * s, p)
            c.drawLine(cx, cy - 0.36f * s, cx + 0.3f * s, cy + 0.36f * s, p)
            c.drawLine(cx - 0.17f * s, cy + 0.08f * s, cx + 0.17f * s, cy + 0.08f * s, p)
        }
    }

    /** Tarjimon: "文" va "A" ikki kartochkada */
    fun translate(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.5f * s, cy - 0.46f * s, cx + 0.06f * s, cy + 0.1f * s)
            c.drawRoundRect(oval, 0.1f * s, 0.1f * s, p)
            // ikkinchi kartochka (birinchisining ostidan chiqib turadi)
            path.reset()
            path.moveTo(cx + 0.06f * s, cy - 0.12f * s)
            path.lineTo(cx + 0.4f * s, cy - 0.12f * s)
            path.quadTo(cx + 0.5f * s, cy - 0.12f * s, cx + 0.5f * s, cy - 0.02f * s)
            path.lineTo(cx + 0.5f * s, cy + 0.38f * s)
            path.quadTo(cx + 0.5f * s, cy + 0.48f * s, cx + 0.4f * s, cy + 0.48f * s)
            path.lineTo(cx - 0.04f * s, cy + 0.48f * s)
            path.quadTo(cx - 0.14f * s, cy + 0.48f * s, cx - 0.14f * s, cy + 0.38f * s)
            path.lineTo(cx - 0.14f * s, cy + 0.1f * s)
            c.drawPath(path, p)
        }
        fill(p) {
            val oldSize = p.textSize
            val oldAlign = p.textAlign
            p.textAlign = Paint.Align.CENTER
            p.textSize = 0.4f * s
            c.drawText("文", cx - 0.22f * s, cy - 0.18f * s - (p.descent() + p.ascent()) / 2f, p)
            p.textSize = 0.42f * s
            c.drawText("A", cx + 0.18f * s, cy + 0.18f * s - (p.descent() + p.ascent()) / 2f, p)
            p.textSize = oldSize
            p.textAlign = oldAlign
        }
    }

    /** Qadash (bulavka) */
    fun pin(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, filled: Boolean = false) {
        c.save()
        c.rotate(40f, cx, cy)
        path.reset()
        path.moveTo(cx - 0.16f * s, cy - 0.44f * s)
        path.lineTo(cx + 0.16f * s, cy - 0.44f * s)
        path.lineTo(cx + 0.12f * s, cy - 0.1f * s)
        path.lineTo(cx + 0.3f * s, cy + 0.08f * s)
        path.lineTo(cx - 0.3f * s, cy + 0.08f * s)
        path.lineTo(cx - 0.12f * s, cy - 0.1f * s)
        path.close()
        if (filled) fill(p) { c.drawPath(path, p) }
        stroke(p) {
            c.drawPath(path, p)
            c.drawLine(cx, cy + 0.08f * s, cx, cy + 0.48f * s, p)
        }
        c.restore()
    }

    /** Tahrirlash (qalam) */
    fun pencil(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        c.save()
        c.rotate(45f, cx, cy)
        path.reset()
        path.moveTo(cx - 0.11f * s, cy - 0.46f * s)
        path.lineTo(cx + 0.11f * s, cy - 0.46f * s)
        path.lineTo(cx + 0.11f * s, cy + 0.26f * s)
        path.lineTo(cx, cy + 0.46f * s)
        path.lineTo(cx - 0.11f * s, cy + 0.26f * s)
        path.close()
        stroke(p) {
            c.drawPath(path, p)
            c.drawLine(cx - 0.11f * s, cy - 0.3f * s, cx + 0.11f * s, cy - 0.3f * s, p)
        }
        c.restore()
    }

    /** Mikrofon */
    fun mic(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.15f * s, cy - 0.46f * s, cx + 0.15f * s, cy + 0.12f * s)
            c.drawRoundRect(oval, 0.15f * s, 0.15f * s, p)
            oval.set(cx - 0.3f * s, cy - 0.2f * s, cx + 0.3f * s, cy + 0.3f * s)
            c.drawArc(oval, 0f, 180f, false, p)
            c.drawLine(cx, cy + 0.3f * s, cx, cy + 0.46f * s, p)
            c.drawLine(cx - 0.14f * s, cy + 0.46f * s, cx + 0.14f * s, cy + 0.46f * s, p)
        }
    }

    /** O'yin pulti (game rejimi) */
    fun gamepad(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.26f * s, cy - 0.24f * s)
            path.lineTo(cx + 0.26f * s, cy - 0.24f * s)
            path.cubicTo(cx + 0.44f * s, cy - 0.24f * s, cx + 0.5f * s, cy - 0.08f * s, cx + 0.52f * s, cy + 0.1f * s)
            path.cubicTo(cx + 0.56f * s, cy + 0.34f * s, cx + 0.42f * s, cy + 0.38f * s, cx + 0.32f * s, cy + 0.26f * s)
            path.lineTo(cx + 0.2f * s, cy + 0.12f * s)
            path.lineTo(cx - 0.2f * s, cy + 0.12f * s)
            path.lineTo(cx - 0.32f * s, cy + 0.26f * s)
            path.cubicTo(cx - 0.42f * s, cy + 0.38f * s, cx - 0.56f * s, cy + 0.34f * s, cx - 0.52f * s, cy + 0.1f * s)
            path.cubicTo(cx - 0.5f * s, cy - 0.08f * s, cx - 0.44f * s, cy - 0.24f * s, cx - 0.26f * s, cy - 0.24f * s)
            path.close()
            c.drawPath(path, p)
            // chapda: krestovina
            c.drawLine(cx - 0.36f * s, cy - 0.04f * s, cx - 0.16f * s, cy - 0.04f * s, p)
            c.drawLine(cx - 0.26f * s, cy - 0.14f * s, cx - 0.26f * s, cy + 0.06f * s, p)
        }
        fill(p) {
            // o'ngda: ikki tugma
            c.drawCircle(cx + 0.2f * s, cy - 0.01f * s, 0.055f * s, p)
            c.drawCircle(cx + 0.33f * s, cy - 0.1f * s, 0.055f * s, p)
        }
    }

    /** Suzuvchi oyna (kichik to'rtburchak katta to'rtburchak ichida) */
    fun floating(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.44f * s, cy - 0.34f * s, cx + 0.44f * s, cy + 0.34f * s)
            c.drawRoundRect(oval, 0.1f * s, 0.1f * s, p)
        }
        fill(p) {
            oval.set(cx - 0.12f * s, cy - 0.02f * s, cx + 0.32f * s, cy + 0.22f * s)
            c.drawRoundRect(oval, 0.05f * s, 0.05f * s, p)
        }
    }

    /** To'rt yo'nalishli strelka (surish) */
    fun move(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.42f * s, cy, cx + 0.42f * s, cy, p)
            c.drawLine(cx, cy - 0.42f * s, cx, cy + 0.42f * s, p)
            val a = 0.13f * s
            val e = 0.42f * s
            path.reset()
            path.moveTo(cx - e + a, cy - a); path.lineTo(cx - e, cy); path.lineTo(cx - e + a, cy + a)
            path.moveTo(cx + e - a, cy - a); path.lineTo(cx + e, cy); path.lineTo(cx + e - a, cy + a)
            path.moveTo(cx - a, cy - e + a); path.lineTo(cx, cy - e); path.lineTo(cx + a, cy - e + a)
            path.moveTo(cx - a, cy + e - a); path.lineTo(cx, cy + e); path.lineTo(cx + a, cy + e - a)
            c.drawPath(path, p)
        }
    }

    /** Burchakdan cho'zish (o'lchamni o'zgartirish) */
    fun resize(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.36f * s, cy + 0.36f * s, cx + 0.36f * s, cy - 0.36f * s, p)
            c.drawLine(cx + 0.36f * s, cy - 0.36f * s, cx + 0.06f * s, cy - 0.36f * s, p)
            c.drawLine(cx + 0.36f * s, cy - 0.36f * s, cx + 0.36f * s, cy - 0.06f * s, p)
            c.drawLine(cx - 0.36f * s, cy + 0.36f * s, cx - 0.06f * s, cy + 0.36f * s, p)
            c.drawLine(cx - 0.36f * s, cy + 0.36f * s, cx - 0.36f * s, cy + 0.06f * s, p)
        }
    }

    /** Joyiga qaytarish (pastga yopishtirish) */
    fun dock(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.4f * s, cy + 0.36f * s, cx + 0.4f * s, cy + 0.36f * s, p)
            c.drawLine(cx, cy - 0.38f * s, cx, cy + 0.16f * s, p)
            c.drawLine(cx - 0.2f * s, cy - 0.04f * s, cx, cy + 0.16f * s, p)
            c.drawLine(cx + 0.2f * s, cy - 0.04f * s, cx, cy + 0.16f * s, p)
        }
    }

    /** Matn kursori (I) va ikki tomonga strelka — matn tahrirlash paneli */
    fun textCursor(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx, cy - 0.38f * s, cx, cy + 0.38f * s, p)
            c.drawLine(cx - 0.12f * s, cy - 0.42f * s, cx + 0.12f * s, cy - 0.42f * s, p)
            c.drawLine(cx - 0.12f * s, cy + 0.42f * s, cx + 0.12f * s, cy + 0.42f * s, p)
            path.reset()
            path.moveTo(cx - 0.3f * s, cy - 0.14f * s); path.lineTo(cx - 0.44f * s, cy); path.lineTo(cx - 0.3f * s, cy + 0.14f * s)
            path.moveTo(cx + 0.3f * s, cy - 0.14f * s); path.lineTo(cx + 0.44f * s, cy); path.lineTo(cx + 0.3f * s, cy + 0.14f * s)
            c.drawPath(path, p)
        }
    }

    /** Bir qo'lda yozish: telefon ichida bir tomonga surilgan klaviatura */
    fun oneHand(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, right: Boolean = true) {
        stroke(p) {
            oval.set(cx - 0.3f * s, cy - 0.44f * s, cx + 0.3f * s, cy + 0.44f * s)
            c.drawRoundRect(oval, 0.1f * s, 0.1f * s, p)
        }
        fill(p) {
            val l = if (right) cx - 0.08f * s else cx - 0.22f * s
            oval.set(l, cy + 0.06f * s, l + 0.3f * s, cy + 0.32f * s)
            c.drawRoundRect(oval, 0.04f * s, 0.04f * s, p)
        }
    }

    /** Inkognito: shlyapa va ko'zoynak */
    fun incognito(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        fill(p) {
            path.reset()
            path.moveTo(cx - 0.3f * s, cy - 0.04f * s)
            path.lineTo(cx - 0.2f * s, cy - 0.4f * s)
            path.lineTo(cx, cy - 0.32f * s)
            path.lineTo(cx + 0.2f * s, cy - 0.4f * s)
            path.lineTo(cx + 0.3f * s, cy - 0.04f * s)
            path.close()
            c.drawPath(path, p)
            oval.set(cx - 0.5f * s, cy - 0.08f * s, cx + 0.5f * s, cy + 0.02f * s)
            c.drawRoundRect(oval, 0.05f * s, 0.05f * s, p)
        }
        stroke(p) {
            c.drawCircle(cx - 0.2f * s, cy + 0.26f * s, 0.14f * s, p)
            c.drawCircle(cx + 0.2f * s, cy + 0.26f * s, 0.14f * s, p)
            c.drawLine(cx - 0.06f * s, cy + 0.24f * s, cx + 0.06f * s, cy + 0.24f * s, p)
        }
    }

    /** Orqaga qaytarish (undo); mirror = true — qaytadan bajarish (redo) */
    fun undo(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, mirror: Boolean = false) {
        c.save()
        if (mirror) c.scale(-1f, 1f, cx, cy)
        stroke(p) {
            path.reset()
            path.moveTo(cx - 0.34f * s, cy - 0.12f * s)
            path.lineTo(cx + 0.12f * s, cy - 0.12f * s)
            path.cubicTo(cx + 0.5f * s, cy - 0.12f * s, cx + 0.5f * s, cy + 0.36f * s, cx + 0.12f * s, cy + 0.36f * s)
            path.lineTo(cx - 0.1f * s, cy + 0.36f * s)
            c.drawPath(path, p)
            path.reset()
            path.moveTo(cx - 0.16f * s, cy - 0.32f * s)
            path.lineTo(cx - 0.36f * s, cy - 0.12f * s)
            path.lineTo(cx - 0.16f * s, cy + 0.08f * s)
            c.drawPath(path, p)
        }
        c.restore()
    }

    /** Nusxa olish: ikki varaq */
    fun copy(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.18f * s, cy - 0.22f * s, cx + 0.36f * s, cy + 0.42f * s)
            c.drawRoundRect(oval, 0.08f * s, 0.08f * s, p)
            path.reset()
            path.moveTo(cx + 0.1f * s, cy - 0.32f * s)
            path.lineTo(cx + 0.1f * s, cy - 0.36f * s)
            path.quadTo(cx + 0.1f * s, cy - 0.42f * s, cx + 0.04f * s, cy - 0.42f * s)
            path.lineTo(cx - 0.3f * s, cy - 0.42f * s)
            path.quadTo(cx - 0.36f * s, cy - 0.42f * s, cx - 0.36f * s, cy - 0.36f * s)
            path.lineTo(cx - 0.36f * s, cy + 0.16f * s)
            path.quadTo(cx - 0.36f * s, cy + 0.22f * s, cx - 0.3f * s, cy + 0.22f * s)
            path.lineTo(cx - 0.26f * s, cy + 0.22f * s)
            c.drawPath(path, p)
        }
    }

    /** Kesish: qaychi */
    fun cut(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawCircle(cx - 0.22f * s, cy + 0.26f * s, 0.13f * s, p)
            c.drawCircle(cx + 0.22f * s, cy + 0.26f * s, 0.13f * s, p)
            c.drawLine(cx - 0.13f * s, cy + 0.16f * s, cx + 0.2f * s, cy - 0.42f * s, p)
            c.drawLine(cx + 0.13f * s, cy + 0.16f * s, cx - 0.2f * s, cy - 0.42f * s, p)
        }
    }

    /** Qo'yish: bufer taxtasi ustida varaq */
    fun paste(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.34f * s, cy - 0.34f * s, cx + 0.26f * s, cy + 0.44f * s)
            c.drawRoundRect(oval, 0.08f * s, 0.08f * s, p)
            oval.set(cx - 0.16f * s, cy - 0.44f * s, cx + 0.08f * s, cy - 0.28f * s)
            c.drawRoundRect(oval, 0.05f * s, 0.05f * s, p)
            c.drawLine(cx - 0.18f * s, cy - 0.04f * s, cx + 0.1f * s, cy - 0.04f * s, p)
            c.drawLine(cx - 0.18f * s, cy + 0.14f * s, cx + 0.02f * s, cy + 0.14f * s, p)
        }
    }

    /** Hammasini belgilash: nuqtali ramka */
    fun selectAll(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            val e = 0.4f * s
            val a = 0.14f * s
            path.reset()
            path.moveTo(cx - e, cy - e + a); path.lineTo(cx - e, cy - e); path.lineTo(cx - e + a, cy - e)
            path.moveTo(cx + e - a, cy - e); path.lineTo(cx + e, cy - e); path.lineTo(cx + e, cy - e + a)
            path.moveTo(cx + e, cy + e - a); path.lineTo(cx + e, cy + e); path.lineTo(cx + e - a, cy + e)
            path.moveTo(cx - e + a, cy + e); path.lineTo(cx - e, cy + e); path.lineTo(cx - e, cy + e - a)
            c.drawPath(path, p)
            c.drawLine(cx - 0.2f * s, cy - 0.1f * s, cx + 0.2f * s, cy - 0.1f * s, p)
            c.drawLine(cx - 0.2f * s, cy + 0.1f * s, cx + 0.1f * s, cy + 0.1f * s, p)
        }
    }

    /** Chiziqqa qadar strelka: dir = -1 chapga (boshiga), 1 o'ngga (oxiriga) */
    fun arrowToBar(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, dir: Int) {
        c.save()
        if (dir < 0) c.scale(-1f, 1f, cx, cy)
        stroke(p) {
            c.drawLine(cx - 0.38f * s, cy, cx + 0.22f * s, cy, p)
            path.reset()
            path.moveTo(cx - 0.02f * s, cy - 0.24f * s)
            path.lineTo(cx + 0.22f * s, cy)
            path.lineTo(cx - 0.02f * s, cy + 0.24f * s)
            c.drawPath(path, p)
            c.drawLine(cx + 0.4f * s, cy - 0.32f * s, cx + 0.4f * s, cy + 0.32f * s, p)
        }
        c.restore()
    }

    /** Ikki tomonga kengaytirish (bir qo'l rejimidan chiqish) */
    fun expand(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.42f * s, cy, cx + 0.42f * s, cy, p)
            path.reset()
            path.moveTo(cx - 0.24f * s, cy - 0.18f * s); path.lineTo(cx - 0.42f * s, cy); path.lineTo(cx - 0.24f * s, cy + 0.18f * s)
            path.moveTo(cx + 0.24f * s, cy - 0.18f * s); path.lineTo(cx + 0.42f * s, cy); path.lineTo(cx + 0.24f * s, cy + 0.18f * s)
            c.drawPath(path, p)
            c.drawLine(cx - 0.5f * s, cy - 0.34f * s, cx - 0.5f * s, cy + 0.34f * s, p)
            c.drawLine(cx + 0.5f * s, cy - 0.34f * s, cx + 0.5f * s, cy + 0.34f * s, p)
        }
    }

    /** Boshqa tomonga o'tkazish (⇄) */
    fun swapSides(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            c.drawLine(cx - 0.4f * s, cy - 0.16f * s, cx + 0.4f * s, cy - 0.16f * s, p)
            c.drawLine(cx - 0.4f * s, cy + 0.16f * s, cx + 0.4f * s, cy + 0.16f * s, p)
            path.reset()
            path.moveTo(cx + 0.22f * s, cy - 0.34f * s); path.lineTo(cx + 0.4f * s, cy - 0.16f * s); path.lineTo(cx + 0.22f * s, cy + 0.02f * s)
            path.moveTo(cx - 0.22f * s, cy - 0.02f * s); path.lineTo(cx - 0.4f * s, cy + 0.16f * s); path.lineTo(cx - 0.22f * s, cy + 0.34f * s)
            c.drawPath(path, p)
        }
    }

    /** Kalkulyator */
    fun calculator(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        stroke(p) {
            oval.set(cx - 0.32f * s, cy - 0.44f * s, cx + 0.32f * s, cy + 0.44f * s)
            c.drawRoundRect(oval, 0.08f * s, 0.08f * s, p)
            oval.set(cx - 0.18f * s, cy - 0.3f * s, cx + 0.18f * s, cy - 0.12f * s)
            c.drawRect(oval, p)
        }
        fill(p) {
            for (r in 0..1) for (col in -1..1) c.drawCircle(cx + col * 0.15f * s, cy + 0.06f * s + r * 0.18f * s, 0.045f * s, p)
        }
    }
}
