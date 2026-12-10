package uz.mros.keyboard

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Klaviaturaning "miyasi": rejimlar (harflar / emoji / qidiruv / bufer), matn kiritish mantiqi,
 * takliflar, avtomatik bosh harf va hokazo.
 */
class KeyboardRootView(private val ime: MrosKeyboardService) : FrameLayout(ime),
    KeyboardView.Host, ToolbarView.Host, EmojiPanelView.Host, EmojiSearchView.Host, ClipboardPanelView.Host,
    MenuPanelView.Host, TranslateView.Host, ClipEditView.Host, VoiceInput.Listener {

    enum class Panel { KEYS, EMOJI, EMOJI_SEARCH, CLIPBOARD, MENU, TRANSLATE, CLIP_EDIT, VOICE }

    override val prefs: Prefs = ime.prefs
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    override var glass: GlassTheme = GlassTheme(isDark(), density)
        private set
    private var blurActive = false

    private val content = LinearLayout(ime).apply { orientation = LinearLayout.VERTICAL }
    private val toolbar = ToolbarView(ime, this)
    private val searchView = EmojiSearchView(ime, this)
    private val keyboard = KeyboardView(ime, this)
    private val emojiPanel = EmojiPanelView(ime, this)
    private val clipPanel = ClipboardPanelView(ime, this)
    private val menuPanel = MenuPanelView(ime, this)
    private val translateView = TranslateView(ime, this)
    private val clipEditView = ClipEditView(ime, this)
    private val voice = VoiceInput(ime, this)
    private var voiceStatusText = ""
    private var voiceLevelValue = 0f
    /** Joriy gap: oldiga bo'shliq kerakmi, bosh harf bilanmi */
    private var voiceSegStarted = false
    private var voicePrefix = ""
    private var voiceCap = false

    /** Tarjima yozish to'xtaganda so'raladi */
    private val translateTask = Runnable { requestTranslation() }
    private var translateSeq = 0
    /** Maydonda tarjima "composing" matn sifatida turibdi */
    private var translateComposing = false
    /** Enter tarjima kelishidan oldin bosildi — kelgach yakunlaymiz */
    private var finishAfterTranslate = false

    // fon rasmi
    private var bgStamp = 0L
    private var bgBlur = false
    private var bgDim = 30

    /** Takliflarni kechiktirib hisoblash (init'dan oldin e'lon qilinishi shart) */
    private val suggestTask = Runnable { updateSuggestionsNow() }

    private var panel = Panel.KEYS
    private var kind = LayoutKind.LETTERS
    private var fieldKind = LayoutKind.LETTERS
    private var lang: Lang = prefs.currentLang
    private var variant = FieldVariant.NORMAL
    private var editorInfo: EditorInfo? = null

    private var shiftState = 0
    private var lastShiftTap = 0L
    private var lastSpaceTime = 0L
    private var autoSpaced = false
    private var lastOwnEdit = 0L

    private var suggestionsAllowed = true
    private var learningAllowed = true
    private var autoCapAllowed = true

    private var toolbarH = 0
    private var keysH = 0
    /** Tizim panellari uchun joy: [chap, o'ng, past] — yonboshda navigatsiya paneli/kamera yon tomonda bo'ladi */
    private var sysInsets: IntArray = (lastInsets[currentOrientation()] ?: IntArray(3)).copyOf()
    private var appliedThemeKey: String? = null

    // suyuq orqa fon: bosilgan joyda tarqaladigan yorug'lik + sekin suzuvchi dog'lar
    private class Glow(val x: Float, val y: Float, val start: Long, val color: Int)

    private val glows = ArrayList<Glow>()
    private var glowColor = 0
    private var phase = 0.15f
    private var lastBgFrame = 0L
    private var lastTouchTime = 0L

    init {
        clipChildren = false
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val match = LinearLayout.LayoutParams.MATCH_PARENT
        content.addView(toolbar, LinearLayout.LayoutParams(match, dp(46f).toInt()))
        content.addView(searchView, LinearLayout.LayoutParams(match, wrap))
        content.addView(translateView, LinearLayout.LayoutParams(match, wrap))
        content.addView(clipEditView, LinearLayout.LayoutParams(match, wrap))
        content.addView(keyboard, LinearLayout.LayoutParams(match, wrap))
        content.addView(emojiPanel, LinearLayout.LayoutParams(match, wrap))
        content.addView(clipPanel, LinearLayout.LayoutParams(match, wrap))
        content.addView(menuPanel, LinearLayout.LayoutParams(match, wrap))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        // Android 15 (edge-to-edge): tizimning pastki tugmalari (⌄ yopish, klaviatura almashtirish)
        // klaviatura ustiga tushmasligi uchun navigatsiya paneli balandligicha joy qoldiramiz.
        setOnApplyWindowInsetsListener { _, insets ->
            updateInsets(insetsOf(insets))
            insets
        }
        applySizes()
        applyTheme()
        rebuildLayout()
        showPanel(Panel.KEYS)
    }

    // ================= tashqi chaqiruvlar (service) =================

    fun onStartInput(info: EditorInfo, restarting: Boolean) {
        if (panel == Panel.TRANSLATE) endTranslation()
        beforeCache = null
        hasSelection = info.initialSelStart != info.initialSelEnd
        cursorPos = if (!hasSelection) info.initialSelEnd else -1
        editorInfo = info
        lang = prefs.currentLang
        ime.suggest.prepare(lang)
        ime.checkResets()
        EmojiData.reloadIfFontChanged(ime)
        applySizes()
        applyTheme()

        suggestionsAllowed = prefs.suggestions
        learningAllowed = prefs.learnWords
        autoCapAllowed = prefs.autoCap
        variant = FieldVariant.NORMAL
        val type = info.inputType
        when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> {
                fieldKind = LayoutKind.NUMPAD
                suggestionsAllowed = false
                learningAllowed = false
                autoCapAllowed = false
            }
            InputType.TYPE_CLASS_TEXT -> {
                fieldKind = LayoutKind.LETTERS
                when (type and InputType.TYPE_MASK_VARIATION) {
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> {
                        variant = FieldVariant.EMAIL
                        suggestionsAllowed = false; learningAllowed = false; autoCapAllowed = false
                    }
                    InputType.TYPE_TEXT_VARIATION_URI -> {
                        variant = FieldVariant.URL
                        suggestionsAllowed = false; learningAllowed = false; autoCapAllowed = false
                    }
                    InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> {
                        variant = FieldVariant.PASSWORD
                        suggestionsAllowed = false; learningAllowed = false; autoCapAllowed = false
                    }
                }
                if (type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) suggestionsAllowed = false
            }
            else -> {
                fieldKind = LayoutKind.LETTERS
                suggestionsAllowed = false
                learningAllowed = false
            }
        }
        if (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            (type and InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_PASSWORD
        ) learningAllowed = false

        kind = fieldKind
        shiftState = 0
        autoSpaced = false
        lastSpaceTime = 0L
        rebuildLayout()
        showPanel(Panel.KEYS)
        updateAutoShift()
        updateSuggestions()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Birinchi o'lchashdan oldin insetni sinxron olamiz — keyin balandlik sakramasin
        val wi = rootWindowInsets
        if (wi != null) updateInsets(insetsOf(wi))
        requestApplyInsets()
    }

    @Suppress("DEPRECATION")
    private fun insetsOf(insets: WindowInsets): IntArray {
        return if (Build.VERSION.SDK_INT >= 30) {
            val nb = insets.getInsets(WindowInsets.Type.navigationBars())
            val dc = insets.getInsets(WindowInsets.Type.displayCutout())
            intArrayOf(maxOf(nb.left, dc.left), maxOf(nb.right, dc.right), nb.bottom)
        } else {
            intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
    }

    private fun updateInsets(v: IntArray) {
        lastInsets[currentOrientation()] = v.copyOf()
        if (!v.contentEquals(sysInsets)) {
            sysInsets = v
            applyBottomPadding()
        }
    }

    private fun currentOrientation(): Int = resources.configuration.orientation

    private fun isLandscape(): Boolean = currentOrientation() == Configuration.ORIENTATION_LANDSCAPE

    companion object {
        /** Har bir holat (tik/yonbosh) uchun oxirgi ma'lum insetlar — qayta ochilganda sakrash bo'lmasin */
        private val lastInsets = HashMap<Int, IntArray>()
        private const val SUGGEST_DELAY_MS = 40L
        private const val CACHE_LEN = 96
        private const val TRANSLATE_DELAY_MS = 450L
    }

    private fun applyBottomPadding() {
        val extra = dp(prefs.bottomOffset.coerceIn(0, 60).toFloat() * (if (isLandscape()) 0.5f else 1f)).toInt()
        content.setPadding(sysInsets[0], 0, sysInsets[1], sysInsets[2] + extra)
    }

    fun onFinishInput() {
        keyboard.cancelAll()
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
        if (panel == Panel.TRANSLATE) {
            endTranslation()
            showPanel(Panel.KEYS)
        }
    }

    fun onSelectionUpdate(selStart: Int, selEnd: Int) {
        hasSelection = selStart != selEnd
        val recent = SystemClock.uptimeMillis() - lastOwnEdit <= 300L
        // Kursor biz kutgan joydami? (ilova matnni o'zi o'zgartirgan bo'lsa — nusxani tashlaymiz)
        val consistent = cursorPos >= 0 && !hasSelection &&
            (selEnd == cursorPos || (recent && selEnd in 0 until cursorPos))
        if (!consistent) {
            beforeCache = null
            cursorPos = if (selStart == selEnd) selEnd else -1
        }
        val external = !recent || !consistent
        if (external) {
            autoSpaced = false
            updateAutoShift()
            updateSuggestions()
        }
    }

    fun refreshSuggestions() = updateSuggestions()

    // ================= ko'rinish =================

    private fun isDark(): Boolean = when (prefs.theme) {
        1 -> false
        2 -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Mavzu faqat o'zgarganda qo'llanadi. Oyna sozlamalarini (fon, navigatsiya paneli) har ochilishda
     * qayta o'rnatish klaviatura chiqish animatsiyasini buzib, oynani "kesilgan" holda qotirib qo'yardi.
     */
    private fun applyTheme(force: Boolean = false) {
        val dark = isDark()
        bgStamp = if (KeyboardBackground.exists(ime)) prefs.bgStamp else 0L
        bgBlur = prefs.bgBlur
        bgDim = prefs.bgDim
        val key = "$dark|${prefs.blur}|$bgStamp|$bgBlur|$bgDim"
        if (!force && key == appliedThemeKey) return
        appliedThemeKey = key
        glass = GlassTheme(dark, density, photo = bgStamp != 0L)
        blurActive = ime.applyWindowStyle(glass, prefs.blur)
        invalidateAll()
    }

    private fun invalidateAll() {
        invalidate()
        toolbar.invalidate()
        keyboard.invalidate()
        emojiPanel.invalidate()
        searchView.invalidate()
        clipPanel.invalidate()
        menuPanel.invalidate()
        translateView.invalidate()
    }

    private fun applySizes() {
        val scale = prefs.heightPercent.coerceIn(70, 140) / 100f
        val rows = if (prefs.numberRow) 5 else 4
        val land = isLandscape()
        // yonboshda ekran past — tugmalar pastroq bo'ladi (Gboard kabi), aks holda klaviatura ekranni to'sib qo'yardi
        val rowH = dp(if (land) 40f else 54f) * scale
        val newToolbarH = dp(if (land) 40f else 46f).toInt()
        if (newToolbarH != toolbarH) {
            toolbarH = newToolbarH
            val lp = toolbar.layoutParams
            if (lp != null) {
                lp.height = toolbarH
                toolbar.layoutParams = lp
            }
            keysH = 0
        }
        val newKeysH = (rowH * rows + dp(8f)).toInt()
        keyboard.showPreviews = prefs.keyPopup
        applyBottomPadding()
        // faqat o'lcham haqiqatan o'zgarganda qayta joylashtiramiz
        if (newKeysH != keysH || keyboard.preferredHeight != newKeysH) {
            keysH = newKeysH
            keyboard.preferredHeight = keysH
            emojiPanel.preferredHeight = toolbarH + keysH
            clipPanel.preferredHeight = keysH
            menuPanel.preferredHeight = keysH
            translateView.pickAreaHeight = keysH
            keyboard.requestLayout()
            emojiPanel.requestLayout()
            clipPanel.requestLayout()
            menuPanel.requestLayout()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val liquid = prefs.liquidEffects
        var animate = false
        // orqa fon dog'lari endi qimirlamaydi: doimiy qayta chizish klaviaturani sekinlashtirardi
        lastBgFrame = 0L
        glass.drawBackground(canvas, width, height, blurActive, phase)
        if (bgStamp != 0L) {
            val bmp = KeyboardBackground.cachedOrLoad(ime, bgStamp, bgBlur) { invalidate() }
            if (bmp != null) KeyboardBackground.draw(canvas, bmp, width, height, glass.dark, bgDim)
        }
        if (liquid && glows.isNotEmpty()) {
            val it = glows.iterator()
            while (it.hasNext()) {
                val gl = it.next()
                val t = (now - gl.start) / 750f
                if (t >= 1f) {
                    it.remove()
                    continue
                }
                val r = dp(44f) + dp(110f) * (1f - (1f - t) * (1f - t))
                glass.drawGlow(canvas, gl.x, gl.y, r, gl.color, (1f - t) * (1f - t) * (1f - t * 0.3f))
            }
            if (glows.isNotEmpty()) animate = true
        }
        super.dispatchDraw(canvas)
        // yorug'lik shisha orqali o'tganday — tugmalar ustida ham yengil rangli nur
        if (liquid && glows.isNotEmpty()) {
            for (gl in glows) {
                val t = ((now - gl.start) / 750f).coerceIn(0f, 1f)
                val r = dp(30f) + dp(70f) * (1f - (1f - t) * (1f - t))
                glass.drawGlow(canvas, gl.x, gl.y, r, gl.color, (1f - t) * (1f - t) * 0.42f)
            }
        }
        if (keyboard.visibility == View.VISIBLE) {
            canvas.save()
            canvas.translate((content.left + keyboard.left).toFloat(), (content.top + keyboard.top).toFloat())
            keyboard.drawOverlay(canvas)
            canvas.restore()
        }
        if (animate) postInvalidateOnAnimation()
    }

    private fun showPanel(p: Panel) {
        val prev = panel
        panel = p
        toolbar.mode = when (p) {
            Panel.CLIPBOARD -> ToolbarView.Mode.CLIPBOARD
            Panel.MENU -> ToolbarView.Mode.MENU
            Panel.VOICE -> ToolbarView.Mode.VOICE
            else -> ToolbarView.Mode.NORMAL
        }
        if (prev == Panel.VOICE && p != Panel.VOICE) endVoice()
        if (prev == Panel.TRANSLATE && p != Panel.TRANSLATE) {
            endTranslation()
            translateView.closePicker()
        }
        toolbar.visibility = if (p == Panel.KEYS || p == Panel.CLIPBOARD || p == Panel.MENU || p == Panel.VOICE) View.VISIBLE else View.GONE
        clipEditView.visibility = if (p == Panel.CLIP_EDIT) View.VISIBLE else View.GONE
        searchView.visibility = if (p == Panel.EMOJI_SEARCH) View.VISIBLE else View.GONE
        translateView.visibility = if (p == Panel.TRANSLATE) View.VISIBLE else View.GONE
        keyboard.visibility = if (p == Panel.KEYS || p == Panel.EMOJI_SEARCH || p == Panel.TRANSLATE ||
            p == Panel.CLIP_EDIT || p == Panel.VOICE) View.VISIBLE else View.GONE
        emojiPanel.visibility = if (p == Panel.EMOJI) View.VISIBLE else View.GONE
        clipPanel.visibility = if (p == Panel.CLIPBOARD) View.VISIBLE else View.GONE
        menuPanel.visibility = if (p == Panel.MENU) View.VISIBLE else View.GONE
        keyboard.cancelAll()
        if (p != Panel.KEYS) removeCallbacks(suggestTask)
        when (p) {
            Panel.EMOJI -> {
                emojiPanel.rebuild()
                if (!EmojiData.ready) EmojiData.load(ime) { if (panel == Panel.EMOJI) emojiPanel.rebuild() }
            }
            Panel.EMOJI_SEARCH -> {
                if (!EmojiData.ready) EmojiData.load(ime) { if (panel == Panel.EMOJI_SEARCH) searchView.refresh() }
                searchView.reset()
                kind = LayoutKind.LETTERS
                shiftState = 0
                rebuildLayout()
                keyboard.enterAction = EnterAction.SEARCH
            }
            Panel.KEYS -> {
                if (prev == Panel.EMOJI_SEARCH || prev == Panel.EMOJI) {
                    if (kind != fieldKind) {
                        kind = fieldKind
                        rebuildLayout()
                    }
                }
                keyboard.enterAction = enterActionFor(editorInfo)
                updateAutoShift()
                updateSuggestions()
            }
            Panel.CLIPBOARD -> clipPanel.refresh()
            Panel.CLIP_EDIT -> {
                if (kind.isPad) kind = LayoutKind.LETTERS
                shiftState = 0
                rebuildLayout()
                keyboard.enterAction = EnterAction.NEWLINE
            }
            Panel.VOICE -> toolbar.setSuggestions(null, emptyList())
            Panel.TRANSLATE -> {
                translateView.setText("")
                translateView.status = null
                translateView.busy = false
                if (kind != LayoutKind.LETTERS && kind != LayoutKind.SYMBOLS && kind != LayoutKind.SYMBOLS2) kind = LayoutKind.LETTERS
                shiftState = 1
                rebuildLayout()
                keyboard.enterAction = EnterAction.DONE
            }
            Panel.MENU -> {
                toolbar.setSuggestions(null, emptyList())
                menuPanel.rebuild()
            }
        }
        invalidate()
    }

    private fun rebuildLayout() {
        val opts = LayoutOptions(
            numberRow = prefs.numberRow && kind == LayoutKind.LETTERS,
            showGlobe = prefs.languages.size > 1,
            variant = variant,
            officialApostrophe = prefs.apostropheStyle == 0,
        )
        keyboard.layout = Layouts.build(kind, lang, opts)
        keyboard.spaceLabel = if (kind == LayoutKind.LETTERS) lang.label else ""
        keyboard.shiftState = shiftState
        if (panel != Panel.EMOJI_SEARCH && panel != Panel.TRANSLATE && panel != Panel.CLIP_EDIT) keyboard.enterAction = enterActionFor(editorInfo)
        toolbar.invalidate()
    }

    private fun setKind(k: LayoutKind) {
        kind = k
        if (k != LayoutKind.LETTERS) shiftState = 0
        rebuildLayout()
        if (k == LayoutKind.LETTERS) updateAutoShift()
    }

    private fun enterActionFor(info: EditorInfo?): EnterAction {
        if (info == null) return EnterAction.NEWLINE
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EnterAction.NEWLINE
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> EnterAction.SEARCH
            EditorInfo.IME_ACTION_SEND -> EnterAction.SEND
            EditorInfo.IME_ACTION_GO -> EnterAction.GO
            EditorInfo.IME_ACTION_NEXT -> EnterAction.NEXT
            EditorInfo.IME_ACTION_DONE -> EnterAction.DONE
            EditorInfo.IME_ACTION_PREVIOUS -> EnterAction.PREVIOUS
            else -> EnterAction.NEWLINE
        }
    }

    // ================= KeyboardView.Host =================

    override fun onKeyFeedback(key: Key) = ime.feedback.key(key.type)

    override val liquidEffects: Boolean get() = prefs.liquidEffects

    override fun onTouchGlow(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        lastTouchTime = now
        glows.add(Glow(x + content.left + keyboard.left, y + content.top + keyboard.top, now, glowColor))
        glowColor = (glowColor + 1) % 3
        if (glows.size > 8) glows.removeAt(0)
        invalidate()
    }

    override fun languageItems(): List<String> {
        val langs = prefs.languages
        return if (langs.size > 1) langs.map { it.label } else emptyList()
    }

    override fun currentLanguageIndex(): Int = prefs.languages.indexOf(lang).coerceAtLeast(0)

    override fun onLanguagePicked(index: Int) {
        val langs = prefs.languages
        if (index in langs.indices) {
            setLanguage(langs[index])
        } else {
            ime.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
    }

    override fun requestOverlayRedraw() = invalidate()

    override fun overlaySpaceAbove(): Float = (content.top + keyboard.top).toFloat()

    override fun onChar(text: String, key: Key) {
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
        if (panel == Panel.CLIP_EDIT) {
            clipEditView.setText(clipEditView.text + text)
            if (shiftState == 1) {
                shiftState = 0
                keyboard.shiftState = 0
            }
            return
        }
        if (panel == Panel.EMOJI_SEARCH) {
            searchView.setQuery(searchView.query + text.lowercase())
            return
        }
        if (panel == Panel.TRANSLATE) {
            setTranslateText(translateView.text + text)
            if (shiftState == 1) {
                shiftState = 0
                keyboard.shiftState = 0
            }
            return
        }
        val ic = ic() ?: return
        markEdit()
        val single = text.length == 1
        if (single && text[0] in ".,!?;:" && autoSpaced) {
            if (textBefore(ic).endsWith(" ")) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(1, 0)
                ic.commitText("$text ", 1)
                ic.endBatchEdit()
                cDelete(1)
                cCommit("$text ")
                autoSpaced = true
                afterSeparator()
                return
            }
        }
        val separator = single && !text[0].isLetterOrDigit() && !isApostrophe(text[0])
        if (separator) learnPreviousWord(ic)
        ic.commitText(text, 1)
        cCommit(text)
        autoSpaced = false
        if (separator) {
            afterSeparator()
        } else {
            if (shiftState == 1) {
                shiftState = 0
                keyboard.shiftState = 0
            }
            updateSuggestions()
        }
    }

    override fun onFunctionKey(key: Key) {
        if (panel == Panel.VOICE && key.type != KeyType.SHIFT) showPanel(Panel.KEYS)
        if (panel == Panel.CLIP_EDIT) {
            when (key.type) {
                KeyType.SPACE -> {
                    clipEditView.setText(clipEditView.text + " "); return
                }
                KeyType.ENTER -> {
                    clipEditView.setText(clipEditView.text + "\n"); return
                }
                KeyType.EMOJI, KeyType.GLOBE -> return
                else -> {}
            }
        }
        when (key.type) {
            KeyType.SHIFT -> handleShift()
            KeyType.SPACE -> handleSpace()
            KeyType.ENTER -> handleEnter()
            KeyType.SYMBOLS -> setKind(LayoutKind.SYMBOLS)
            KeyType.SYMBOLS2 -> setKind(LayoutKind.SYMBOLS2)
            KeyType.NUMBERS -> setKind(LayoutKind.NUMBERS)
            KeyType.LETTERS -> setKind(LayoutKind.LETTERS)
            KeyType.EMOJI -> showPanel(Panel.EMOJI)
            KeyType.GLOBE -> nextLanguage()
            else -> {}
        }
    }

    override fun onBackspace(repeat: Boolean) {
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
        if (panel == Panel.CLIP_EDIT) {
            val t = clipEditView.text
            if (t.isNotEmpty()) clipEditView.setText(t.substring(0, t.length - lastGraphemeLength(t)))
            return
        }
        if (panel == Panel.EMOJI_SEARCH) {
            val q = searchView.query
            if (q.isNotEmpty()) searchView.setQuery(q.substring(0, q.offsetByCodePoints(q.length, -1)))
            return
        }
        if (panel == Panel.TRANSLATE) {
            val t = translateView.text
            if (t.isNotEmpty()) setTranslateText(t.substring(0, t.length - lastGraphemeLength(t)))
            else deleteBackward()
            return
        }
        deleteBackward()
    }

    override fun onCursorMove(dir: Int) {
        if (panel == Panel.EMOJI_SEARCH || panel == Panel.TRANSLATE) return
        markEdit()
        autoSpaced = false
        ime.sendDownUpKeyEvents(if (dir < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        cReset()
        updateSuggestions()
    }

    override fun onKeyLongPress(key: Key) {
        if (key.type == KeyType.EMOJI) {
            // stiker (emoji) tugmasini bosib turish — sozlamalar menyusi
            showPanel(Panel.MENU)
            return
        }
        val imm = ime.getSystemService(InputMethodManager::class.java)
        imm?.showInputMethodPicker()
    }

    // ================= matn amallari =================

    private fun ic(): InputConnection? = ime.currentInputConnection

    // ---- kursordan oldingi matn nusxasi ----
    // Ilovadan matnni so'rash (getTextBeforeCursor) — sinxron chaqiruv: ilova band bo'lsa yozish sekinlashadi.
    // Shuning uchun o'zimiz kiritgan/o'chirganimizni shu yerda hisoblab boramiz, ilovadan faqat kerak bo'lganda so'raymiz.
    private var beforeCache: String? = null
    private var hasSelection = false
    /** Biz kutayotgan kursor joyi (-1 — noma'lum) */
    private var cursorPos = -1

    private fun textBefore(ic: InputConnection): String {
        beforeCache?.let { return it }
        val t = try {
            ic.getTextBeforeCursor(CACHE_LEN, 0)?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }
        beforeCache = t
        return t
    }

    private fun cCommit(text: String) {
        beforeCache = beforeCache?.let { (it + text).takeLast(CACHE_LEN) }
        if (cursorPos >= 0) cursorPos += text.length
    }

    private fun cDelete(n: Int) {
        val b = beforeCache
        if (b != null) {
            // nusxa kesilgan bo'lsa (uzun matn) va juda qisqarib qolsa — keyingi safar qayta so'raymiz
            beforeCache = if (b.length >= CACHE_LEN && b.length - n < 48) null else b.dropLast(n.coerceAtMost(b.length))
        }
        if (cursorPos >= 0) cursorPos = (cursorPos - n).coerceAtLeast(0)
    }

    private fun cReset() {
        beforeCache = null
        cursorPos = -1
    }

    /** Gap boshimi (avtomatik bosh harf) — ilovaga murojaatsiz. null — aniqlab bo'lmadi. */
    private fun localCaps(inputType: Int, b: String): Boolean? {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        if (inputType and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0) return null
        if (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES == 0) return false
        var i = b.length
        while (i > 0 && (b[i - 1] == ' ' || b[i - 1] == '\u00A0')) i--
        if (i == 0) return if (b.length < CACHE_LEN) true else null
        if (b[i - 1] == '\n') return true
        if (i == b.length) return false
        while (i > 0 && b[i - 1] in "\"')]”’»") i--
        return i > 0 && b[i - 1] in ".!?…"
    }

    private fun markEdit() {
        lastOwnEdit = SystemClock.uptimeMillis()
    }

    private fun isApostrophe(c: Char) = c == '\'' || c == 'ʻ' || c == 'ʼ' || c == '’' || c == '‘' || c == '`'

    private fun isWordChar(c: Char) = c.isLetter() || isApostrophe(c)

    private fun currentWord(before: CharSequence?): String {
        if (before.isNullOrEmpty()) return ""
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        var w = before.subSequence(i, before.length).toString()
        while (w.isNotEmpty() && isApostrophe(w[0])) w = w.substring(1)
        return w
    }

    private fun learnPreviousWord(ic: InputConnection) {
        if (!learningAllowed) return
        val w = currentWord(textBefore(ic))
        if (w.length >= 2) ime.suggest.learn(lang, w)
    }

    private fun afterSeparator() {
        updateAutoShift()
        updateSuggestions()
    }

    private fun handleShift() {
        if (kind != LayoutKind.LETTERS) return
        val now = SystemClock.uptimeMillis()
        shiftState = when {
            shiftState != 2 && now - lastShiftTap < 400L -> 2   // ikki marta tez bosish = CAPS
            shiftState == 0 -> 1
            else -> 0
        }
        lastShiftTap = if (shiftState == 2) 0L else now
        keyboard.shiftState = shiftState
    }

    private fun handleSpace() {
        if (panel == Panel.EMOJI_SEARCH) {
            searchView.setQuery(searchView.query + " ")
            return
        }
        if (panel == Panel.TRANSLATE) {
            if (translateView.text.isNotEmpty()) setTranslateText(translateView.text + " ")
            return
        }
        val ic = ic() ?: return
        markEdit()
        val now = SystemClock.uptimeMillis()
        learnPreviousWord(ic)
        if (prefs.doubleSpacePeriod && variant == FieldVariant.NORMAL && now - lastSpaceTime < 1000L) {
            val before = textBefore(ic).takeLast(2)
            if (before.length == 2 && before[1] == ' ' && (before[0].isLetterOrDigit() || before[0] in "\"')»”")) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                ic.endBatchEdit()
                cDelete(1)
                cCommit(". ")
                lastSpaceTime = 0L
                autoSpaced = false
                afterSeparator()
                return
            }
        }
        ic.commitText(" ", 1)
        cCommit(" ")
        lastSpaceTime = now
        autoSpaced = false
        afterSeparator()
    }

    private fun handleEnter() {
        if (panel == Panel.EMOJI_SEARCH) {
            showPanel(Panel.EMOJI)
            return
        }
        if (panel == Panel.TRANSLATE) {
            // tarjimani maydonda qoldirib, keyingi gapga tayyorlanamiz
            finishTranslatedText(addSpace = true)
            return
        }
        val ic = ic() ?: return
        markEdit()
        learnPreviousWord(ic)
        autoSpaced = false
        val ei = editorInfo
        val action = (ei?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnterAction = ei == null || (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
            cReset()
        } else {
            ime.sendKeyChar('\n')
            cCommit("\n")
        }
        afterSeparator()
    }

    private fun deleteBackward() {
        val ic = ic() ?: return
        markEdit()
        autoSpaced = false
        lastSpaceTime = 0L
        val sel = if (hasSelection) ic.getSelectedText(0) else null
        if (!sel.isNullOrEmpty()) {
            ic.commitText("", 1)
            cReset()
        } else {
            val before = textBefore(ic)
            if (before.isEmpty()) {
                ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                cReset()
            } else {
                val n = lastGraphemeLength(before)
                ic.deleteSurroundingText(n, 0)
                cDelete(n)
            }
        }
        updateAutoShift()
        updateSuggestions()
    }

    private fun lastGraphemeLength(s: String): Int {
        if (s.isEmpty()) return 0
        return try {
            val bi = BreakIterator.getCharacterInstance()
            bi.setText(s)
            val end = s.length
            val prev = bi.preceding(end)
            if (prev == BreakIterator.DONE || prev < 0) 1 else end - prev
        } catch (_: Exception) {
            if (s.length >= 2 && Character.isLowSurrogate(s[s.length - 1])) 2 else 1
        }
    }

    private fun updateAutoShift() {
        if (kind != LayoutKind.LETTERS || shiftState == 2 || panel == Panel.EMOJI_SEARCH || panel == Panel.TRANSLATE) return
        val ei = editorInfo
        val ic = ic()
        val caps = if (autoCapAllowed && ei != null && ic != null) {
            val b = beforeCache
            (if (b != null) localCaps(ei.inputType, b) else null) ?: (ic.getCursorCapsMode(ei.inputType) != 0)
        } else false
        shiftState = if (caps) 1 else 0
        keyboard.shiftState = shiftState
    }

    /**
     * Takliflar har harfda emas, yozish to'xtaganda hisoblanadi: tez yozishda har bosishdagi
     * qo'shimcha ishni (ilova bilan IPC + lug'at qidiruvi) tejaydi.
     */
    private fun updateSuggestions() {
        removeCallbacks(suggestTask)
        if (panel != Panel.KEYS) return
        postDelayed(suggestTask, SUGGEST_DELAY_MS)
    }

    private fun updateSuggestionsNow() {
        if (panel != Panel.KEYS) return
        if (!suggestionsAllowed || kind.isPad) {
            toolbar.setSuggestions(null, emptyList())
            return
        }
        val ic = ic()
        if (ic == null) {
            toolbar.setSuggestions(null, emptyList())
            return
        }
        val word = currentWord(textBefore(ic))
        if (word.isEmpty()) {
            toolbar.setSuggestions(null, emptyList())
            return
        }
        val list = ime.suggest.suggest(lang, word, prefs.apostropheStyle == 0)
        toolbar.setSuggestions(word, list)
    }

    private fun nextLanguage() {
        val langs = prefs.languages
        if (langs.size < 2) return
        val idx = langs.indexOf(lang)
        setLanguage(langs[(idx + 1) % langs.size])
    }

    private fun setLanguage(l: Lang) {
        lang = l
        prefs.currentLang = lang
        ime.suggest.prepare(lang)
        if (kind != LayoutKind.LETTERS) kind = LayoutKind.LETTERS
        rebuildLayout()
        updateAutoShift()
        updateSuggestions()
    }

    // ================= ToolbarView.Host =================

    override val themeMode: Int get() = prefs.theme

    override val langShort: String
        get() = if (prefs.languages.size > 1) lang.short else ""

    override val recentClip: String?
        get() = if (variant == FieldVariant.PASSWORD || editorInfo == null) null else ime.recentClip()

    override val voiceStatus: String get() = voiceStatusText
    override val voiceLevel: Float get() = voiceLevelValue

    /** Boshqa ilovada nusxa olindi — taklif qatorida ko'rsatamiz */
    fun onClipboardChanged() {
        toolbar.invalidate()
        if (panel == Panel.CLIPBOARD) clipPanel.refresh()
    }

    override val translateAvailable: Boolean
        get() = variant != FieldVariant.PASSWORD && fieldKind != LayoutKind.NUMPAD && editorInfo != null

    override fun onToolbarAction(action: Int) {
        ime.feedback.key(KeyType.CHAR)
        when (action) {
            ToolbarView.ACTION_SETTINGS -> {
                val i = Intent(ime, SettingsActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                try {
                    ime.startActivity(i)
                } catch (_: Exception) {
                }
            }
            ToolbarView.ACTION_CLIPBOARD -> showPanel(Panel.CLIPBOARD)
            ToolbarView.ACTION_MENU -> showPanel(Panel.MENU)
            ToolbarView.ACTION_THEME -> {
                prefs.theme = (prefs.theme + 1) % 3
                applyTheme(force = true)
                if (panel == Panel.MENU) menuPanel.rebuild()
            }
            ToolbarView.ACTION_HIDE -> ime.requestHideSelf(0)
            ToolbarView.ACTION_BACK -> showPanel(Panel.KEYS)
            ToolbarView.ACTION_LANG -> nextLanguage()
            ToolbarView.ACTION_TRANSLATE -> showPanel(Panel.TRANSLATE)
            ToolbarView.ACTION_VOICE -> startVoice()
            ToolbarView.ACTION_VOICE_STOP -> showPanel(Panel.KEYS)
            ToolbarView.ACTION_PASTE_CLIP -> {
                val t = ime.recentClip()
                ime.dismissRecentClip()
                val ic = ic()
                if (t != null && ic != null) {
                    markEdit()
                    ic.commitText(t, 1)
                    cCommit(t)
                    autoSpaced = false
                    afterSeparator()
                }
                toolbar.invalidate()
            }
            ToolbarView.ACTION_DISMISS_CLIP -> {
                ime.dismissRecentClip()
                toolbar.invalidate()
            }
            ToolbarView.ACTION_CLEAR_CLIPS -> {
                ime.clearClips()
                clipPanel.refresh()
            }
        }
    }

    // ================= ☰ menyu (MenuPanelView.Host) =================

    override fun onMenuChanged(what: String) {
        when (what) {
            "theme" -> applyTheme(force = true)
            "size" -> {
                applySizes()
                rebuildLayout()
            }
            "popup" -> keyboard.showPreviews = prefs.keyPopup
            "layout" -> rebuildLayout()
            "lang" -> {
                val langs = prefs.languages
                if (lang !in langs) setLanguage(langs.first()) else rebuildLayout()
            }
            "emoji" -> {
                EmojiData.reloadIfFontChanged(ime)
                emojiPanel.invalidate()
            }
            "suggest" -> {
                if (!prefs.suggestions) suggestionsAllowed = false
                if (!prefs.learnWords) learningAllowed = false
            }
            "typing" -> if (!prefs.autoCap) autoCapAllowed = false
            "vibrate", "sound" -> {
                ime.feedback.reload()
                ime.feedback.key(KeyType.CHAR) // sinab ko'rish uchun
            }
            "background" -> applyTheme(force = true)
        }
        toolbar.invalidate()
    }

    override fun onMenuFeedback() = ime.feedback.key(KeyType.CHAR)

    override fun onOpenApp() {
        val i = Intent(ime, SettingsActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            ime.startActivity(i)
        } catch (_: Exception) {
        }
    }

    override fun onSuggestionPicked(text: String, isTyped: Boolean) {
        val ic = ic() ?: return
        ime.feedback.key(KeyType.CHAR)
        markEdit()
        if (isTyped) {
            if (learningAllowed) ime.suggest.learn(lang, text)
            ic.commitText(" ", 1)
            cCommit(" ")
        } else {
            val word = currentWord(textBefore(ic))
            ic.beginBatchEdit()
            if (word.isNotEmpty()) ic.deleteSurroundingText(word.length, 0)
            ic.commitText("$text ", 1)
            ic.endBatchEdit()
            cDelete(word.length)
            cCommit("$text ")
            if (learningAllowed) ime.suggest.learn(lang, text)
        }
        autoSpaced = true
        lastSpaceTime = 0L
        afterSeparator()
    }

    // ================= Tarjimon =================

    private fun setTranslateText(t: String) {
        finishAfterTranslate = false
        translateView.setText(t)
        removeCallbacks(translateTask)
        translateSeq++
        if (t.isBlank()) {
            translateView.busy = false
            translateView.status = null
            // matn o'chirildi — maydondagi tarjimani ham olib tashlaymiz
            if (translateComposing) {
                ic()?.let {
                    markEdit()
                    it.setComposingText("", 1)
                    it.finishComposingText()
                    cReset()
                }
                translateComposing = false
            }
            shiftState = 1
            keyboard.shiftState = 1
            return
        }
        postDelayed(translateTask, TRANSLATE_DELAY_MS)
    }

    private fun requestTranslation() {
        val text = translateView.text
        if (text.isBlank() || panel != Panel.TRANSLATE) return
        val seq = translateSeq
        translateView.busy = true
        Translator.translate(text.trim(), prefs.translateFrom, prefs.translateTo) { result, error ->
            if (seq != translateSeq || panel != Panel.TRANSLATE) return@translate
            translateView.busy = false
            if (result == null) {
                translateView.status = error
                return@translate
            }
            translateView.status = null
            val ic = ic() ?: return@translate
            markEdit()
            // composing matn: har safar yangi tarjima avvalgisining o'rnini egallaydi
            ic.setComposingText(result, 1)
            cReset()
            translateComposing = true
            if (finishAfterTranslate) {
                finishAfterTranslate = false
                finishTranslatedText(addSpace = true)
            }
        }
    }

    /** Tarjimani maydonda qoldiradi va yozish qutisini tozalaydi. */
    private fun finishTranslatedText(addSpace: Boolean) {
        removeCallbacks(translateTask)
        val pending = translateView.text.isNotBlank() && !translateComposing
        if (pending) {
            // tarjima hali kelmagan — kelgach yakunlaymiz
            finishAfterTranslate = true
            requestTranslation()
            return
        }
        val ic = ic()
        if (translateComposing && ic != null) {
            markEdit()
            ic.finishComposingText()
            if (addSpace) ic.commitText(" ", 1)
            cReset()
        }
        translateComposing = false
        translateSeq++
        translateView.setText("")
        translateView.busy = false
        shiftState = 1
        keyboard.shiftState = 1
    }

    private fun endTranslation() {
        finishAfterTranslate = false
        removeCallbacks(translateTask)
        translateSeq++
        if (translateComposing) {
            try {
                ic()?.finishComposingText()
            } catch (_: Exception) {
            }
        }
        translateComposing = false
        translateView.setText("")
        translateView.busy = false
    }

    override fun onTranslateClose() = showPanel(Panel.KEYS)

    override fun onTranslateLangChanged() {
        translateView.invalidate()
        if (translateView.text.isNotBlank()) {
            removeCallbacks(translateTask)
            translateSeq++
            postDelayed(translateTask, 50L)
        }
    }

    override fun onTranslatePicking(picking: Boolean) {
        keyboard.visibility = if (picking) View.GONE else View.VISIBLE
    }

    override fun onTranslateClear() = setTranslateText("")

    override fun onTranslateFeedback() = ime.feedback.key(KeyType.CHAR)

    // ================= Emoji =================

    override fun onEmoji(emoji: String) {
        val ic = ic() ?: return
        markEdit()
        ic.commitText(emoji, 1)
        cCommit(emoji)
        autoSpaced = false
        val recents = ArrayList<String>()
        recents.add(emoji)
        for (r in prefs.recentEmoji) if (r != emoji && recents.size < 36) recents.add(r)
        prefs.recentEmoji = recents
    }

    override fun onEmojiBackspace(repeat: Boolean) = deleteBackward()

    override fun onEmojiAbc() = showPanel(Panel.KEYS)

    override fun onEmojiSearch() = showPanel(Panel.EMOJI_SEARCH)

    override fun onEmojiSearchClose() = showPanel(Panel.EMOJI)

    override fun onEmojiFeedback() = ime.feedback.key(KeyType.CHAR)

    override fun abcLabel(): String = lang.lettersLabel

    // ================= Bufer =================

    override fun clipEntries(): List<MrosKeyboardService.Clip> = ime.clipEntries()

    override fun onClipPin(text: String, pin: Boolean) = ime.pinClip(text, pin)

    override fun onClipEdit(text: String) {
        clipEditView.start(text)
        showPanel(Panel.CLIP_EDIT)
    }

    override fun onClipEditCancel() = showPanel(Panel.CLIPBOARD)

    override fun onClipEditSave(original: String, edited: String) {
        ime.replaceClip(original, edited)
        showPanel(Panel.CLIPBOARD)
    }

    override fun onClipPaste(text: String) {
        val ic = ic() ?: return
        markEdit()
        ic.commitText(text, 1)
        cCommit(text)
        showPanel(Panel.KEYS)
    }

    override fun onClipDelete(text: String) = ime.removeClip(text)

    override fun onClipFeedback() = ime.feedback.key(KeyType.CHAR)

    // ================= Ovoz bilan yozish =================

    private fun toast(msg: String) {
        try {
            android.widget.Toast.makeText(ime, msg, android.widget.Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun startVoice() {
        if (!voice.hasPermission()) {
            // klaviatura o'zi ruxsat so'ray olmaydi — ilova oynasi so'raydi
            toast("Mikrofonga ruxsat bering, keyin 🎤 ni qayta bosing")
            val i = Intent(ime, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Notifier.EXTRA_OPEN, SettingsActivity.OPEN_MIC)
            try {
                ime.startActivity(i)
            } catch (_: Exception) {
            }
            return
        }
        if (!voice.isAvailable()) {
            toast("Ovozli yozish uchun telefonda Google ilovasi kerak")
            return
        }
        voiceStatusText = "Gapiring…"
        voiceLevelValue = 0f
        voiceSegStarted = false
        showPanel(Panel.VOICE)
        voice.start(VoiceInput.tagFor(lang))
    }

    private fun endVoice() {
        voice.stop()
        val ic = ic()
        if (ic != null && voiceSegStarted) {
            ic.finishComposingText()
            cReset()
        }
        voiceSegStarted = false
    }

    private fun voiceText(raw: String): String {
        var t = if (lang == Lang.UZC) UzTranslit.toCyrillic(raw) else raw
        if (voiceCap && t.isNotEmpty()) t = t.replaceFirstChar { it.uppercaseChar() }
        return voicePrefix + t
    }

    private fun beginVoiceSegment(ic: InputConnection) {
        if (voiceSegStarted) return
        voiceSegStarted = true
        val b = textBefore(ic)
        voicePrefix = if (b.isNotEmpty() && !b.last().isWhitespace()) " " else ""
        val ei = editorInfo
        voiceCap = autoCapAllowed && ei != null &&
            ((localCaps(ei.inputType, b) ?: (ic.getCursorCapsMode(ei.inputType) != 0)))
    }

    override fun onVoicePartial(text: String) {
        if (panel != Panel.VOICE) return
        val ic = ic() ?: return
        beginVoiceSegment(ic)
        markEdit()
        ic.setComposingText(voiceText(text), 1)
        cReset()
    }

    override fun onVoiceFinal(text: String) {
        if (panel != Panel.VOICE) return
        val ic = ic() ?: return
        beginVoiceSegment(ic)
        markEdit()
        ic.beginBatchEdit()
        ic.setComposingText(voiceText(text), 1)
        ic.finishComposingText()
        ic.commitText(" ", 1)
        ic.endBatchEdit()
        cReset()
        voiceSegStarted = false
    }

    override fun onVoiceStatus(status: String, level: Float) {
        voiceStatusText = status
        // yumshoq o'zgarsin
        voiceLevelValue = voiceLevelValue * 0.5f + level * 0.5f
        if (panel == Panel.VOICE) toolbar.invalidate()
    }

    override fun onVoiceEnd(error: String?) {
        if (error != null) toast(error)
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
    }
}
