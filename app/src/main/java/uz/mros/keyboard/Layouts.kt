package uz.mros.keyboard

import android.graphics.RectF

/**
 * Klaviatura tillari.
 * [code] — sozlamalarda saqlanadi va lug'at fayli nomi (assets/dict_<code>.txt, bo'lmasa — takliflarsiz ishlaydi).
 * [short] — yuqori paneldagi 🌐 yonidagi qisqa nom.
 */
enum class Lang(
    val code: String,
    val label: String,
    val lettersLabel: String,
    val short: String,
    val flag: String,
    val title: String,
) {
    UZ("uz", "Oʻzbekcha", "ABC", "UZ", "🇺🇿", "Oʻzbekcha (lotin)"),
    UZC("uzc", "Ўзбекча", "АБВ", "ЎЗ", "🇺🇿", "Ўзбекча (кирилл)"),
    RU("ru", "Русский", "АБВ", "RU", "🇷🇺", "Русский"),
    EN("en", "English", "ABC", "EN", "🇬🇧", "English"),
    KK("kk", "Қазақша", "АБВ", "KK", "🇰🇿", "Қазақша"),
    KY("ky", "Кыргызча", "АБВ", "KY", "🇰🇬", "Кыргызча"),
    TG("tg", "Тоҷикӣ", "АБВ", "TG", "🇹🇯", "Тоҷикӣ"),
    TK("tk", "Türkmençe", "ABC", "TK", "🇹🇲", "Türkmençe"),
    TR("tr", "Türkçe", "ABC", "TR", "🇹🇷", "Türkçe"),
    AZ("az", "Azərbaycanca", "ABC", "AZ", "🇦🇿", "Azərbaycanca"),
    UK("uk", "Українська", "АБВ", "UK", "🇺🇦", "Українська"),
    DE("de", "Deutsch", "ABC", "DE", "🇩🇪", "Deutsch"),
    FR("fr", "Français", "ABC", "FR", "🇫🇷", "Français"),
    ES("es", "Español", "ABC", "ES", "🇪🇸", "Español");

    companion object {
        fun of(code: String?): Lang? = values().firstOrNull { it.code == code }
    }
}

enum class KeyType { CHAR, SHIFT, BACKSPACE, SPACE, ENTER, SYMBOLS, SYMBOLS2, LETTERS, EMOJI, GLOBE, SPACER, NUMBERS }

enum class LayoutKind {
    LETTERS, SYMBOLS, SYMBOLS2, NUMPAD,
    /** Telefon raqam teruvchisi kabi katta raqamlar (1 2 3 / 4 5 6 / 7 8 9 / * 0 #) */
    NUMBERS;

    /** Katta tugmali raqam paneli (balon chiqmaydi) */
    val isPad: Boolean get() = this == NUMPAD || this == NUMBERS
}

/** Maydon turi: oddiy, email, havola, parol */
enum class FieldVariant { NORMAL, EMAIL, URL, PASSWORD }

class Key(
    val type: KeyType,
    val label: String = "",
    val output: String = label,
    val width: Float = 1f,
    val alternates: List<String> = emptyList(),
    val hint: String? = null,
    /** Harf tugmasi (shift ta'sir qiladi) */
    val isLetter: Boolean = false,
    /** Raqam ostidagi kichik yozuv (telefon klaviaturasidagi ABC, DEF ...) */
    val sub: String? = null,
) {
    val rect = RectF()
    val isFunctional: Boolean
        get() = type != KeyType.CHAR && type != KeyType.SPACE && type != KeyType.SPACER
}

class Row(val keys: List<Key>, val fill: Boolean = false) {
    val units: Float get() = keys.fold(0f) { acc, k -> acc + k.width }
}

class KeyboardLayout(
    val kind: LayoutKind,
    val lang: Lang,
    val rows: List<Row>,
) {
    val allKeys: List<Key> = rows.flatMap { it.keys }
}

class LayoutOptions(
    val numberRow: Boolean,
    val showGlobe: Boolean,
    val variant: FieldVariant,
    val officialApostrophe: Boolean,
)

object Layouts {

    private const val DIGITS = "1234567890"

