package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Bayram mavzulari: Yangi yil (qor, archa chiroqlari), Navro'z (gulbarglar, lolalar),
 * Ramazon (oy, yulduzlar, oltin nur). "Avto" — o'z vaqtida o'zi yoqiladi.
 */
object Festive {
    const val NEWYEAR = "newyear"
    const val NAVRUZ = "navruz"
    const val RAMADAN = "ramadan"

    /** Sozlama: 0 avto, 1 o'chiq, 2 Yangi yil, 3 Navro'z, 4 Ramazon */
    val MODE_LABELS = listOf("Avto", "Oʻchiq", "🎄", "🌷", "🌙")

    fun nameOf(id: String?): String = when (id) {
        NEWYEAR -> "Yangi yil"
        NAVRUZ -> "Navroʻz"
        RAMADAN -> "Ramazon"
        else -> ""
    }

    private fun c(v: Long) = v.toInt()

    private val PRESETS = mapOf(
        NEWYEAR to ThemePreset(NEWYEAR, "Yangi yil", true, intArrayOf(c(0xFF06162B), c(0xFF0A2540), c(0xFF0F3D33)),
            0x33FFFFFF, 0x1AFFFFFF, c(0xFFFF6B6B), c(0xFFD32F2F), c(0xFFFFFFFF)),
        NAVRUZ to ThemePreset(NAVRUZ, "Navroʻz", false, intArrayOf(c(0xFFE6F7EC), c(0xFFFDF1F5), c(0xFFFADCE6)),
            c(0xC8FFFFFF), 0x70FFFFFF, c(0xFF66BB6A), c(0xFF2E7D32), c(0xFF1F3322)),
        RAMADAN to ThemePreset(RAMADAN, "Ramazon", true, intArrayOf(c(0xFF070B1F), c(0xFF121A3F), c(0xFF231A45)),
            0x30FFE7A8, 0x17FFE7A8, c(0xFFF5D77A), c(0xFFC9A227), c(0xFFFFF4D6)),
    )

    fun preset(id: String?): ThemePreset? = if (id == null) null else PRESETS[id]

    /** Hozir qaysi bayram mavzusi ko'rinadi (null — yo'q) */
    fun active(mode: Int, now: Long = System.currentTimeMillis()): String? = when (mode) {
        1 -> null
        2 -> NEWYEAR
        3 -> NAVRUZ
        4 -> RAMADAN
        else -> auto(now)
    }

    /** Taqvim bo'yicha: Ramazon oyi + Hayitning 3 kuni, Navro'z 14–28 mart, Yangi yil 15 dekabr – 14 yanvar */
    fun auto(now: Long): String? {
        if (isRamadanOrEid(now)) return RAMADAN
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val m = cal.get(Calendar.MONTH)
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return when {
            m == Calendar.DECEMBER && d >= 15 -> NEWYEAR
            m == Calendar.JANUARY && d <= 14 -> NEWYEAR
            m == Calendar.MARCH && d in 14..28 -> NAVRUZ
            else -> null
        }
    }

    private fun isRamadanOrEid(now: Long): Boolean = try {
        val ic = android.icu.util.IslamicCalendar()
        ic.calculationType = android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        ic.timeInMillis = now
        val m = ic.get(android.icu.util.Calendar.MONTH)
        val d = ic.get(android.icu.util.Calendar.DAY_OF_MONTH)
        m == android.icu.util.IslamicCalendar.RAMADAN || (m == android.icu.util.IslamicCalendar.SHAWWAL && d <= 3)
    } catch (_: Throwable) {
        false
    }

    /** Archa chiroqlari ranglari */
    val GARLAND = intArrayOf(c(0xFFFF3B30), c(0xFFFFD60A), c(0xFF34C759), c(0xFF32ADFF), c(0xFFFF6FD8))
    const val GOLD = 0xFFF5D77A.toInt()
}

/**
 * Bayram effektlari foni: qor / gulbarglar / yulduzlar. Harakat vaqtga bog'liq (holat saqlanmaydi),
 * shuning uchun kadr tushib qolsa ham silliq.
 */
