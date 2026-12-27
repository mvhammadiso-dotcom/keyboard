package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ob-havo: Open-Meteo (bepul, kalitsiz). Klaviaturaga faqat shahar koordinatasi (≈1 km aniqlikda) yuboriladi —
 * yozilgan matn hech qachon yuborilmaydi.
 */
object Weather {
    const val CLEAR = 0
    const val CLOUDS = 1
    const val OVERCAST = 2
    const val FOG = 3
    const val DRIZZLE = 4
    const val RAIN = 5
    const val SNOW = 6
    const val STORM = 7

    /** Ma'lumot shundan eski bo'lsa — yangilanadi */
    const val REFRESH_MS = 30 * 60 * 1000L

    /** Shundan eski ma'lumot ko'rsatilmaydi (internet yo'q bo'lsa — eski yomg'ir "qotib" qolmasin) */
    const val STALE_MS = 3 * 60 * 60 * 1000L

    /** WMO ob-havo kodi → tur */
    fun category(code: Int): Int = when (code) {
        0, 1 -> CLEAR
        2 -> CLOUDS
        3 -> OVERCAST
        45, 48 -> FOG
        51, 53, 55, 56, 57 -> DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> RAIN
        71, 73, 75, 77, 85, 86 -> SNOW
        95, 96, 99 -> STORM
        else -> CLEAR
    }

    /** 0 yengil, 1 o'rtacha, 2 kuchli */
    fun intensity(code: Int): Int = when (code) {
        65, 67, 82, 75, 86, 99 -> 2
        63, 81, 73, 55, 57, 96 -> 1
        else -> 0
    }

    fun emoji(cat: Int, day: Boolean): String = when (cat) {
        CLEAR -> if (day) "☀️" else "🌙"
        CLOUDS -> if (day) "⛅" else "☁️"
        OVERCAST -> "☁️"
        FOG -> "🌫️"
        DRIZZLE -> "🌦️"
        RAIN -> "🌧️"
        SNOW -> "🌨️"
        else -> "⛈️"
    }

    fun nameOf(cat: Int): String = when (cat) {
        CLEAR -> "Ochiq havo"
        CLOUDS -> "Qisman bulutli"
        OVERCAST -> "Bulutli"
        FOG -> "Tuman"
        DRIZZLE -> "Shivalama yomgʻir"
        RAIN -> "Yomgʻir"
        SNOW -> "Qor"
        else -> "Momaqaldiroq"
    }

    class Now(val code: Int, val day: Boolean, val temp: Float, val wind: Float)

    class Place(val name: String, val region: String, val lat: Double, val lon: Double)

    /** O'zbekiston viloyat markazlari — qidirmasdan tanlash uchun */
    val CITIES = listOf(
        Place("Toshkent", "", 41.31, 69.28),
        Place("Samarqand", "", 39.65, 66.96),
        Place("Buxoro", "", 39.77, 64.42),
        Place("Andijon", "", 40.78, 72.34),
        Place("Namangan", "", 41.00, 71.67),
        Place("Fargʻona", "", 40.38, 71.79),
        Place("Qarshi", "", 38.86, 65.79),
        Place("Termiz", "", 37.22, 67.28),
        Place("Jizzax", "", 40.12, 67.84),
        Place("Guliston", "", 40.49, 68.78),
        Place("Navoiy", "", 40.10, 65.37),
        Place("Urganch", "", 41.55, 60.63),
        Place("Nukus", "", 42.46, 59.60),
    )

