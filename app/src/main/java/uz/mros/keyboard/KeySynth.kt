package uz.mros.keyboard

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tugma ovozlarini dasturning o'zida sintez qilish (tayyor audio fayllarsiz):
 * mexanik klaviatura (Blue switch), yumshoq "thock", yozuv mashinkasi, pufakcha.
 * Natija — 16-bit mono PCM (44.1 kHz).
 */
object KeySynth {
    const val SR = 44100

    const val KIND_KEY = 0
    const val KIND_SPACE = 1
    const val KIND_BACK = 2
    const val KIND_ENTER = 3

    /** Paket nomlari (0 — tizim ovozi, sintez qilinmaydi) */
    val NAMES = arrayOf("Tizim", "Mexanik (Blue)", "Yumshoq (Thock)", "Yozuv mashinkasi", "Pufakcha")
    val SUBTITLES = arrayOf(
        "Telefonning oddiy tugma ovozi",
        "Chiqillaydigan geymer klaviaturasi",
        "Past, yumshoq “tak” — moylangan switch",
        "Metall zarba, Enter — qoʻngʻiroqcha",
        "Yengil “pop” ovozi",
    )

    /** Har bir tugma turi uchun nechta variant (bir xil eshitilmasin) */
    fun variants(kind: Int): Int = if (kind == KIND_KEY) 3 else 1

    // ================= yordamchi DSP =================

    private class Buf(ms: Int) {
        val a = FloatArray(SR * ms / 1000)
        val n get() = a.size
    }

    private fun idx(ms: Float) = (ms * SR / 1000f).toInt()

    /** Qisqa shovqin portlashi, ikki qutbli rezonans (band-pass) orqali */
    private fun noiseBurst(
        b: Buf, rnd: Random, atMs: Float, centerHz: Float, q: Float, tauMs: Float, amp: Float, lenMs: Float = tauMs * 7f,
    ) {
        val w0 = 2.0 * PI * centerHz / SR
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        val b0 = alpha / a0
        val b2 = -alpha / a0
        val a1 = -2.0 * cos(w0) / a0
        val a2 = (1.0 - alpha) / a0
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        val start = idx(atMs)
        val len = idx(lenMs)
        val tau = tauMs * SR / 1000f
        for (i in 0 until len) {
            val j = start + i
            if (j >= b.n) break
            val x = (rnd.nextFloat() * 2f - 1f).toDouble()
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            b.a[j] += (y * amp * exp(-i / tau)).toFloat() * 2.2f
        }
    }

    /** Pasaytirilgan (low-pass) shovqin — yumshoq "tak" */
    private fun lowNoise(b: Buf, rnd: Random, atMs: Float, cutHz: Float, tauMs: Float, amp: Float) {
        val k = (1.0 - exp(-2.0 * PI * cutHz / SR)).toFloat()
        var s1 = 0f; var s2 = 0f
        val start = idx(atMs)
        val tau = tauMs * SR / 1000f
        val len = idx(tauMs * 7f)
        for (i in 0 until len) {
            val j = start + i
            if (j >= b.n) break
            s1 += k * ((rnd.nextFloat() * 2f - 1f) - s1)
            s2 += k * (s1 - s2)
            b.a[j] += s2 * amp * 3f * exp(-i / tau)
        }
    }

    /** So'nuvchi sinus (korpus rezonansi / metall jarangi); fEnd ≠ f0 — chastota siljiydi */
    private fun tone(
        b: Buf, atMs: Float, f0: Float, tauMs: Float, amp: Float, fEnd: Float = f0, sweepMs: Float = 30f,
        attackMs: Float = 0.3f, phase: Double = 0.0,
    ) {
        val start = idx(atMs)
        val tau = tauMs * SR / 1000f
        val len = idx(tauMs * 7f)
        val att = idx(attackMs).coerceAtLeast(1)
        val sweep = idx(sweepMs).coerceAtLeast(1)
        val ratio = ln((fEnd / f0).toDouble())
        var ph = phase
        for (i in 0 until len) {
            val j = start + i
            if (j >= b.n) break
            val f = if (fEnd == f0) f0.toDouble() else f0 * exp(ratio * (i.coerceAtMost(sweep).toDouble() / sweep))
            ph += 2.0 * PI * f / SR
            val env = (if (i < att) i / att.toFloat() else 1f) * exp(-i / tau)
            b.a[j] += (sin(ph) * amp * env).toFloat()
        }
    }

