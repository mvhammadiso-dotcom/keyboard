package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

/**
 * Shisha kalit chizmasi (hamma MROS ilovalarida bir xil).
 * O'chiq: xira kapsula, oq tutqich, qizil chiziq. Yoqiq: tiniq shisha, yashil chiziq va pastida shu'la.
 * [draw] p: 0 (o'chiq) .. 1 (yoqiq), prujina sabab biroz oshib ketishi mumkin.
 */
class KalitChizma {
    private val f = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    private fun col(c: Int, a: Float) = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255f + .5f).toInt() shl 24)
    private fun lift(c: Int, t: Float): Int {
        fun ch(sh: Int): Int { val v = (c shr sh) and 255; return (v + (255 - v) * t).toInt() shl sh }
        return ch(16) or ch(8) or ch(0)
    }
    private fun lg(y0: Float, y1: Float, colors: IntArray, at: FloatArray) = LinearGradient(0f, y0, 0f, y1, colors, at, Shader.TileMode.CLAMP)
    private fun fill(sh: Shader) = f.apply { color = BLACK; shader = sh }
    private fun fill(c: Int) = f.apply { shader = null; color = c }
    private fun Canvas.pill(l: Float, t: Float, r: Float, b: Float, p: Paint) { val q = (b - t) / 2f; drawRoundRect(l, t, r, b, q, q, p) }

    fun draw(g: Canvas, x: Float, y: Float, w: Float, h: Float, p: Float, dark: Boolean, night: Boolean = false, press: Float = 0f) {
        val on = if (night) NIGHT else GREEN
        val off = if (night) DAY else RED
        val k = p.coerceIn(0f, 1f)
        val d = 1f - k
        val cy = y + h / 2f
        val save = g.save()
        val sc = .92f + .08f * p
        g.scale(sc, sc, x + w / 2f, cy)
        val r = h * .39f * (1f + .06f * press)
        val gap = h * .11f
        val kx = x + gap + h * .39f + (w - 2 * gap - h * .78f) * p
        val bl = x + h * .29f
        val br = x + w - h * .29f
        val bt = cy - h * .215f
        val bb = cy + h * .215f

        if (k > 0f) { // pastdagi shu'la
            val a = (if (dark) .62f else .5f) * k
            val n = g.save()
            g.translate((bl + br) / 2f, y + h * .86f)
            g.scale((br - bl) * .62f / 100f, h * .40f / 100f)
            g.drawCircle(0f, 0f, 100f, fill(RadialGradient(0f, 0f, 100f, intArrayOf(col(on, a), col(on, a * .55f), col(on, 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)))
            g.restoreToCount(n)
        }
        if (d > 0f) { // xira kapsula: ichkariga bosilgan
            g.pill(x, y, x + w, y + h, fill(col(if (dark) 0x26282E else 0xE5E6E9, d)))
            val e = h * .05f
            s.strokeWidth = e
            s.shader = lg(y, y + h, intArrayOf(col(BLACK, (if (dark) .5f else .17f) * d), col(BLACK, 0f), col(WHITE, 0f), col(WHITE, (if (dark) .16f else .95f) * d)), floatArrayOf(0f, .45f, .6f, 1f))
            g.pill(x + e / 2, y + e / 2, x + w - e / 2, y + h - e / 2, s)
        }
        if (k > 0f) { // shisha kapsula
            g.pill(x, y, x + w, y + h, fill(lg(y, y + h, intArrayOf(col(WHITE, (if (dark) .20f else .42f) * k), col(WHITE, (if (dark) .06f else .12f) * k), col(WHITE, (if (dark) .15f else .36f) * k)), floatArrayOf(0f, .5f, 1f))))
            s.shader = null
            s.color = col(if (dark) WHITE else 0x282E3C, (if (dark) .22f else .20f) * k)
            s.strokeWidth = h * .02f
            val e = h * .01f
            g.pill(x + e, y + e, x + w - e, y + h - e, s)
        }
        // chiziq: tutqichning chapi yoqiq, o'ngi o'chiq rangda
        g.pill(bl, bt, br, bb, fill(bar(kx, r, p, on, off, 1f, 0f)))
        s.strokeWidth = h * .03f
        s.shader = lg(bt, bb, intArrayOf(col(WHITE, .55f * k), col(WHITE, 0f), col(WHITE, 0f), col(WHITE, .35f)), floatArrayOf(0f, .3f, .75f, 1f))
        g.pill(bl + h * .02f, bt + h * .015f, br - h * .02f, bb - h * .015f, s)
        if (k > 0f) { // shisha chetidagi yaltirash
            val a = (if (dark) .6f else 1f) * k
            val e = h * .035f
            s.strokeWidth = e
            s.shader = lg(y, y + h, intArrayOf(col(WHITE, a), col(WHITE, a * .12f), col(WHITE, a * .12f), col(WHITE, a)), floatArrayOf(0f, .28f, .7f, 1f))
            g.pill(x + e, y + e, x + w - e, y + h - e, s)
        }
        // tutqich soyasi (tutqich ichiga tushmaydi)
        val sy = cy + h * .05f
        val sr = r * 1.28f
        path.rewind()
        path.fillType = Path.FillType.EVEN_ODD
        path.addCircle(kx, sy, sr, Path.Direction.CW)
        path.addCircle(kx, cy, r, Path.Direction.CW)
        g.drawPath(path, fill(RadialGradient(kx, sy, sr, intArrayOf(col(BLACK, .30f - .12f * k), col(BLACK, .30f - .12f * k), col(BLACK, 0f)), floatArrayOf(0f, .625f, 1f), Shader.TileMode.CLAMP)))
        // tutqich
        path.rewind()
        path.fillType = Path.FillType.WINDING
        path.addCircle(kx, cy, r, Path.Direction.CW)
        if (k > 0f) {
            g.drawPath(path, fill(col(if (dark) 0x464A54 else 0xE2E4E7, k)))
            val n = g.save()
            g.clipPath(path)
            lens(kx - r, cy, r, bt, bb, minOf(br, kx + r * 1.2f), h)
            g.drawPath(path, fill(bar(kx, r, p, on, off, k, .27f)))
            g.restoreToCount(n)
            g.drawCircle(kx, cy, r, fill(lg(cy - r, cy + r, intArrayOf(col(WHITE, .34f * k), col(WHITE, 0f), col(WHITE, 0f), col(WHITE, .26f * k)), floatArrayOf(0f, .4f, .7f, 1f))))
        }
        if (d > 0f) g.drawCircle(kx, cy, r, fill(lg(cy - r, cy + r, intArrayOf(col(if (dark) 0xECEDF1 else WHITE, d), col(if (dark) 0xC4C7CF else 0xF1F2F4, d)), floatArrayOf(0f, 1f))))
        s.strokeWidth = h * .03f
        s.shader = lg(cy - r, cy + r, intArrayOf(col(WHITE, .95f), col(WHITE, .35f), col(WHITE, .95f)), floatArrayOf(0f, .5f, 1f))
        g.drawCircle(kx, cy, r - h * .015f, s)
        if (k > 0f) {
            s.shader = null
            s.color = col(if (dark) BLACK else 0x1E2832, .28f * k)
            s.strokeWidth = h * .012f
            g.drawCircle(kx, cy, r, s)
        }
        s.shader = null
        g.restoreToCount(save)
    }

    private fun bar(kx: Float, r: Float, p: Float, on: Int, off: Int, a: Float, up: Float): Shader {
        val l = col(lift(if (p < .005f) off else on, up), a)
        val q = col(lift(if (p > .995f) on else off, up), a)
        return LinearGradient(kx - r * .6f, 0f, kx + r * .6f, 0f, l, q, Shader.TileMode.CLAMP)
    }

    /** Linzadan ko'ringan chiziq: tutqichning chap chetida egilib kengayadi. */
    private fun lens(l: Float, cy: Float, r: Float, bt: Float, bb: Float, e: Float, h: Float) {
        val q = (bb - bt) / 2f
        val c = h * .01f
        path.rewind()
        path.moveTo(l - 1f, cy - r * .75f)
        path.quadTo(l + r * .36f, cy - r * .75f, l + r * .30f, bt - c)
        path.quadTo(l + r * .36f, bt + c, l + r * .62f, bt)
        path.lineTo(e - q, bt)
        path.arcTo(e - 2 * q, bt, e, bb, -90f, 180f, false)
        path.lineTo(l + r * .62f, bb)
        path.quadTo(l + r * .36f, bb - c, l + r * .30f, bb + c)
        path.quadTo(l + r * .36f, cy + r * .75f, l - 1f, cy + r * .75f)
        path.close()
    }

    private companion object {
        const val WHITE = 0xFFFFFF
        const val BLACK = 0xFF000000.toInt()
        const val GREEN = 0x00C408
        const val RED = 0xFF261C
        const val NIGHT = 0x5856F5
        const val DAY = 0xFFAE00
    }
}
