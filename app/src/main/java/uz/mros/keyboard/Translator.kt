package uz.mros.keyboard

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Tarjimon: matn faqat foydalanuvchi tarjimon rejimini o'zi ochib yozganda Google Tarjimon'ga yuboriladi.
 * Oddiy yozishda klaviatura matni hech qayerga yuborilmaydi.
 */
object Translator {

    /** [code] — Google kodi, [cyrillic] — o'zbekcha natijani kirillga o'girish */
    class TLang(val code: String, val name: String, val short: String, val cyrillic: Boolean = false)

    const val AUTO = "auto"

    val languages: List<TLang> = listOf(
        TLang("uz", "Oʻzbekcha", "UZ"),
        TLang("uzc", "Ўзбекча (кирилл)", "ЎЗ", cyrillic = true),
        TLang("ru", "Русский", "RU"),
        TLang("en", "English", "EN"),
        TLang("tr", "Türkçe", "TR"),
        TLang("kk", "Қазақша", "KK"),
        TLang("ky", "Кыргызча", "KY"),
        TLang("tg", "Тоҷикӣ", "TG"),
        TLang("tk", "Türkmençe", "TK"),
        TLang("az", "Azərbaycanca", "AZ"),
        TLang("uk", "Українська", "UK"),
        TLang("de", "Deutsch", "DE"),
        TLang("fr", "Français", "FR"),
        TLang("es", "Español", "ES"),
        TLang("it", "Italiano", "IT"),
        TLang("pt", "Português", "PT"),
        TLang("ar", "العربية", "AR"),
        TLang("fa", "فارسی", "FA"),
        TLang("hi", "हिन्दी", "HI"),
        TLang("zh-CN", "中文", "ZH"),
        TLang("ja", "日本語", "JA"),
        TLang("ko", "한국어", "KO"),
        TLang("pl", "Polski", "PL"),
        TLang("id", "Indonesia", "ID"),
    )

    fun byCode(code: String): TLang? = languages.firstOrNull { it.code == code }

    fun shortOf(code: String): String = if (code == AUTO) "Avto" else byCode(code)?.short ?: code.uppercase()

    fun nameOf(code: String): String = if (code == AUTO) "Avto aniqlash" else byCode(code)?.name ?: code

    private fun apiCode(code: String) = if (code == "uzc") "uz" else code

    private val exec = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Natija asosiy oqimda: (tarjima, xato matni) — ulardan biri null. */
    fun translate(text: String, from: String, to: String, cb: (String?, String?) -> Unit) {
        exec.execute {
            var result: String? = null
            var error: String? = null
            try {
                result = request(text, apiCode(from), apiCode(to))
                if (to == "uzc" && result != null) result = UzTranslit.toCyrillic(result)
            } catch (e: java.net.UnknownHostException) {
                error = "Internet yoʻq"
            } catch (e: java.net.SocketTimeoutException) {
                error = "Internet sekin — qayta urinib koʻring"
            } catch (e: Exception) {
                error = "Tarjima qilib boʻlmadi"
            }
            main.post { cb(result, error) }
        }
    }

    /** Asosiy manzil ishlamasa — zaxira manzil (javob formati boshqacha). */
    private fun request(text: String, sl: String, tl: String): String {
        val q = URLEncoder.encode(text, "UTF-8")
        return try {
            parseGtx(get("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$q"))
        } catch (e: java.net.UnknownHostException) {
            throw e
        } catch (e: Exception) {
            parseDict(get("https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=$sl&tl=$tl&q=$q"))
        }
    }

    private fun get(address: String): String {
        val con = URL(address).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 6000
            con.readTimeout = 8000
            con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            if (con.responseCode != 200) throw IllegalStateException("HTTP ${con.responseCode}")
            return con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    /** [[["Hello","Salom",...],...],...] */
    private fun parseGtx(body: String): String {
        val parts = JSONArray(body).getJSONArray(0)
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val seg = parts.optJSONArray(i) ?: continue
            sb.append(seg.optString(0, ""))
        }
        if (sb.isEmpty()) throw IllegalStateException("bo'sh javob")
        return sb.toString()
    }

    /** ["Hello"] yoki [["Hello","uz"]] yoki {"sentences":[{"trans":"Hello"}]} */
    private fun parseDict(body: String): String {
        val t = body.trim()
        if (t.startsWith("{")) {
            val arr = org.json.JSONObject(t).getJSONArray("sentences")
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("trans", ""))
            return sb.toString()
        }
        val first = JSONArray(t).get(0)
        return if (first is JSONArray) first.getString(0) else first.toString()
    }
}

/** O'zbek lotin → kirill (tarjima natijasi uchun). */
object UzTranslit {
    private val single = mapOf(
        'a' to "а", 'b' to "б", 'd' to "д", 'e' to "е", 'f' to "ф", 'g' to "г", 'h' to "ҳ", 'i' to "и",
        'j' to "ж", 'k' to "к", 'l' to "л", 'm' to "м", 'n' to "н", 'o' to "о", 'p' to "п", 'q' to "қ",
        'r' to "р", 's' to "с", 't' to "т", 'u' to "у", 'v' to "в", 'x' to "х", 'y' to "й", 'z' to "з",
        'c' to "с", 'w' to "в",
    )

    private fun isApo(c: Char) = c == '\'' || c == 'ʻ' || c == 'ʼ' || c == '’' || c == '‘' || c == '`'

    fun toCyrillic(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        val n = text.length
        while (i < n) {
            val ch = text[i]
            val lower = ch.lowercaseChar()
            val upper = ch.isUpperCase()
            val next = if (i + 1 < n) text[i + 1].lowercaseChar() else ' '
            val prev = if (i > 0) text[i - 1].lowercaseChar() else ' '
            val nextUpper = i + 1 < n && text[i + 1].isUpperCase()
            fun emit(s: String, len: Int) {
                out.append(if (upper) (if (nextUpper || s.length == 1) s.uppercase() else s.replaceFirstChar { it.uppercaseChar() }) else s)
                i += len
            }
            when {
                (lower == 'o' || lower == 'g') && isApo(text.getOrElse(i + 1) { ' ' }) -> emit(if (lower == 'o') "ў" else "ғ", 2)
                lower == 's' && next == 'h' -> emit("ш", 2)
                lower == 'c' && next == 'h' -> emit("ч", 2)
                lower == 'y' && next == 'o' && isApo(text.getOrElse(i + 2) { ' ' }) -> emit("йў", 3)
                lower == 'y' && next == 'o' -> emit("ё", 2)
                lower == 'y' && next == 'u' -> emit("ю", 2)
                lower == 'y' && next == 'a' -> emit("я", 2)
                lower == 'y' && next == 'e' -> emit("е", 2)
                lower == 't' && next == 's' && prev.isLetter() -> emit("ц", 2)
                lower == 'e' && (!prev.isLetter() || prev in "aeiou") -> emit("э", 1)
                isApo(ch) && prev.isLetter() -> {
                    out.append('ъ'); i++
                }
                single.containsKey(lower) -> emit(single.getValue(lower), 1)
                else -> {
                    out.append(ch); i++
                }
            }
        }
        return out.toString()
    }
}
