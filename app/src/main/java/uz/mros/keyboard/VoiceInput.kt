package uz.mros.keyboard

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Ovoz bilan yozish: telefondagi nutqni aniqlash xizmati (odatda Google ilovasi) orqali.
 * Gapirilayotgan matn maydonga darhol (qoralama sifatida) tushadi, gap tugagach yakunlanadi.
 * Ketma-ket gapirish mumkin: har gapdan keyin tinglash davom etadi, jimlik bo'lsa — to'xtaydi.
 */
class VoiceInput(private val ctx: Context, private val listener: Listener) {

    interface Listener {
        /** Gapirilayotgan matn (hali yakunlanmagan) */
        fun onVoicePartial(text: String)
        /** Bitta gap yakunlandi */
        fun onVoiceFinal(text: String)
        /** Holat matni va ovoz balandligi (0..1) */
        fun onVoiceStatus(status: String, level: Float)
        /** Tinglash tugadi (error — xato matni yoki null) */
        fun onVoiceEnd(error: String?)
        /** Klaviatura ichidagi xizmat ishlamadi — Google ovoz oynasiga o'tish kerak */
        fun onVoiceFallback()
    }

    private var sr: SpeechRecognizer? = null
    private var lang = "uz-UZ"
    private var gotSpeech = false
    /** Shu tinglash seansida kamida bitta natija keldi (xizmat ishlayapti) */
    private var gotResult = false
    /** Xizmat "tayyor" dedi (mikrofon ochildi) */
    private var ready = false
    private val handler = Handler(Looper.getMainLooper())
    /** Ba'zi xizmatlar umuman javob bermaydi — 5 soniyada tayyor bo'lmasa, zaxira yo'lga o'tamiz */
    private val watchdog = Runnable { if (active && !ready) fail() }
    var active = false
        private set

    fun hasPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Klaviaturaning o'zida yozish mumkinmi: faqat Google ilovasining nutq xizmati bo'lsa.
     * Telefonning boshqa (oflayn) xizmatlari o'zbekchani inglizcha yozib yuboradi — unda Google oynasi ishlatiladi.
     */
    fun isAvailable(): Boolean = pickService() != null

    fun start(languageTag: String) {
        lang = languageTag
        active = true
        gotResult = false
        listen()
    }

    /**
     * Qaysi nutq xizmati: Google ilovasining onlayn xizmati o'zbek (va boshqa ko'p) tillarni biladi.
     * Telefonning standart xizmati (ko'pincha oflayn model) qo'llamagan tilni jimgina inglizchaga
     * almashtirib yuborardi — shuning uchun avval Google ilovasini tanlaymiz.
     */
    private fun pickService(): ComponentName? = try {
        val list = ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        val names = list.mapNotNull { it.serviceInfo }.map { ComponentName(it.packageName, it.name) }
        names.firstOrNull { it.packageName == GOOGLE_APP }
    } catch (_: Exception) {
        null
    }

    private fun listen() {
        destroyRecognizer()
        val r = try {
            val svc = pickService()
            if (svc != null) SpeechRecognizer.createSpeechRecognizer(ctx, svc) else SpeechRecognizer.createSpeechRecognizer(ctx)
        } catch (_: Exception) {
            try {
                SpeechRecognizer.createSpeechRecognizer(ctx)
            } catch (_: Exception) {
                null
            }
        }
        if (r == null) {
            fail("Ovozni aniqlash xizmati topilmadi")
            return
        }
        sr = r
        gotSpeech = false
        ready = false
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                ready = true
                handler.removeCallbacks(watchdog)
                listener.onVoiceStatus("Gapiring…", 0f)
            }
            override fun onBeginningOfSpeech() {
                gotSpeech = true
                listener.onVoiceStatus("Tinglanmoqda…", 0.3f)
            }

