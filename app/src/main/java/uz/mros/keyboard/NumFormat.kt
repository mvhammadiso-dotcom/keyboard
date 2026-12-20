package uz.mros.keyboard

/**
 * Karta va telefon raqamlarini chiroyli yozish:
 *  8600123456789012 → 8600 1234 5678 9012
 *  +998901234567 / 998901234567 → +998 90 123 45 67
 *  901234567 → 90 123 45 67
 */
object NumFormat {

    class Result(val raw: String, val formatted: String)

    /** O'zbekiston mobil va shahar kodlari (9 xonali raqam boshi) */
    private val UZ_CODES = setOf(
        "20", "33", "50", "55", "61", "62", "65", "66", "67", "69", "70", "71", "72", "73", "74", "75", "76", "77",
        "78", "79", "88", "90", "91", "93", "94", "95", "97", "98", "99",
    )

    /** Kursor oldidagi raqam (bo'shliqsiz yozilgan) formatlanadimi — bo'lsa natija */
    fun trailing(before: CharSequence): Result? {
        var i = before.length
        while (i > 0 && before[i - 1] in '0'..'9') i--
        if (i > 0 && before[i - 1] == '+') i--
        if (i == before.length) return null
        // raqam alohida turgan bo'lsin: "ID12345..." yoki "1.234" ichida emas
        if (i > 0) {
            val p = before[i - 1]
            if (p.isLetterOrDigit() || p in ".,-/:_@#&=*") return null
        }
        val raw = before.subSequence(i, before.length).toString()
        val f = format(raw) ?: return null
        return Result(raw, f)
    }

    fun format(raw: String): String? {
        val plus = raw.startsWith("+")
        val d = if (plus) raw.substring(1) else raw
        if (d.isEmpty() || !d.all { it in '0'..'9' }) return null
        // telefon: +998 90 123 45 67
        if (d.length == 12 && d.startsWith("998")) {
            return "+998 ${d.substring(3, 5)} ${d.substring(5, 8)} ${d.substring(8, 10)} ${d.substring(10, 12)}"
        }
        if (plus) return null
        // mahalliy telefon: 90 123 45 67 (oxiri "00" bo'lsa — ko'pincha summa, tegmaymiz)
        if (d.length == 9 && d.substring(0, 2) in UZ_CODES && !d.endsWith("00")) {
            return "${d.substring(0, 2)} ${d.substring(2, 5)} ${d.substring(5, 7)} ${d.substring(7, 9)}"
        }
        // bank kartasi: 8600 1234 5678 9012
        if (d.length == 16 && isCard(d)) return d.chunked(4).joinToString(" ")
        return null
    }

    private fun isCard(d: String): Boolean {
        // Uzcard, Humo — doim
        if (d.startsWith("8600") || d.startsWith("9860") || d.startsWith("5614") || d.startsWith("6262")) return true
        // Visa / Mastercard — Luhn tekshiruvi bilan (tasodifiy 16 xonali son formatlanmasin)
        val two = d.substring(0, 2).toInt()
        val four = d.substring(0, 4).toInt()
        val visaMc = d[0] == '4' || two in 51..55 || four in 2221..2720
        return visaMc && luhn(d)
    }

    private fun luhn(d: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in d.length - 1 downTo 0) {
            var n = d[i] - '0'
            if (dbl) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            dbl = !dbl
        }
        return sum % 10 == 0
    }
}