    private val latinAccents = mapOf(
        "a" to listOf("à", "á", "â", "ä", "ã", "å", "ā", "æ"),
        "e" to listOf("è", "é", "ê", "ë", "ē", "ė", "ę"),
        "i" to listOf("ì", "í", "î", "ï", "ī", "ı"),
        "o" to listOf("ò", "ó", "ô", "ö", "õ", "ø", "ō", "œ"),
        "u" to listOf("ù", "ú", "û", "ü", "ū"),
        "c" to listOf("ç", "ć", "č"),
        "n" to listOf("ñ", "ń"),
        "s" to listOf("ß", "ś", "š", "ş"),
        "y" to listOf("ý", "ÿ"),
        "z" to listOf("ž", "ź", "ż"),
        "g" to listOf("ğ"),
        "l" to listOf("ł"),
    )

    private val ruAlternates = mapOf(
        "е" to listOf("ё"),
        "ь" to listOf("ъ"),
        "х" to listOf("ъ", "ҳ"),
        "у" to listOf("ў"),
        "к" to listOf("қ"),
        "г" to listOf("ғ"),
        "и" to listOf("й", "і"),
        "з" to listOf("ҙ"),
    )

    fun build(kind: LayoutKind, lang: Lang, o: LayoutOptions): KeyboardLayout = when (kind) {
        LayoutKind.LETTERS -> letters(lang, o)
        LayoutKind.SYMBOLS -> symbols(lang, o)
        LayoutKind.SYMBOLS2 -> symbols2(lang, o)
        LayoutKind.NUMPAD -> numpad(lang)
        LayoutKind.NUMBERS -> numbers(lang, o)
    }

    /** Telefon raqam teruvchisidagi harflar */
    private val dialSubs = mapOf(
        "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL",
        "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "0" to "+",
    )

    private fun dial(d: String, vararg alts: String) =
        Key(KeyType.CHAR, d, d, 1f, alts.toList(), sub = dialSubs[d])

    private fun letterKey(ch: String, digit: String?, extra: List<String>): Key {
        val alts = ArrayList<String>()
        if (digit != null) alts.add(digit)
        alts.addAll(extra)
        return Key(KeyType.CHAR, ch, ch, 1f, alts, hint = digit, isLetter = true)
    }

    private fun numberRow(): Row = Row(DIGITS.map { d ->
        val alts = when (d) {
            '1' -> listOf("¹", "½", "⅓", "¼")
            '2' -> listOf("²", "⅔")
            '3' -> listOf("³", "¾")
            '0' -> listOf("⁰", "∅")
            else -> emptyList()
        }
        Key(KeyType.CHAR, d.toString(), d.toString(), 1f, alts)
    }, fill = true)

    /** Harflar joylashuvi: uch qator + uzoq bosishdagi qo'shimcha harflar */
    private class Spec(val r1: String, val r2: String, val r3: String, val alts: Map<String, List<String>>)

    private val cyrBase = mapOf(
        "е" to listOf("ё"),
        "ь" to listOf("ъ"),
    )