            override fun onRmsChanged(rmsdB: Float) {
                // taxminan -2..10 dB → 0..1
                val lvl = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                listener.onVoiceStatus(if (gotSpeech) "Tinglanmoqda…" else "Gapiring…", lvl)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = listener.onVoiceStatus("Aniqlanmoqda…", 0f)

            override fun onError(error: Int) {
                if (!active) return
                handler.removeCallbacks(watchdog)
                when (error) {
                    // jimlik: gap aytilgandan keyin bo'lsa — oddiy tugash.
                    // Mikrofon ochilmasdan darhol kelgan "jimlik" — xizmat ishlamayapti degani
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        if (!ready && !gotResult) fail()
                        else finish(if (gotSpeech) "Tushunib boʻlmadi — qayta urinib koʻring" else null)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> finish("Internet yoʻq")
                    // qolgan barcha xatolar (ruxsat, band, til, xizmat uzildi...) — Google ovoz oynasi yordam beradi
                    else -> fail("Ovozli yozishda xato ($error)")
                }
            }

            override fun onResults(results: Bundle?) {
                if (!active) return
                gotResult = true
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) listener.onVoiceFinal(text)
                // keyingi gapni tinglashda davom etamiz (xizmat callback'idan chiqib olgach)
                handler.postDelayed({ if (active) listen() }, 60L)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!active) return
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) listener.onVoicePartial(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf(lang))
            // oflayn model o'zbek tilini bilmaydi — onlayn aniqlash
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, 5000L)
        try {
            r.startListening(i)
        } catch (e: Exception) {
            fail("Ovozli yozishni boshlab boʻlmadi")
        }
    }

    /**
     * Klaviatura ichidagi xizmat ishlamadi. Hali birorta natija bo'lmasa — Google ovoz oynasiga o'tamiz
     * (u o'zbek tilini biladi va mikrofon ruxsatini o'zi hal qiladi), aks holda shunchaki tugatamiz.
     */
    private fun fail(error: String? = null) {
        if (!active) return
        if (gotResult) {
            finish(error)
            return
        }
        active = false
        handler.removeCallbacks(watchdog)
        destroyRecognizer()
        listener.onVoiceFallback()
    }

    /** Foydalanuvchi ✕ bosdi yoki boshqa ishga o'tdi */
    fun stop() {
        if (!active) return
        active = false
        handler.removeCallbacks(watchdog)
        try {
            sr?.cancel()
        } catch (_: Exception) {
        }
        destroyRecognizer()
    }

    private fun finish(error: String?) {
        val was = active
        active = false
        handler.removeCallbacks(watchdog)
        destroyRecognizer()
        if (was) listener.onVoiceEnd(error)
    }

    private fun destroyRecognizer() {
        val r = sr ?: return
        sr = null
        try {
            r.destroy()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

        /** Ovozli yozish uchun tanlanadigan tillar: kod → (nutq tili, nom) */
        val choices: List<Pair<String, String>> = listOf(
            "uz-UZ" to "Oʻzbekcha", "ru-RU" to "Русский", "en-US" to "English", "tr-TR" to "Türkçe",
            "kk-KZ" to "Қазақша", "ky-KG" to "Кыргызча", "tg-TJ" to "Тоҷикӣ", "tk-TM" to "Türkmençe",
            "az-AZ" to "Azərbaycanca", "uk-UA" to "Українська", "de-DE" to "Deutsch", "fr-FR" to "Français",
            "es-ES" to "Español", "ar-SA" to "العربية",
        )

        fun nameOf(tag: String): String = choices.firstOrNull { it.first == tag }?.second ?: tag

        /** Klaviatura tili → nutq tili */
        fun tagFor(l: Lang): String = when (l) {
            Lang.UZ, Lang.UZC -> "uz-UZ"
            Lang.RU -> "ru-RU"
            Lang.EN -> "en-US"
            Lang.KK -> "kk-KZ"
            Lang.KY -> "ky-KG"
            Lang.TG -> "tg-TJ"
            Lang.TK -> "tk-TM"
            Lang.TR -> "tr-TR"
            Lang.AZ -> "az-AZ"
            Lang.UK -> "uk-UA"
            Lang.DE -> "de-DE"
            Lang.FR -> "fr-FR"
            Lang.ES -> "es-ES"
        }
    }
}
