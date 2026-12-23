package uz.mros.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View

/** Yuqori qator: ikonkalar yoki so'z takliflari (iOS kabi 3 ta katak). */
class ToolbarView(context: Context, private val host: Host) : View(context) {

    interface Host {
        val glass: GlassTheme
        val themeMode: Int
        /** Hozirgi til qisqa nomi (UZ, RU, EN), bitta til bo'lsa — bo'sh */
        val langShort: String
        /** Tarjimon tugmasi ko'rsatilsinmi (parol va raqam maydonlarida — yo'q) */
        val translateAvailable: Boolean
        /** Yangi nusxa olingan matn (taklif qatorida ko'rsatiladi) yoki null */
        val recentClip: String?
        /** Ovozli yozish holati */
        val voiceStatus: String
        val voiceLevel: Float
        /** Ovozli yozish tili (bosilsa — almashadi) */
        val voiceLangLabel: String
        /** Game rejimi yoqiq (🎮 belgisi ko'rinadi) */
        val gameActive: Boolean
        /** Suzuvchi klaviatura */
        val isFloating: Boolean
        /** Inkognito yoqiq (so'z o'rganilmaydi, bufer saqlanmaydi) */
        val incognitoActive: Boolean
        /** Bir qo'l rejimi: 0 o'chiq, 1 chap, 2 o'ng */
        val oneHandMode: Int
        fun onToolbarAction(action: Int)
        fun onSuggestionPicked(text: String, isTyped: Boolean)
        /** Taklif qatoridagi emoji bosildi (salom → 👋) */
        fun onEmojiSuggestion(emoji: String)
        /** Emoji 3D (Noto) rasmlarda chizilsinmi */
        val emoji3d: Boolean
    }

    companion object {
        const val ACTION_SETTINGS = 1
        const val ACTION_CLIPBOARD = 2
        const val ACTION_THEME = 3
        const val ACTION_HIDE = 4
        const val ACTION_BACK = 5
        const val ACTION_CLEAR_CLIPS = 6
        const val ACTION_LANG = 7
        const val ACTION_MENU = 8
        const val ACTION_TRANSLATE = 9
        const val ACTION_VOICE = 10
        const val ACTION_PASTE_CLIP = 11
        const val ACTION_DISMISS_CLIP = 12
        const val ACTION_VOICE_STOP = 13
        const val ACTION_VOICE_LANG = 14
        const val ACTION_GAME = 15
        const val ACTION_FLOAT = 16
        const val ACTION_EDIT = 17
        const val ACTION_EMOJI_SUGGEST = 20
        const val ACTION_ONEHAND = 18
        const val ACTION_INCOGNITO = 19
    }

    enum class Mode { NORMAL, CLIPBOARD, MENU, VOICE, EDIT }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var mode = Mode.NORMAL
        set(v) {
            field = v
            invalidate()
        }

    private var typed: String? = null
    private var suggestions: List<String> = emptyList()
    private var emojis: List<String> = emptyList()

    fun setSuggestions(typedWord: String?, list: List<String>, emojiList: List<String> = emptyList()) {
        if (typedWord == typed && list == suggestions && emojiList == emojis) return
        typed = typedWord
        suggestions = list
        emojis = emojiList
        invalidate()
    }

    /** Emoji takliflari egallagan kenglik (o'ng tomonda) */
    private fun emojiAreaW() = if (emojis.isEmpty()) 0f else emojis.size * dp(44f) + dp(4f)
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private class Item(val action: Int, val rect: RectF, val text: String? = null, val isTyped: Boolean = false)

