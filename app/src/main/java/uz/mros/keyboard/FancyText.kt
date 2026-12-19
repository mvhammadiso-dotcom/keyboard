package uz.mros.keyboard

/**
 * Chiroyli shriftlar (Instagram nik va bio uchun): lotin harflari va raqamlar Unicode'ning
 * maxsus belgilariga almashtiriladi (𝐌𝐑𝐎𝐒, 𝓜𝓡𝓞𝓢, Ⓜⓡⓞⓢ ...). Kirill va boshqa belgilar o'zgarmaydi
 * (chizilgan / tagiga chizilgan uslublardan tashqari — ular har qanday harfga qo'shiladi).
 */
object FancyText {

    class Style(
        val name: String,
        /** Bosh harflar A..Z boshlanadigan kod (0 — yo'q) */
        val upper: Int = 0,
        /** Kichik harflar a..z (0 — bosh harf ishlatiladi) */
        val lower: Int = 0,
        /** Raqamlar 0..9 (0 — o'zgarmaydi) */
        val digits: Int = 0,
        /** Unicode'dagi "teshiklar": harf → tayyor belgi */
        val holes: Map<Char, String> = emptyMap(),
        /** Har bir belgidan keyin qo'shiladigan belgi (chizish uchun) */
        val combining: String? = null,
        /** To'liq jadval: a..z (26 ta belgi) */
        val table: String? = null,
    )

    val styles: List<Style> = listOf(
        Style("Oddiy"),
        Style("Qalin", 0x1D400, 0x1D41A, 0x1D7CE),
        Style("Qalin kursiv", 0x1D468, 0x1D482, 0x1D7CE),
        Style("Kursiv", 0x1D434, 0x1D44E, holes = mapOf('h' to "ℎ")),
        Style("Hattot", 0x1D4D0, 0x1D4EA, 0x1D7CE),
        Style("Gotika", 0x1D56C, 0x1D586, 0x1D7CE),
        Style("Ikki chiziqli", 0x1D538, 0x1D552, 0x1D7D8,
            holes = mapOf('C' to "ℂ", 'H' to "ℍ", 'N' to "ℕ", 'P' to "ℙ", 'Q' to "ℚ", 'R' to "ℝ", 'Z' to "ℤ")),
        Style("Zamonaviy", 0x1D5D4, 0x1D5EE, 0x1D7EC),
        Style("Zamonaviy kursiv", 0x1D63C, 0x1D656, 0x1D7EC),
        Style("Mashinka", 0x1D670, 0x1D68A, 0x1D7F6),
        Style("Doiracha", 0x24B6, 0x24D0, holes = mapOf('0' to "⓪", '1' to "①", '2' to "②", '3' to "③", '4' to "④",
            '5' to "⑤", '6' to "⑥", '7' to "⑦", '8' to "⑧", '9' to "⑨")),
        Style("Kvadrat", 0x1F170),
        Style("Kichik bosh harf", table = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"),
        Style("Keng", 0xFF21, 0xFF41, 0xFF10),
        Style("Ustidan chizilgan", combining = "\u0336"),
        Style("Tagiga chizilgan", combining = "\u0332"),
    )

    fun nameOf(i: Int): String = styles.getOrNull(i)?.name ?: styles[0].name

    /** Matnni tanlangan uslubga o'giradi */
    fun apply(styleIndex: Int, text: String): String {
        val st = styles.getOrNull(styleIndex) ?: return text
        if (styleIndex == 0) return text
        val sb = StringBuilder(text.length * 2)
        for (ch in text) sb.append(convert(st, ch))
        return sb.toString()
    }

    private fun cp(code: Int): String = String(Character.toChars(code))

    private fun convert(st: Style, ch: Char): String {
        st.combining?.let { comb -> return if (ch.isLetterOrDigit()) "$ch$comb" else ch.toString() }
        st.holes[ch]?.let { return it }
        st.table?.let { t ->
            return when (ch) {
                in 'a'..'z' -> t[ch - 'a'].toString()
                in 'A'..'Z' -> t[ch - 'A'].toString()
                else -> ch.toString()
            }
        }
        return when (ch) {
            in 'A'..'Z' -> if (st.upper != 0) cp(st.upper + (ch - 'A')) else ch.toString()
            in 'a'..'z' -> when {
                st.lower != 0 -> cp(st.lower + (ch - 'a'))
                st.upper != 0 -> cp(st.upper + (ch - 'a'))
                else -> ch.toString()
            }
            in '0'..'9' -> if (st.digits != 0) cp(st.digits + (ch - '0')) else ch.toString()
            else -> ch.toString()
        }
    }
}