    private fun spec(lang: Lang): Spec = when (lang) {
        Lang.UZ, Lang.EN -> Spec("qwertyuiop", "asdfghjkl", "zxcvbnm", latinAccents)
        Lang.RU -> Spec("йцукенгшщзх", "фывапролджэ", "ячсмитьбю", ruAlternates)
        Lang.UZC -> Spec("йцукенгшўзхҳ", "фқвапролджэ", "ячсмитьбюғ", cyrBase + mapOf(
            "ш" to listOf("щ"), "и" to listOf("ы"), "у" to listOf("ў"), "к" to listOf("қ"),
            "г" to listOf("ғ"), "х" to listOf("ҳ"),
        ))
        Lang.KK -> Spec("йцукенгшщзх", "фывапролджэ", "ячсмитьбю", cyrBase + mapOf(
            "а" to listOf("ә"), "о" to listOf("ө"), "у" to listOf("ұ", "ү"), "к" to listOf("қ"),
            "г" to listOf("ғ"), "н" to listOf("ң"), "х" to listOf("һ"), "и" to listOf("і"), "ы" to listOf("і"),
        ))
        Lang.KY -> Spec("йцукенгшщзх", "фывапролджэ", "ячсмитьбю", cyrBase + mapOf(
            "н" to listOf("ң"), "о" to listOf("ө"), "у" to listOf("ү"),
        ))
        Lang.TG -> Spec("йцукенгшҳзхъ", "фывапролджэ", "ячсмитӣбюҷ", cyrBase + mapOf(
            "г" to listOf("ғ"), "и" to listOf("ӣ"), "к" to listOf("қ"), "у" to listOf("ӯ"),
            "х" to listOf("ҳ"), "ч" to listOf("ҷ"), "ш" to listOf("щ"),
        ))
        Lang.UK -> Spec("йцукенгшщзхї", "фівапролджє", "ячсмитьбю", mapOf(
            "г" to listOf("ґ"), "і" to listOf("ї"), "е" to listOf("є"), "ь" to listOf("'"),
        ))
        Lang.TR -> Spec("qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç", mapOf(
            "a" to listOf("â"), "u" to listOf("û"), "i" to listOf("î"), "o" to listOf("ô"),
        ))
        Lang.AZ -> Spec("qüertyuiopöğ", "asdfghjklıə", "zxcvbnmçş", emptyMap())
        Lang.TK -> Spec("qwertyuiop", "asdfghjkl", "zxcvbnm", mapOf(
            "a" to listOf("ä"), "c" to listOf("ç"), "n" to listOf("ň"), "o" to listOf("ö"),
            "s" to listOf("ş"), "u" to listOf("ü"), "y" to listOf("ý"), "z" to listOf("ž"),
        ))
        Lang.DE -> Spec("qwertzuiopü", "asdfghjklöä", "yxcvbnm", latinAccents + mapOf(
            "s" to listOf("ß", "ś", "š"), "u" to listOf("ü", "ù", "ú", "û", "ū"),
            "a" to listOf("ä", "à", "á", "â"), "o" to listOf("ö", "ò", "ó", "ô"),
        ))
        Lang.FR -> Spec("azertyuiop", "qsdfghjklm", "wxcvbn'", latinAccents + mapOf(
            "e" to listOf("é", "è", "ê", "ë"), "a" to listOf("à", "â", "æ"), "c" to listOf("ç"),
            "u" to listOf("ù", "û", "ü"), "i" to listOf("î", "ï"), "o" to listOf("ô", "œ"), "y" to listOf("ÿ"),
        ))
        Lang.ES -> Spec("qwertyuiop", "asdfghjklñ", "zxcvbnm", latinAccents + mapOf(
            "a" to listOf("á"), "e" to listOf("é"), "i" to listOf("í"), "o" to listOf("ó"),
            "u" to listOf("ú", "ü"), "n" to listOf("ñ"),
        ))
    }

    private fun chars(s: String): List<String> = s.map { it.toString() }

    private fun letterKey(s: String, digit: String?, lang: Lang, sp: Spec, apo: String): Key {
        if (!s[0].isLetter()) return Key(KeyType.CHAR, s, s, 1f, listOf("’", "`", "\""))
        val extra = ArrayList<String>()
        if (lang == Lang.UZ && (s == "o" || s == "g")) extra.add("$s$apo")
        extra.addAll(sp.alts[s] ?: emptyList())
        return letterKey(s, digit, extra.distinct())
    }

