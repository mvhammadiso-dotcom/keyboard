package uz.mros.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Klaviatura mushugi: bo'sh joy tugmasida yashaydi. Yozganingizga qarab qaraydi, Enter'da sakraydi,
 * ⌫ da qulog'ini yotqizadi, yozmasangiz uxlab qoladi, ba'zan u yoqdan-bu yoqqa yuradi.
 * Yozilgan harflar soniga qarab o'sadi (mushukcha → qirol mushuk).
 * Hamma narsa birlik koordinatalarda chiziladi: u = mushuk balandligi / 26.
 */
class KeyboardCat(private val density: Float) {

    companion object {
        val LEVELS = longArrayOf(0L, 1_000L, 5_000L, 20_000L, 50_000L)
        val NAMES = listOf("Mushukcha", "Yosh mushuk", "Mushuk", "Katta mushuk", "Qirol mushuk")
        val COATS = listOf("Malla", "Kulrang", "Qora", "Oq")
        private val SCALE = floatArrayOf(0.74f, 0.83f, 0.91f, 1f, 1f)

        fun levelOf(chars: Long): Int {
            var l = 0
            for (i in LEVELS.indices) if (chars >= LEVELS[i]) l = i
            return l
        }

        /** "Yosh mushuk · 1 234 harf · keyingisiga 3 766" */
        fun describe(chars: Long): String {
            val l = levelOf(chars)
            val next = LEVELS.getOrNull(l + 1)
            val fmt = { v: Long -> String.format(java.util.Locale.US, "%,d", v).replace(',', ' ') }
            return NAMES[l] + " · " + fmt(chars) + " harf" + if (next != null) " · keyingi darajagacha " + fmt(next - chars) else " · eng yuqori daraja 👑"
        }

        private val BODY = intArrayOf(0xFFF2A24A.toInt(), 0xFF9EA7B2.toInt(), 0xFF2E2E35.toInt(), 0xFFF8F8F4.toInt())
        private val DARK = intArrayOf(0xFFCF7A28.toInt(), 0xFF6D7784.toInt(), 0xFF17171B.toInt(), 0xFFC9C9C2.toInt())
        private val LIGHT = intArrayOf(0xFFFFE3BC.toInt(), 0xFFE4E8EC.toInt(), 0xFF4C4C56.toInt(), 0xFFFFFFFF.toInt())
        private const val PINK = 0xFFF4A1B4.toInt()
        private const val EYE = 0xFF26262A.toInt()
        private const val GOLD_EYE = 0xFFF2CF3E.toInt()
    }

    private enum class State { SIT, WALK, SLEEP, YAWN }

    var coat = 0
    var chars = 0L
    /** Inkognitoda harflar sanalmaydi */
    var countAllowed: () -> Boolean = { true }
    var onLevelUp: ((Int) -> Unit)? = null

    private var state = State.SIT
    private var stateStart = 0L
    private var lastActivity = 0L
    /** Mushuk markazi — bo'sh joy kengligiga nisbatan (0..1) */
    private var pos = 0.86f
    private var target = 0.86f
    private var facing = 1
    private var lastWalkTime = 0L
    private var nextWalk = 0L
    private var lookX = 0f
    private var lookY = 0f
    private var lookUntil = 0L
    private var hopStart = 0L
    private var earsFlatUntil = 0L
    private var levelUpStart = 0L
    private val hearts = ArrayList<Long>()
    private var sessionChars = 0
    private val rnd = Random(System.nanoTime())
    private val blinkSeed = rnd.nextInt(3000)

    /** Oxirgi chizilgan joy — tugma bosilganda qarash yo'nalishi uchun */
    private var catX = 0f
    private var catY = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val oval = RectF()

    private fun dp(v: Float) = v * density

    // ================= hodisalar =================

    fun onKey(type: KeyType, x: Float, y: Float, now: Long) {
        lastActivity = now
        if (state == State.SLEEP) {
            state = State.YAWN
            stateStart = now
        }
        lookX = ((x - catX) / dp(110f)).coerceIn(-1f, 1f)
        lookY = if (y < catY - dp(10f)) -1f else 0f
        lookUntil = now + 1500L
        when (type) {
            KeyType.ENTER -> if (state == State.SIT) hopStart = now
            KeyType.BACKSPACE -> earsFlatUntil = now + 450L
            KeyType.CHAR -> if (countAllowed()) {
                val before = levelOf(chars)
                chars++
                sessionChars++
                val after = levelOf(chars)
                if (after > before) {
                    levelUpStart = now
                    onLevelUp?.invoke(after)
                } else if (sessionChars % 150 == 0) {
                    hearts.add(now)
                }
            }
            else -> {}
        }
    }