    private fun finish(b: Buf, peak: Float): ShortArray {
        var m = 0f
        for (v in b.a) m = maxOf(m, kotlin.math.abs(v))
        val g = if (m > 0f) peak / m else 0f
        // oxirgi 3 ms — silliq so'nish (chiqillamasin)
        val fade = idx(3f).coerceAtMost(b.n)
        val out = ShortArray(b.n)
        for (i in 0 until b.n) {
            var v = b.a[i] * g
            val fromEnd = b.n - 1 - i
            if (fromEnd < fade) v *= fromEnd / fade.toFloat()
            if (i < 4) v *= i / 4f
            out[i] = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }

    // ================= paketlar =================

    fun render(pack: Int, kind: Int, variant: Int): ShortArray {
        val rnd = Random(pack * 1000 + kind * 10 + variant)
        // variantlar biroz farq qiladi: balandlik va vaqt
        val vf = 1f + (variant - 1) * 0.06f
        return when (pack) {
            1 -> blue(kind, vf, rnd)
            2 -> thock(kind, vf, rnd)
            3 -> typewriter(kind, vf, rnd)
            else -> pop(kind, vf, rnd)
        }
    }

    /** Blue switch: avval baland "chiq" (click jacket), keyin tugma tagiga urilishi va korpus */
    private fun blue(kind: Int, vf: Float, rnd: Random): ShortArray {
        val b = Buf(if (kind == KIND_SPACE || kind == KIND_ENTER) 95 else 65)
        noiseBurst(b, rnd, 0f, 4300f * vf, 1.3f, 0.55f, 1.0f)
        noiseBurst(b, rnd, 0.4f, 6800f * vf, 2.0f, 0.35f, 0.5f)
        when (kind) {
            KIND_SPACE -> {
                noiseBurst(b, rnd, 10f, 850f, 0.9f, 2.6f, 0.85f)
                tone(b, 10f, 140f, 8f, 0.32f, 120f)
                tone(b, 10.5f, 1900f, 4f, 0.10f)
                noiseBurst(b, rnd, 19f, 3100f, 1.5f, 0.8f, 0.18f) // stabilizator shaqirlashi
            }
            KIND_ENTER -> {
                noiseBurst(b, rnd, 9.5f, 1000f, 0.9f, 2.4f, 0.9f)
                tone(b, 9.5f, 165f, 7f, 0.32f, 145f)
                tone(b, 10f, 2300f, 4f, 0.12f)
            }
            KIND_BACK -> {
                noiseBurst(b, rnd, 7.5f, 1750f, 0.9f, 1.9f, 0.7f)
                tone(b, 7.5f, 230f, 5f, 0.2f)
                tone(b, 8f, 2600f, 3.5f, 0.14f)
            }
            else -> {
                val t = 8.5f + (vf - 1f) * 12f
                noiseBurst(b, rnd, t, 1600f * vf, 0.9f, 2.0f, 0.7f)
                tone(b, t, 210f * vf, 5.5f, 0.2f)
                tone(b, t + 0.4f, 2450f * vf, 4f, 0.14f)
            }
        }
        return finish(b, 0.9f)
    }

    /** Moylangan linear switch: past, yumshoq "tak" */
    private fun thock(kind: Int, vf: Float, rnd: Random): ShortArray {
        val big = kind == KIND_SPACE || kind == KIND_ENTER
        val b = Buf(if (big) 120 else 80)
        val body = when (kind) {
            KIND_SPACE -> 105f
            KIND_ENTER -> 128f
            KIND_BACK -> 182f
            else -> 160f * vf
        }
        lowNoise(b, rnd, 0f, if (big) 950f else 1400f * vf, if (big) 4.2f else 3.0f, 1.0f)
        tone(b, 0f, body * 1.12f, if (big) 9f else 6f, 0.42f, body, 14f, 0.8f)
        noiseBurst(b, rnd, 0.2f, body * 2.2f, 1.4f, if (big) 7f else 5f, 0.55f)
        noiseBurst(b, rnd, 0.3f, if (big) 520f else 720f * vf, 2.2f, if (big) 6f else 4.5f, 0.38f)
        tone(b, 0.5f, body * 4.3f, 3.5f, 0.10f)
        if (kind == KIND_SPACE) lowNoise(b, rnd, 14f, 2200f, 1.2f, 0.12f) // stabilizator
        return finish(b, 0.92f)
    }

    /** Yozuv mashinkasi: metall zarba + jarang; Enter — qo'ng'iroqcha */
    private fun typewriter(kind: Int, vf: Float, rnd: Random): ShortArray {
        if (kind == KIND_ENTER) {
            val b = Buf(950)
            // karetka "shaq" + qo'ng'iroq (bell) parsiallari
            noiseBurst(b, rnd, 0f, 2200f, 0.8f, 1.6f, 0.8f)
            tone(b, 0f, 115f, 10f, 0.45f)
            val f0 = 2350f
            tone(b, 4f, f0, 340f, 0.55f, attackMs = 0.8f)
            tone(b, 4f, f0 * 2.76f, 190f, 0.26f, attackMs = 0.8f, phase = 1.0)
            tone(b, 4f, f0 * 5.40f, 110f, 0.12f, attackMs = 0.8f, phase = 2.0)
            tone(b, 4f, f0 * 8.93f, 55f, 0.05f, attackMs = 0.8f, phase = 0.5)
            // ratchet: karetkaning tishli g'ildiragi
            var t = 40f
            repeat(6) {
                noiseBurst(b, rnd, t, 3200f, 1.6f, 0.5f, 0.16f)
                t += 22f
            }
            return finish(b, 0.85f)
        }
        val b = Buf(if (kind == KIND_SPACE) 130 else 120)
        val p = if (kind == KIND_BACK) 1.1f else vf
        if (kind == KIND_SPACE) {
            lowNoise(b, rnd, 0f, 1200f, 3f, 0.7f)
            tone(b, 0f, 92f, 12f, 0.6f)
            noiseBurst(b, rnd, 30f, 2800f, 1.4f, 0.6f, 0.3f)
            noiseBurst(b, rnd, 46f, 3000f, 1.4f, 0.5f, 0.22f)
        } else {
            noiseBurst(b, rnd, 0f, 2600f * p, 0.7f, 1.2f, 1.0f)
            tone(b, 0.2f, 2100f * p, 26f, 0.16f)
            tone(b, 0.2f, 3350f * p, 18f, 0.11f, phase = 1.3)
            tone(b, 0.2f, 4870f * p, 12f, 0.07f, phase = 0.4)
            tone(b, 0f, 122f * p, 8f, 0.45f)
            // harf richagining qaytishi
            noiseBurst(b, rnd, 26f + (p - 1f) * 30f, 2500f, 1.2f, 1.0f, 0.32f)
        }
        return finish(b, 0.85f)
    }

    /** Pufakcha: chastotasi tez pasayadigan qisqa "pop" */
    private fun pop(kind: Int, vf: Float, rnd: Random): ShortArray {
        val b = Buf(if (kind == KIND_ENTER) 110 else 70)
        when (kind) {
            KIND_SPACE -> tone(b, 0f, 720f, 20f, 1f, 300f, 34f, 1.5f)
            KIND_BACK -> tone(b, 0f, 520f, 14f, 1f, 900f, 26f, 1.5f)
            KIND_ENTER -> {
                tone(b, 0f, 900f, 15f, 1f, 420f, 28f, 1.5f)
                tone(b, 42f, 1300f, 15f, 0.85f, 600f, 28f, 1.5f)
            }
            else -> tone(b, 0f, 1100f * vf, 14f, 1f, 480f * vf, 30f, 1.5f)
        }
        lowNoise(b, rnd, 0f, 3000f, 0.35f, 0.12f)
        return finish(b, 0.62f)
    }

    /** 16-bit mono WAV fayl baytlari */
    fun wav(pcm: ShortArray): ByteArray {
        val dataLen = pcm.size * 2
        val out = ByteArray(44 + dataLen)
        fun i32(o: Int, v: Int) { out[o] = v.toByte(); out[o + 1] = (v shr 8).toByte(); out[o + 2] = (v shr 16).toByte(); out[o + 3] = (v shr 24).toByte() }
        fun i16(o: Int, v: Int) { out[o] = v.toByte(); out[o + 1] = (v shr 8).toByte() }
        fun str(o: Int, s: String) { for (i in s.indices) out[o + i] = s[i].code.toByte() }
        str(0, "RIFF"); i32(4, 36 + dataLen); str(8, "WAVE")
        str(12, "fmt "); i32(16, 16); i16(20, 1); i16(22, 1); i32(24, SR); i32(28, SR * 2); i16(32, 2); i16(34, 16)
        str(36, "data"); i32(40, dataLen)
        var o = 44
        for (s in pcm) { i16(o, s.toInt()); o += 2 }
        return out
    }
}