    private val items = ArrayList<Item>()
    private var pressed: Item? = null

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.7f) }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(16.5f)
    }
    private val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(16.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val divPaint = Paint()
    private val tmp = RectF()

    /** Orqa fon olinganda takliflar har qanday fonda o'qilsin — yengil soya (0 — soyasiz) */
    var textShadow = 0
        set(v) {
            if (field == v) return
            field = v
            for (p in arrayOf(textPaint, boldPaint, iconPaint)) {
                if (v == 0) p.clearShadowLayer() else p.setShadowLayer(dp(2.6f), 0f, dp(0.6f), v)
            }
            invalidate()
        }

    private fun showingSuggestions() = mode == Mode.NORMAL && typed != null && (suggestions.isNotEmpty() || emojis.isNotEmpty())

    private fun rebuildItems() {
        items.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        val btn = dp(42f)
        when {
            mode == Mode.CLIPBOARD -> {
                items.add(Item(ACTION_BACK, RectF(dp(4f), 0f, dp(4f) + btn * 2.6f, h)))
                items.add(Item(ACTION_CLEAR_CLIPS, RectF(w - dp(4f) - btn, 0f, w - dp(4f), h)))
            }
            mode == Mode.VOICE -> {
                val stop = RectF(w - dp(6f) - btn, 0f, w - dp(6f), h)
                items.add(Item(ACTION_VOICE_STOP, stop))
                boldPaint.textSize = dp(13.5f)
                val lw = boldPaint.measureText(host.voiceLangLabel) + dp(34f)
                boldPaint.textSize = dp(16.5f)
                items.add(Item(ACTION_VOICE_LANG, RectF(stop.left - dp(4f) - lw, 0f, stop.left - dp(4f), h), host.voiceLangLabel))
            }
            mode == Mode.MENU -> {
                // o'ngdan chapga: yopish, mavzu, suzuvchi, bir qo'l, inkognito (sig'ganicha)
                var r = w - dp(6f)
                val right = ArrayList<Item>()
                val minBack = dp(4f) + btn * 1.2f
                for (a in intArrayOf(ACTION_HIDE, ACTION_THEME, ACTION_FLOAT, ACTION_ONEHAND, ACTION_INCOGNITO)) {
                    if (a == ACTION_ONEHAND && host.isFloating) continue
                    if (r - btn < minBack && a != ACTION_HIDE) break
                    right.add(Item(a, RectF(r - btn, 0f, r, h)))
                    r -= btn + dp(1f)
                }
                items.add(Item(ACTION_BACK, RectF(dp(4f), 0f, minOf(dp(4f) + btn * 3.4f, r - dp(2f)), h)))
                items.addAll(right)
            }
            mode == Mode.EDIT -> {
                val hideL = w - dp(6f) - btn
                items.add(Item(ACTION_BACK, RectF(dp(4f), 0f, minOf(dp(4f) + btn * 4.6f, hideL - dp(2f)), h)))
                items.add(Item(ACTION_HIDE, RectF(hideL, 0f, w - dp(6f), h)))
            }
            showingSuggestions() -> {
                val eW = emojiAreaW()
                val ww = w - eW
                val slotW = ww / 3f
                val t = typed ?: ""
                val s0 = suggestions.getOrNull(0)
                val s1 = suggestions.getOrNull(1)
                items.add(Item(0, RectF(0f, 0f, slotW, h), "«$t»", isTyped = true))
                if (s0 != null) items.add(Item(0, RectF(slotW, 0f, slotW * 2, h), s0))
                if (s1 != null) items.add(Item(0, RectF(slotW * 2, 0f, ww, h), s1))
                // emoji takliflari: salom → 👋
                var ex = ww + dp(2f)
                for (e in emojis) {
                    items.add(Item(ACTION_EMOJI_SUGGEST, RectF(ex, 0f, ex + dp(44f), h), e))
                    ex += dp(44f)
                }
            }
            mode == Mode.NORMAL && host.recentClip != null -> {
                // oxirgi nusxa: uzun "chip" (bosilsa — joylanadi), oxirida ✕ — ikonkalarni qaytaradi
                val clipText = host.recentClip
                val xR = RectF(w - dp(4f) - btn, 0f, w - dp(4f), h)
                items.add(Item(ACTION_PASTE_CLIP, RectF(dp(6f), 0f, xR.left - dp(2f), h), clipText))
                items.add(Item(ACTION_DISMISS_CLIP, xR))
            }
            else -> {
                val hideL = w - dp(6f) - btn
                val chipW = dp(58f)
                val gap = dp(2f)
                // muhimlik tartibi: ☰, bufer, til, tahrirlash har doim; qolganlari — sig'ganicha
                val optional = ArrayList<Int>()
                if (host.incognitoActive) optional.add(ACTION_INCOGNITO)
                if (host.gameActive) optional.add(ACTION_GAME)
                if (host.translateAvailable) { optional.add(ACTION_TRANSLATE); optional.add(ACTION_VOICE) }
                val hasLang = host.langShort.isNotEmpty()
                val avail = hideL - dp(2f) - dp(6f)
                fun need(n: Int, b: Float) = n * (b + gap) + (if (hasLang) chipW + gap else 0f)
                // tugmalar torayishi mumkin (42 → 34dp); baribir sig'masa — kam muhimlari tushib qoladi
                // (o'yin/inkognito belgisi, keyin tarjimon, keyin ovoz)
                val minBtn = dp(34f)
                val shown = ArrayList(optional)
                while (shown.isNotEmpty() && need(3 + shown.size, minBtn) > avail) {
                    val drop = when {
                        ACTION_GAME in shown -> ACTION_GAME
                        ACTION_INCOGNITO in shown -> ACTION_INCOGNITO
                        ACTION_TRANSLATE in shown -> ACTION_TRANSLATE
                        else -> shown.last()
                    }
                    shown.remove(drop)
                }
                val n = 3 + shown.size
                val fixed = if (hasLang) chipW + gap else 0f
                val b = ((avail - fixed) / n - gap).coerceIn(minBtn, btn)
                var x = dp(6f)
                fun add(a: Int, bw: Float = b) {
                    items.add(Item(a, RectF(x, 0f, x + bw, h)))
                    x += bw + gap
                }
                add(ACTION_MENU)
                add(ACTION_CLIPBOARD)
                if (ACTION_INCOGNITO in shown) add(ACTION_INCOGNITO)
                if (hasLang) add(ACTION_LANG, chipW)
                if (ACTION_GAME in shown) add(ACTION_GAME)
                if (ACTION_TRANSLATE in shown) add(ACTION_TRANSLATE)
                if (ACTION_VOICE in shown) add(ACTION_VOICE)
                // matn tahrirlash paneli — doim ko'rinadi
                add(ACTION_EDIT)
                items.add(Item(ACTION_HIDE, RectF(hideL, 0f, w - dp(6f), h)))
            }
        }
    }

    override fun onDraw(c: Canvas) {
        rebuildItems()
        val g = host.glass
        iconPaint.color = g.icon
        textPaint.color = g.text
        boldPaint.color = g.text
        divPaint.color = g.divider
        val cy = height / 2f
        val s = dp(21f)
        for (it in items) {
            if (it === pressed || (pressed != null && pressed?.rect == it.rect)) {
                tmp.set(it.rect.left + dp(3f), cy - dp(16f), it.rect.right - dp(3f), cy + dp(16f))
                g.drawGlass(c, tmp, dp(16f), GlassTheme.Fill.PILL, 0f, withShadow = false)
            }
            val cx = it.rect.centerX()
            when (it.action) {
                ACTION_SETTINGS -> Icons.gear(c, cx, cy, s, iconPaint)
                ACTION_MENU -> Icons.menu(c, cx, cy, s, iconPaint)
                ACTION_CLIPBOARD -> Icons.clipboard(c, cx, cy, s, iconPaint)
                ACTION_TRANSLATE -> Icons.translate(c, cx, cy, s, iconPaint)
                ACTION_VOICE -> Icons.mic(c, cx, cy, s, iconPaint)
                ACTION_GAME -> {
                    tmp.set(cx - dp(17f), cy - dp(14f), cx + dp(17f), cy + dp(14f))
                    g.fillRound(c, tmp, dp(14f), GlassTheme.scaleAlpha(g.accent, 0.18f))
                    iconPaint.color = g.accent
                    Icons.gamepad(c, cx, cy, dp(22f), iconPaint)
                    iconPaint.color = g.icon
                }
                ACTION_FLOAT -> {
                    if (host.isFloating) iconPaint.color = g.accent
                    Icons.floating(c, cx, cy, s, iconPaint)
                    iconPaint.color = g.icon
                }
                ACTION_EDIT -> Icons.textCursor(c, cx, cy, s, iconPaint)
                ACTION_ONEHAND -> {
                    if (host.oneHandMode != 0) iconPaint.color = g.accent
                    Icons.oneHand(c, cx, cy, s, iconPaint, host.oneHandMode != 1)
                    iconPaint.color = g.icon
                }
                ACTION_INCOGNITO -> {
                    if (host.incognitoActive) {
                        if (mode == Mode.NORMAL) {
                            tmp.set(cx - dp(17f), cy - dp(14f), cx + dp(17f), cy + dp(14f))
                            g.fillRound(c, tmp, dp(14f), GlassTheme.scaleAlpha(g.accent, 0.18f))
                        }
                        iconPaint.color = g.accent
                    }
                    Icons.incognito(c, cx, cy, dp(20f), iconPaint)
                    iconPaint.color = g.icon
                }
                ACTION_DISMISS_CLIP -> Icons.close(c, cx, cy, dp(15f), iconPaint)
                ACTION_VOICE_STOP -> Icons.close(c, cx, cy, dp(16f), iconPaint)
                ACTION_VOICE_LANG -> {
                    tmp.set(it.rect.left, cy - dp(14f), it.rect.right, cy + dp(14f))
                    g.drawGlass(c, tmp, dp(14f), GlassTheme.Fill.CHAR, if (pressed?.action == ACTION_VOICE_LANG) 1f else 0f, withShadow = false)
                    Icons.globe(c, tmp.left + dp(13f), cy, dp(14f), iconPaint)
                    boldPaint.textSize = dp(13.5f)
                    boldPaint.textAlign = Paint.Align.LEFT
                    c.drawText(it.text ?: "", tmp.left + dp(24f), cy - (boldPaint.descent() + boldPaint.ascent()) / 2f, boldPaint)
                    boldPaint.textAlign = Paint.Align.CENTER
                    boldPaint.textSize = dp(16.5f)
                }
                ACTION_PASTE_CLIP -> {
                    tmp.set(it.rect.left, cy - dp(16f), it.rect.right, cy + dp(16f))
                    g.drawGlass(c, tmp, dp(16f), GlassTheme.Fill.CHAR, if (pressed?.action == ACTION_PASTE_CLIP) 1f else 0f, withShadow = false)
                    iconPaint.color = g.accent
                    Icons.clipboard(c, tmp.left + dp(18f), cy, dp(17f), iconPaint)
                    iconPaint.color = g.icon
                    textPaint.textAlign = Paint.Align.LEFT
                    textPaint.textSize = dp(15f)
                    textPaint.color = g.text
                    val one = (it.text ?: "").replace('\n', ' ').trim()
                    val txt = TextUtils.ellipsize(one, textPaint, tmp.width() - dp(44f), TextUtils.TruncateAt.END).toString()
                    c.drawText(txt, tmp.left + dp(34f), cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
                    textPaint.textAlign = Paint.Align.CENTER
                    textPaint.textSize = dp(16.5f)
                }
                ACTION_THEME -> Icons.theme(c, cx, cy, s, iconPaint, host.themeMode)
                ACTION_HIDE -> Icons.chevronDown(c, cx, cy, s, iconPaint)
                ACTION_CLEAR_CLIPS -> Icons.trash(c, cx, cy, s, iconPaint)
                ACTION_LANG -> {
                    tmp.set(it.rect.left + dp(4f), cy - dp(14f), it.rect.right - dp(4f), cy + dp(14f))
                    g.drawGlass(c, tmp, dp(14f), GlassTheme.Fill.CHAR, 0f, withShadow = false)
                    Icons.globe(c, tmp.left + dp(13f), cy, dp(15f), iconPaint)
                    boldPaint.textSize = dp(13.5f)
                    boldPaint.textAlign = Paint.Align.LEFT
                    c.drawText(host.langShort, tmp.left + dp(24f), cy - (boldPaint.descent() + boldPaint.ascent()) / 2f, boldPaint)
                    boldPaint.textAlign = Paint.Align.CENTER
                    boldPaint.textSize = dp(16.5f)
                }
                ACTION_BACK -> {
                    Icons.chevronLeft(c, it.rect.left + dp(16f), cy, s, iconPaint)
                    boldPaint.textAlign = Paint.Align.LEFT
                    val label = when (mode) {
                        Mode.MENU -> "Sozlamalar"
                        Mode.EDIT -> "Matn tahrirlash"
                        else -> "Bufer"
                    }
                    val t = TextUtils.ellipsize(label, boldPaint, it.rect.width() - dp(34f), TextUtils.TruncateAt.END).toString()
                    c.drawText(t, it.rect.left + dp(30f), cy - (boldPaint.descent() + boldPaint.ascent()) / 2f, boldPaint)
                    boldPaint.textAlign = Paint.Align.CENTER
                }
                ACTION_EMOJI_SUGGEST -> {
                    emojiPaint.textSize = dp(22f)
                    EmojiImages.draw(c, it.text ?: "", cx, cy, dp(26f), emojiPaint, host.emoji3d)
                }
                0 -> {
                    val paint = if (!it.isTyped && it === items.getOrNull(1)) boldPaint else textPaint
                    val raw = it.text ?: ""
                    val txt = TextUtils.ellipsize(raw, paint, it.rect.width() - dp(12f), TextUtils.TruncateAt.END).toString()
                    paint.color = if (it.isTyped) g.textSecondary else g.text
                    c.drawText(txt, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
                }
            }
        }
        if (mode == Mode.VOICE) {
            // pulsatsiyalanuvchi mikrofon + holat
            val mx = dp(30f)
            val lvl = host.voiceLevel
            val r = dp(15f) + dp(7f) * lvl
            tmp.set(mx - r, cy - r, mx + r, cy + r)
            g.fillRound(c, tmp, r, GlassTheme.scaleAlpha(g.accent, 0.25f + 0.35f * lvl))
            tmp.set(mx - dp(15f), cy - dp(15f), mx + dp(15f), cy + dp(15f))
            g.fillRound(c, tmp, dp(15f), g.accent)
            iconPaint.color = g.textAccent
            Icons.mic(c, mx, cy, dp(18f), iconPaint)
            boldPaint.textAlign = Paint.Align.LEFT
            boldPaint.textSize = dp(15f)
            val chipLeft = items.firstOrNull { it.action == ACTION_VOICE_LANG }?.rect?.left ?: width.toFloat()
            val st = TextUtils.ellipsize(host.voiceStatus, boldPaint, chipLeft - mx - dp(34f), TextUtils.TruncateAt.END).toString()
            c.drawText(st, mx + dp(26f), cy - (boldPaint.descent() + boldPaint.ascent()) / 2f, boldPaint)
            boldPaint.textAlign = Paint.Align.CENTER
            boldPaint.textSize = dp(16.5f)
        }
        if (showingSuggestions()) {
            val eW = emojiAreaW()
            val w = (width - eW) / 3f
            val n = if (eW > 0f) 3 else 2
            for (i in 1..n) c.drawRect(w * i - dp(0.5f), cy - dp(11f), w * i + dp(0.5f), cy + dp(11f), divPaint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                rebuildItems()
                pressed = items.firstOrNull { it.rect.contains(e.x, e.y) }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                pressed = null
                invalidate()
                if (p != null && p.rect.contains(e.x, e.y)) {
                    if (p.action == 0) {
                        val t = if (p.isTyped) (typed ?: "") else (p.text ?: "")
                        host.onSuggestionPicked(t, p.isTyped)
                    } else if (p.action == ACTION_EMOJI_SUGGEST) {
                        host.onEmojiSuggestion(p.text ?: "")
                    } else host.onToolbarAction(p.action)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                invalidate()
            }
        }
        return true
    }
}