    // ================= chizish =================

    /**
     * [r] — bo'sh joy tugmasi, [labelHalf] — undagi yozuv kengligining yarmi (mushuk uni to'smasin).
     * [animate] false — game rejimi: qimirlamaydi. Qaytaradi: keyingi kadrgacha ms (-1 — kerak emas).
     */
    fun draw(c: Canvas, r: RectF, labelHalf: Float, themeDark: Boolean, now: Long, animate: Boolean): Long {
        if (r.width() < dp(60f)) return -1L
        if (stateStart == 0L) {
            stateStart = now
            lastActivity = now
            nextWalk = now + 8000L
        }
        val level = levelOf(chars)
        val catH = min(r.height() * 0.82f, dp(34f)) * SCALE[level]
        val u = catH / 26f
        val half = 9f * u
        val pad = dp(6f)
        // ruxsat etilgan joylar: yozuvning chap va o'ng tomoni
        val w = r.width()
        val lMin = (pad + half) / w
        val lMax = (w / 2f - labelHalf - dp(6f) - half) / w
        val rMin = (w / 2f + labelHalf + dp(6f) + half) / w
        val rMax = (w - pad - half) / w
        val leftOk = lMax > lMin
        val rightOk = rMax > rMin

        if (animate) step(now, w, leftOk, lMin, lMax, rightOk, rMin, rMax)
        else if (state != State.SLEEP) state = State.SIT

        if (!rightOk && !leftOk) pos = rMax.coerceAtLeast(0.5f)
        val x = r.left + pos * w
        val ground = r.bottom - r.height() * 0.1f
        catX = x
        catY = ground - catH / 2f
        val ci = coat.coerceIn(0, 3)

        var hop = 0f
        if (hopStart != 0L) {
            val k = (now - hopStart) / 380f
            if (k >= 1f) hopStart = 0L else hop = sin(PI * k).toFloat() * 6f
        }

        c.save()
        c.translate(x, ground)
        c.scale(u, u)
        stroke.color = outlineColor(ci, themeDark)
        val t = now / 1000.0
        when (state) {
            State.WALK -> drawWalk(c, ci, t, themeDark, level)
            State.SLEEP -> drawSleep(c, ci, t, themeDark, level)
            else -> {
                c.translate(0f, -hop)
                val yawn = state == State.YAWN
                drawSit(c, ci, t, now, themeDark, level, yawn)
                c.translate(0f, hop)
            }
        }
        drawHearts(c, now)
        drawLevelUp(c, now)
        c.restore()

        if (!animate) return -1L
        return when {
            state == State.WALK || hopStart != 0L || hearts.isNotEmpty() || now - levelUpStart < 1600L -> 33L
            state == State.SLEEP -> 110L
            else -> 60L
        }
    }

    private fun step(now: Long, w: Float, leftOk: Boolean, lMin: Float, lMax: Float, rightOk: Boolean, rMin: Float, rMax: Float) {
        // joy torayib qolsa (til nomi o'zgardi) — eng yaqin ruxsat etilgan joyga
        fun clampToZone(p: Float): Float {
            val inL = leftOk && p in lMin..lMax
            val inR = rightOk && p in rMin..rMax
            if (inL || inR) return p
            val cand = ArrayList<Float>()
            if (leftOk) cand.add(p.coerceIn(lMin, lMax))
            if (rightOk) cand.add(p.coerceIn(rMin, rMax))
            return cand.minByOrNull { abs(it - p) } ?: p
        }
        when (state) {
            State.YAWN -> if (now - stateStart > 900L) {
                state = State.SIT
                stateStart = now
            }
            State.SIT -> {
                if (now - lastActivity > 20_000L) {
                    state = State.SLEEP
                    stateStart = now
                } else if (now > nextWalk && now - lastActivity > 2500L) {
                    // yangi joy tanlaymiz (ba'zan narigi tomonga o'tadi)
                    val zones = ArrayList<Pair<Float, Float>>()
                    if (leftOk) zones.add(lMin to lMax)
                    if (rightOk) zones.add(rMin to rMax)
                    if (zones.isNotEmpty()) {
                        val z = zones[rnd.nextInt(zones.size)]
                        val tg = z.first + rnd.nextFloat() * (z.second - z.first)
                        if (abs(tg - pos) * w > dp(10f)) {
                            target = tg
                            facing = if (tg > pos) 1 else -1
                            state = State.WALK
                            stateStart = now
                            lastWalkTime = now
                        }
                    }
                    nextWalk = now + 9_000L + rnd.nextLong(16_000L)
                } else if (state == State.SIT && !leftOk && !rightOk) {
                    // joy yo'q — qimirlamaydi
                } else {
                    pos = clampToZone(pos)
                }
            }
            State.WALK -> {
                val dt = ((now - lastWalkTime).coerceIn(0L, 100L)) / 1000f
                lastWalkTime = now
                val speed = dp(26f) / w
                val d = target - pos
                if (abs(d) <= speed * dt || lastActivity > stateStart) {
                    // yetib keldi yoki yozish boshlandi — o'tiradi
                    if (abs(d) <= speed * dt) pos = target
                    else pos = clampToZone(pos)
                    state = State.SIT
                    stateStart = now
                    lastActivity = maxOf(lastActivity, now)
                } else {
                    pos += if (d > 0) speed * dt else -speed * dt
                }
            }
            State.SLEEP -> {}
        }
        if (hearts.isNotEmpty()) hearts.removeAll { now - it > 1300L }
    }