    private fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000
        con.readTimeout = 8000
        con.setRequestProperty("User-Agent", "MROS-Keyboard")
        try {
            if (con.responseCode !in 200..299) throw java.io.IOException("HTTP ${con.responseCode}")
            return con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    /** Hozirgi ob-havo (tarmoq — asosiy oqimda chaqirmang) */
    fun fetch(lat: Double, lon: Double): Now? = try {
        val url = String.format(Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                "&current=temperature_2m,weather_code,is_day,wind_speed_10m&timezone=auto", lat, lon)
        val cur = JSONObject(get(url)).getJSONObject("current")
        Now(cur.getInt("weather_code"), cur.optInt("is_day", 1) == 1,
            cur.optDouble("temperature_2m", 0.0).toFloat(), cur.optDouble("wind_speed_10m", 0.0).toFloat())
    } catch (_: Exception) {
        null
    }

    /** Shahar qidirish (null — tarmoq xatosi) */
    fun search(q: String): List<Place>? = try {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(q.trim(), "UTF-8") +
            "&count=10&language=uz&format=json"
        val arr = JSONObject(get(url)).optJSONArray("results")
        val out = ArrayList<Place>()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val region = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotBlank() }.joinToString(", ")
            out.add(Place(o.optString("name"), region, o.getDouble("latitude"), o.getDouble("longitude")))
        }
        out
    } catch (_: Exception) {
        null
    }

    /** Saqlangan ob-havo hali ishlatsa bo'ladimi */
    fun fresh(p: Prefs, now: Long = System.currentTimeMillis()): Boolean =
        p.weatherOn && p.weatherTime > 0L && now - p.weatherTime in 0..STALE_MS

    fun save(p: Prefs, n: Now) {
        p.weatherCode = n.code
        p.weatherDay = n.day
        p.weatherTemp = Math.round(n.temp)
        p.weatherWind = Math.round(n.wind)
        p.weatherTime = System.currentTimeMillis()
    }

    /** "🌧️ Yomgʻir, 12° · Toshkent" */
    fun statusText(p: Prefs): String {
        if (p.weatherCity.isEmpty()) return "Shahar tanlanmagan"
        if (p.weatherTime == 0L) return p.weatherCity + " · maʼlumot hali olinmadi"
        val cat = category(p.weatherCode)
        val old = System.currentTimeMillis() - p.weatherTime > STALE_MS
        return emoji(cat, p.weatherDay) + " " + nameOf(cat) + ", " + p.weatherTemp + "° · " + p.weatherCity +
            if (old) " (eski maʼlumot)" else ""
    }
}

/**
 * Ob-havo effekti foni: yomg'ir, qor, momaqaldiroq, tuman, bulutlar, quyosh yoki yulduzlar.
 * Hammasi vaqtdan hisoblanadi (holat saqlanmaydi).
 */
