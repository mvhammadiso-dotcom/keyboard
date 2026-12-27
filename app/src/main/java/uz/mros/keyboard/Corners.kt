package uz.mros.keyboard

/**
 * Pastda turgan klaviaturaning yuqori burchaklari (suzuvchi klaviatura o'zining yumaloq kartochkasini chizadi).
 * 0 — to'g'ri burchak; 1–4 — doira yoyi; 5 — yarim oy (keng, yotiq egri chiziq); 6 — kartochka (yonlarida bo'shliq).
 */
object Corners {
    const val DEFAULT = 4

    val LABELS = listOf(
        "Toʻgʻri (yumaloqsiz)",
        "Kichik · 12dp",
        "Oʻrtacha · 20dp",
        "Katta · 28dp",
        "Juda katta · 40dp",
        "Yarim oy · keng",
        "Kartochka · yonlari ochiq",
    )

    fun label(style: Int): String = LABELS[style.coerceIn(0, LABELS.size - 1)]

    /**
     * [rx, ry, yon bo'shliq] — dp. Xiralashtirish (blur) maydonini Android faqat bir xil doira radius bilan
     * yumaloqlaydi, shuning uchun blur ishlaganda yarim oy va kartochka oddiy doira burchakka aylanadi.
     */
    fun spec(style: Int, blur: Boolean): FloatArray = when (if (blur) blurStyle(style) else style) {
        1 -> floatArrayOf(12f, 12f, 0f)
        2 -> floatArrayOf(20f, 20f, 0f)
        3 -> floatArrayOf(28f, 28f, 0f)
        4 -> floatArrayOf(40f, 40f, 0f)
        5 -> floatArrayOf(66f, 26f, 0f)
        6 -> floatArrayOf(28f, 28f, 6f)
        else -> floatArrayOf(0f, 0f, 0f)
    }

    private fun blurStyle(style: Int) = when (style) {
        5 -> 4
        6 -> 3
        else -> style
    }

    /** Kartochkada pastki burchaklar ham yumaloq — butun klaviatura suzib turgandek */
    fun roundBottom(style: Int, blur: Boolean) = style == 6 && !blur

    /** Yonlarida bo'shliq bormi (navigatsiya paneli osti ham shaffof bo'lishi kerak) */
    fun isCard(style: Int, blur: Boolean) = style == 6 && !blur
}

/**
 * Yumaloq burchakli yuqori qirra: x nuqtada qirra qancha pastda (px). Bayram girlyandasi shu qirra bo'ylab
 * osiladi, ob-havo quyoshi burchakdan ichkariroq turadi — yoy ularni kesib qo'ymaydi.
 */
class TopEdge {
    var rx = 0f
        private set
    var ry = 0f
        private set
    var margin = 0f
        private set
    val active get() = rx > 0f && ry > 0f

    fun set(rx: Float, ry: Float, margin: Float) {
        this.rx = rx
        this.ry = ry
        this.margin = margin
    }

    fun clear() = set(0f, 0f, 0f)

    fun y(x: Float, w: Float): Float {
        if (!active) return 0f
        val d = minOf(x, w - x) - margin
        if (d >= rx) return 0f
        if (d <= 0f) return ry
        val u = (rx - d) / rx
        return ry * (1f - kotlin.math.sqrt(1f - u * u))
    }
}