    private fun outlineColor(ci: Int, themeDark: Boolean): Int =
        if (ci == 2 && themeDark) 0x66FFFFFF else (DARK[ci] and 0x00FFFFFF) or (0xE6 shl 24)

    // ---------- o'tirgan mushuk (old tomondan) ----------
    private fun drawSit(c: Canvas, ci: Int, t: Double, now: Long, themeDark: Boolean, level: Int, yawn: Boolean) {
        val body = BODY[ci]
        val swish = sin(t * 2 * PI / 2.6).toFloat() * 1.3f
        // dum (tana orqasida)
        path.reset()
        path.moveTo(4.6f, -1.3f)
        path.cubicTo(10f, -1.6f, 11.2f, -7f, 9.6f + swish, -10.8f)
        tailStroke(c, body)
        // tana
        path.reset()
        path.moveTo(-6.4f, 0f)
        path.cubicTo(-7.3f, -6f, -5f, -13.6f, 0f, -13.6f)
        path.cubicTo(5f, -13.6f, 7.3f, -6f, 6.4f, 0f)
        path.close()
        fillStroke(c, body)
        fill.color = LIGHT[ci]
        oval.set(-2.8f, -11f, 2.8f, -2f)
        c.drawOval(oval, fill)
        // oldingi panjalar
        for (sx in floatArrayOf(-2.9f, 2.9f)) {
            oval.set(sx - 2.1f, -2.3f, sx + 2.1f, 0.3f)
            fill.color = LIGHT[ci]
            c.drawOval(oval, fill)
            stroke.strokeWidth = 0.5f
            c.drawOval(oval, stroke)
        }
        // bosh (mushukchaning boshi kattaroq)
        c.save()
        if (level == 0) c.scale(1.12f, 1.12f, 0f, -16.5f)
        val flat = now < earsFlatUntil
        drawEar(c, ci, -1f, flat)
        drawEar(c, ci, 1f, flat)
        oval.set(-6.6f, -22.8f, 6.6f, -11.4f)
        path.reset()
        path.addOval(oval, Path.Direction.CW)
        fillStroke(c, body)
        if (ci <= 1) {
            stroke.color = DARK[ci]
            stroke.strokeWidth = 0.7f
            c.drawLine(-1.7f, -22.2f, -1.4f, -20.5f, stroke)
            c.drawLine(0f, -22.6f, 0f, -20.7f, stroke)
            c.drawLine(1.7f, -22.2f, 1.4f, -20.5f, stroke)
            stroke.color = outlineColor(ci, themeDark)
        }
        // yuz
        val looking = now < lookUntil
        val lx = if (looking) lookX * 0.6f else 0f
        val ly = if (looking) lookY * 0.4f else 0f
        val blink = ((now + blinkSeed) % 3700L) < 140L
        for (sx in floatArrayOf(-2.5f, 2.5f)) {
            if (blink || yawn) closedEye(c, ci, sx, -17.4f)
            else openEye(c, ci, sx + lx, -17.4f + ly)
        }
        fill.color = (PINK and 0x00FFFFFF) or (0x55 shl 24)
        c.drawCircle(-4.3f, -15.3f, 0.95f, fill)
        c.drawCircle(4.3f, -15.3f, 0.95f, fill)
        if (yawn) {
            fill.color = 0xFFB04460.toInt()
            oval.set(-1.1f, -15.1f, 1.1f, -12.6f)
            c.drawOval(oval, fill)
        }
        nose(c, 0f, -15.6f)
        if (!yawn) {
            stroke.color = outlineColor(ci, themeDark)
            stroke.strokeWidth = 0.45f
            path.reset()
            path.moveTo(0f, -14.9f)
            path.quadTo(-0.4f, -14.1f, -1.25f, -14.4f)
            path.moveTo(0f, -14.9f)
            path.quadTo(0.4f, -14.1f, 1.25f, -14.4f)
            c.drawPath(path, stroke)
        }
        whiskers(c, themeDark)
        if (level >= 4) crown(c, 0f, -22.3f)
        c.restore()
    }

