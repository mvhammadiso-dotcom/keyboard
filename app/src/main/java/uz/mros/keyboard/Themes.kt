package uz.mros.keyboard

/**
 * Tayyor mavzular to'plami: gradient fon, shisha tugmalar va o'z urg'u rangi.
 * Bo'sh id ("") — standart mavzu (Tizim / Oq / Qora sozlamasiga qarab).
 */
class ThemePreset(
    val id: String,
    val name: String,
    val dark: Boolean,
    /** Fon gradienti (yuqoridan pastga, biroz qiya) */
    val bg: IntArray,
    /** Harf tugmasi va funksiya tugmasi rangi (shaffoflik bilan) */
    val char: Int,
    val func: Int,
    /** Urg'u (Enter, tanlangan elementlar): yuqori va pastki rang */
    val accentTop: Int,
    val accentBottom: Int,
    val text: Int,
)

object Themes {
    private const val DK_CHAR = 0x33FFFFFF
    private const val DK_FUNC = 0x1AFFFFFF
    private const val LT_CHAR = 0xD9FFFFFF.toInt()
    private const val LT_FUNC = 0x80FFFFFF.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    private fun c(v: Long) = v.toInt()

    val all: List<ThemePreset> = listOf(
        ThemePreset("okean", "Okean", true, intArrayOf(c(0xFF021B3A), c(0xFF053A6B), c(0xFF0A5C9E)),
            DK_CHAR, DK_FUNC, c(0xFF4FD1FF), c(0xFF0A84FF), WHITE),
        ThemePreset("shafaq", "Shafaq", true, intArrayOf(c(0xFF2E1065), c(0xFF9D174D), c(0xFFF97316)),
            DK_CHAR, DK_FUNC, c(0xFFFFB86B), c(0xFFFF6A3D), WHITE),
        ThemePreset("aurora", "Qutb nuri", true, intArrayOf(c(0xFF04121C), c(0xFF0B3B3C), c(0xFF115E59)),
            DK_CHAR, DK_FUNC, c(0xFF5EF0C1), c(0xFF10B981), WHITE),
        ThemePreset("neon", "Neon", true, intArrayOf(c(0xFF07000F), c(0xFF1A0536), c(0xFF2B0A4F)),
            DK_CHAR, DK_FUNC, c(0xFFFF4FD8), c(0xFFB517FF), WHITE),
        ThemePreset("kosmos", "Kosmos", true, intArrayOf(c(0xFF000000), c(0xFF0B1033), c(0xFF1B1F5E)),
            DK_CHAR, DK_FUNC, c(0xFF9FA8FF), c(0xFF5B5BFF), WHITE),
        ThemePreset("oltin", "Oltin", true, intArrayOf(c(0xFF0A0906), c(0xFF1A1508), c(0xFF2A210C)),
            0x30FFE7A8, 0x17FFE7A8, c(0xFFF5D77A), c(0xFFC9A227), c(0xFFFFF4D6)),
        ThemePreset("qahva", "Qahva", true, intArrayOf(c(0xFF1E140D), c(0xFF3B2718), c(0xFF5A3C25)),
            0x2BFFE9D2, 0x14FFE9D2, c(0xFFE8C39E), c(0xFFB9875A), c(0xFFFFF3E6)),
        ThemePreset("grafit", "Grafit", true, intArrayOf(c(0xFF242426), c(0xFF1C1C1E)),
            c(0xFF4A4A4E), c(0xFF333336), c(0xFF4FB0FF), c(0xFF0A84FF), WHITE),
        ThemePreset("pushti", "Atirgul", false, intArrayOf(c(0xFFFFE4EC), c(0xFFFBC2D4), c(0xFFF6A5C0)),
            LT_CHAR, LT_FUNC, c(0xFFFF6FA5), c(0xFFE91E63), c(0xFF3A1020)),
        ThemePreset("yalpiz", "Yalpiz", false, intArrayOf(c(0xFFE9FBF4), c(0xFFC6F3E2), c(0xFFA7EBD2)),
            LT_CHAR, LT_FUNC, c(0xFF34D399), c(0xFF059669), c(0xFF0B2B22)),
        ThemePreset("lavanda", "Lavanda", false, intArrayOf(c(0xFFF3EEFF), c(0xFFE1D5FF), c(0xFFCDBBFF)),
            LT_CHAR, LT_FUNC, c(0xFFA78BFA), c(0xFF7C3AED), c(0xFF1F1440)),
        ThemePreset("osmon", "Osmon", false, intArrayOf(c(0xFFEAF6FF), c(0xFFCDE8FF), c(0xFFA9D6FF)),
            LT_CHAR, LT_FUNC, c(0xFF4FB0FF), c(0xFF0A6CFF), c(0xFF0B1F33)),
        ThemePreset("qum", "Qum", false, intArrayOf(c(0xFFFBF5EA), c(0xFFF2E6CF), c(0xFFE8D5B0)),
            LT_CHAR, LT_FUNC, c(0xFFE0A458), c(0xFFB7791F), c(0xFF2D2214)),
    )

    fun byId(id: String?): ThemePreset? = if (id.isNullOrEmpty()) null else all.firstOrNull { it.id == id }

    /** RGB (kamalak) qirralar uchun ranglar */
    val RAINBOW = intArrayOf(
        c(0xFFFF3B30), c(0xFFFF9500), c(0xFFFFD60A), c(0xFF34C759),
        c(0xFF32D2FF), c(0xFF0A84FF), c(0xFFBF5AF2), c(0xFFFF2D92), c(0xFFFF3B30),
    )

    /** Ikki rangni aralashtirish (t = 0 → a, 1 → b), shaffoflik ham */
    fun blend(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(sh: Int) = (((a ushr sh) and 0xFF) * (1 - u) + ((b ushr sh) and 0xFF) * u).toInt() and 0xFF
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