class WeatherFx(
    val cat: Int,
    private val intensity: Int,
    private val day: Boolean,
    windKmh: Float,
    private val dark: Boolean,
    private val density: Float,
) {
    val key = "$cat|$intensity|$day|${(windKmh / 10).toInt()}|$dark"

    /** Yog'ingarchilik, tuman yoki momaqaldiroq — bayram effektidan ustun turadi */
    val strong: Boolean get() = cat == Weather.FOG || cat >= Weather.DRIZZLE

    private fun dp(v: Float) = v * density

    private class P(
        val x: Float, val y: Float, val size: Float, val speed: Float, val sway: Float,
        val freq: Float, val phase: Float, val alpha: Float,
    )

    private val rnd = Random(cat * 31 + intensity)
    private fun f(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)

    /** Shamol: tomchilar qiyaligi (dx/dy) */
    private val slant = (windKmh / 70f).coerceIn(0f, 0.45f)

    private val parts: List<P> = when (cat) {
        Weather.RAIN, Weather.STORM -> {
            val n = if (cat == Weather.STORM) 110 else intArrayOf(45, 75, 110)[intensity]
            List(n) { P(rnd.nextFloat(), rnd.nextFloat(), f(10f, 18f), f(380f, 540f), 0f, 0f, 0f, f(0.35f, 0.7f)) }
        }
        Weather.DRIZZLE -> List(34) { P(rnd.nextFloat(), rnd.nextFloat(), f(5f, 9f), f(230f, 300f), 0f, 0f, 0f, f(0.3f, 0.55f)) }
        Weather.SNOW -> List(intArrayOf(32, 52, 80)[intensity]) {
            val s = f(1.1f, 3.6f)
            P(rnd.nextFloat(), rnd.nextFloat(), s, 14f + s * 9f, f(4f, 14f), f(0.25f, 0.8f), f(0f, 6.28f), f(0.5f, 0.95f))
        }
        Weather.FOG -> List(12) { i -> P(rnd.nextFloat(), (i + 0.5f) / 12f + f(-0.04f, 0.04f), f(80f, 120f), f(5f, 12f), 0f, 0f, 0f, f(0.45f, 0.75f)) }
        Weather.CLOUDS, Weather.OVERCAST -> List(if (cat == Weather.OVERCAST) 6 else 3) {
            P(rnd.nextFloat(), f(0.0f, 0.42f), f(0.8f, 1.25f), f(6f, 13f), 0f, 0f, 0f, 1f)
        }
        else -> if (day) emptyList() else List(34) {
            P(rnd.nextFloat(), rnd.nextFloat() * 0.92f, f(0.7f, 2.1f), 0f, 0f, f(0.3f, 1.1f), f(0f, 6.28f), f(0.45f, 1f))
        }
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private var shaderW = 0
    private var fogShader: RadialGradient? = null
    private var sunShader: RadialGradient? = null

    private fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    /** Yumaloq burchakli klaviaturada yuqori qirra (quyosh burchakdan ichkariroq turadi) */
    private var edge: TopEdge? = null

    fun draw(c: Canvas, w: Int, h: Int, timeMs: Long, edge: TopEdge? = null) {
        if (w <= 0 || h <= 0) return
        this.edge = edge?.takeIf { it.active }
        if (w != shaderW) {
            shaderW = w
            val fogCol = if (dark) 0x30FFFFFF else 0x8CFFFFFF.toInt()
            fogShader = RadialGradient(0f, 0f, dp(100f), fogCol, fogCol and 0x00FFFFFF, Shader.TileMode.CLAMP)
            sunShader = RadialGradient(0f, 0f, dp(150f), intArrayOf(0x66FFD54F, 0x22FFB74D, 0x00FFB74D),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        val fw = w.toFloat()
        val fh = h.toFloat()
        val t = timeMs / 1000.0
        when (cat) {
            Weather.RAIN, Weather.DRIZZLE -> drawRain(c, fw, fh, t)
            Weather.STORM -> {
                drawRain(c, fw, fh, t)
                drawLightning(c, fw, fh, t)
            }
            Weather.SNOW -> drawSnow(c, fw, fh, t)
            Weather.FOG -> drawFog(c, fw, fh, t)
            Weather.CLOUDS, Weather.OVERCAST -> drawClouds(c, fw, fh, t)
            else -> if (day) drawSun(c, fw, t) else drawStars(c, fw, fh, t)
        }
    }

    // ---------------- yomg'ir ----------------
    private fun drawRain(c: Canvas, w: Float, h: Float, t: Double) {
        val col = if (dark) 0xBFD8FF else 0x56708F
        line.strokeWidth = dp(if (cat == Weather.DRIZZLE) 0.9f else 1.1f)
        val margin = dp(20f)
        val travel = h + margin
        val extra = h * slant // qiya tushganda chetdan ham kirsin
        for ((i, p) in parts.withIndex()) {
            val speed = p.speed * density
            val s = ((p.y * travel + t * speed) % travel).toFloat()
            val y = s - margin
            val len = dp(p.size)
            val x = p.x * (w + extra) - extra + y * slant
            line.color = alpha(col, p.alpha)
            c.drawLine(x, y, x + len * slant, y + len, line)
            // har uchinchi tomchi pastga tushganda kichik sachrash
            if (i % 3 == 0 && cat != Weather.DRIZZLE) {
                val age = (s / speed)
                if (age < 0.28f) {
                    val k = age / 0.28f
                    val lx = p.x * (w + extra) - extra + h * slant
                    val r = dp(2f) + dp(5f) * k
                    line.color = alpha(col, p.alpha * (1f - k) * 0.8f)
                    line.strokeWidth = dp(0.8f)
                    c.drawOval(lx - r, h - dp(3f) - r * 0.35f, lx + r, h - dp(3f) + r * 0.35f, line)
                    line.strokeWidth = dp(1.1f)
                }
            }
        }
    }

    // ---------------- chaqmoq ----------------
    private fun drawLightning(c: Canvas, w: Float, h: Float, t: Double) {
        val period = 7.0
        val n = floor(t / period).toLong()
        val r = Random(n * 7919L + 13L)
        val at = n * period + 1.0 + r.nextDouble() * 4.0
        val age = (t - at).toFloat()
        if (age < 0f || age > 0.6f) return
        // ikki marta yaltiraydi
        val a = maxOf(0f, 1f - age / 0.14f) + 0.7f * maxOf(0f, 1f - abs(age - 0.24f) / 0.1f)
        if (a <= 0f) return
        fill.color = alpha(if (dark) 0xE8F0FF else 0xFFFFFF, 0.24f * min(1f, a))
        c.drawRect(0f, 0f, w, h, fill)
        // chaqmoq chizig'i
        var x = w * (0.15f + r.nextFloat() * 0.7f)
        var y = 0f
        path.reset()
        path.moveTo(x, y)
        val end = h * (0.45f + r.nextFloat() * 0.3f)
        while (y < end) {
            y += dp(10f + r.nextFloat() * 14f)
            x += dp((r.nextFloat() - 0.5f) * 22f)
            path.lineTo(x, y)
        }
        line.color = alpha(0xCFE0FF, 0.35f * min(1f, a))
        line.strokeWidth = dp(5f)
        c.drawPath(path, line)
        line.color = alpha(0xFFFFFF, 0.95f * min(1f, a))
        line.strokeWidth = dp(1.6f)
        c.drawPath(path, line)
    }

    // ---------------- qor ----------------
    private fun drawSnow(c: Canvas, w: Float, h: Float, t: Double) {
        // oq fonda oq qor ko'rinmaydi — och ko'k-kulrang
        val col = if (dark) 0xFFFFFF else 0x9FB2CC
        val margin = dp(8f)
        val travel = h + margin * 2f
        for (p in parts) {
            val y = ((p.y * travel + t * p.speed * density) % travel).toFloat() - margin
            var x = p.x * w + (sin(t * p.freq * 2.0 * PI + p.phase) * p.sway * density).toFloat() + y * slant
            x = ((x % w) + w) % w
            if (!dark) {
                // oq fonda qor ko'rinsin — yengil kulrang soya
                fill.color = alpha(0x6F84A3, p.alpha * 0.3f)
                c.drawCircle(x, y + dp(0.6f), dp(p.size) * 0.7f, fill)
            }
            if (p.size > 2.8f) {
                line.color = alpha(col, p.alpha)
                line.strokeWidth = dp(0.8f)
                val len = dp(p.size) * 1.2f
                val rot = t * 0.3 + p.phase
                for (k in 0 until 3) {
                    val a = rot + k * PI / 3.0
                    val dx = (cos(a) * len).toFloat()
                    val dy = (sin(a) * len).toFloat()
                    c.drawLine(x - dx, y - dy, x + dx, y + dy, line)
                }
            } else {
                fill.color = alpha(col, p.alpha)
                c.drawCircle(x, y, dp(p.size) * 0.62f, fill)
            }
        }
    }

    // ---------------- tuman ----------------
    private fun drawFog(c: Canvas, w: Float, h: Float, t: Double) {
        val sh = fogShader ?: return
        fill.shader = sh
        for (p in parts) {
            val span = w + dp(300f)
            val x = (((p.x * span + t * p.speed * density) % span).toFloat()) - dp(150f)
            val y = p.y * h
            val pulse = 0.75f + 0.25f * sin(t * 0.4 + p.x * 9.0).toFloat()
            c.save()
            c.translate(x, y)
            c.scale(2.4f * p.size / 90f, 0.7f * p.size / 90f)
            fill.alpha = (255 * p.alpha * pulse).toInt()
            c.drawCircle(0f, 0f, dp(100f), fill)
            c.restore()
        }
        fill.shader = null
        fill.alpha = 255
    }

    // ---------------- bulutlar ----------------
    private fun drawClouds(c: Canvas, w: Float, h: Float, t: Double) {
        val over = cat == Weather.OVERCAST
        val col = if (dark) (if (over) 0x2AE6ECF5 else 0x26FFFFFF) else (if (over) 0xB8F4F6FA.toInt() else 0xCCFFFFFF.toInt())
        for (p in parts) {
            val s = dp(34f) * p.size
            val span = w + s * 4f
            val x = ((p.x * span + t * p.speed * density) % span).toFloat() - s * 2f
            val y = p.y * h + s * 0.6f
            if (!dark) {
                fill.color = 0x0E1A2A40
                cloud(c, x, y + dp(3f), s)
            }
            fill.color = col
            cloud(c, x, y, s)
        }
    }

    private fun cloud(c: Canvas, x: Float, y: Float, s: Float) {
        path.reset()
        path.addCircle(x - s * 0.55f, y, s * 0.45f, Path.Direction.CW)
        path.addCircle(x, y - s * 0.22f, s * 0.6f, Path.Direction.CW)
        path.addCircle(x + s * 0.6f, y + s * 0.02f, s * 0.42f, Path.Direction.CW)
        path.addRoundRect(x - s * 0.95f, y, x + s * 0.98f, y + s * 0.42f, s * 0.21f, s * 0.21f, Path.Direction.CW)
        path.fillType = Path.FillType.WINDING
        // bir-birini qoplaganda qalinlashmasin — bitta shakl qilib chizamiz
        c.drawPath(path, fill)
    }

    // ---------------- quyosh ----------------
    private fun drawSun(c: Canvas, w: Float, t: Double) {
        // yumaloq burchakda quyosh yoydan ichkariroq — gardishi kesilib qolmaydi
        val e = edge
        val cx = w - maxOf(dp(26f), if (e != null) e.margin + e.rx else 0f)
        val cy = dp(8f) + (e?.y(cx, w) ?: 0f)
        val sh = sunShader ?: return
        c.save()
        c.translate(cx, cy)
        fill.shader = sh
        c.drawCircle(0f, 0f, dp(150f), fill)
        fill.shader = null
        // sekin aylanadigan nurlar
        val rot = (t * 6.0) % 360.0
        c.rotate(rot.toFloat())
        line.strokeWidth = dp(2.2f)
        for (k in 0 until 10) {
            val a = k * PI / 5.0
            val pulse = 0.5f + 0.5f * sin(t * 1.3 + k).toFloat()
            line.color = alpha(0xFFD54F, 0.18f + 0.14f * pulse)
            val r1 = dp(30f)
            val r2 = dp(52f + 10f * pulse)
            c.drawLine((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat(), (cos(a) * r2).toFloat(), (sin(a) * r2).toFloat(), line)
        }
        fill.color = 0xE6FFD54F.toInt()
        c.drawCircle(0f, 0f, dp(19f), fill)
        fill.color = 0x66FFF59D
        c.drawCircle(-dp(5f), dp(5f), dp(9f), fill)
        c.restore()
    }

    // ---------------- yulduzlar (ochiq tun) ----------------
    private fun drawStars(c: Canvas, w: Float, h: Float, t: Double) {
        val col = if (dark) 0xFFFFFF else 0x8A9BB8
        for (p in parts) {
            val tw = (0.5 + 0.5 * sin(t * p.freq * 2.0 * PI + p.phase)).toFloat()
            val a = p.alpha * (0.25f + 0.75f * tw)
            val px = p.x * w
            val py = p.y * h
            fill.color = alpha(col, a)
            c.drawCircle(px, py, dp(p.size) * 0.6f, fill)
            if (p.size > 1.7f) {
                line.color = alpha(col, a * 0.7f)
                line.strokeWidth = dp(0.6f)
                val l = dp(p.size) * 2.1f
                c.drawLine(px - l, py, px + l, py, line)
                c.drawLine(px, py - l, px, py + l, line)
            }
        }
    }
}
