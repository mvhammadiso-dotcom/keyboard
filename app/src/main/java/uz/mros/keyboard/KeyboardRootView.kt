package uz.mros.keyboard

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.graphics.Typeface
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Klaviaturaning "miyasi": rejimlar (harflar / emoji / qidiruv / bufer), matn kiritish mantiqi,
 * takliflar, avtomatik bosh harf va hokazo.
 */
class KeyboardRootView(private val ime: MrosKeyboardService) : FrameLayout(ime),
    KeyboardView.Host, ToolbarView.Host, EmojiPanelView.Host, EmojiSearchView.Host, ClipboardPanelView.Host,
    MenuPanelView.Host, TranslateView.Host, ClipEditView.Host, VoiceInput.Listener, FloatBarView.Host,
    EditPanelView.Host, KaomojiPanelView.Host {

    enum class Panel { KEYS, EMOJI, EMOJI_SEARCH, CLIPBOARD, MENU, TRANSLATE, CLIP_EDIT, VOICE, EDIT, KAOMOJI }

    override val prefs: Prefs = ime.prefs
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    override var glass: GlassTheme = GlassTheme(isDark(), density)
        private set
    private var blurActive = false
    /** Orqa fon olingan (xiralashtirishsiz): ilova ko'rinib turadi, ustida shaffof parda */
    private var clearActive = false
    private var clearVeil = 40
    private val veilPaint = Paint()

    private fun drawVeil(canvas: Canvas, w: Float, h: Float) {
        val a = clearVeil.coerceIn(0, 90) * 255 / 100
        if (a == 0) return
        veilPaint.color = (glass.bgBottom and 0x00FFFFFF) or (a shl 24)
        canvas.drawRect(0f, 0f, w, h, veilPaint)
    }

    private val content = LinearLayout(ime).apply { orientation = LinearLayout.VERTICAL }
    private val toolbar = ToolbarView(ime, this)
    private val searchView = EmojiSearchView(ime, this)
    private val keyboard = KeyboardView(ime, this)
    private val emojiPanel = EmojiPanelView(ime, this)
    private val clipPanel = ClipboardPanelView(ime, this)
    private val menuPanel = MenuPanelView(ime, this)
    private val translateView = TranslateView(ime, this)
    private val clipEditView = ClipEditView(ime, this)
    private val floatBar = FloatBarView(ime, this)
    private val editPanel = EditPanelView(ime, this)
    private val kaomojiPanel = KaomojiPanelView(ime, this)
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

    /** WMS rejimi: shu maydonda faqat KATTA harflar */
    private var wmsActive = false
    /** KATTA harf so'raydigan maydonda foydalanuvchi CAPS ni o'chirdi — qayta yoqmaymiz */
    private var capsCharsOff = false
    private var wmsToastAt = 0L
    private var lastSpaceTime = 0L
    private var autoSpaced = false
    private var lastOwnEdit = 0L

    // ---- game rejimi ----
    /** Hozirgi ilovada game rejimi yoqiqmi */
    override var gameActive = false
        private set
    private var currentPkg: String? = null

    // ---- suzuvchi klaviatura ----
    var floatingOn = prefs.floating
        private set
    /** Suzuvchi klaviaturaning joyi (px); -1 — sozlamadagi ulushlardan hisoblanadi */
    private var floatL = -1
    private var floatT = -1
    private var floatW = -1
    private var dragL = 0
    private var dragT = 0
    private var dragW = 0
    private var resizing = false
    private var seenFloatStamp = prefs.floatStamp
    private val floatRect = RectF()
    private val floatPath = Path()
    private val floatPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // ---- yumaloq burchaklar (pastda turgan klaviatura) ----
    /** [Corners] shakli: 0 — to'g'ri burchak */
    private var cornerStyle = prefs.cornerStyle
    private val dockPath = Path()
    private val dockRimPath = Path()
    private val dockRect = RectF()
    private val dockOval = RectF()
    private val dockRadii = FloatArray(8)
    private var dockKey = 0L
    private var dockRx = 0f
    private var dockRy = 0f
    private var dockM = 0f
    private val dockRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var dockRimKey = 0L
    /** Effektlar (girlyanda, quyosh) uchun yuqori qirra shakli */
    private val topEdge = TopEdge()

    // ---- bir martalik xabar: yangilanishdan keyin klaviatura birinchi ochilganda ----
    private var announceOn = false
    /** karta haqiqatan chizildimi — chizilmagan bo'lsa tugmalar to'silmaydi */
    private var announceDrawn = false
    private var announceAt = 0L
    private var announceDown = false
    private val announceCard = RectF()
    private val announceBtn = RectF()
    private val announcePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val announceTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val announceSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val announceText = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var announceLayout: StaticLayout? = null
    private var announceLayoutKey = 0L
    /** Har yangilanishda va telefon Android 17 ga oʻtganda bir marta */
    private val announceId by lazy { AppNotice.key(ime) }
    private val announceVersion by lazy { "MROS Keyboard " + Updater.currentVersionName(ime) }

    private var suggestionsAllowed = true
    private var learningAllowed = true
    private var autoCapAllowed = true

    // ---- inkognito ----
    /** Ilova "maxfiy" deb so'ragan (brauzerning inkognito oynasi) */
    private var incognitoAuto = false
    override val incognitoActive: Boolean get() = prefs.incognito || incognitoAuto

    // ---- chiroyli shrift ----
    /** Shu maydonda chiroyli shrift ishlaydimi (oddiy matn maydoni) */
    private val fancyActive: Boolean
        get() = prefs.fancyStyle != 0 && variant == FieldVariant.NORMAL && fieldKind == LayoutKind.LETTERS

    // ---- matn tahrirlash ----
    override var editSelecting = false
        private set

    // ---- bir qo'lda yozish ----
    /** 0 o'chiq, 1 chap qo'l (klaviatura chapda), 2 o'ng qo'l */
    override val oneHandMode: Int get() = if (floatingOn) 0 else prefs.oneHand.coerceIn(0, 2)
    private val oneHandExpand = RectF()
    private val oneHandSwap = RectF()
    private var oneHandDown: RectF? = null

    private var toolbarH = 0
    private var keysH = 0
    /** Tizim panellari uchun joy: [chap, o'ng, past] — yonboshda navigatsiya paneli/kamera yon tomonda bo'ladi */
    private var sysInsets: IntArray = (lastInsets[currentOrientation()] ?: IntArray(3)).copyOf()
    private var appliedThemeKey: String? = null

    // suyuq orqa fon: bosilgan joyda tarqaladigan yorug'lik + sekin suzuvchi dog'lar
    private class Glow(val x: Float, val y: Float, val start: Long, val color: Int, val rgb: Int = 0)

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
        content.addView(editPanel, LinearLayout.LayoutParams(match, wrap))
        content.addView(kaomojiPanel, LinearLayout.LayoutParams(match, wrap))
        content.addView(floatBar, LinearLayout.LayoutParams(match, wrap))
        floatBar.visibility = if (floatingOn) View.VISIBLE else View.GONE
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
        Diag.starts.incrementAndGet()
        Diag.field = (info.packageName ?: "?") + " · inputType=0x" + Integer.toHexString(info.inputType) +
            " · imeOptions=0x" + Integer.toHexString(info.imeOptions)
        if (panel == Panel.TRANSLATE) safe("tarjimonni yopish") { endTranslation() }
        beforeCache = null
        shadow = ""
        hasSelection = info.initialSelStart != info.initialSelEnd
        cursorPos = if (!hasSelection) info.initialSelEnd else -1
        editorInfo = info
        numSkip = null
        calcUndo = null
        numUndo = null
        lang = prefs.currentLang
        // har bir qadam alohida: bittasi xato bersa (masalan, biror telefonda) qolganlari baribir bajariladi,
        // klaviatura qulamaydi, xato esa "Xatoliklar hisoboti"ga yoziladi
        safe("lugʻat") { ime.suggest.prepare(lang) }
        safe("oʻrganilganlar") { ime.checkResets() }
        safe("emoji shrifti") { EmojiData.reloadIfFontChanged(ime) }
        currentPkg = info.packageName
        incognitoAuto = prefs.incognitoAuto && (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        editSelecting = false
        gameActive = try {
            computeGame()
        } catch (t: Throwable) {
            Diag.error("game", t)
            false
        }
        fxUntil = SystemClock.uptimeMillis() + FX_MS
        wmsActive = prefs.wmsFor(currentPkg)
        capsCharsOff = false
        safe("suzuvchi") {
            if (prefs.floating != floatingOn) setFloating(prefs.floating, save = false)
            if (prefs.floatStamp != seenFloatStamp) {
                // sozlamalar oynasida o'lcham yoki joy o'zgargan
                seenFloatStamp = prefs.floatStamp
                floatL = -1; floatT = -1; floatW = -1
                if (floatingOn) requestLayout()
            }
        }
        safe("oʻlcham") { applySizes() }
        safe("mavzu") { applyTheme() }
        safe("maydon turi") { applyFieldType(info) }
        safe("mushuk") { applyPet() }
        safe("ob-havo") {
            updateWeatherFx()
            maybeRefreshWeather()
        }
        safe("galereya") { syncGallery() }

        kind = fieldKind
        shiftState = 0
        autoSpaced = false
        lastSpaceTime = 0L
        safe("tugmalar") { rebuildLayout() }
        safe("panel") { showPanel(Panel.KEYS) }
        safe("bosh harf") { updateAutoShift() }
        updateSuggestions()
        safe("xabar") { maybeShowAnnouncement() }
    }

    /** Service: klaviatura oynasi maydon ochilgandan keyin yaratildi — maydon ma'lumotini endi beramiz */
    fun onStartInputLate(info: EditorInfo) {
        if (editorInfo != null) return
        Diag.lateStarts.incrementAndGet()
        onStartInput(info, false)
    }

    /** Bitta qadam xato bersa — jurnalga yoziladi, qolganlari bajarilaveradi (klaviatura qulamaydi) */
    private inline fun safe(where: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Diag.error(where, t)
        }
    }

    /**
     * Klaviatura oynasi maydon ochilgandan keyin yaratilgan bo'lsa, unga maydon ma'lumoti berilmagan bo'ladi
     * (kalkulyator, takliflar, maydon turi ishlamay qoladi). Bunday holatda o'zimiz boshlaymiz.
     */
    private fun ensureStarted() {
        if (editorInfo != null) return
        val info = ime.currentInputEditorInfo ?: return
        if (ime.currentInputConnection == null) return
        Diag.lateStarts.incrementAndGet()
        onStartInput(info, false)
    }

    /** Maydon turiga qarab: qaysi klaviatura, takliflar/o'rganish/bosh harf ruxsatlari */
    private fun applyFieldType(info: EditorInfo) {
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
        // game rejimi: o'yin chatida tez yozish — takliflar, o'rganish va bosh harf yo'q
        if (gameActive) {
            suggestionsAllowed = false
            learningAllowed = false
            autoCapAllowed = false
        }
        // WMS: kodlar (SKU, joy, partiya) — takliflar va o'rganish kerak emas
        if (wmsActive) {
            suggestionsAllowed = false
            learningAllowed = false
            autoCapAllowed = false
        }
        // inkognito: hech narsa eslab qolinmaydi
        if (incognitoActive) learningAllowed = false
        // chiroyli shrift: harflar maxsus belgilarga aylanadi — lug'at takliflari mos kelmaydi
        if (fancyActive) {
            suggestionsAllowed = false
            learningAllowed = false
        }
        // hisobot uchun: takliflar nima uchun o'chgani (yozilgan matn emas — faqat sabablar)
        val cls = type and InputType.TYPE_MASK_CLASS
        val why = listOfNotNull(
            "sozlamada oʻchiq".takeIf { !prefs.suggestions },
            "raqam maydoni".takeIf { fieldKind == LayoutKind.NUMPAD },
            "maxsus maydon (${variant.name})".takeIf { variant != FieldVariant.NORMAL },
            "ilova taqiqlagan (NO_SUGGESTIONS)".takeIf { cls == InputType.TYPE_CLASS_TEXT && type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0 },
            "matn maydoni emas".takeIf { cls == InputType.TYPE_NULL },
            "game".takeIf { gameActive },
            "WMS".takeIf { wmsActive },
            "chiroyli shrift".takeIf { fancyActive },
        )
        Diag.flags = (if (suggestionsAllowed) "takliflar ha" else "takliflar yoʻq — " + why.joinToString(", ")) +
            " · kalkulyator " + (if (calcAllowed()) "ha" else "yoʻq")
    }

    // ================= game rejimi =================

    private fun computeGame(): Boolean {
        val pkg = currentPkg
        val mode = prefs.gameMode
        if (mode == 2) return false
        if (pkg != null && pkg in prefs.noGameApps) return false
        if (mode == 1) return true
        if (pkg != null && pkg in prefs.gameApps) return true
        return ime.isGameApp(pkg)
    }

    /** Sozlama o'zgarganda game rejimini qayta hisoblaymiz */
    private fun refreshGame() {
        val on = computeGame()
        if (on == gameActive) return
        gameActive = on
        editorInfo?.let { applyFieldType(it) }
        if (!on) updateAutoShift() else if (shiftState == 1) {
            shiftState = 0
            keyboard.shiftState = 0
        }
        applySizes()
        updateSuggestions()
        invalidateAll()
    }

    /** Shu ilova uchun game rejimini qo'lda yoqish/o'chirish */
    override fun setGameHere(on: Boolean) {
        val pkg = currentPkg ?: return
        val yes = prefs.gameApps.toMutableSet()
        val no = prefs.noGameApps.toMutableSet()
        if (on) {
            yes.add(pkg); no.remove(pkg)
            if (prefs.gameMode == 2) prefs.gameMode = 0
        } else {
            no.add(pkg); yes.remove(pkg)
        }
        prefs.gameApps = yes
        prefs.noGameApps = no
        refreshGame()
    }

    override val canSetGameHere: Boolean get() = currentPkg != null && currentPkg != ime.packageName

    // ================= WMS rejimi (faqat KATTA harf) =================

    /** 0 o'chiq, 1 shu ilovada, 2 hamma joyda */
    override val wmsState: Int
        get() = when {
            prefs.wmsAll -> 2
            currentPkg != null && currentPkg in prefs.wmsApps -> 1
            else -> 0
        }

    override fun setWms(state: Int) {
        val pkg = currentPkg
        val apps = prefs.wmsApps.toMutableSet()
        when (state) {
            0 -> {
                prefs.wmsAll = false
                if (pkg != null) apps.remove(pkg)
            }
            1 -> {
                prefs.wmsAll = false
                if (pkg != null) apps.add(pkg)
            }
            else -> prefs.wmsAll = true
        }
        prefs.wmsApps = apps
        refreshWms()
    }

    private fun refreshWms() {
        val on = prefs.wmsFor(currentPkg)
        if (on == wmsActive) return
        wmsActive = on
        editorInfo?.let { applyFieldType(it) }
        keyboard.forceCaps = wmsActive && panel == Panel.KEYS
        rebuildLayout()
        if (!on) {
            shiftState = 0
            updateAutoShift()
        }
        updateSuggestions()
    }

    /** Maydon KATTA harf so'raydimi (masalan, kod yoki davlat raqami) */
    private fun capCharsField(): Boolean {
        val t = editorInfo?.inputType ?: return false
        return (t and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && (t and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0
    }

    // ================= suzuvchi klaviatura =================

    override val isFloating: Boolean get() = floatingOn

    fun setFloating(on: Boolean, save: Boolean = true) {
        if (save) prefs.floating = on
        if (on == floatingOn) return
        floatingOn = on
        floatL = -1; floatT = -1; floatW = -1
        floatBar.visibility = if (on) View.VISIBLE else View.GONE
        applyBottomPadding()
        applySizes()
        applyTheme(force = true)
        requestLayout()
        invalidateAll()
    }

    private fun floatWidthFor(w: Int): Int {
        if (floatW > 0) return floatW.coerceIn(minFloatW(w), w)
        return (w * prefs.floatScale.coerceIn(45, 100) / 100f).toInt().coerceIn(minFloatW(w), w)
    }

    private fun minFloatW(w: Int): Int = minOf(w, max((w * 0.45f).toInt(), dp(240f).toInt()))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!floatingOn) {
            updateOneHandMargins(MeasureSpec.getSize(widthMeasureSpec))
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        updateOneHandMargins(0)
        // suzuvchi: oyna butun ekran bo'ylab (shaffof), klaviatura istalgan joyda turadi
        val w = MeasureSpec.getSize(widthMeasureSpec)
        var h = MeasureSpec.getSize(heightMeasureSpec)
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || h <= 0) h = resources.displayMetrics.heightPixels
        val cw = floatWidthFor(w)
        content.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (!floatingOn) {
            super.onLayout(changed, left, top, right, bottom)
            return
        }
        val w = right - left
        val h = bottom - top
        val cw = content.measuredWidth
        val ch = content.measuredHeight
        val maxL = max(0, w - cw)
        val maxT = max(0, h - sysInsets[2] - ch)
        if (floatL < 0 || floatT < 0) {
            floatL = (maxL * prefs.floatX.coerceIn(0f, 1f)).roundToInt()
            floatT = (maxT * (1f - prefs.floatY.coerceIn(0f, 1f))).roundToInt()
        }
        floatL = floatL.coerceIn(0, maxL)
        floatT = floatT.coerceIn(0, maxT)
        content.layout(floatL, floatT, floatL + cw, floatT + ch)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // burilganda — joy sozlamadagi ulushlardan qayta hisoblanadi
        if (oldw != 0 && (w != oldw)) {
            floatL = -1; floatT = -1; floatW = -1
        }
    }

    private fun saveFloatPosition() {
        val maxL = max(0, width - content.width)
        val maxT = max(0, height - sysInsets[2] - content.height)
        prefs.floatX = if (maxL > 0) content.left.toFloat() / maxL else 0.5f
        prefs.floatY = if (maxT > 0) 1f - content.top.toFloat() / maxT else 0f
    }

    /** Suzuvchi klaviatura egallagan joy (oyna koordinatalarida) — faqat shu joy bosiladi, qolgani ilovaga o'tadi */
    fun floatingTouchRegion(out: Region): Boolean {
        if (!floatingOn || content.width == 0) return false
        val loc = IntArray(2)
        getLocationInWindow(loc)
        out.set(loc[0] + content.left, loc[1] + content.top, loc[0] + content.right, loc[1] + content.bottom)
        return true
    }

    override fun onFloatMoveStart() {
        dragL = content.left
        dragT = content.top
    }

    override fun onFloatMove(dx: Float, dy: Float) {
        val maxL = max(0, width - content.width)
        val maxT = max(0, height - sysInsets[2] - content.height)
        val nl = (dragL + dx).roundToInt().coerceIn(0, maxL)
        val nt = (dragT + dy).roundToInt().coerceIn(0, maxT)
        if (nl != content.left) content.offsetLeftAndRight(nl - content.left)
        if (nt != content.top) content.offsetTopAndBottom(nt - content.top)
        floatL = nl
        floatT = nt
        invalidate()
    }

    override fun onFloatMoveEnd() {
        saveFloatPosition()
        // bosiladigan joy (touch region) yangilansin
        requestLayout()
    }

    override fun onFloatResizeStart() {
        dragW = content.width
        resizing = true
    }

    override fun onFloatResize(dx: Float, dy: Float) {
        val d = if (abs(dx) >= abs(dy)) dx else dy
        val nw = (dragW + d).roundToInt().coerceIn(minFloatW(width), width)
        if (abs(nw - content.width) < dp(3f)) return
        floatW = nw
        prefs.floatScale = (nw * 100f / max(1, width)).roundToInt().coerceIn(45, 100)
        applySizes()
        requestLayout()
    }

    override fun onFloatResizeEnd() {
        resizing = false
        if (floatW > 0) prefs.floatScale = (floatW * 100f / max(1, width)).roundToInt().coerceIn(45, 100)
        saveFloatPosition()
        requestLayout()
    }

    override fun onFloatDock() = setFloating(false)

    override fun onFloatFeedback() = ime.feedback.key(KeyType.CHAR)

    // ================= bir qo'lda yozish =================

    /** Klaviatura (va tahrirlash paneli) torayib bir chetga suriladi; bo'sh tomonda ikki tugma */
    private fun updateOneHandMargins(totalW: Int) {
        val mode = oneHandMode
        val inner = totalW - sysInsets[0] - sysInsets[1] - 2 * cardMargin()
        val free = if (mode == 0 || inner <= 0) 0 else (inner * (100 - prefs.oneHandWidth.coerceIn(60, 95)) / 100f).toInt()
        for (v in arrayOf<View>(keyboard, editPanel)) {
            val lp = v.layoutParams as? LinearLayout.LayoutParams ?: continue
            lp.leftMargin = if (mode == 2) free else 0
            lp.rightMargin = if (mode == 1) free else 0
        }
    }

    private fun setOneHand(mode: Int) {
        prefs.oneHand = mode
        keyboard.cancelAll()
        requestLayout()
        invalidateAll()
        if (panel == Panel.MENU) menuPanel.rebuild()
    }

    /** Bo'sh tomondagi tugmalar joyi (root koordinatalarida); false — ko'rinmaydi */
    private fun oneHandStrip(): Boolean {
        val mode = oneHandMode
        val target: View = when {
            mode == 0 -> return false
            keyboard.visibility == View.VISIBLE -> keyboard
            editPanel.visibility == View.VISIBLE -> editPanel
            else -> return false
        }
        val l: Float
        val r: Float
        if (mode == 1) {
            l = (content.left + target.right).toFloat()
            r = (content.left + content.width - content.paddingRight).toFloat()
        } else {
            l = (content.left + content.paddingLeft).toFloat()
            r = (content.left + target.left).toFloat()
        }
        if (r - l < dp(24f)) return false
        val top = (content.top + target.top).toFloat()
        val h = target.height.toFloat()
        val cx = (l + r) / 2f
        val rad = minOf((r - l) / 2f - dp(4f), dp(22f))
        oneHandExpand.set(cx - rad, top + h * 0.3f - rad, cx + rad, top + h * 0.3f + rad)
        oneHandSwap.set(cx - rad, top + h * 0.62f - rad, cx + rad, top + h * 0.62f + rad)
        return true
    }

    private fun drawOneHandStrip(canvas: Canvas) {
        if (!oneHandStrip()) return
        val ip = oneHandPaint
        ip.color = glass.icon
        ip.strokeWidth = dp(1.7f)
        for (r in arrayOf(oneHandExpand, oneHandSwap)) {
            glass.drawGlass(canvas, r, r.height() / 2f, GlassTheme.Fill.FUNC, if (r === oneHandDown) 1f else 0f)
        }
        val s = oneHandExpand.width() * 0.5f
        Icons.expand(canvas, oneHandExpand.centerX(), oneHandExpand.centerY(), s, ip)
        Icons.swapSides(canvas, oneHandSwap.centerX(), oneHandSwap.centerY(), s, ip)
    }

    private val oneHandPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onInterceptTouchEvent(ev: android.view.MotionEvent): Boolean {
        // xabar ochiq: tugmalar bosilmaydi (tasodifan harf yozilmasin)
        if (announceOn && announceDrawn) return true
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (announceOn && announceDrawn) {
            onAnnouncementTouch(e)
            return true
        }
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                if (!oneHandStrip()) return false
                oneHandDown = when {
                    oneHandExpand.contains(e.x, e.y) -> oneHandExpand
                    oneHandSwap.contains(e.x, e.y) -> oneHandSwap
                    else -> null
                }
                if (oneHandDown == null) return false
                ime.feedback.key(KeyType.CHAR)
                invalidate()
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                val d = oneHandDown
                oneHandDown = null
                invalidate()
                if (d != null && d.contains(e.x, e.y)) {
                    if (d === oneHandExpand) setOneHand(0) else setOneHand(if (prefs.oneHand == 1) 2 else 1)
                }
                return true
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                oneHandDown = null
                invalidate()
                return true
            }
        }
        return oneHandDown != null
    }

    /** Suzuvchi klaviatura foni: yumaloq burchakli "shisha" plastinka, ostida yumshoq soya */
    private fun drawFloatingBackground(canvas: Canvas, liquid: Boolean, now: Long): Boolean {
        val r = dp(18f)
        topEdge.set(r, r, 0f)
        floatRect.set(content.left.toFloat(), content.top.toFloat(), content.right.toFloat(), content.bottom.toFloat())
        // soya
        floatPaint.style = Paint.Style.FILL
        val layers = if (clearActive) 0 else 6
        for (i in layers downTo 1) {
            val e = dp(2.2f) * i
            floatPaint.color = if (glass.dark) (0x10 shl 24) or 0x000000 else (0x0B shl 24) or 0x1A2030
            canvas.drawRoundRect(floatRect.left - e, floatRect.top - e * 0.6f, floatRect.right + e, floatRect.bottom + e * 1.4f,
                r + e, r + e, floatPaint)
        }
        floatPath.reset()
        floatPath.addRoundRect(floatRect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(floatPath)
        canvas.translate(floatRect.left, floatRect.top)
        val cw = content.width
        val ch = content.height
        if (clearActive) {
            drawVeil(canvas, cw.toFloat(), ch.toFloat())
        } else {
            glass.drawBackground(canvas, cw, ch, false, phase)
            if (bgStamp != 0L) {
                val bmp = KeyboardBackground.cachedOrLoad(ime, bgStamp, bgBlur) { invalidate() }
                if (bmp != null) KeyboardBackground.draw(canvas, bmp, cw, ch, glass.dark, bgDim)
            }
        }
        drawFestive(canvas, cw, ch, now)
        canvas.translate(-floatRect.left, -floatRect.top)
        var animate = false
        if (liquid && glows.isNotEmpty()) {
            val it = glows.iterator()
            while (it.hasNext()) {
                val gl = it.next()
                val t = (now - gl.start) / 750f
                if (t >= 1f) {
                    it.remove()
                    continue
                }
                val rr = dp(44f) + dp(110f) * (1f - (1f - t) * (1f - t))
                drawGlowOf(canvas, gl, rr, (1f - t) * (1f - t) * (1f - t * 0.3f))
            }
            if (glows.isNotEmpty()) animate = true
        }
        canvas.restore()
        // nozik qirra (shisha qalinligi)
        floatPaint.style = Paint.Style.STROKE
        floatPaint.strokeWidth = dp(1f)
        floatPaint.color = when {
            // orqa fon olingan: qirra biroz aniqroq — klaviatura chegarasi ko'rinib tursin
            clearActive -> if (glass.dark) 0x66FFFFFF else 0x40000000
            glass.dark -> 0x33FFFFFF
            else -> 0x1F000000
        }
        canvas.drawRoundRect(floatRect, r, r, floatPaint)
        floatPaint.style = Paint.Style.FILL
        return animate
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
        private const val FX_MS = 6000L
        private const val CACHE_LEN = 96
        private const val TRANSLATE_DELAY_MS = 450L

        private const val ANNOUNCE_TITLE = "Android 17 uchun yangilanish"
        private const val ANNOUNCE_BODY = "Kamchilik topsangiz, MROS Keyboard sozlamalaridagi “Kamchilik yozish”dan yuboring."
    }

    private fun applyBottomPadding() {
        if (floatingOn) {
            content.setPadding(0, dp(2f).toInt(), 0, 0)
            return
        }
        val extra = dp(prefs.bottomOffset.coerceIn(0, 60).toFloat() * (if (isLandscape()) 0.5f else 1f)).toInt()
        val side = cardMargin()
        content.setPadding(sysInsets[0] + side, 0, sysInsets[1] + side, sysInsets[2] + extra)
    }

    fun onFinishInput() {
        // xabar kamida 2.5 soniya ko'ringan bo'lsa — o'qildi deb hisoblaymiz, qayta chiqmaydi
        if (announceOn && announceDrawn && SystemClock.uptimeMillis() - announceAt >= 2500L) dismissAnnouncement()
        keyboard.cancelAll()
        savePet()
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
            // kursorni foydalanuvchi yoki ilova boshqa joyga qo'ydi — o'zimiz yozganlarimiz endi kursordan oldin emas
            if (!recent) shadow = ""
            cursorPos = if (selStart == selEnd) selEnd else -1
        }
        val external = !recent || !consistent
        if (external) {
            autoSpaced = false
            calcUndo = null
        numUndo = null
            updateAutoShift()
            updateSuggestions()
        }
    }

    fun refreshSuggestions() = updateSuggestions()

    // ================= ko'rinish =================

    /** Hozirgi bayram mavzusi (null — yo'q) */
    private var festiveId: String? = null
    private var festiveFx: FestiveFx? = null

    /**
     * Bayram va ob-havo harakati klaviatura ochilgach bir necha soniya o'ynab, keyin joyida qotadi:
     * to'xtovsiz qor yozish paytida butun klaviaturani sekundiga 30 marta qayta chizdirib, tugmalarni sekinlashtirardi.
     */
    private var fxUntil = 0L
    private var fxLast = 0L
    override var fxClock = 60_000L
        private set
    override val fxRunning: Boolean get() = !gameActive && SystemClock.uptimeMillis() < fxUntil

    private fun tickFx(now: Long) {
        if (now < fxUntil && !gameActive) fxClock += (now - fxLast).coerceIn(0L, 100L)
        fxLast = now
    }

    /** Ob-havo effekti (null — o'chiq yoki ma'lumot eski) */
    private var weatherFx: WeatherFx? = null
    private var weatherFetching = false
    private var weatherTriedAt = 0L

    private fun updateWeatherFx() {
        if (!Weather.fresh(prefs)) {
            weatherFx = null
            return
        }
        val code = prefs.weatherCode
        val fx = WeatherFx(Weather.category(code), Weather.intensity(code), prefs.weatherDay, prefs.weatherWind.toFloat(), glass.dark, density)
        if (weatherFx?.key != fx.key) weatherFx = fx
    }

    /** 30 daqiqadan eski bo'lsa — fonda yangilaymiz (xato bo'lsa 5 daqiqa kutamiz) */
    private fun maybeRefreshWeather(force: Boolean = false) {
        if (!prefs.weatherOn || prefs.weatherCity.isEmpty() || weatherFetching) return
        val now = System.currentTimeMillis()
        if (!force && now - prefs.weatherTime in 0 until Weather.REFRESH_MS) return
        if (!force && now - weatherTriedAt < 5 * 60 * 1000L) return
        weatherTriedAt = now
        weatherFetching = true
        val lat = prefs.weatherLat
        val lon = prefs.weatherLon
        Thread {
            val n = Weather.fetch(lat, lon)
            post {
                weatherFetching = false
                if (n != null) {
                    Weather.save(prefs, n)
                    updateWeatherFx()
                    invalidate()
                }
            }
        }.start()
    }

    /** Klaviatura mushugi: yoqish/o'chirish, rangi */
    private fun applyPet() {
        if (!prefs.petOn) {
            if (keyboard.pet != null) {
                savePet()
                keyboard.pet = null
            }
            return
        }
        val p = keyboard.pet ?: KeyboardCat(density).also {
            it.chars = prefs.petChars
            it.countAllowed = { !incognitoActive }
            it.onLevelUp = { lvl -> toast("🐱 Mushukingiz oʻsdi: ${KeyboardCat.NAMES[lvl]}!") }
            keyboard.pet = it
        }
        p.coat = prefs.petCoat
    }

    private fun savePet() {
        val p = keyboard.pet ?: return
        if (p.chars > prefs.petChars) prefs.petChars = p.chars
        else p.chars = prefs.petChars
    }

    /** Ko'rinadigan mavzu: bayram vaqtida — bayram mavzusi, aks holda tanlangani */
    private fun effectivePreset(): ThemePreset? = Festive.preset(festiveId) ?: Themes.byId(prefs.themePreset)

    private fun isDark(): Boolean = effectivePreset()?.dark ?: when (prefs.theme) {
        1 -> false
        2 -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Mavzu faqat o'zgarganda qo'llanadi. Oyna sozlamalarini (fon, navigatsiya paneli) har ochilishda
     * qayta o'rnatish klaviatura chiqish animatsiyasini buzib, oynani "kesilgan" holda qotirib qo'yardi.
     */
    private fun applyTheme(force: Boolean = false) {
        festiveId = Festive.active(prefs.festiveMode)
        val dark = isDark()
        bgStamp = if (KeyboardBackground.exists(ime)) prefs.bgStamp else 0L
        bgBlur = prefs.bgBlur
        bgDim = prefs.bgDim
        val preset = effectivePreset()
        val rgb = prefs.rgbKeys
        val rgbMode = prefs.rgbMode
        cornerStyle = prefs.cornerStyle
        val key = "$dark|${prefs.blur}|$bgStamp|$bgBlur|$bgDim|$floatingOn|${preset?.id}|$rgb|$rgbMode|${prefs.clearBg}|${prefs.clearBgVeil}|$cornerStyle"
        if (!force && key == appliedThemeKey) return
        appliedThemeKey = key
        glass = GlassTheme(dark, density, photo = bgStamp != 0L, preset = preset, rgb = rgb,
            rgbSpan = resources.displayMetrics.widthPixels.toFloat(), rgbMode = rgbMode, festive = festiveId)
        festiveFx = festiveId?.let { if (festiveFx?.kind == it) festiveFx else FestiveFx(it, density) }
        updateWeatherFx()
        // blur yoqilsa, uning maydoni ham klaviatura burchagidek yumaloq bo'ladi (Android faqat doira radiusni qo'llaydi)
        val blurCorner = if (floatingOn) 0f else dp(Corners.spec(cornerStyle, blur = true)[0])
        blurActive = ime.applyWindowStyle(glass, prefs.blur && !floatingOn, floatingOn, clear = prefs.clearBg, veil = prefs.clearBgVeil,
            corner = blurCorner, card = !floatingOn && Corners.isCard(cornerStyle, blur = false))
        dockKey = 0L
        dockRimKey = 0L
        // kartochka shaklida yonlarida bo'shliq bor (blur ishlasa — yo'q)
        applyBottomPadding()
        // "orqa fonni olish" blur ishlamaydigan telefonda ham ishlaydi: shaffof oyna + yengil parda
        clearActive = prefs.clearBg
        clearVeil = prefs.clearBgVeil
        keyboard.labelShadow = if (clearActive) (if (glass.dark) 0xB4000000.toInt() else 0xD9FFFFFF.toInt()) else 0
        toolbar.textShadow = keyboard.labelShadow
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
        editPanel.invalidate()
        kaomojiPanel.invalidate()
    }

    private fun applySizes() {
        val scale = prefs.heightPercent.coerceIn(70, 140) / 100f
        val rows = if (prefs.numberRow) 5 else 4
        val land = isLandscape()
        // yonboshda ekran past — tugmalar pastroq bo'ladi (Gboard kabi), aks holda klaviatura ekranni to'sib qo'yardi
        var rowH = dp(if (land) 40f else 54f) * scale
        // game rejimi: ixcham — o'yin ekrani kamroq to'siladi
        if (gameActive && prefs.gameCompact) rowH *= 0.86f
        // suzuvchi: kenglik bilan birga balandlik ham kichrayadi
        if (floatingOn) {
            val fs = (if (floatW > 0 && width > 0) floatW.toFloat() / width else prefs.floatScale / 100f).coerceIn(0.45f, 1f)
            rowH *= 0.45f + 0.55f * fs
        }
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
            kaomojiPanel.preferredHeight = toolbarH + keysH
            clipPanel.preferredHeight = keysH
            menuPanel.preferredHeight = keysH
            editPanel.preferredHeight = keysH
            translateView.pickAreaHeight = keysH
            keyboard.requestLayout()
            emojiPanel.requestLayout()
            kaomojiPanel.requestLayout()
            clipPanel.requestLayout()
            menuPanel.requestLayout()
            editPanel.requestLayout()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        tickFx(now)
        val liquid = liquidEffects
        var animate = false
        // orqa fon dog'lari endi qimirlamaydi: doimiy qayta chizish klaviaturani sekinlashtirardi
        lastBgFrame = 0L
        if (floatingOn) {
            animate = drawFloatingBackground(canvas, liquid, now)
            super.dispatchDraw(canvas)
            drawTopGlows(canvas, liquid, now)
        } else {
            // yumaloq burchak: fon, panellar va nurlar burchakdan tashqariga chiqmaydi (u yerda ilova ko'rinadi)
            val shape = dockShape()
            if (shape != null) topEdge.set(dockRx, dockRy, dockM) else topEdge.clear()
            if (shape != null) {
                canvas.save()
                canvas.clipPath(shape)
            }
            animate = drawDockedBackground(canvas, liquid, now, shape != null)
            super.dispatchDraw(canvas)
            drawTopGlows(canvas, liquid, now)
            if (shape != null) canvas.restore()
        }
        // tugma pufakchalari kesilmaydi — burchak ustiga chiqsa ham to'liq ko'rinadi
        drawTopOverlay(canvas)
        drawAnnouncement(canvas)
        if (animate) postInvalidateOnAnimation()
        // bayram va ob-havo effektlari: ~30 kadr/s; game rejimida to'xtaydi
        else if ((festiveFx != null || weatherFx != null) && fxRunning) postInvalidateDelayed(33L)
    }

    /** Game rejimida effekt joyida qotadi — kadrlar o'yinga qoladi */
    private var festiveFrozen = 0L

    private fun drawFestive(canvas: Canvas, w: Int, h: Int, now: Long) {
        val fx = festiveFx
        val wx = weatherFx
        if (fx == null && wx == null) return
        festiveFrozen = fxClock
        // yomg'ir, qor, tuman, momaqaldiroq — bayram effektidan ustun; ochiq havo va bulut — bayram bo'lsa bayram
        if (wx != null && (wx.strong || fx == null)) wx.draw(canvas, w, h, festiveFrozen, topEdge)
        else fx?.draw(canvas, w, h, festiveFrozen, topEdge)
    }

    private fun drawDockedBackground(canvas: Canvas, liquid: Boolean, now: Long, rounded: Boolean): Boolean {
        var animate = false
        if (clearActive) {
            // orqa fon olingan — ilova ko'rinadi, faqat yengil parda (blur bo'lsa, pardani oyna o'zi beradi)
            if (!blurActive) drawVeil(canvas, width.toFloat(), height.toFloat())
        } else {
            glass.drawBackground(canvas, width, height, blurActive, phase, rim = !rounded)
            if (rounded) drawDockRim(canvas)
            // xiralashtirish yoqilgan va ishlayapti — fon rasmi uni to'sib qo'ymasin
            if (bgStamp != 0L && !blurActive) {
                val bmp = KeyboardBackground.cachedOrLoad(ime, bgStamp, bgBlur) { invalidate() }
                if (bmp != null) KeyboardBackground.draw(canvas, bmp, width, height, glass.dark, bgDim)
            }
        }
        drawFestive(canvas, width, height, now)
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
                drawGlowOf(canvas, gl, r, (1f - t) * (1f - t) * (1f - t * 0.3f))
            }
            if (glows.isNotEmpty()) animate = true
        }
        return animate
    }

    // ================= yumaloq burchaklar =================

    /** [rx, ry, yon bo'shliq] dp; null — to'g'ri burchak yoki suzuvchi klaviatura */
    private fun cornerSpec(): FloatArray? {
        if (floatingOn || cornerStyle <= 0) return null
        return Corners.spec(cornerStyle, blurActive)
    }

    /** Kartochka shaklida yon tomonlardagi bo'shliq, px */
    private fun cardMargin(): Int {
        val sp = cornerSpec() ?: return 0
        return dp(sp[2]).roundToInt()
    }

    /** Pastki klaviatura shakli: yuqori burchaklari yumaloq (kartochkada pastkilari ham). null — to'g'ri to'rtburchak */
    private fun dockShape(): Path? {
        val sp = cornerSpec() ?: return null
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return null
        val key = ((w.toLong() and 0xFFFF) shl 32) or ((h.toLong() and 0xFFFF) shl 16) or
            (cornerStyle.toLong() shl 1) or (if (blurActive) 1L else 0L)
        if (key != dockKey) {
            dockKey = key
            val m = cardMargin().toFloat()
            val right = w - m
            val rx = minOf(dp(sp[0]), (right - m) / 2f)
            val ry = minOf(dp(sp[1]), h / 2f)
            dockRx = rx
            dockRy = ry
            dockM = m
            val b = if (Corners.roundBottom(cornerStyle, blurActive)) 1f else 0f
            dockRadii[0] = rx; dockRadii[1] = ry; dockRadii[2] = rx; dockRadii[3] = ry
            dockRadii[4] = rx * b; dockRadii[5] = ry * b; dockRadii[6] = rx * b; dockRadii[7] = ry * b
            dockRect.set(m, 0f, right, h.toFloat())
            dockPath.reset()
            dockPath.addRoundRect(dockRect, dockRadii, Path.Direction.CW)
            // shisha qirrasi: chap burchak yoyi → tepa → o'ng burchak yoyi
            dockRimPath.reset()
            dockRimPath.moveTo(m, ry)
            dockOval.set(m, 0f, m + 2f * rx, 2f * ry)
            dockRimPath.arcTo(dockOval, 180f, 90f, false)
            dockRimPath.lineTo(right - rx, 0f)
            dockOval.set(right - 2f * rx, 0f, right, 2f * ry)
            dockRimPath.arcTo(dockOval, 270f, 90f, false)
        }
        return dockPath
    }

    /** Yaltiroq qirra burchak bo'ylab egiladi va pastga tushgan sari so'nadi (yorug'lik tepadan tushgandek) */
    private fun drawDockRim(canvas: Canvas) {
        val col = glass.rimColor
        val key = (dockRy.toBits().toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)
        if (key != dockRimKey || dockRimPaint.shader == null) {
            dockRimKey = key
            dockRimPaint.shader = LinearGradient(0f, 0f, 0f, maxOf(1f, dockRy), col, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        // chiziq qirraning o'rtasida: tashqi yarmi kesiladi, ichkarida asl qalinlik qoladi
        dockRimPaint.strokeWidth = glass.rimWidth * 2f
        canvas.drawPath(dockRimPath, dockRimPaint)
    }

    // ================= bir martalik xabar =================

    private fun maybeShowAnnouncement() {
        if (announceOn || prefs.announceSeen == announceId) return
        // yangi o'rnatilgan yoki xabar sozlamalarda ko'rilgan bo'lsa — chiqmaydi
        if (AppNotice.done(ime)) { prefs.announceSeen = announceId; return }
        announceOn = true
        announceAt = SystemClock.uptimeMillis()
        keyboard.cancelAll()
        invalidate()
    }

    private fun dismissAnnouncement() {
        announceOn = false
        announceDrawn = false
        announceDown = false
        prefs.announceSeen = announceId
        AppNotice.markSeen(ime)
        invalidate()
    }

    /** "Tushunarli" yopadi; 1.5 soniyadan keyin istalgan joyni bosish ham yopadi (karta sig'masa ham qolib ketmaydi) */
    private fun onAnnouncementTouch(e: android.view.MotionEvent) {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                announceDown = announceBtn.contains(e.x, e.y)
                invalidate()
            }
            android.view.MotionEvent.ACTION_UP -> {
                val onBtn = announceBtn.contains(e.x, e.y)
                val late = SystemClock.uptimeMillis() - announceAt >= 1500L
                announceDown = false
                if (onBtn || late) {
                    ime.feedback.key(KeyType.CHAR)
                    dismissAnnouncement()
                } else invalidate()
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                announceDown = false
                invalidate()
            }
        }
    }

    /** Klaviatura ustida: xira parda va o'rtada shisha karta (sarlavha, matn, versiya, "Tushunarli") */
    private fun drawAnnouncement(canvas: Canvas) {
        announceDrawn = false
        if (!announceOn) return
        val l = content.left.toFloat()
        val t = content.top.toFloat()
        val r = content.right.toFloat()
        val b = content.bottom.toFloat()
        // tugmalar joyi (navigatsiya paneli va yon insetlarsiz) — karta shuning o'rtasida turadi
        val areaL = l + content.paddingLeft
        val areaR = r - content.paddingRight
        val areaT = t + content.paddingTop
        val areaB = b - content.paddingBottom
        if (areaR - areaL < dp(120f) || areaB - areaT < dp(100f)) return
        canvas.save()
        val clip = if (floatingOn) floatPath else dockShape()
        if (clip != null) canvas.clipPath(clip)
        announcePaint.color = if (glass.dark) 0xB3000000.toInt() else 0x80000000.toInt()
        canvas.drawRect(l, t, r, b, announcePaint)

        val cw = minOf(areaR - areaL - dp(24f), dp(360f))
        // matn kengligi har doim bir xil (ixcham holatda ham) — qatorlar soni o'zgarmaydi
        val tw = (cw - 2f * dp(18f)).toInt().coerceAtLeast(1)
        announceText.textSize = dp(14.5f)
        announceText.color = glass.text
        val key = (tw.toLong() shl 32) or (glass.text.toLong() and 0xFFFFFFFFL)
        val body = announceLayout?.takeIf { key == announceLayoutKey }
            ?: StaticLayout.Builder.obtain(ANNOUNCE_BODY, 0, ANNOUNCE_BODY.length, announceText, tw)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.12f)
                .build().also {
                    announceLayout = it
                    announceLayoutKey = key
                }
        val titleH = dp(24f)
        // gorizontal holatda klaviatura past — sig'masa ixcham: versiya qatorisiz, kichikroq oraliqlar
        val full = dp(18f) * 2 + titleH + dp(8f) + body.height + dp(4f) + dp(18f) + dp(14f) + dp(42f)
        val compact = full > areaB - areaT - dp(12f)
        val pad = if (compact) dp(12f) else dp(18f)
        val verH = if (compact) 0f else dp(18f)
        val btnH = if (compact) dp(36f) else dp(42f)
        val gap = if (compact) dp(10f) else dp(14f)
        val ch = pad + titleH + dp(8f) + body.height + (if (compact) 0f else dp(4f) + verH) + gap + btnH + pad
        val cx = (areaL + areaR) / 2f
        val top = maxOf(areaT + dp(6f), (areaT + areaB) / 2f - ch / 2f)
        announceCard.set(cx - cw / 2f, top, cx + cw / 2f, top + ch)
        glass.drawGlass(canvas, announceCard, dp(22f), GlassTheme.Fill.BUBBLE, 0f, withShadow = true, rgbRim = false)

        var y = top + pad
        announceTitle.textSize = dp(17.5f)
        announceTitle.color = glass.text
        canvas.drawText(ANNOUNCE_TITLE, cx, y + titleH * 0.78f, announceTitle)
        y += titleH + dp(8f)
        canvas.save()
        canvas.translate(cx - tw / 2f, y)
        body.draw(canvas)
        canvas.restore()
        y += body.height
        if (!compact) {
            y += dp(4f)
            announceSmall.textSize = dp(12f)
            announceSmall.color = glass.textSecondary
            canvas.drawText(announceVersion, cx, y + verH * 0.75f, announceSmall)
            y += verH
        }
        y += gap
        val bw = minOf(cw - 2f * pad, dp(220f))
        announceBtn.set(cx - bw / 2f, y, cx + bw / 2f, y + btnH)
        glass.drawGlass(canvas, announceBtn, btnH / 2f, GlassTheme.Fill.ACCENT, if (announceDown) 1f else 0f, withShadow = false)
        announceTitle.textSize = dp(15.5f)
        announceTitle.color = 0xFFFFFFFF.toInt()
        canvas.drawText("Tushunarli", cx, announceBtn.centerY() - (announceTitle.descent() + announceTitle.ascent()) / 2f, announceTitle)
        canvas.restore()
        announceDrawn = true
    }

    private fun drawTopGlows(canvas: Canvas, liquid: Boolean, now: Long) {
        // yorug'lik shisha orqali o'tganday — tugmalar ustida ham yengil rangli nur
        if (liquid && glows.isNotEmpty()) {
            if (floatingOn) {
                canvas.save()
                canvas.clipPath(floatPath)
            }
            for (gl in glows) {
                val t = ((now - gl.start) / 750f).coerceIn(0f, 1f)
                val r = dp(30f) + dp(70f) * (1f - (1f - t) * (1f - t))
                drawGlowOf(canvas, gl, r, (1f - t) * (1f - t) * 0.42f)
            }
            if (floatingOn) canvas.restore()
        }
    }

    private fun drawTopOverlay(canvas: Canvas) {
        drawOneHandStrip(canvas)
        if (keyboard.visibility == View.VISIBLE) {
            canvas.save()
            canvas.translate((content.left + keyboard.left).toFloat(), (content.top + keyboard.top).toFloat())
            keyboard.drawOverlay(canvas)
            canvas.restore()
        }
    }

    private fun showPanel(p: Panel) {
        val prev = panel
        panel = p
        keyboard.forceCaps = wmsActive && p == Panel.KEYS
        toolbar.mode = when (p) {
            Panel.CLIPBOARD -> ToolbarView.Mode.CLIPBOARD
            Panel.MENU -> ToolbarView.Mode.MENU
            Panel.VOICE -> ToolbarView.Mode.VOICE
            Panel.EDIT -> ToolbarView.Mode.EDIT
            else -> ToolbarView.Mode.NORMAL
        }
        if (prev == Panel.VOICE && p != Panel.VOICE) endVoice()
        if (prev == Panel.TRANSLATE && p != Panel.TRANSLATE) {
            endTranslation()
            translateView.closePicker()
        }
        toolbar.visibility = if (p == Panel.KEYS || p == Panel.CLIPBOARD || p == Panel.MENU || p == Panel.VOICE ||
            p == Panel.EDIT) View.VISIBLE else View.GONE
        clipEditView.visibility = if (p == Panel.CLIP_EDIT) View.VISIBLE else View.GONE
        searchView.visibility = if (p == Panel.EMOJI_SEARCH) View.VISIBLE else View.GONE
        translateView.visibility = if (p == Panel.TRANSLATE) View.VISIBLE else View.GONE
        keyboard.visibility = if (p == Panel.KEYS || p == Panel.EMOJI_SEARCH || p == Panel.TRANSLATE ||
            p == Panel.CLIP_EDIT || p == Panel.VOICE) View.VISIBLE else View.GONE
        emojiPanel.visibility = if (p == Panel.EMOJI) View.VISIBLE else View.GONE
        clipPanel.visibility = if (p == Panel.CLIPBOARD) View.VISIBLE else View.GONE
        menuPanel.visibility = if (p == Panel.MENU) View.VISIBLE else View.GONE
        editPanel.visibility = if (p == Panel.EDIT) View.VISIBLE else View.GONE
        kaomojiPanel.visibility = if (p == Panel.KAOMOJI) View.VISIBLE else View.GONE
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
                if (prev == Panel.EMOJI_SEARCH || prev == Panel.EMOJI || prev == Panel.KAOMOJI) {
                    if (kind != fieldKind) {
                        kind = fieldKind
                        rebuildLayout()
                    }
                }
                keyboard.enterAction = enterActionFor(editorInfo)
                updateAutoShift()
                updateSuggestions()
            }
            Panel.CLIPBOARD -> {
                clipPanel.refresh()
                syncGallery(force = true)
            }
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
            Panel.EDIT -> {
                editSelecting = false
                toolbar.setSuggestions(null, emptyList())
            }
            Panel.KAOMOJI -> kaomojiPanel.rebuild()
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
        keyboard.spaceLabel = when {
            kind != LayoutKind.LETTERS -> ""
            fancyActive -> FancyText.apply(prefs.fancyStyle, lang.label)
            else -> lang.label
        }.let { if (wmsActive && it.isNotEmpty()) "WMS · $it" else it }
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

    // game rejimida animatsiyalar yo'q — har bir kadr o'yinga qoladi
    override val liquidEffects: Boolean get() = prefs.liquidEffects && !gameActive

    private fun drawGlowOf(canvas: Canvas, gl: Glow, radius: Float, alpha: Float) {
        if (gl.rgb != 0) glass.drawGlowColor(canvas, gl.x, gl.y, radius, gl.rgb, alpha)
        else glass.drawGlow(canvas, gl.x, gl.y, radius, gl.color, alpha)
    }

    override fun onTouchGlow(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        lastTouchTime = now
        // RGB: orqadagi nur bosilgan tugmaning o'z rangida
        val rgbColor = if (glass.rgb) glass.rgbColorAt(x) else 0
        glows.add(Glow(x + content.left + keyboard.left, y + content.top + keyboard.top, now, glowColor, rgbColor))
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

    override fun onChar(raw: String, key: Key) {
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
        // chiroyli shrift faqat maydonga yozilganda (bufer tahriri, qidiruv, tarjimonda emas)
        val text = if (panel == Panel.KEYS && fancyActive && raw.any { it.isLetterOrDigit() }) FancyText.apply(prefs.fancyStyle, raw) else raw
        calcUndo = null
        numUndo = null
        if (panel == Panel.CLIP_EDIT) {
            clipEditView.insert(text)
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
        if (editorInfo == null && panel == Panel.KEYS) ensureStarted()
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
        // ".com", "@gmail.com" kabi domenlar: oldingi so'zdan keyin avtomatik qo'yilgan bo'shliqni olib tashlaymiz
        if (!single && autoSpaced && (text[0] == '.' || text[0] == '@') && textBefore(ic).endsWith(" ")) {
            ic.deleteSurroundingText(1, 0)
            cDelete(1)
        }
        val separator = single && !text[0].isLetterOrDigit() && !isApostrophe(text[0])
        if (separator) learnPreviousWord(ic)
        val nf = if (single && text[0] in ",;!?)") autoFormatNumber(ic) else null
        ic.commitText(text, 1)
        cCommit(text)
        if (nf != null) numUndo = Pair(nf.formatted + text, nf.raw)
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
                    clipEditView.insert(" "); return
                }
                KeyType.ENTER -> {
                    clipEditView.insert("\n"); return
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
            clipEditView.backspace()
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
        if (panel == Panel.CLIP_EDIT) {
            clipEditView.moveCursor(dir)
            return
        }
        if (panel == Panel.EMOJI_SEARCH || panel == Panel.TRANSLATE) return
        markEdit()
        autoSpaced = false
        calcUndo = null
        numUndo = null
        ime.sendDownUpKeyEvents(if (dir < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        cReset()
        updateSuggestions()
    }

    override val spaceTrackpad: Boolean get() = prefs.spaceLongPress == 0

    // game rejimida RGB effektlari to'xtaydi — har bir kadr o'yinga qoladi
    override val rgbEffectsAllowed: Boolean get() = !gameActive

    override fun onCursorLine(dir: Int) {
        if (panel == Panel.CLIP_EDIT) {
            clipEditView.moveCursorLine(dir)
            return
        }
        if (panel == Panel.EMOJI_SEARCH || panel == Panel.TRANSLATE) return
        // bir qatorli maydonda tepa/past yo'q (iOS kabi)
        val multi = ((editorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!multi) return
        val ic = ic() ?: return
        // matn chekkasida — fokus boshqa maydonga o'tib ketmasin
        val edge = try {
            if (dir < 0) ic.getTextBeforeCursor(1, 0).isNullOrEmpty() else ic.getTextAfterCursor(1, 0).isNullOrEmpty()
        } catch (_: Exception) { true }
        if (edge) return
        markEdit()
        autoSpaced = false
        calcUndo = null
        numUndo = null
        ime.sendDownUpKeyEvents(if (dir < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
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
    /**
     * O'zimiz yozgan matn (kursor oxirgi marta ma'lum bo'lgandan beri). Ilova matnni bermasa
     * (getTextBeforeCursor → null; ba'zi ilovalar va telefonlarda) — takliflar va kalkulyator shundan ishlaydi.
     */
    private var shadow = ""
    private var hasSelection = false
    /** Biz kutayotgan kursor joyi (-1 — noma'lum) */
    private var cursorPos = -1

    private fun textBefore(ic: InputConnection): String {
        beforeCache?.let { return it }
        Diag.textReads.incrementAndGet()
        val raw = try {
            ic.getTextBeforeCursor(CACHE_LEN, 0)
        } catch (t: Throwable) {
            Diag.textFail.incrementAndGet()
            Diag.error("matnni oʻqish", t)
            null
        }
        val t = when {
            // ilova javob bermadi — o'zimiz yozganimizdan foydalanamiz
            raw == null -> {
                Diag.textNull.incrementAndGet()
                shadow
            }
            // ba'zi muharrirlar matnni bermaydi ("" qaytaradi), garchi biz hozirgina yozgan bo'lsak ham:
            // kursor boshida emasligini bilsak — o'zimiz yozganimiz to'g'riroq
            raw.isEmpty() && shadow.isNotEmpty() && cursorPos != 0 -> {
                Diag.textNull.incrementAndGet()
                shadow
            }
            else -> raw.toString()
        }
        shadow = t
        beforeCache = t
        return t
    }

    private fun cCommit(text: String) {
        beforeCache = beforeCache?.let { (it + text).takeLast(CACHE_LEN) }
        shadow = (shadow + text).takeLast(CACHE_LEN)
        if (cursorPos >= 0) cursorPos += text.length
    }

    private fun cDelete(n: Int) {
        val b = beforeCache
        if (b != null) {
            // nusxa kesilgan bo'lsa (uzun matn) va juda qisqarib qolsa — keyingi safar qayta so'raymiz
            beforeCache = if (b.length >= CACHE_LEN && b.length - n < 48) null else b.dropLast(n.coerceAtMost(b.length))
        }
        shadow = shadow.dropLast(n.coerceAtMost(shadow.length))
        if (cursorPos >= 0) cursorPos = (cursorPos - n).coerceAtLeast(0)
    }

    private fun cReset() {
        beforeCache = null
        shadow = ""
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
        if (keyboard.forceCaps) {
            val t = SystemClock.uptimeMillis()
            if (t - wmsToastAt > 2500L) {
                wmsToastAt = t
                toast("WMS rejimi: faqat KATTA harflar. Oʻchirish — ☰ menyu → WMS")
            }
            return
        }
        val now = SystemClock.uptimeMillis()
        shiftState = when {
            shiftState != 2 && now - lastShiftTap < 400L -> 2   // ikki marta tez bosish = CAPS
            shiftState == 0 -> 1
            else -> 0
        }
        lastShiftTap = if (shiftState == 2) 0L else now
        // KATTA harf maydonida CAPS o'chirildi — bu maydonda qayta majburlamaymiz
        if (shiftState != 2 && capCharsField()) capsCharsOff = true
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
        calcUndo = null
        numUndo = null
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
        ic.beginBatchEdit()
        val nf = autoFormatNumber(ic)
        ic.commitText(" ", 1)
        ic.endBatchEdit()
        cCommit(" ")
        if (nf != null) numUndo = Pair(nf.formatted + " ", nf.raw)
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
        calcUndo = null
        numUndo = null
        learnPreviousWord(ic)
        autoSpaced = false
        autoFormatNumber(ic)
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
        // raqam hozirgina formatlangan — ⌫ asl ko'rinishiga qaytaradi
        val nu = numUndo
        numUndo = null
        if (nu != null && !hasSelection && textBefore(ic).endsWith(nu.first)) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(nu.first.length, 0)
            ic.commitText(nu.second, 1)
            ic.endBatchEdit()
            cDelete(nu.first.length)
            cCommit(nu.second)
            numSkip = nu.second
            calcUndo = null
            updateAutoShift()
            updateSuggestions()
            return
        }
        // kalkulyator javobi hozirgina yozilgan — bitta ⌫ uni butunlay olib tashlaydi ("4+7=" qoladi)
        val undo = calcUndo
        calcUndo = null
        if (undo != null && !hasSelection && textBefore(ic).endsWith(undo)) {
            ic.deleteSurroundingText(undo.length, 0)
            cDelete(undo.length)
            updateAutoShift()
            updateSuggestions()
            return
        }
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
        if (kind != LayoutKind.LETTERS || panel == Panel.EMOJI_SEARCH || panel == Panel.TRANSLATE) return
        if (autoCapAllowed && panel == Panel.KEYS && capCharsField()) {
            // maydon faqat KATTA harf so'raydi (Gboard kabi): CAPS qulflanadi, Shift bilan o'chirsa bo'ladi
            if (!capsCharsOff) {
                shiftState = 2
                keyboard.shiftState = 2
            }
            return
        }
        if (shiftState == 2) return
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
        try {
            computeSuggestions()
        } catch (t: Throwable) {
            // taklif hisoblashdagi xato klaviaturani qulatmasin
            Diag.error("takliflar", t)
            try {
                toolbar.setSuggestions(null, emptyList())
            } catch (_: Throwable) {
            }
        }
    }

    private fun computeSuggestions() {
        if (panel != Panel.KEYS) return
        ensureStarted()
        Diag.suggestRuns.incrementAndGet()
        val ic = ic()
        if (ic == null) {
            toolbar.setSuggestions(null, emptyList())
            return
        }
        val before = textBefore(ic)
        // kalkulyator: "5+7=" — javob taklif qatorida (bosilsa yoziladi), 123 panelida ham
        val cr = if (calcAllowed()) Calc.evaluateBefore(before) else null
        if (cr != null) {
            Diag.calcShown.incrementAndGet()
            toolbar.setSuggestions(cr.expression + "=", listOf(cr.value))
            return
        }
        val word = if (suggestionsAllowed && !kind.isPad) currentWord(before) else ""
        if (word.isEmpty()) {
            // karta / telefon raqami yozilmoqda — taklif qatorida chiroyli ko'rinishi
            val nf = if (numberFormatAllowed()) NumFormat.trailing(before) else null
            if (nf != null) toolbar.setSuggestions(nf.raw, listOf(nf.formatted))
            else toolbar.setSuggestions(null, emptyList())
            return
        }
        val list = ime.suggest.suggest(lang, word, prefs.apostropheStyle == 0)
        val emojis = if (prefs.emojiSuggest) EmojiSuggest.forWord(lang, word, prefs::toneFor) else emptyList()
        if (list.isNotEmpty() || emojis.isNotEmpty()) Diag.suggestShown.incrementAndGet()
        toolbar.setSuggestions(word, list, emojis)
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
        get() = if (!prefs.clipStrip || variant == FieldVariant.PASSWORD || editorInfo == null) null else ime.recentClip()

    override val voiceStatus: String get() = voiceStatusText
    override val voiceLevel: Float get() = voiceLevelValue
    override val voiceLangLabel: String get() = VoiceInput.nameOf(voiceTag())

    private fun voiceTag(): String = prefs.voiceLang.let { if (it == "auto" || it.isBlank()) VoiceInput.tagFor(lang) else it }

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
                // bayram mavzusi ko'rinib turgan bo'lsa — avval uni o'chiramiz
                if (festiveId != null) {
                    prefs.festiveMode = 1
                    toast("Bayram mavzusi oʻchirildi")
                } else if (prefs.themePreset.isNotEmpty()) {
                    // tayyor mavzu tanlangan bo'lsa — avval standart mavzuga qaytamiz
                    prefs.themePreset = ""
                    toast("Standart mavzu")
                } else prefs.theme = (prefs.theme + 1) % 3
                applyTheme(force = true)
                if (panel == Panel.MENU) menuPanel.rebuild()
            }
            ToolbarView.ACTION_HIDE -> ime.requestHideSelf(0)
            ToolbarView.ACTION_BACK -> showPanel(Panel.KEYS)
            ToolbarView.ACTION_LANG -> nextLanguage()
            ToolbarView.ACTION_TRANSLATE -> showPanel(Panel.TRANSLATE)
            ToolbarView.ACTION_VOICE -> startVoice()
            ToolbarView.ACTION_VOICE_STOP -> showPanel(Panel.KEYS)
            ToolbarView.ACTION_VOICE_LANG -> {
                // keyingi til; tinglash yangi til bilan qayta boshlanadi
                val list = VoiceInput.choices.map { it.first }
                val cur = list.indexOf(voiceTag())
                prefs.voiceLang = list[(cur + 1) % list.size]
                voice.stop()
                ic()?.let { if (voiceSegStarted) it.finishComposingText() }
                cReset()
                voiceSegStarted = false
                voiceStatusText = "Gapiring…"
                toolbar.invalidate()
                voice.start(voiceTag())
            }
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
                ClipImages.clear(ime)
                clipPanel.refresh()
            }
            ToolbarView.ACTION_GAME -> {
                // 🎮 bosildi: shu ilovada game rejimini o'chiramiz (☰ menyudan qayta yoqiladi)
                setGameHere(false)
                toast("Game rejimi bu ilovada oʻchirildi. Qayta yoqish: ☰ menyu")
            }
            ToolbarView.ACTION_FLOAT -> {
                setFloating(!floatingOn)
                if (panel == Panel.MENU) menuPanel.rebuild()
            }
            ToolbarView.ACTION_EDIT -> showPanel(Panel.EDIT)
            ToolbarView.ACTION_ONEHAND -> {
                // o'chiq → o'ng qo'l → chap qo'l → o'chiq
                setOneHand(when (prefs.oneHand) {
                    0 -> 2
                    2 -> 1
                    else -> 0
                })
                toolbar.invalidate()
            }
            ToolbarView.ACTION_INCOGNITO -> {
                if (prefs.incognito || !incognitoAuto) {
                    prefs.incognito = !prefs.incognito
                    editorInfo?.let { applyFieldType(it) }
                    toast(if (incognitoActive) "Inkognito yoqildi: soʻzlar oʻrganilmaydi, bufer saqlanmaydi" else "Inkognito oʻchirildi")
                } else {
                    toast("Bu maxfiy oyna — inkognito oʻzi yoqilgan")
                }
                if (panel == Panel.MENU) menuPanel.rebuild()
                toolbar.invalidate()
            }
        }
    }

    // ================= kalkulyator =================

    /** Taklif qatoridan yozilgan javob — darhol ⌫ bosilsa, butunlay o'chiriladi */
    private var calcUndo: String? = null

    /** Raqam hozirgina formatlandi: (yozilgan matn, asl raqam) — ⌫ asliga qaytaradi */
    private var numUndo: Pair<String, String>? = null
    /** ⌫ bilan qaytarilgan raqam — qayta formatlanmaydi */
    private var numSkip: String? = null

    private fun numberFormatAllowed(): Boolean {
        val ei = editorInfo ?: return false
        return prefs.numberFormat && panel == Panel.KEYS && variant == FieldVariant.NORMAL &&
            (ei.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
    }

    /**
     * Bo'shliq / Enter / vergul oldidan: karta yoki telefon raqami bo'lsa — chiroyli ko'rinishga
     * (8600123456789012 → 8600 1234 5678 9012). Formatlangan bo'lsa natija qaytadi.
     */
    private fun autoFormatNumber(ic: InputConnection): NumFormat.Result? {
        if (!numberFormatAllowed()) return null
        val r = NumFormat.trailing(textBefore(ic)) ?: return null
        if (r.raw == numSkip) return null
        ic.deleteSurroundingText(r.raw.length, 0)
        cDelete(r.raw.length)
        ic.commitText(r.formatted, 1)
        cCommit(r.formatted)
        return r
    }

    /** Kalkulyator ishlaydimi: "5+7=" yozilsa javob taklif qatorida chiqadi */
    private fun calcAllowed() = prefs.calculator && variant != FieldVariant.PASSWORD && editorInfo != null

    // ================= ☰ menyu (MenuPanelView.Host) =================

    override fun onMenuChanged(what: String) {
        when (what) {
            "theme" -> applyTheme(force = true)
            "pet" -> applyPet()
            "wms" -> refreshWms()
            "weather" -> {
                updateWeatherFx()
                maybeRefreshWeather(force = true)
                invalidate()
            }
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
            "game" -> refreshGame()
            "gamesize" -> if (gameActive) {
                applySizes()
                rebuildLayout()
            }
            "floating" -> setFloating(prefs.floating)
            "edit" -> showPanel(Panel.EDIT)
            "onehand" -> setOneHand(prefs.oneHand)
            "incognito", "fancy" -> {
                editorInfo?.let { applyFieldType(it) }
                rebuildLayout()
            }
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
        // kalkulyator javobi: "5+7=" → "5+7=12 "
        val cr = if (!isTyped && calcAllowed()) Calc.evaluateBefore(textBefore(ic)) else null
        if (cr != null && cr.value == text) {
            val b = textBefore(ic)
            val out = when {
                b.endsWith(" ") -> "$text "
                // "2 + 2 =" — javobdan oldin ham bo'shliq
                b.length >= 2 && b[b.length - 2] == ' ' -> " $text "
                else -> "$text "
            }
            ic.commitText(out, 1)
            cCommit(out)
            calcUndo = out
            autoSpaced = true
            lastSpaceTime = 0L
            afterSeparator()
            return
        }
        val nf = if (!isTyped) NumFormat.trailing(textBefore(ic)) else null
        if (nf != null && nf.formatted == text) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(nf.raw.length, 0)
            ic.commitText("$text ", 1)
            ic.endBatchEdit()
            cDelete(nf.raw.length)
            cCommit("$text ")
            autoSpaced = true
            lastSpaceTime = 0L
            afterSeparator()
            return
        }
        if (isTyped) {
            if (learningAllowed && text.any { it.isLetter() }) ime.suggest.learn(lang, text)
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
        addRecentEmoji(emoji)
    }

    override val emoji3d: Boolean get() = prefs.emojiStyle == 0

    /** Taklif qatoridagi emoji: so'z qoladi, keyin emoji — "salom 👋 " */
    override fun onEmojiSuggestion(emoji: String) {
        if (emoji.isEmpty()) return
        val ic = ic() ?: return
        ime.feedback.key(KeyType.CHAR)
        markEdit()
        val word = currentWord(textBefore(ic))
        if (word.isNotEmpty() && learningAllowed) ime.suggest.learn(lang, word)
        val t = (if (word.isNotEmpty()) " " else "") + emoji + " "
        ic.commitText(t, 1)
        cCommit(t)
        autoSpaced = true
        lastSpaceTime = 0L
        calcUndo = null
        numUndo = null
        addRecentEmoji(emoji)
        afterSeparator()
    }

    private fun addRecentEmoji(emoji: String) {
        if (incognitoActive) return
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

    override fun onEmojiKaomoji() = showPanel(Panel.KAOMOJI)

    // ================= Kaomoji =================

    override fun onKaomoji(text: String) {
        val ic = ic() ?: return
        markEdit()
        ic.commitText(text, 1)
        cCommit(text)
        autoSpaced = false
        if (incognitoActive) return
        val recents = ArrayList<String>()
        recents.add(text)
        for (r in prefs.recentKaomoji) if (r != text && recents.size < 24) recents.add(r)
        prefs.recentKaomoji = recents
    }

    override fun onKaomojiBackspace() = deleteBackward()

    override fun onKaomojiAbc() = showPanel(Panel.KEYS)

    override fun onKaomojiEmoji() = showPanel(Panel.EMOJI)

    override fun onKaomojiFeedback() = ime.feedback.key(KeyType.CHAR)

    // ================= Matn tahrirlash =================

    override fun onEditFeedback() = ime.feedback.key(KeyType.CHAR)

    override fun onEditAction(action: Int) {
        val ic = ic() ?: return
        markEdit()
        autoSpaced = false
        val sel = editSelecting
        when (action) {
            EditPanelView.LEFT -> sendKey(KeyEvent.KEYCODE_DPAD_LEFT, sel)
            EditPanelView.RIGHT -> sendKey(KeyEvent.KEYCODE_DPAD_RIGHT, sel)
            EditPanelView.UP -> sendKey(KeyEvent.KEYCODE_DPAD_UP, sel)
            EditPanelView.DOWN -> sendKey(KeyEvent.KEYCODE_DPAD_DOWN, sel)
            EditPanelView.LINE_START -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, sel)
            EditPanelView.LINE_END -> sendKey(KeyEvent.KEYCODE_MOVE_END, sel)
            EditPanelView.DOC_START -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, sel, ctrl = true)
            EditPanelView.DOC_END -> sendKey(KeyEvent.KEYCODE_MOVE_END, sel, ctrl = true)
            EditPanelView.SELECT -> editSelecting = !editSelecting
            EditPanelView.SELECT_ALL -> {
                ic.performContextMenuAction(android.R.id.selectAll)
                editSelecting = true
            }
            EditPanelView.COPY -> {
                ic.performContextMenuAction(android.R.id.copy)
                editSelecting = false
                toast("Nusxa olindi")
            }
            EditPanelView.CUT -> {
                ic.performContextMenuAction(android.R.id.cut)
                editSelecting = false
            }
            EditPanelView.PASTE -> {
                ic.performContextMenuAction(android.R.id.paste)
                editSelecting = false
            }
            // oddiy maydonlarda — menyu amali, brauzer kabi joylarda — Ctrl+Z
            EditPanelView.UNDO -> if (!ic.performContextMenuAction(android.R.id.undo)) sendKey(KeyEvent.KEYCODE_Z, false, ctrl = true)
            EditPanelView.REDO -> if (!ic.performContextMenuAction(android.R.id.redo)) sendKey(KeyEvent.KEYCODE_Z, true, ctrl = true)
            EditPanelView.BACKSPACE -> deleteBackward()
        }
        cReset()
        editPanel.invalidate()
    }

    /**
     * Tugma hodisasini yuboradi; belgilash rejimida Shift bosib turilganday (strelkalar matnni belgilaydi),
     * ctrl = true — Ctrl bilan (matn boshi/oxiri, undo).
     */
    private fun sendKey(code: Int, shift: Boolean, ctrl: Boolean = false) {
        val ic = ic() ?: return
        var meta = 0
        if (shift) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (ctrl) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val t = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        fun ev(action: Int, k: Int, m: Int) = KeyEvent(t, t, action, k, 0, m,
            android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
        val shiftMeta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (shift) ic.sendKeyEvent(ev(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shiftMeta))
        if (ctrl) ic.sendKeyEvent(ev(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, meta))
        ic.sendKeyEvent(ev(KeyEvent.ACTION_DOWN, code, meta))
        ic.sendKeyEvent(ev(KeyEvent.ACTION_UP, code, meta))
        if (ctrl) ic.sendKeyEvent(ev(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, if (shift) shiftMeta else 0))
        if (shift) ic.sendKeyEvent(ev(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0))
    }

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

    override fun clipImageList(): List<ClipImages.Img> = if (prefs.clipImages) ClipImages.list(ime) else emptyList()

    override fun onClipImageDelete(img: ClipImages.Img) = ClipImages.delete(img)

    /** Rasmni maydonga qo'yamiz; maydon rasm qabul qilmasa — tizim buferiga ("Qo'yish" orqali) */
    override fun onClipImagePaste(img: ClipImages.Img) {
        val ic = ic() ?: return
        if (!img.file.isFile) {
            clipPanel.refresh()
            return
        }
        val mime = ClipImages.mimeOf(img.file.name)
        val uri = ClipImages.uriOf(ime, img.file)
        val types = editorInfo?.contentMimeTypes
        val accepts = types?.any { android.content.ClipDescription.compareMimeTypes(mime, it) } == true
        if (accepts) {
            val info = android.view.inputmethod.InputContentInfo(uri, android.content.ClipDescription("Rasm", arrayOf(mime)), null)
            val ok = try {
                ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
            } catch (_: Exception) {
                false
            }
            if (ok) {
                showPanel(Panel.KEYS)
                return
            }
        }
        if (ime.copyImageToSystemClipboard(uri, mime)) {
            toast("Bu maydon klaviaturadan rasm qabul qilmaydi. Rasm nusxalandi — maydonni bosib turib “Qoʻyish”ni tanlang")
        } else toast("Rasmni qoʻyib boʻlmadi")
    }

    private var gallerySyncAt = 0L

    /** Galereyada yangi rasm saqlangan bo'lsa — buferga olamiz (fonda) */
    private fun syncGallery(force: Boolean = false) {
        if (!prefs.clipImages || !prefs.galleryLatest || incognitoActive) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - gallerySyncAt < 10_000L) return
        gallerySyncAt = now
        val app = ime.applicationContext
        Thread {
            if (ClipImages.syncGallery(app, prefs)) post { if (panel == Panel.CLIPBOARD) clipPanel.refresh() }
        }.start()
    }

    override fun onClipFeedback() = ime.feedback.key(KeyType.CHAR)

    // ================= Ovoz bilan yozish =================

    private fun toast(msg: String) {
        try {
            android.widget.Toast.makeText(ime, msg, android.widget.Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun startVoice() {
        // Google ovoz oynasi: tanlangan bo'lsa, mikrofon ruxsati bo'lmasa yoki klaviatura ichida xizmat yo'q bo'lsa.
        // (U Google ilovasining ruxsati bilan ishlaydi — bizdan ruxsat so'ramaydi.)
        if (prefs.voiceMode == 1 || !voice.hasPermission() || !voice.isAvailable()) {
            launchVoiceDialog()
            return
        }
        voiceStatusText = "Gapiring…"
        voiceLevelValue = 0f
        voiceSegStarted = false
        showPanel(Panel.VOICE)
        voice.start(voiceTag())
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
        if (wmsActive || (autoCapAllowed && capCharsField() && !capsCharsOff)) t = t.uppercase()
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

    /** Klaviatura ichidagi nutq xizmati bu telefonda ishlamadi — Google ovoz oynasiga o'tamiz va eslab qolamiz */
    override fun onVoiceFallback() {
        if (panel == Panel.VOICE) showPanel(Panel.KEYS)
        prefs.voiceMode = 1
        toast("Google ovoz oynasi orqali yoziladi")
        launchVoiceDialog()
    }

    private fun launchVoiceDialog() {
        VoicePending.expect(lang == Lang.UZC)
        val i = Intent(ime, VoiceActivity::class.java)
            .putExtra(VoiceActivity.EXTRA_LANG, voiceTag())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        try {
            ime.startActivity(i)
        } catch (_: Exception) {
            toast("Ovozli yozishni ochib boʻlmadi")
        }
    }
}
