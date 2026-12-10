package uz.mros.keyboard

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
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
    }

    private var sr: SpeechRecognizer? = null
    private var lang = "uz-UZ"
    private var gotSpeech = false
    var active = false
        private set

    fun hasPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isAvailable(): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(ctx)
    } catch (_: Exception) {
        false
    }

    fun start(languageTag: String) {
        lang = languageTag
        active = true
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
        names.firstOrNull { it.packageName == GOOGLE_APP } ?: names.firstOrNull { it.packageName.startsWith("com.google.") }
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
            finish("Ovozni aniqlash xizmati topilmadi")
            return
        }
        sr = r
        gotSpeech = false
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onVoiceStatus("Gapiring…", 0f)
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
                when (error) {
                    // jimlik: gap aytilgandan keyin bo'lsa — oddiy tugash
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        finish(if (gotSpeech) "Tushunib boʻlmadi — qayta urinib koʻring" else null)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> finish("Internet yoʻq")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> finish("Mikrofonga ruxsat yoʻq")
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> finish("Mikrofon band — keyinroq urinib koʻring")
                    12, 13 -> finish("Bu til ovozli yozishda qoʻllanmaydi") // LANGUAGE_NOT_SUPPORTED / UNAVAILABLE
                    else -> finish("Ovozli yozishda xato ($error)")
                }
            }

            override fun onResults(results: Bundle?) {
                if (!active) return
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) listener.onVoiceFinal(text)
                // keyingi gapni tinglashda davom etamiz
                if (active) listen()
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
        try {
            r.startListening(i)
        } catch (e: Exception) {
            finish("Ovozli yozishni boshlab boʻlmadi")
        }
    }

    /** Foydalanuvchi ✕ bosdi yoki boshqa ishga o'tdi */
    fun stop() {
        if (!active) return
        active = false
        try {
            sr?.cancel()
        } catch (_: Exception) {
        }
        destroyRecognizer()
    }

    private fun finish(error: String?) {
        val was = active
        active = false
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
        private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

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