class FestiveFx(val kind: String, private val density: Float) {
    private fun dp(v: Float) = v * density

    private class P(
        val x: Float, val y: Float, val size: Float, val speed: Float, val sway: Float,
        val freq: Float, val phase: Float, val color: Int, val alpha: Float, val spin: Float,
    )

    private val rnd = Random(kind.hashCode())
    private val parts: List<P>
    private val sparks: List<P>
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val oval = RectF()
    private var cacheW = 0
    private var cacheH = 0
    private val drift = Path()
    private val moon = Path()

    init {
        fun f(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
        parts = when (kind) {
            Festive.NEWYEAR -> List(46) {
                val s = f(1.1f, 3.6f)
                P(rnd.nextFloat(), rnd.nextFloat(), s, 10f + s * 8f, f(4f, 14f), f(0.25f, 0.8f), f(0f, 6.28f),
                    0xFFFFFF, f(0.45f, 0.95f), f(-0.4f, 0.4f))
            }
            Festive.NAVRUZ -> List(26) {
                val leaf = rnd.nextFloat() < 0.2f
                val pal = intArrayOf(0xF48FB1, 0xF06292, 0xF8BBD0, 0xEC407A)
                P(rnd.nextFloat(), rnd.nextFloat(), f(2.6f, 4.6f), f(12f, 28f), f(10f, 24f), f(0.2f, 0.55f), f(0f, 6.28f),
                    if (leaf) 0x66BB6A else pal[rnd.nextInt(pal.size)], f(0.7f, 0.95f), f(-0.6f, 0.6f))
            }
            else -> List(42) {
                P(rnd.nextFloat(), rnd.nextFloat() * 0.9f, f(0.7f, 2.3f), 0f, 0f, f(0.3f, 1.1f), f(0f, 6.28f),
                    if (rnd.nextFloat() < 0.6f) 0xFFF4D6 else 0xF5D77A, f(0.5f, 1f), 0f)
            }
        }
        // Ramazon: sekin ko'tariladigan oltin zarralar
        sparks = if (kind == Festive.RAMADAN) List(12) {
            P(rnd.nextFloat(), rnd.nextFloat(), f(0.8f, 1.6f), f(6f, 14f), f(3f, 8f), f(0.2f, 0.5f), f(0f, 6.28f),
                0xF5D77A, f(0.4f, 0.8f), 0f)
        } else emptyList()
    }

    private fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    /** [w]x[h] — klaviatura foni o'lchami (0,0 — chap yuqori burchak) */
    /** Yumaloq burchakli klaviaturada yuqori qirra (girlyanda shu bo'ylab osiladi); null — to'g'ri qirra */
    private var edge: TopEdge? = null

    fun draw(c: Canvas, w: Int, h: Int, timeMs: Long, edge: TopEdge? = null) {
        if (w <= 0 || h <= 0) return
        this.edge = edge?.takeIf { it.active }
        if (w != cacheW || h != cacheH) {
            cacheW = w
            cacheH = h
            buildStatic(w.toFloat(), h.toFloat())
        }
        val t = timeMs / 1000.0
        when (kind) {
            Festive.NEWYEAR -> drawNewYear(c, w.toFloat(), h.toFloat(), t)
            Festive.NAVRUZ -> drawNavruz(c, w.toFloat(), h.toFloat(), t)
            else -> drawRamadan(c, w.toFloat(), h.toFloat(), t)
        }
    }

    private fun buildStatic(w: Float, h: Float) {
        // qor uyumi (pastki chetda)
        drift.reset()
        drift.moveTo(0f, h)
        var x = 0f
        val r = Random(7)
        drift.lineTo(0f, h - dp(5f))
        while (x < w) {
            val bw = dp(26f + r.nextFloat() * 30f)
            val bh = dp(3f + r.nextFloat() * 5f)
            drift.quadTo(x + bw / 2f, h - dp(5f) - bh, x + bw, h - dp(5f))
            x += bw
        }
        drift.lineTo(w, h)
        drift.close()
        // yarim oy
        moon.reset()
        val mr = dp(15f)
        val mx = w - dp(30f)
        val my = dp(24f)
        val a = Path().apply { addCircle(mx, my, mr, Path.Direction.CW) }
        val b = Path().apply { addCircle(mx + mr * 0.45f, my - mr * 0.18f, mr * 0.86f, Path.Direction.CW) }
        moon.op(a, b, Path.Op.DIFFERENCE)
    }

    private fun fallY(p: P, h: Float, t: Double, margin: Float): Float {
        val travel = h + margin * 2f
        val y = (p.y * travel + t * p.speed * density) % travel
        return y.toFloat() - margin
    }

    private fun swayX(p: P, w: Float, t: Double): Float =
        p.x * w + (sin(t * p.freq * 2.0 * PI + p.phase) * p.sway * density).toFloat()

    // ---------------- Yangi yil ----------------
    private fun drawNewYear(c: Canvas, w: Float, h: Float, t: Double) {
        // archa chiroqlari (girlyanda) — yuqori chetda
        val seg = dp(92f)
        val sag = dp(7f)
        line.strokeWidth = dp(1f)
        line.color = 0x8C2E4A3A.toInt()
        path.reset()
        val e = edge
        var x = 0f
        if (e == null) {
            path.moveTo(0f, dp(2f))
            while (x < w) {
                path.quadTo(x + seg / 2f, dp(2f) + sag * 2f, x + seg, dp(2f))
                x += seg
            }
        } else {
            // yumaloq burchak: sim qirra bo'ylab egilib tushadi (aks holda yoy uni kesib qo'yardi)
            val step = dp(3f)
            path.moveTo(0f, dp(2f) + e.y(0f, w))
            while (x < w) {
                x = minOf(x + step, w)
                val f = (x % seg) / seg
                path.lineTo(x, dp(2f) + sag * 4f * f * (1f - f) + e.y(x, w))
            }
        }
        c.drawPath(path, line)
        val gap = dp(23f)
        var i = 0
        var bx = gap / 2f
        while (bx < w) {
            val frac = (bx % seg) / seg
            val by = dp(2f) + sag * 2f * frac * (1f - frac) * 2f + dp(3.2f) + (e?.y(bx, w) ?: 0f)
            val tw = (0.5 + 0.5 * sin(t * 2.0 * PI / 1.4 + i * 1.7)).toFloat()
            val level = 0.3f + 0.7f * tw * tw
            val col = Festive.GARLAND[i % Festive.GARLAND.size]
            fill.color = alpha(col, 0.16f * level)
            c.drawCircle(bx, by, dp(7f), fill)
            fill.color = alpha(col, 0.32f * level)
            c.drawCircle(bx, by, dp(4.2f), fill)
            fill.color = alpha(col, 0.55f + 0.45f * level)
            c.drawCircle(bx, by, dp(2.4f), fill)
            bx += gap
            i++
        }
        // qor parchalari
        for (p in parts) {
            val y = fallY(p, h, t, dp(8f))
            val px = swayX(p, w, t)
            if (p.size > 2.7f) {
                // katta parcha — olti qirrali yulduzcha
                line.color = alpha(0xFFFFFF, p.alpha)
                line.strokeWidth = dp(0.8f)
                val len = dp(p.size) * 1.25f
                val rot = t * p.spin + p.phase
                for (k in 0 until 3) {
                    val a = rot + k * PI / 3.0
                    val dx = (kotlin.math.cos(a) * len).toFloat()
                    val dy = (sin(a) * len).toFloat()
                    c.drawLine(px - dx, y - dy, px + dx, y + dy, line)
                }
                fill.color = alpha(0xFFFFFF, p.alpha)
                c.drawCircle(px, y, dp(0.9f), fill)
            } else {
                fill.color = alpha(0xFFFFFF, p.alpha)
                c.drawCircle(px, y, dp(p.size) * 0.62f, fill)
            }
        }
        // pastda qor uyumi
        fill.color = 0xD9F4F8FF.toInt()
        c.drawPath(drift, fill)
    }

    // ---------------- Navro'z ----------------
    private fun drawNavruz(c: Canvas, w: Float, h: Float, t: Double) {
        // pastda lolalar
        val n = (w / dp(64f)).toInt().coerceAtLeast(4)
        val cols = intArrayOf(0xFFE53935.toInt(), 0xFFFF7043.toInt(), 0xFFEC407A.toInt(), 0xFFFFCA28.toInt())
        for (i in 0 until n) {
            val bx = (i + 0.5f) * w / n + dp(((i * 37) % 17 - 8).toFloat())
            val sway = (sin(t * 0.9 + i * 1.3) * 5.0).toFloat()
            c.save()
            c.rotate(sway, bx, h)
            line.color = 0xFF43A047.toInt()
            line.strokeWidth = dp(1.6f)
            c.drawLine(bx, h, bx, h - dp(15f), line)
            fill.color = 0xFF66BB6A.toInt()
            oval.set(bx - dp(6f), h - dp(9f), bx, h - dp(5f))
            c.drawOval(oval, fill)
            // lola kosachasi
            fill.color = cols[i % cols.size]
            val top = h - dp(24f)
            path.reset()
            path.moveTo(bx - dp(4.2f), top + dp(3f))
            path.lineTo(bx - dp(2f), top + dp(5.5f))
            path.lineTo(bx, top)
            path.lineTo(bx + dp(2f), top + dp(5.5f))
            path.lineTo(bx + dp(4.2f), top + dp(3f))
            path.quadTo(bx + dp(4.6f), top + dp(10f), bx, top + dp(10.5f))
            path.quadTo(bx - dp(4.6f), top + dp(10f), bx - dp(4.2f), top + dp(3f))
            path.close()
            c.drawPath(path, fill)
            c.restore()
        }
        // uchayotgan gulbarglar
        for (p in parts) {
            val y = fallY(p, h, t, dp(10f))
            val px = swayX(p, w, t)
            val rot = ((t * p.spin * 120.0 + p.phase * 57.0) % 360.0).toFloat()
            c.save()
            c.rotate(rot, px, y)
            fill.color = alpha(p.color, p.alpha)
            val s = dp(p.size)
            if (p.color == 0x66BB6A) oval.set(px - s * 1.3f, y - s * 0.4f, px + s * 1.3f, y + s * 0.4f)
            else oval.set(px - s, y - s * 0.62f, px + s, y + s * 0.62f)
            c.drawOval(oval, fill)
            c.restore()
        }
    }

    // ---------------- Ramazon ----------------
    private fun drawRamadan(c: Canvas, w: Float, h: Float, t: Double) {
        // miltillaydigan yulduzlar
        for (p in parts) {
            val tw = (0.5 + 0.5 * sin(t * p.freq * 2.0 * PI + p.phase)).toFloat()
            val a = p.alpha * (0.25f + 0.75f * tw)
            val px = p.x * w
            val py = p.y * h
            fill.color = alpha(p.color, a)
            c.drawCircle(px, py, dp(p.size) * 0.6f, fill)
            if (p.size > 1.8f) {
                line.color = alpha(p.color, a * 0.8f)
                line.strokeWidth = dp(0.6f)
                val l = dp(p.size) * 2.2f
                c.drawLine(px - l, py, px + l, py, line)
                c.drawLine(px, py - l, px, py + l, line)
            }
        }
        // yarim oy va uning nuri
        val mr = dp(15f)
        val mx = w - dp(30f)
        val my = dp(24f)
        fill.color = 0x14F5D77A
        c.drawCircle(mx, my, mr * 2.1f, fill)
        fill.color = 0x22F5D77A
        c.drawCircle(mx, my, mr * 1.45f, fill)
        fill.color = 0xF2FFE9A8.toInt()
        c.drawPath(moon, fill)
        // ko'tariladigan oltin zarralar
        for (p in sparks) {
            val travel = h + dp(16f)
            val y = h - ((p.y * travel + t * p.speed * density) % travel).toFloat() + dp(8f)
            val px = swayX(p, w, t)
            val fade = (y / h).coerceIn(0f, 1f)
            fill.color = alpha(p.color, p.alpha * fade)
            c.drawCircle(px, y, dp(p.size), fill)
        }
    }
}
