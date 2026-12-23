package uz.mros.keyboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.Toast

/**
 * Ovoz bilan yozishning zaxira (eng ishonchli) yo'li: Google'ning o'z ovoz oynasi.
 * Klaviatura shaffof oynani ochadi → u Google "Gapiring" oynasini ko'rsatadi → natija saqlanadi →
 * foydalanuvchi yozayotgan ilovaga qaytganda klaviatura matnni maydonga qo'yadi ([VoicePending]).
 * Mikrofon ruxsati Google ilovasiniki — bizning ilovaga ruxsat shart emas.
 */
class VoiceActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // burilganda qayta ochilmasin
        if (savedInstanceState != null) return
        val lang = intent.getStringExtra(EXTRA_LANG) ?: "uz-UZ"
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Gapiring — ${VoiceInput.nameOf(lang)}")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
        }
        // avval Google ilovasining oynasi (o'zbek tilini biladi), bo'lmasa — telefondagi istalgan
        val google = Intent(i).setPackage(VoiceInput.GOOGLE_APP)
        val target = if (google.resolveActivity(packageManager) != null) google else i
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(target, REQ)
        } catch (_: ActivityNotFoundException) {
            toast("Ovozli yozish uchun Google ilovasini oʻrnating yoki yangilang")
            VoicePending.cancel()
            close()
        } catch (_: Exception) {
            toast("Ovozli yozishni ochib boʻlmadi")
            VoicePending.cancel()
            close()
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ) return
        val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (resultCode == RESULT_OK && !text.isNullOrBlank()) VoicePending.put(text) else VoicePending.cancel()
        close()
    }

    private fun close() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun toast(s: String) = try {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    } catch (_: Exception) {
    }

    companion object {
        const val EXTRA_LANG = "lang"
        private const val REQ = 41
    }
}

/** Google ovoz oynasidan qaytgan matn — yozilayotgan maydon qayta ulanganda qo'yiladi. */
object VoicePending {
    private var text: String? = null
    private var cyrillic = false
    private var time = 0L

    /** Oyna ochilishidan oldin: natija kirill (Ўзбекча) bo'lishi kerakmi */
    fun expect(cyr: Boolean) {
        cyrillic = cyr
        text = null
    }

    fun put(t: String) {
        text = t
        time = SystemClock.uptimeMillis()
    }

    fun cancel() {
        text = null
    }

    /** Klaviatura yangi maydonga ulanganda chaqiriladi; matn qo'yilsa — true */
    fun deliver(ime: InputMethodService, info: EditorInfo, upper: Boolean = false): Boolean {
        val t = text ?: return false
        if (SystemClock.uptimeMillis() - time > 120_000L) {
            text = null
            return false
        }
        // matn maydoni bo'lmagan oyna (ovoz oynasining o'zi) — kutamiz
        if (info.inputType == InputType.TYPE_NULL) return false
        val ic = ime.currentInputConnection ?: return false
        text = null
        var s = if (cyrillic) UzTranslit.toCyrillic(t) else t
        val before = try {
            ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }
        val cap = try {
            ic.getCursorCapsMode(info.inputType) != 0
        } catch (_: Exception) {
            false
        }
        if (cap && s.isNotEmpty()) s = s.replaceFirstChar { it.uppercaseChar() }
        // WMS rejimi: faqat KATTA harflar
        if (upper) s = s.uppercase()
        val prefix = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
        ic.commitText("$prefix$s ", 1)
        // klaviaturani qayta ko'rsatamiz (yozishda davom etish uchun)
        if (Build.VERSION.SDK_INT >= 28) {
            ime.window?.window?.decorView?.postDelayed({
                try {
                    if (!ime.isInputViewShown) ime.requestShowSelf(0)
                } catch (_: Exception) {
                }
            }, 200L)
        }
        return true
    }
}