    private fun letters(lang: Lang, o: LayoutOptions): KeyboardLayout {
        val rows = ArrayList<Row>()
        if (o.numberRow) rows.add(numberRow())
        val hints = !o.numberRow
        val apo = if (o.officialApostrophe) "ʻ" else "'"
        val sp = spec(lang)

        rows.add(Row(chars(sp.r1).mapIndexed { i, s ->
            letterKey(s, if (hints && i < 10) DIGITS[i].toString() else null, lang, sp, apo)
        }))

        val r2 = ArrayList<Key>()
        chars(sp.r2).forEach { s -> r2.add(letterKey(s, null, lang, sp, apo)) }
        if (lang == Lang.UZ) {
            val alts = if (o.officialApostrophe) listOf("ʼ", "'", "’", "`") else listOf("ʻ", "ʼ", "’", "`")
            r2.add(Key(KeyType.CHAR, apo, apo, 1f, alts))
        }
        rows.add(Row(r2))

        // Shift va o'chirish tugmalari qatorni yuqoridagi qatorlar eniga tenglashtiradi
        val r3 = chars(sp.r3)
        val widest = maxOf(rows.last().units, rows[rows.size - 2].units)
        val side = ((widest - r3.size) / 2f).coerceIn(1f, 1.5f)
        val shiftW = minOf(side, 1.3f)
        val spacer = side - shiftW
        val k3 = ArrayList<Key>()
        k3.add(Key(KeyType.SHIFT, width = shiftW))
        if (spacer > 0.01f) k3.add(Key(KeyType.SPACER, width = spacer))
        r3.forEach { s -> k3.add(letterKey(s, null, lang, sp, apo)) }
        if (spacer > 0.01f) k3.add(Key(KeyType.SPACER, width = spacer))
        k3.add(Key(KeyType.BACKSPACE, width = shiftW))
        rows.add(Row(k3))

        rows.add(bottomRow(KeyType.SYMBOLS, "?123", lang, o))
        return KeyboardLayout(LayoutKind.LETTERS, lang, rows)
    }

    private fun bottomRow(
        switchType: KeyType, switchLabel: String, lang: Lang, o: LayoutOptions,
        second: Key = Key(KeyType.EMOJI, width = 1.1f),
    ): Row {
        // iOS/Gboard kabi: [?123] [😊] [,] [ bo'shliq ] [.] [⏎]  — til almashtirish: bo'shliqni bosib turish
        // Emoji (stiker) tugmasini bosib turish — klaviatura ichidagi sozlamalar menyusi
        val keys = ArrayList<Key>()
        keys.add(Key(switchType, switchLabel, width = 1.45f))
        keys.add(second)
        when (o.variant) {
            FieldVariant.EMAIL -> keys.add(Key(KeyType.CHAR, "@", "@", 1f,
                listOf("@gmail.com", "@mail.ru", "@yandex.ru", BR, ".com", ".uz", ".ru", "_", "-")))
            FieldVariant.URL -> keys.add(Key(KeyType.CHAR, "/", "/", 1f,
                listOf("https://", "www.", BR, ".com", ".uz", ".ru", ":", "_", "-")))
            else -> keys.add(Key(KeyType.CHAR, ",", ",", 1f, listOf(";", ":", "'", "\"", "(", ")")))
        }
        keys.add(Key(KeyType.SPACE, " ", " ", 3.85f))
        // "." bosib turilganda: pastki qator — tinish belgilari, tepada — domenlar va pochtalar
        keys.add(Key(KeyType.CHAR, ".", ".", 1f, DOT_ALTS))
        keys.add(Key(KeyType.ENTER, width = 1.6f))
        return Row(keys, fill = true)
    }

    private const val BR = KeyboardView.ROW_BREAK
    private val DOT_ALTS = listOf(
        "?", "!", ",", "…", "-", "'", "\"", ":", ";", BR,
        ".com", ".uz", ".ru", ".net", ".org", BR,
        "mail.ru", "@gmail.com", "@mail.ru", "www.", ".html",
    )

    private fun sym(s: String, vararg alts: String) = Key(KeyType.CHAR, s, s, 1f, alts.toList())

