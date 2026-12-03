package uz.mros.keyboard

import android.graphics.RectF

enum class Lang(val code: String, val label: String, val lettersLabel: String) {
    UZ("uz", "Oʻzbekcha", "ABC"),
    RU("ru", "Русский", "АБВ"),
    EN("en", "English", "ABC");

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
    })

    private fun letters(lang: Lang, o: LayoutOptions): KeyboardLayout {
        val rows = ArrayList<Row>()
        if (o.numberRow) rows.add(numberRow())
        val hints = !o.numberRow
        val apo = if (o.officialApostrophe) "ʻ" else "'"
        when (lang) {
            Lang.RU -> {
                val r1 = "йцукенгшщзх"
                val r2 = "фывапролджэ"
                val r3 = "ячсмитьбю"
                rows.add(Row(r1.mapIndexed { i, c ->
                    val digit = if (hints && i < 10) DIGITS[i].toString() else null
                    letterKey(c.toString(), digit, ruAlternates[c.toString()] ?: emptyList())
                }))
                rows.add(Row(r2.map { c -> letterKey(c.toString(), null, ruAlternates[c.toString()] ?: emptyList()) }))
                val k3 = ArrayList<Key>()
                k3.add(Key(KeyType.SHIFT, width = 1.0f))
                r3.forEach { c -> k3.add(letterKey(c.toString(), null, ruAlternates[c.toString()] ?: emptyList())) }
                k3.add(Key(KeyType.BACKSPACE, width = 1.0f))
                rows.add(Row(k3))
            }
            Lang.UZ, Lang.EN -> {
                val r1 = "qwertyuiop"
                rows.add(Row(r1.mapIndexed { i, c ->
                    val s = c.toString()
                    val extra = ArrayList<String>()
                    if (lang == Lang.UZ && s == "o") extra.add("o$apo")
                    extra.addAll(latinAccents[s] ?: emptyList())
                    letterKey(s, if (hints) DIGITS[i].toString() else null, extra)
                }))
                val r2 = ArrayList<Key>()
                "asdfghjkl".forEach { c ->
                    val s = c.toString()
                    val extra = ArrayList<String>()
                    if (lang == Lang.UZ && s == "g") extra.add("g$apo")
                    extra.addAll(latinAccents[s] ?: emptyList())
                    r2.add(letterKey(s, null, extra))
                }
                if (lang == Lang.UZ) {
                    val alts = if (o.officialApostrophe) listOf("ʼ", "'", "’", "`") else listOf("ʻ", "ʼ", "’", "`")
                    r2.add(Key(KeyType.CHAR, apo, apo, 1f, alts))
                }
                rows.add(Row(r2))
                val k3 = ArrayList<Key>()
                k3.add(Key(KeyType.SHIFT, width = 1.3f))
                k3.add(Key(KeyType.SPACER, width = 0.2f))
                "zxcvbnm".forEach { c ->
                    val s = c.toString()
                    k3.add(letterKey(s, null, latinAccents[s] ?: emptyList()))
                }
                k3.add(Key(KeyType.SPACER, width = 0.2f))
                k3.add(Key(KeyType.BACKSPACE, width = 1.3f))
                rows.add(Row(k3))
            }
        }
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
            FieldVariant.EMAIL -> keys.add(Key(KeyType.CHAR, "@", "@", 1f, listOf(".com", ".uz", ".ru", "_", "-")))
            FieldVariant.URL -> keys.add(Key(KeyType.CHAR, "/", "/", 1f, listOf(".com", ".uz", ":", "_", "-")))
            else -> keys.add(Key(KeyType.CHAR, ",", ",", 1f, listOf(";", ":", "'", "\"", "(", ")")))
        }
        keys.add(Key(KeyType.SPACE, " ", " ", 3.85f))
        keys.add(Key(KeyType.CHAR, ".", ".", 1f, listOf("?", "!", ",", "'", "\"", ":", ";", "-", "…")))
        keys.add(Key(KeyType.ENTER, width = 1.6f))
        return Row(keys, fill = true)
    }

    private fun sym(s: String, vararg alts: String) = Key(KeyType.CHAR, s, s, 1f, alts.toList())

    private fun symbols(lang: Lang, o: LayoutOptions): KeyboardLayout {
        val rows = ArrayList<Row>()
        rows.add(numberRow())
        rows.add(Row(listOf(
            sym("@"), sym("#", "№"), sym("$", "€", "£", "¥", "₽", "¢", "₩"), sym("_"), sym("&"),
            sym("-", "–", "—", "·"), sym("+", "±"), sym("(", "<", "[", "{"), sym(")", ">", "]", "}"), sym("/", "\\", "|"),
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
            Row(listOf(n("*", "×", "÷", "^"), dial("0", "+", "⁰"), n("#", "№", "%"), n("/", "=", "(", ")", ":"))),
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
