package uz.mros.keyboard

import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo

class MrosKeyboardService : InputMethodService() {

    lateinit var prefs: Prefs
        private set
    lateinit var suggest: SuggestionEngine
        private set
    lateinit var feedback: Feedback
        private set

    private var root: KeyboardRootView? = null
    /** Maydon ochilganda klaviatura oynasi hali yaratilmagan bo'lsa — ma'lumotini shu yerda saqlab turamiz */
    private var pendingInfo: EditorInfo? = null
    private var clipboard: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }
    private var learnResetSeen = 0L
    private var learnReloadSeen = 0L

    override fun onCreate() {
        super.onCreate()
        Diag.install(this)
        prefs = Prefs(this)
        suggest = SuggestionEngine(this)
        feedback = Feedback(this, prefs)
        learnResetSeen = prefs.sp.getLong("learn_reset", 0L)
        learnReloadSeen = prefs.sp.getLong("learn_reload", 0L)
        suggest.onDictLoaded = { root?.refreshSuggestions() }
        suggest.prepare(prefs.currentLang)
        EmojiData.load(this)
        EmojiImages.init(this)
        UpdateJobService.ensureScheduled(this)
        clipboard = getSystemService(ClipboardManager::class.java)
        try {
            clipboard?.addPrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
    }

    override fun onCreateInputView(): View {
        val r = KeyboardRootView(this)
        root = r
        // ba'zi telefonlarda maydon klaviatura oynasidan oldin ochiladi — ma'lumotini endi beramiz,
        // aks holda kalkulyator, takliflar va maydon turi (raqam, parol) ishlamay qoladi
        val info = pendingInfo
        pendingInfo = null
        if (info != null) r.post { if (root === r) r.onStartInputLate(info) }
        return r
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // Google ovoz oynasidan qaytildi — aytilgan matnni maydonga qo'yamiz
        if (attribute != null) VoicePending.deliver(this, attribute, prefs.wmsFor(attribute.packageName))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!restarting) Updater.maybeCheckInBackground(this)
        if (info == null) return
        val r = root
        if (r != null) r.onStartInput(info, restarting) else pendingInfo = info
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        pendingInfo = null
        try {
            root?.onFinishInput()
        } catch (t: Throwable) {
            Diag.error("maydondan chiqish", t)
        }
        try {
            suggest.save()
        } catch (t: Throwable) {
            Diag.error("soʻzlarni saqlash", t)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        try {
            root?.onSelectionUpdate(newSelStart, newSelEnd)
        } catch (t: Throwable) {
            Diag.error("kursor", t)
        }
    }

    private val touchRegion = android.graphics.Region()

    /**
     * Suzuvchi klaviatura: oyna butun ekranni egallaydi, lekin ilova kichraymaydi (contentTop = oyna balandligi)
     * va faqat klaviatura turgan joy bosiladi — qolgan joy bosilganda ilovaga o'tadi.
     */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val r = root ?: return
        if (!r.isFloating) return
        val decor = window?.window?.decorView ?: return
        val h = decor.height
        if (h <= 0) return
        if (!r.floatingTouchRegion(touchRegion)) return
        outInsets.contentTopInsets = h
        outInsets.visibleTopInsets = h
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(touchRegion)
    }

    /** Landshaftda ham to'liq ekranli tahrir oynasi ochilmasin. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        try {
            clipboard?.removePrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
        suggest.save()
        root = null
        super.onDestroy()
    }

    private val gameCache = HashMap<String, Boolean>()

    /** Ilova o'yinmi? (Play Market'dagi "O'yinlar" toifasi yoki eski isGame belgisi) */
    fun isGameApp(pkg: String?): Boolean {
        if (pkg.isNullOrEmpty() || pkg == packageName) return false
        gameCache[pkg]?.let { return it }
        val r = try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            @Suppress("DEPRECATION")
            ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        } catch (_: Exception) {
            false
        }
        gameCache[pkg] = r
        return r
    }

    /** Sozlamalar oynasida "so'zlarni tozalash" bosilgan bo'lsa — xotiradagilarni ham tozalaymiz. */
    fun checkResets() {
        val token = prefs.sp.getLong("learn_reset", 0L)
        if (token != learnResetSeen) {
            learnResetSeen = token
            suggest.clearLearned()
        }
        // zaxiradan tiklandi — o'rganilgan so'zlar fayldan qayta o'qiladi
        val reload = prefs.sp.getLong("learn_reload", 0L)
        if (reload != learnReloadSeen) {
            learnReloadSeen = reload
            suggest.reloadUser()
        }
    }

    /**
     * IME oynasining foni (navigatsiya paneli ostidagi joy ham shu rangda bo'ladi).
     * true qaytarsa — orqa fon xiralashtirish (blur) ishlayapti.
     */
    private var blurWasOn = false
    private var lightNavApplied: Boolean? = null

    /**
     * @param clear orqa fon olingan (shaffof shisha)
     * @param veil shaffof fondagi parda, %; xiralashtirish ishlasa — uning bo'yog'i shu darajada
     */
    /**
     * [corner] — blur maydonining burchak radiusi (px; 0 — to'g'ri). Android blur'ni oyna fonining
     * burchagiga moslab yumaloqlaydi, faqat bir xil doira radius bo'lsa. [card] — kartochka: yonlari shaffof.
     */
    fun applyWindowStyle(
        g: GlassTheme, wantBlur: Boolean, floating: Boolean = false, clear: Boolean = false, veil: Int = 40,
        corner: Float = 0f, card: Boolean = false,
    ): Boolean {
        val w = window?.window ?: return false
        var blur = false
        if (wantBlur && Build.VERSION.SDK_INT >= 31) {
            val wm = getSystemService(WindowManager::class.java)
            if (wm != null && wm.isCrossWindowBlurEnabled) blur = true
        }
        try {
            if (blur) {
                // bo'yoq juda quyuq bo'lsa (avval 90%), xiralashgan orqa fon deyarli ko'rinmasdi
                val a = if (clear) veil.coerceIn(0, 90) * 255 / 100 else 0xB3
                val tint = (g.blurTint and 0x00FFFFFF) or (a shl 24)
                w.setBackgroundDrawable(
                    if (corner > 0f) GradientDrawable().apply { setColor(tint); cornerRadius = corner }
                    else ColorDrawable(tint)
                )
                if (Build.VERSION.SDK_INT >= 31) w.setBackgroundBlurRadius((40 * resources.displayMetrics.density).toInt())
                blurWasOn = true
            } else {
                // Fonni klaviaturaning o'zi chizadi (navigatsiya paneli ostini ham) — oyna shaffof qoladi
                w.setBackgroundDrawable(ColorDrawable(0))
                if (blurWasOn && Build.VERSION.SDK_INT >= 31) w.setBackgroundBlurRadius(0)
                blurWasOn = false
            }
            // suzuvchi klaviaturada oyna butunlay shaffof — ostidagi ilova ko'rinib turadi
            @Suppress("DEPRECATION")
            w.navigationBarColor = when {
                // suzuvchi / xiralashgan / orqa fon olingan / kartochka: navigatsiya paneli osti ham klaviatura bilan bir xil koʻrinsin
                // (oyna foni yoki klaviaturaning o'zi u yerni ham qoplaydi)
                floating || blur || clear || card -> 0
                else -> g.bgBottom
            }
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
            val wantLight = !g.dark
            if (lightNavApplied == wantLight) return blur
            lightNavApplied = wantLight
            if (Build.VERSION.SDK_INT >= 30) {
                w.insetsController?.setSystemBarsAppearance(
                    if (g.dark) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
            } else {
                @Suppress("DEPRECATION")
                val flags = w.decorView.systemUiVisibility
                @Suppress("DEPRECATION")
                w.decorView.systemUiVisibility = if (g.dark) {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                } else {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
            }
        } catch (_: Exception) {
        }
        return blur
    }

    // ---------------- Bufer tarixi ----------------

    /** Bufer yozuvi: matn va qadalganmi */
    class Clip(val text: String, val pinned: Boolean)

    /** Avval qadalganlar, keyin oxirgi nusxalar */
    fun clipEntries(): List<Clip> {
        val pinned = prefs.pinnedClips
        return pinned.map { Clip(it, true) } + prefs.clips.filter { it !in pinned }.map { Clip(it, false) }
    }

    /** Taklif qatorida ko'rsatiladigan yangi nusxa (5 daqiqa ichida, yopilmagan bo'lsa) */
    fun recentClip(): String? {
        val t = prefs.clipTime
        if (t == 0L || prefs.clipDismissed >= t) return null
        if (System.currentTimeMillis() - t > 5 * 60 * 1000L) return null
        return prefs.clips.firstOrNull()
    }

    fun dismissRecentClip() {
        prefs.clipDismissed = System.currentTimeMillis()
    }

    private fun onClipChanged() {
        val cb = clipboard ?: return
        val text = try {
            val clip = cb.primaryClip
            val desc = clip?.description
            val sensitive = desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
            if (clip == null || clip.itemCount == 0 || sensitive) null
            else {
                val item = clip.getItemAt(0)
                val uri = item.uri
                val imageMime = if (desc == null) null else (0 until desc.mimeTypeCount).map { desc.getMimeType(it) }
                    .firstOrNull { it.startsWith("image/") }
                if (uri != null && imageMime != null && item.text.isNullOrEmpty()) {
                    // rasm: matn sifatida ("content://...") emas, rasm sifatida saqlanadi
                    if (desc?.label?.toString() != ClipImages.LABEL) onClipImage(uri, imageMime)
                    null
                } else item.coerceToText(this)?.toString()
            }
        } catch (_: Exception) {
            null
        } ?: return
        if (text.isBlank() || text.length > 10_000) return
        // inkognito: bufer tarixiga yozilmaydi
        if (root?.incognitoActive == true) return
        val list = ArrayList<String>()
        list.add(text)
        for (c in prefs.clips) if (c != text && list.size < ClipImages.MAX_TEXTS) list.add(c)
        prefs.clips = list
        prefs.clipTime = System.currentTimeMillis()
        root?.onClipboardChanged()
    }

    private fun onClipImage(uri: android.net.Uri, mime: String) {
        if (!prefs.clipImages || root?.incognitoActive == true) return
        val app = applicationContext
        Thread {
            val f = ClipImages.importFrom(app, uri, mime, false)
            if (f != null) android.os.Handler(android.os.Looper.getMainLooper()).post { root?.onClipboardChanged() }
        }.start()
    }

    /** Rasmni tizim buferiga qo'yadi (maydon klaviaturadan rasm qabul qilmasa — "Qo'yish" orqali) */
    fun copyImageToSystemClipboard(uri: android.net.Uri, mime: String): Boolean = try {
        val cd = android.content.ClipData(android.content.ClipDescription(ClipImages.LABEL, arrayOf(mime)),
            android.content.ClipData.Item(uri))
        clipboard?.setPrimaryClip(cd)
        true
    } catch (_: Exception) {
        false
    }

    fun pinClip(text: String, pin: Boolean) {
        val list = prefs.pinnedClips.filter { it != text }
        prefs.pinnedClips = if (pin) listOf(text) + list else list
    }

    fun removeClip(text: String) {
        prefs.clips = prefs.clips.filter { it != text }
        prefs.pinnedClips = prefs.pinnedClips.filter { it != text }
    }

    /** Tahrirlangan matn eski o'rnini egallaydi (qadalgan bo'lsa — qadalganicha qoladi) */
    fun replaceClip(old: String, new: String) {
        if (new.isBlank()) {
            removeClip(old)
            return
        }
        prefs.clips = prefs.clips.map { if (it == old) new else it }.distinct()
        prefs.pinnedClips = prefs.pinnedClips.map { if (it == old) new else it }.distinct()
    }

    /** Qadalganlar qoladi */
    fun clearClips() {
        prefs.clips = emptyList()
    }
}