    private fun symbols(lang: Lang, o: LayoutOptions): KeyboardLayout {
        val rows = ArrayList<Row>()
        rows.add(numberRow())
        rows.add(Row(listOf(
            sym("@"), sym("#", "№"), sym("$", "€", "£", "¥", "₽", "¢", "₩"), sym("_"), sym("&"),
            sym("-", "–", "—", "·"), sym("+", "=", "±"), sym("(", "<", "[", "{"), sym(")", ">", "]", "}"), sym("/", "\\", "|"),
        )))
        rows.add(Row(listOf(
            Key(KeyType.SYMBOLS2, "=\\<", width = 1.3f),
            Key(KeyType.SPACER, width = 0.2f),
            sym("*", "★", "†", "‡"), sym("\"", "«", "»", "“", "”", "„"), sym("'", "‘", "’", "ʻ", "ʼ"), sym(":"), sym(";"),
            sym("!", "¡"), sym("?", "¿"),
            Key(KeyType.SPACER, width = 0.2f),
            Key(KeyType.BACKSPACE, width = 1.3f),
        )))
        // ?123 bosilganda: stiker o'rnida "123" — katta raqamlar paneli
        rows.add(bottomRow(KeyType.LETTERS, lang.lettersLabel, lang, o, Key(KeyType.NUMBERS, "123", width = 1.1f)))
        return KeyboardLayout(LayoutKind.SYMBOLS, lang, rows)
    }

    private fun symbols2(lang: Lang, o: LayoutOptions): KeyboardLayout {
        val rows = ArrayList<Row>()
        rows.add(Row(listOf(sym("~"), sym("`"), sym("|"), sym("•", "◦", "○", "●"), sym("√"), sym("π", "Π"),
            sym("÷"), sym("×"), sym("¶", "§"), sym("∆"))))
        rows.add(Row(listOf(sym("£"), sym("¢"), sym("€"), sym("¥"), sym("^", "↑", "↓", "←", "→"), sym("°", "′", "″"),
            sym("=", "≠", "≈", "∞"), sym("{"), sym("}"), sym("\\"))))
        rows.add(Row(listOf(
            Key(KeyType.SYMBOLS, "?123", width = 1.3f),
            Key(KeyType.SPACER, width = 0.2f),
            sym("%", "‰"), sym("©"), sym("®"), sym("™"), sym("✓"), sym("["), sym("]"),
            Key(KeyType.SPACER, width = 0.2f),
            Key(KeyType.BACKSPACE, width = 1.3f),
        )))
        rows.add(bottomRow(KeyType.LETTERS, lang.lettersLabel, lang, o, Key(KeyType.NUMBERS, "123", width = 1.1f)))
        return KeyboardLayout(LayoutKind.SYMBOLS2, lang, rows)
    }

    /** Katta raqamlar: telefon teruvchisi ko'rinishida, eng pastda bo'shliq bilan */
    private fun numbers(lang: Lang, o: LayoutOptions): KeyboardLayout {
        fun n(s: String, vararg alts: String) = Key(KeyType.CHAR, s, s, 1f, alts.toList())
        val rows = listOf(
            Row(listOf(dial("1", "¹", "½", "¼"), dial("2", "²"), dial("3", "³", "¾"), n("-", "–", "—", "_"))),
            Row(listOf(dial("4"), dial("5"), dial("6"), n("+", "±"))),
            Row(listOf(dial("7"), dial("8"), dial("9"), Key(KeyType.BACKSPACE))),
            Row(listOf(n("*", "×", "÷", "^"), dial("0", "+", "⁰"), n("=", "#", "№", "%"), n("/", "÷", "(", ")", ":"))),
            bottomRow(KeyType.LETTERS, lang.lettersLabel, lang, o, Key(KeyType.SYMBOLS, "#+=", width = 1.1f)),
        )
        return KeyboardLayout(LayoutKind.NUMBERS, lang, rows)
    }

    private fun numpad(lang: Lang): KeyboardLayout {
        fun n(s: String, vararg alts: String) = Key(KeyType.CHAR, s, s, 1f, alts.toList())
        val rows = listOf(
            Row(listOf(dial("1"), dial("2"), dial("3"), n("-", "/", "(", ")"))),
            Row(listOf(dial("4"), dial("5"), dial("6"), n("+", "*", "#", "="))),
            Row(listOf(dial("7"), dial("8"), dial("9"), Key(KeyType.BACKSPACE))),
            Row(listOf(Key(KeyType.SYMBOLS, "!?#"), dial("0", "+"), n(".", ",", ":"), Key(KeyType.ENTER))),
            Row(listOf(n("*"), Key(KeyType.SPACE, " ", " ", 2f), n("#"))),
        )
        return KeyboardLayout(LayoutKind.NUMPAD, lang, rows)
    }
}
