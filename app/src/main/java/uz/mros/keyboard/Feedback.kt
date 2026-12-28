package uz.mros.keyboard

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Tebranish va tugma ovozi. */
class Feedback(context: Context, private val prefs: Prefs) {

    /** Mexanik / yozuv mashinkasi va boshqa ovoz to'plamlari (faqat worker oqimida) */
    private val sounds = KeySounds(context)

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }

    private val audio: AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    /**
     * Tebranish va ovoz tizim xizmatlariga (binder) murojaat qiladi — asosiy oqimda har bosishda
     * 1–3 ms yo'qotilardi. Endi alohida oqimda: tugma bosilishi va chizilishi kutib qolmaydi.
     */
    private val worker: Handler by lazy {
        val t = HandlerThread("mros-feedback", Process.THREAD_PRIORITY_URGENT_DISPLAY)
        t.start()
        Handler(t.looper)
    }

    // sozlamalar har bosishda SharedPreferences'dan o'qilmasin
    private var vib = prefs.vibrate
    private var snd = prefs.sound
    private var pack = -1
    private var stamp = 0L

    init {
        reload()
    }

    /** Sozlama o'zgargach chaqiring */
    fun reload() {
        vib = prefs.vibrate
        snd = prefs.sound
        val p = if (snd) prefs.soundPack else 0
        if (p != pack) {
            pack = p
            // ovozlar oldindan tayyorlanadi — birinchi bosishda jim qolmasin
            worker.post {
                try {
                    if (p > 0) sounds.prepare(p) else sounds.release()
                } catch (t: Throwable) {
                    Diag.error("tugma ovozi tayyorlash", t)
                }
            }
        }
    }

    fun key(type: KeyType) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - stamp > 2000L) {
            stamp = now
            reload()
        }
        if (!vib && !snd) return
        worker.post {
            try {
                if (vib) vibrate()
                if (snd) sound(type)
            } catch (t: Throwable) {
                Diag.error("ovoz/tebranish", t)
            }
        }
    }

    private fun vibrate() {
        val v = vibrator ?: return
        try {
            if (!v.hasVibrator()) return
            val strength = prefs.vibrateStrength
            // Android 10+: tizimning tayyor "tick/click" effektlari — qisqa va aniq, tez yozishda chalkashmaydi
            // (yengil rejimda ba'zi telefonlarda TICK sezilmaydi — u uchun oddiy qisqa tebranish qoladi)
            if (Build.VERSION.SDK_INT >= 29 && strength > 0) {
                val id = if (strength >= 2) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                v.vibrate(VibrationEffect.createPredefined(id))
                return
            }
            val ms = longArrayOf(9L, 14L, 22L)[strength.coerceIn(0, 2)]
            val amp = intArrayOf(70, 150, 255)[strength.coerceIn(0, 2)]
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(ms, amp)
            } else {
                VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            v.vibrate(effect)
        } catch (_: Exception) {
        }
    }

    private fun sound(type: KeyType) {
        val a = audio ?: return
        val p = pack
        if (p > 0) {
            // telefon jim / tebranish rejimida — ovozsiz
            if (a.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val v = prefs.soundVolume.coerceIn(0, 100) / 100f
            if (v > 0f) sounds.play(p, type, v)
            return
        }
        val fx = when (type) {
            KeyType.BACKSPACE -> AudioManager.FX_KEYPRESS_DELETE
            KeyType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
            KeyType.ENTER -> AudioManager.FX_KEYPRESS_RETURN
            else -> AudioManager.FX_KEYPRESS_STANDARD
        }
        // 0..100% → 0..1 (50% ≈ tizimning odatiy tugma ovozi, 100% — ikki barobar baland)
        val vol = prefs.soundVolume.coerceIn(0, 100) / 100f
        if (vol <= 0f) return
        try {
            a.playSoundEffect(fx, vol)
        } catch (_: Exception) {
        }
    }
}