    private fun drawEar(c: Canvas, ci: Int, side: Float, flat: Boolean) {
        val tipX = if (flat) 8f * side else 5.1f * side
        val tipY = if (flat) -22.4f else -26f
        path.reset()
        path.moveTo(6.1f * side, -18.6f)
        path.lineTo(tipX, tipY)
        path.lineTo(1.3f * side, -21.9f)
        path.close()
        fillStroke(c, BODY[ci])
        fill.color = PINK
        path.reset()
        path.moveTo(5.1f * side, -19.8f)
        path.lineTo(tipX * 0.9f, tipY + 1.6f)
        path.lineTo(2.6f * side, -21.6f)
        path.close()
        c.drawPath(path, fill)
    }

    private fun openEye(c: Canvas, ci: Int, x: Float, y: Float) {
        if (ci == 2) {
            fill.color = GOLD_EYE
            oval.set(x - 1.15f, y - 1.4f, x + 1.15f, y + 1.4f)
            c.drawOval(oval, fill)
            fill.color = 0xFF111111.toInt()
            oval.set(x - 0.42f, y - 1.1f, x + 0.42f, y + 1.1f)
            c.drawOval(oval, fill)
        } else {
            fill.color = EYE
            oval.set(x - 1.05f, y - 1.4f, x + 1.05f, y + 1.4f)
            c.drawOval(oval, fill)
        }
        fill.color = 0xF2FFFFFF.toInt()
        c.drawCircle(x - 0.35f, y - 0.55f, 0.36f, fill)
    }

    private fun closedEye(c: Canvas, ci: Int, x: Float, y: Float) {
        stroke.color = if (ci == 2) 0xFF9A9AA2.toInt() else EYE
        stroke.strokeWidth = 0.6f
        path.reset()
        path.moveTo(x - 1.15f, y)
        path.quadTo(x, y + 0.95f, x + 1.15f, y)
        c.drawPath(path, stroke)
    }

    private fun nose(c: Canvas, x: Float, y: Float) {
        fill.color = PINK
        path.reset()
        path.moveTo(x - 0.8f, y)
        path.lineTo(x + 0.8f, y)
        path.lineTo(x, y + 0.75f)
        path.close()
        c.drawPath(path, fill)
    }

    private fun whiskers(c: Canvas, themeDark: Boolean) {
        stroke.color = if (themeDark) 0x99FFFFFF.toInt() else 0x80000000.toInt()
        stroke.strokeWidth = 0.3f
        for (s in floatArrayOf(-1f, 1f)) {
            c.drawLine(2.7f * s, -15.4f, 7.7f * s, -16.5f, stroke)
            c.drawLine(2.8f * s, -15f, 7.9f * s, -15.1f, stroke)
            c.drawLine(2.7f * s, -14.6f, 7.5f * s, -13.8f, stroke)
        }
    }

    private fun crown(c: Canvas, x: Float, y: Float) {
        path.reset()
        path.moveTo(x - 2.5f, y)
        path.lineTo(x - 2.5f, y - 2.4f)
        path.lineTo(x - 1.25f, y - 1.3f)
        path.lineTo(x, y - 3.1f)
        path.lineTo(x + 1.25f, y - 1.3f)
        path.lineTo(x + 2.5f, y - 2.4f)
        path.lineTo(x + 2.5f, y)
        path.close()
        fill.color = 0xFFF5C542.toInt()
        c.drawPath(path, fill)
        stroke.color = 0xFFB07D12.toInt()
        stroke.strokeWidth = 0.35f
        c.drawPath(path, stroke)
        fill.color = 0xFFE5484D.toInt()
        c.drawCircle(x, y - 1f, 0.45f, fill)
    }

    private fun fillStroke(c: Canvas, color: Int) {
        fill.color = color
        c.drawPath(path, fill)
        stroke.strokeWidth = 0.55f
        c.drawPath(path, stroke)
    }

    private fun tailStroke(c: Canvas, body: Int) {
        val outline = stroke.color
        stroke.strokeWidth = 2.9f
        c.drawPath(path, stroke)
        stroke.color = body
        stroke.strokeWidth = 2.0f
        c.drawPath(path, stroke)
        stroke.color = outline
    }

    // ---------- yurayotgan mushuk (yon tomondan) ----------
    private fun drawWalk(c: Canvas, ci: Int, t: Double, themeDark: Boolean, level: Int) {
        if (facing < 0) c.scale(-1f, 1f)
        val ph = t * 2 * PI * 2.2
        val bob = sin(ph * 2).toFloat() * 0.3f
        val swish = sin(t * 2 * PI / 1.6).toFloat()
        val body = BODY[ci]
        // uzoqdagi oyoqlar (to'qroq)
        legs(c, DARK[ci], floatArrayOf(-3.4f, 4.0f), ph + PI)
        path.reset()
        path.moveTo(-6.2f, -8.6f + bob)
        path.cubicTo(-9.2f, -9f, -10.6f, -13f, -9.2f + swish * 0.8f, -16.4f)
        tailStroke(c, body)
        oval.set(-7.3f, -11.8f + bob, 5.9f, -4.3f + bob)
        path.reset()
        path.addOval(oval, Path.Direction.CW)
        fillStroke(c, body)
        if (ci <= 1) {
            stroke.color = DARK[ci]
            stroke.strokeWidth = 0.7f
            for (sx in floatArrayOf(-4.2f, -1.8f, 0.6f)) c.drawLine(sx, -11.5f + bob, sx + 0.5f, -9.7f + bob, stroke)
            stroke.color = outlineColor(ci, themeDark)
        }
        // yaqindagi oyoqlar
        legs(c, body, floatArrayOf(-4.8f, 2.6f), ph)
        // bosh
        c.save()
        c.translate(0f, bob)
        if (level == 0) c.scale(1.12f, 1.12f, 6.6f, -12.6f)
        for (e in 0..1) {
            val bx = if (e == 0) 4.4f else 7.8f
            path.reset()
            path.moveTo(bx, -15.4f)
            path.lineTo(bx + 0.9f, -19.6f)
            path.lineTo(bx + 2.8f, -16.4f)
            path.close()
            fillStroke(c, body)
            fill.color = PINK
            path.reset()
            path.moveTo(bx + 0.8f, -16f)
            path.lineTo(bx + 1.1f, -18.4f)
            path.lineTo(bx + 2.1f, -16.6f)
            path.close()
            c.drawPath(path, fill)
        }
        path.reset()
        path.addCircle(6.6f, -12.6f, 4.5f, Path.Direction.CW)
        fillStroke(c, body)
        openEye(c, ci, 8.7f, -13.1f)
        fill.color = PINK
        c.drawCircle(10.9f, -12.1f, 0.55f, fill)
        stroke.color = if (themeDark) 0x99FFFFFF.toInt() else 0x80000000.toInt()
        stroke.strokeWidth = 0.3f
        c.drawLine(10.2f, -11.5f, 13.6f, -12.3f, stroke)
        c.drawLine(10.2f, -11.1f, 13.5f, -10.9f, stroke)
        stroke.color = outlineColor(ci, themeDark)
        if (level >= 4) crown(c, 6.6f, -16.6f)
        c.restore()
    }

    private fun legs(c: Canvas, color: Int, xs: FloatArray, ph: Double) {
        val outline = stroke.color
        for ((i, lx) in xs.withIndex()) {
            val sw = sin(ph + i * PI).toFloat() * 1.4f
            stroke.color = outline
            stroke.strokeWidth = 2.3f
            c.drawLine(lx, -5.6f, lx + sw, -0.6f, stroke)
            stroke.color = color
            stroke.strokeWidth = 1.6f
            c.drawLine(lx, -5.6f, lx + sw, -0.6f, stroke)
        }
        stroke.color = outline
    }

    // ---------- uxlayotgan mushuk ----------
    private fun drawSleep(c: Canvas, ci: Int, t: Double, themeDark: Boolean, level: Int) {
        val body = BODY[ci]
        val breath = 1f + 0.04f * sin(t * 2 * PI / 3.2).toFloat()
        oval.set(-8.2f, -8.4f * breath, 7.6f, 0f)
        path.reset()
        path.addOval(oval, Path.Direction.CW)
        fillStroke(c, body)
        if (ci <= 1) {
            stroke.color = DARK[ci]
            stroke.strokeWidth = 0.7f
            for (sx in floatArrayOf(-5f, -2.6f, -0.2f)) c.drawLine(sx, -8f * breath, sx + 0.4f, -6.2f * breath, stroke)
            stroke.color = outlineColor(ci, themeDark)
        }
        // oldinga o'ralgan dum
        path.reset()
        path.moveTo(-7.6f, -1.8f)
        path.cubicTo(-9.6f, 1.4f, 2f, 1.5f, 6.4f, -0.6f)
        tailStroke(c, body)
        c.save()
        if (level == 0) c.scale(1.12f, 1.12f, 5.2f, -6.2f)
        for (e in 0..1) {
            val bx = if (e == 0) 2.2f else 5.6f
            path.reset()
            path.moveTo(bx, -8.9f)
            path.lineTo(bx + 0.6f, -12.9f)
            path.lineTo(bx + 2.8f, -10.2f)
            path.close()
            fillStroke(c, body)
        }
        path.reset()
        path.addCircle(5.2f, -6.2f, 4.3f, Path.Direction.CW)
        fillStroke(c, body)
        closedEye(c, ci, 6.9f, -6.6f)
        fill.color = PINK
        c.drawCircle(9.1f, -5.4f, 0.5f, fill)
        if (level >= 4) crown(c, 5.2f, -10.2f)
        c.restore()
        // Zzz
        zPaint.color = if (themeDark) 0xFFFFFFFF.toInt() else 0xFF3A3F4A.toInt()
        for (k in 0..2) {
            val p = ((t / 2.4 + k / 3.0) % 1.0).toFloat()
            zPaint.alpha = (sin(PI * p).toFloat() * 200).toInt()
            zPaint.textSize = 2.6f + p * 2.2f
            c.drawText("z", 9.5f + p * 4f + sin(p * 6.0).toFloat() * 0.8f, -11f - p * 10f, zPaint)
        }
    }

    // ---------- yurakchalar va daraja ko'tarilishi ----------
    private fun drawHearts(c: Canvas, now: Long) {
        for ((i, s) in hearts.withIndex()) {
            val k = ((now - s) / 1300f).coerceIn(0f, 1f)
            fill.color = (0xFF4D7A and 0x00FFFFFF) or (((1f - k) * 235).toInt() shl 24)
            heart(c, (i % 2) * 3f - 1.5f + sin(k * 7f) * 0.8f, -26f - k * 9f, 1.4f + k * 0.6f)
        }
    }

    private fun heart(c: Canvas, x: Float, y: Float, s: Float) {
        path.reset()
        path.moveTo(x, y + s * 0.9f)
        path.cubicTo(x - s * 1.6f, y - s * 0.2f, x - s * 0.9f, y - s * 1.4f, x, y - s * 0.55f)
        path.cubicTo(x + s * 0.9f, y - s * 1.4f, x + s * 1.6f, y - s * 0.2f, x, y + s * 0.9f)
        path.close()
        c.drawPath(path, fill)
    }

    private fun drawLevelUp(c: Canvas, now: Long) {
        val age = now - levelUpStart
        if (levelUpStart == 0L || age > 1600L) return
        val k = age / 1600f
        for (i in 0 until 10) {
            val a = i * 2 * PI / 10 + k
            val r = 7f + k * 14f
            val x = (cos(a) * r).toFloat()
            val y = -12f + (sin(a) * r * 0.75f).toFloat()
            val s = 1.2f * (1f - k) + 0.3f
            fill.color = (if (i % 2 == 0) 0xFFD54F else 0xFF8AB4) or (((1f - k) * 255).toInt() shl 24)
            path.reset()
            path.moveTo(x, y - s * 1.6f)
            path.quadTo(x, y, x + s * 1.6f, y)
            path.quadTo(x, y, x, y + s * 1.6f)
            path.quadTo(x, y, x - s * 1.6f, y)
            path.quadTo(x, y, x, y - s * 1.6f)
            c.drawPath(path, fill)
        }
        fill.alpha = 255
        if (max(0f, 1f - k) <= 0f) levelUpStart = 0L
    }
}
