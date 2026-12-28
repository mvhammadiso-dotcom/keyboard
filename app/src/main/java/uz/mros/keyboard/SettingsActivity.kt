package uz.mros.keyboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** iOS Settings uslubidagi sozlamalar oynasi (kodda yasalgan, XML'siz). */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private var dark = false
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).toInt()

    private val accent = 0xFF0A84FF.toInt()
    private val green = 0xFF34C759.toInt()
    private val red = 0xFFFF3B30.toInt()
    private val textColor get() = if (dark) Color.WHITE else 0xFF0B0B0F.toInt()
    private val subColor get() = if (dark) 0x99EBEBF5.toInt() else 0x993C3C43.toInt()
    private val sepColor get() = if (dark) 0x26FFFFFF else 0x1F3C3C43

    // iOS ikonka ranglari
    private val cBlue = 0xFF0A84FF.toInt()
    private val cIndigo = 0xFF5E5CE6.toInt()
    private val cTeal = 0xFF30B0C7.toInt()
    private val cGreen = 0xFF34C759.toInt()
    private val cOrange = 0xFFFF9500.toInt()
    private val cPink = 0xFFFF2D55.toInt()
    private val cRed = 0xFFFF3B30.toInt()
    private val cPurple = 0xFFAF52DE.toInt()
    private val cGray = 0xFF8E8E93.toInt()
    private val cYellow = 0xFFFFCC00.toInt()

    private lateinit var statusTitle: TextView
    private lateinit var statusSub: TextView
    private lateinit var step1Btn: TextView
    private lateinit var step2Btn: TextView

    private var updateSub: TextView? = null
    private var updateTile: GlassIcon? = null
    private var fontSub: TextView? = null
    private var bgSub: TextView? = null
    private var emojiSegPaint: ((Int) -> Unit)? = null
    private var checking = false
    private var installing = false
    private var pendingInstall: Updater.Release? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        dark = isDarkTheme()
        buildUi()
        UpdateJobService.ensureScheduled(this)
        if (!prefs.sp.getBoolean("notif_asked", false)) {
            prefs.sp.edit().putBoolean("notif_asked", true).apply()
            askNotificationPermission()
        }
        if (!handleOpen(intent)) maybeShowGuide()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpen(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        petStatusSub?.text = KeyboardCat.describe(prefs.petChars)
        if (weatherSub != null) refreshWeatherUi()
        val p = pendingInstall
        if (p != null && packageManager.canRequestPackageInstalls()) startInstall(p)
    }

    /** Bildirishnomadan ochilganda: yangilanish yoki qo'llanma. */
    private fun handleOpen(i: Intent?): Boolean {
        val what = i?.getStringExtra(Notifier.EXTRA_OPEN) ?: return false
        i.removeExtra(Notifier.EXTRA_OPEN)
        when (what) {
            Notifier.OPEN_UPDATE -> checkUpdates(true)
            OPEN_MIC -> askMicPermission(fromKeyboard = true)
            Notifier.OPEN_GUIDE -> {
                // "Yangilandi" bildirishnomasi — faqat yangiliklar
                prefs.lastSeenVersion = Updater.currentVersion(this)
                showNews(true)
            }
            else -> return false
        }
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refreshStatus()
    }

    // ======================= UI =======================

    /** Qidiruv uchun: har bir bo'lim va undagi qatorlar */
    private class SectionRef(val title: String, val wrap: LinearLayout, val card: LinearLayout, val footer: TextView?)

    private val sections = ArrayList<SectionRef>()
    private var curSection: SectionRef? = null
    private val searchIndex = HashMap<View, String>()
    private var statusCard: View? = null
    private var emptyView: TextView? = null
    private var titleView: TextView? = null
    private var morph: GlassMorphSearch? = null

    private fun buildUi() {
        sections.clear()
        searchIndex.clear()
        curSection = null
        val root = FrameLayout(this)
        root.background = GlassBackdrop(dark)
        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16f), dp(8f), dp(16f), dp(40f))
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val pad = systemPadding(insets)
            // Android 15+ (edge-to-edge): oyna klaviatura chiqqanda kichraymaydi va maydon klaviatura ostida qolardi.
            // Ro'yxatni klaviatura balandligicha qisqartiramiz — ScrollView yozilayotgan maydonni o'zi tepaga suradi
            val ime = imeBottom(insets)
            val lp = v.layoutParams as FrameLayout.LayoutParams
            if (lp.bottomMargin != ime) {
                lp.bottomMargin = ime
                v.layoutParams = lp
            }
            v.setPadding(0, pad[0], 0, if (ime > 0) 0 else pad[1])
            insets
        }

        // Sarlavha + suyuq shisha qidiruv tugmasi
        val header = FrameLayout(this)
        val title = TextView(this).apply {
            text = "Sozlamalar"
            textSize = 32f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textColor)
            setPadding(dp(4f), 0, 0, 0)
        }
        titleView = title
        header.addView(title, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.CENTER_VERTICAL))
        val m = GlassMorphSearch(this, dark, "Sozlamani qidirish…")
        m.onProgress = { p ->
            title.alpha = 1f - p
            title.translationX = -dp(14f) * p.toFloat()
        }
        m.onQuery = { q -> applyFilter(q) }
        header.addView(m, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL))
        morph = m
        col.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(14f); bottomMargin = dp(10f)
        })

        buildStatusCard(col)

        emptyView = TextView(this).apply {
            text = "Hech narsa topilmadi"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(subColor)
            setPadding(0, dp(40f), 0, dp(40f))
            visibility = View.GONE
        }
        col.addView(emptyView)

        // YANGILANISHLAR
        val upd = section(col, "YANGILANISHLAR",
            if (Updater.isSamsung) "Yangilanish oʻrnatilmasa — ${Updater.SAMSUNG_HINT}" else null)
        val spin = GlassIcon(this, R.drawable.gi_tile_green, 40f, { c, x, y, s, p -> Icons.sync(c, x, y, s, p) }, spin = true)
        updateTile = spin
        val updRow = row(upd, spin, "Yangilanishlarni tekshirish", updateStatusText(), chevron())
        updateSub = subtitleOf(updRow)
        updRow.setOnClickListener { checkUpdates(true) }
        separator(upd)
        switchRow(upd, gi(R.drawable.gi_download), "Avtomatik yangilash",
            "Wi-Fi'da yangi versiyani oʻzi yuklab oʻrnatadi", prefs.autoUpdate) {
            prefs.autoUpdate = it
            UpdateJobService.ensureScheduled(this)
        }
        separator(upd)
        switchRow(upd, gi(R.drawable.gi_bell), "Yangilanish bildirishnomalari",
            "Yangi versiya chiqsa xabar beradi", prefs.updateNotify) {
            prefs.updateNotify = it
            if (it) askNotificationPermission()
            UpdateJobService.ensureScheduled(this)
        }
        separator(upd)
        row(upd, gi(R.drawable.gi_sparkle), "Yangiliklar",
            "Faqat shu versiyada nima yangi", chevron()).setOnClickListener { showNews(false) }
        separator(upd)
        row(upd, gi(R.drawable.gi_guide), "Qoʻllanma",
            "Barcha imkoniyatlar va ularni qanday ishlatish", chevron()).setOnClickListener { showGuide() }
        separator(upd)
        row(upd, gi(R.drawable.gi_send), "Kamchilik yozish",
            "Xato yoki taklifni yuborish", chevron()).setOnClickListener { AppNotice.report(this) }
        separator(upd)
        val diagRow = row(upd, gi(R.drawable.gi_info), "Xatoliklar hisoboti", diagSubtitle(), chevron())
        diagRow.setOnClickListener { showDiag(subtitleOf(diagRow)) }

        // REJIMLAR: suzuvchi klaviatura va game
        val modes = section(col, "REJIMLAR",
            "Suzuvchi klaviatura: pastki tutqichdan surib koʻchiring, oʻng burchakdan choʻzib kattalashtiring, ⤓ — joyiga qaytaradi. " +
                "Game rejimi oʻyinlarda oʻzi yoqiladi: takliflar va animatsiyalarsiz, ixcham va tez. " +
                "Bir qoʻlda: klaviatura bir chetga suriladi, boʻsh tomondagi ⇄ — boshqa tomonga, ↔ — toʻliq kenglik. " +
                "WMS rejimi: faqat KATTA harflar — ombor (WMS) ilovalaridagi kodlar uchun; takliflar va soʻz oʻrganish oʻchadi, " +
                "boʻsh joyda “WMS” yozuvi turadi.")
        switchRow(modes, gi(R.drawable.gi_floating), "Suzuvchi klaviatura",
            "Ekranning istalgan joyiga koʻchiring", prefs.floating) {
            prefs.floating = it
            prefs.floatStamp = System.currentTimeMillis()
        }
        separator(modes)
        sliderRow(modes, gi(R.drawable.gi_size), "Suzuvchi kengligi", 45, 100, prefs.floatScale.coerceIn(45, 100), "%") {
            prefs.floatScale = it
            prefs.floatStamp = System.currentTimeMillis()
        }
        separator(modes)
        row(modes, gi(R.drawable.gi_move), "Joyini tiklash", "Pastga, oʻrtaga qaytaradi", chevron()).setOnClickListener {
            prefs.floatX = 0.5f
            prefs.floatY = 0.12f
            prefs.floatStamp = System.currentTimeMillis()
            toast("Joyi tiklandi")
        }
        separator(modes)
        segmentRow(modes, gi(R.drawable.gi_game), "Game rejimi",
            listOf("Avto", "Doim", "Oʻchiq"), prefs.gameMode) { prefs.gameMode = it }
        separator(modes)
        switchRow(modes, gi(R.drawable.gi_compact), "Game: ixcham klaviatura",
            "Oʻyin ekrani kamroq toʻsiladi", prefs.gameCompact) { prefs.gameCompact = it }
        separator(modes)
        val gameRow = row(modes, gi(R.drawable.gi_apps), "Game ilovalar roʻyxati", gameListText(), chevron())
        gameRow.setOnClickListener {
            if (prefs.gameApps.isEmpty() && prefs.noGameApps.isEmpty()) {
                toast("Roʻyxat boʻsh. Klaviaturada ☰ → “Shu ilovada game”")
                return@setOnClickListener
            }
            dialog().setTitle("Game roʻyxatini tozalash?")
                .setMessage("Qoʻlda yoqilgan va oʻchirilgan ilovalar unutiladi, oʻyinlar yana avtomatik aniqlanadi.")
                .setPositiveButton("Tozalash") { _, _ ->
                    prefs.gameApps = emptySet()
                    prefs.noGameApps = emptySet()
                    subtitleOf(gameRow)?.text = gameListText()
                    toast("Tozalandi")
                }
                .setNegativeButton("Bekor", null)
                .show()
        }

        separator(modes)
        switchRow(modes, tile(cIndigo) { c, x, y, sz, pt ->
            pt.style = Paint.Style.FILL
            pt.textSize = sz * 0.6f
            c.drawText("AB", x, y - (pt.descent() + pt.ascent()) / 2f, pt)
        }, "WMS rejimi — hamma ilovalarda", "Faqat KATTA harflar yoziladi (kodlar, SKU, joy raqamlari). " +
            "Faqat bitta ilovada kerak boʻlsa: klaviaturada ☰ → WMS rejimi → “Bu ilova”", prefs.wmsAll) { prefs.wmsAll = it }
        separator(modes)
        val wmsRow = row(modes, gi(R.drawable.gi_apps), "WMS ilovalar roʻyxati", wmsListText(), chevron())
        wmsRow.setOnClickListener {
            if (prefs.wmsApps.isEmpty()) {
                toast("Roʻyxat boʻsh. Klaviaturada ☰ → WMS rejimi → “Bu ilova”")
                return@setOnClickListener
            }
            dialog().setTitle("WMS roʻyxatini tozalash?")
                .setMessage(wmsAppNames())
                .setPositiveButton("Tozalash") { _, _ ->
                    prefs.wmsApps = emptySet()
                    subtitleOf(wmsRow)?.text = wmsListText()
                    toast("Tozalandi")
                }
                .setNegativeButton("Bekor", null)
                .show()
        }
        separator(modes)
        segmentRow(modes, gi(R.drawable.gi_onehand), "Bir qoʻlda yozish",
            listOf("Oʻchiq", "Chap qoʻl", "Oʻng qoʻl"), prefs.oneHand) { prefs.oneHand = it }
        separator(modes)
        sliderRow(modes, gi(R.drawable.gi_size), "Bir qoʻl: kenglik", 60, 95, prefs.oneHandWidth.coerceIn(60, 95), "%") {
            prefs.oneHandWidth = it
        }
        separator(modes)
        switchRow(modes, gi(R.drawable.gi_incognito), "Inkognito",
            "Soʻz oʻrganmaydi, buferga va soʻnggi emojilarga yozmaydi", prefs.incognito) { prefs.incognito = it }
        separator(modes)
        switchRow(modes, gi(R.drawable.gi_shield), "Maxfiy oynada avto-inkognito",
            "Brauzerning inkognito oynasida oʻzi yoqiladi", prefs.incognitoAuto) { prefs.incognitoAuto = it }

        // TILLAR
        val langs = section(col, "TILLAR", "Til almashtirish: boʻsh joy tugmasini bosib turing yoki yuqoridagi 🌐 belgisini bosing.")
        val palette = listOf(cBlue, cTeal, cRed, cIndigo, cOrange, cGray, cGreen, cPurple, cPink)
        var first = true
        for (l in Lang.values()) {
            if (!first) separator(langs)
            first = false
            val check = TextView(this).apply {
                text = "✓"
                textSize = 19f
                setTextColor(accent)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            check.visibility = if (l in prefs.languages) View.VISIBLE else View.INVISIBLE
            val row = row(langs, tile(palette[l.ordinal % palette.size]) { c, x, y, s, p ->
                p.textSize = s * (if (l.short.length > 2) 0.5f else 0.62f)
                p.style = Paint.Style.FILL
                c.drawText(l.short, x, y - (p.descent() + p.ascent()) / 2f, p)
            }, l.title, null, check)
            searchIndex[row] = l.title + " " + l.short + " til"
            row.setOnClickListener {
                val list = prefs.languages.toMutableList()
                if (l in list) {
                    if (list.size <= 1) {
                        toast("Kamida bitta til qolishi kerak")
                        return@setOnClickListener
                    }
                    list.remove(l)
                } else list.add(l)
                prefs.languages = Lang.values().filter { it in list }
                check.visibility = if (l in prefs.languages) View.VISIBLE else View.INVISIBLE
            }
        }

        // OVOZ VA TARJIMON
        val vt = section(col, "OVOZ VA TARJIMON",
            "“Klaviaturada” — matn gapirayotganda yoziladi (mikrofon ruxsati kerak). Ishlamasa, “Google oynasi” ni tanlang — " +
                "u har qanday telefonda ishlaydi. Tarjimon klaviaturadagi 文A tugmasi bilan ochiladi.")
        segmentRow(vt, gi(R.drawable.gi_mic), "Ovozli yozish usuli",
            listOf("Klaviaturada", "Google oynasi"), prefs.voiceMode) { prefs.voiceMode = it }
        separator(vt)
        val voiceRow = row(vt, gi(R.drawable.gi_voice), "Ovozli yozish tili", voiceLangText(), chevron())
        voiceRow.setOnClickListener { pickVoiceLang(subtitleOf(voiceRow)) }
        separator(vt)
        val micRow = row(vt, gi(R.drawable.gi_shield), "Mikrofon ruxsati", micText(), chevron())
        micSub = subtitleOf(micRow)
        micRow.setOnClickListener { askMicPermission(fromKeyboard = false) }
        separator(vt)
        val fromRow = row(vt, gi(R.drawable.gi_translate), "Tarjima: qaysi tildan", Translator.nameOf(prefs.translateFrom), chevron())
        fromRow.setOnClickListener { pickTranslateLang(true, subtitleOf(fromRow)) }
        separator(vt)
        val toRow = row(vt, gi(R.drawable.gi_language), "Tarjima: qaysi tilga", Translator.nameOf(prefs.translateTo), chevron())
        toRow.setOnClickListener { pickTranslateLang(false, subtitleOf(toRow)) }

        // KO'RINISH
        val look = section(col, "KOʻRINISH", "Mavzu ilova va klaviaturaga birga qoʻllanadi.")
        val themeChanged = { if (isDarkTheme() != dark) window.decorView.postDelayed({ if (!isFinishing) recreate() }, 420L) }
        var autoTheme: IosSwitch? = null
        switchRowRef(look, gi(R.drawable.gi_palette), "Qorongʻi mavzu", null, dark, night = true) {
            prefs.theme = if (it) 2 else 1
            autoTheme?.setChecked(false, true)
            themeChanged()
        }
        separator(look)
        autoTheme = switchRowRef(look, gi(R.drawable.gi_palette), "Telefon mavzusiga moslash", null, prefs.theme == 0) {
            prefs.theme = if (it) 0 else if (dark) 2 else 1
            themeChanged()
        }.first
        separator(look)
        switchRow(look, gi(R.drawable.gi_liquid), "Suyuq effektlar",
            "Jele animatsiya, suv toʻlqini, yorugʻlik", prefs.liquidEffects) { prefs.liquidEffects = it }
        separator(look)
        switchRow(look, gi(R.drawable.gi_popup), "Tugma baloni", "Bosilgan harf kattalashib koʻrinadi", prefs.keyPopup) { prefs.keyPopup = it }
        separator(look)
        switchRow(look, gi(R.drawable.gi_numbers), "Raqamlar qatori", null, prefs.numberRow) { prefs.numberRow = it }
        separator(look)
        emojiSegPaint = segmentRow(look, gi(R.drawable.gi_emoji), "Emoji uslubi",
            listOf("3D Noto", "Tizim", "Shaxsiy"), prefs.emojiStyle, canSelect = { i ->
                if (i == 2 && !CustomFont.exists(this)) {
                    toast("Avval shrift faylini yuklang")
                    pickFont()
                    false
                } else true
            }) { prefs.emojiStyle = it }
        separator(look)
        segmentRow(look, gi(R.drawable.gi_emoji), "Emoji teri rangi (hammasiga)",
            listOf("✋", "✋🏻", "✋🏼", "✋🏽", "✋🏾", "✋🏿"), prefs.defaultTone) {
            prefs.setAllTones(it)
        }
        separator(look)
        val cornerRow = row(look, tile(cBlue) { c, x, y, sz, pt ->
            // yumaloq burchak belgisi: ╭
            val r = sz * 0.34f
            pt.style = Paint.Style.STROKE
            pt.strokeWidth = sz * 0.13f
            pt.strokeCap = Paint.Cap.ROUND
            val path = android.graphics.Path()
            path.moveTo(x - r, y + r)
            path.arcTo(android.graphics.RectF(x - r, y - r, x + r, y + r), 180f, 90f, false)
            path.lineTo(x + r, y - r)
            c.drawPath(path, pt)
            pt.style = Paint.Style.FILL
        }, "Klaviatura burchaklari", Corners.label(prefs.cornerStyle), chevron())
        cornerRow.setOnClickListener { pickCorner(subtitleOf(cornerRow)) }
        separator(look)
        switchRow(look, gi(R.drawable.gi_frost_keyboard), "Orqa fonni olish (shaffof shisha)",
            "Klaviatura orqasidagi ilova koʻrinadi. Oʻchirsangiz — fon rangi qaytadi. ☰ menyuda ham bor", prefs.clearBg) {
            prefs.clearBg = it
        }
        separator(look)
        sliderRow(look, gi(R.drawable.gi_dim), "Shaffof fon pardasi", 0, 90, prefs.clearBgVeil.coerceIn(0, 90), "%") {
            prefs.clearBgVeil = it
        }
        separator(look)
        val blurOk = Build.VERSION.SDK_INT >= 31 &&
            getSystemService(android.view.WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        switchRow(look, gi(R.drawable.gi_blur), "Orqa fonni xiralashtirish",
            if (blurOk) "Orqadagi ilova xiralashib koʻrinadi (fon rasmi oʻrniga)"
            else "Bu telefonda hozir ishlamaydi: Android 12+ va telefon qoʻllashi kerak (quvvat tejash oʻchiq boʻlsin). " +
                "Oʻrniga “Orqa fonni olish”ni yoqing", prefs.blur) { prefs.blur = it }

        // MAVZULAR
        val themesSec = section(col, "MAVZULAR",
            "Bayram mavzusi (Avto): Yangi yil 🎄 15-dekabr – 14-yanvar (qor, archa chiroqlari), Navroʻz 🌷 14–28-mart (gulbarglar, lolalar), " +
                "Ramazon 🌙 — Ramazon oyi va Hayitning 3 kuni (oy, yulduzlar) — oʻz vaqtida oʻzi yoqiladi. Istalgan paytda qoʻlda ham tanlash mumkin. " +
                "Tayyor mavzular: gradient fon, shisha tugmalar va oʻz rangi. “Standart” — yuqoridagi Avto / Yorugʻ / Qorongʻi sozlamasiga qarab. " +
                "RGB — tugmalar atrofida kamalak nur (har qanday mavzu bilan): bosilgan tugma oʻz rangida yonadi, bosib turilsa geymer klaviaturasi kabi rang almashadi. " +
                "Effektlar: Toʻlqin — ranglar tugmalar boʻylab oqadi, Nafas — sekin yonib-oʻchadi, Tarqalish — bosilgan tugmadan rangli halqa yoyiladi. " +
                "Toʻlqin va Nafas batareyani biroz koʻproq sarflaydi; game rejimida effektlar toʻxtaydi.")
        festiveSeg = segmentRow(themesSec, gi(R.drawable.gi_palette), "Bayram mavzusi", Festive.MODE_LABELS, prefs.festiveMode) {
            prefs.festiveMode = it
            val now = Festive.active(it)
            if (now != null) toast("${Festive.nameOf(now)} mavzusi yoqildi")
        }
        separator(themesSec)
        buildThemeGallery(themesSec)
        separator(themesSec)
        switchRow(themesSec, gi(R.drawable.gi_rgb), "RGB tugmalar", "Kamalak qirralar; bosilganda tugma oʻz rangida yonadi, bosib turilsa rang almashadi", prefs.rgbKeys) {
            prefs.rgbKeys = it
            themePreviews.forEach { v -> v.invalidate() }
        }
        separator(themesSec)
        segmentRow(themesSec, gi(R.drawable.gi_rgb), "RGB effekti", listOf("Statik", "Toʻlqin", "Nafas", "Tarqalish"), prefs.rgbMode) {
            prefs.rgbMode = it
        }

        // OB-HAVO EFFEKTI
        val wSec = section(col, "OB-HAVO EFFEKTI",
            "Klaviatura orqasida hozirgi ob-havo: yomgʻir tomchilari, qor, momaqaldiroq (chaqmoq bilan), tuman, bulutlar, " +
                "kunduzi quyosh, tunda yulduzlar. Har 30 daqiqada yangilanadi (internet kerak). Yomgʻir, qor va tuman bayram mavzusidan ustun turadi; " +
                "game rejimida toʻxtaydi. Ob-havo uchun faqat shahar koordinatasi Open-Meteo xizmatiga yuboriladi — yozgan matningiz hech qayerga yuborilmaydi.")
        val (wSw, wSub) = switchRowRef(wSec, iconWeather(), "Ob-havo effekti", Weather.statusText(prefs), prefs.weatherOn) { on ->
            if (on && prefs.weatherCity.isEmpty()) {
                // shahar tanlanmagan — avval tanlatamiz
                weatherSwitch?.setChecked(false, false)
                pickWeatherCity()
            } else {
                prefs.weatherOn = on
                if (on) refreshWeatherNow()
            }
        }
        weatherSwitch = wSw
        weatherSub = wSub
        separator(wSec)
        val cityRow = row(wSec, tile(cTeal) { c, x, y, sz, pt -> Icons.globe(c, x, y, sz, pt) }, "Shahar",
            prefs.weatherCity.ifEmpty { "Tanlanmagan" }, chevron())
        weatherCitySub = subtitleOf(cityRow)
        cityRow.setOnClickListener { pickWeatherCity() }

        // KLAVIATURA MUSHUGI
        val petSec = section(col, "KLAVIATURA MUSHUGI",
            "Mushuk boʻsh joy tugmasida yashaydi: yozganingizga qaraydi, Enter bosilsa sakraydi, ⌫ bosilsa qulogʻini yotqizadi, " +
                "20 soniya yozmasangiz uxlab qoladi, baʼzan u yoqdan-bu yoqqa yuradi. Har bir harf uni oʻstiradi: Mushukcha → Yosh mushuk (1 000) → " +
                "Mushuk (5 000) → Katta mushuk (20 000) → Qirol mushuk 👑 (50 000). Inkognitoda harflar sanalmaydi, game rejimida qimirlamaydi.")
        val (_, petSub) = switchRowRef(petSec, iconCat(), "Mushuk", KeyboardCat.describe(prefs.petChars), prefs.petOn) {
            prefs.petOn = it
        }
        petStatusSub = petSub
        separator(petSec)
        segmentRow(petSec, tile(cOrange) { c, x, y, sz, pt -> drawCatFace(c, x, y, sz, pt) }, "Rangi", KeyboardCat.COATS, prefs.petCoat) {
            prefs.petCoat = it
        }

        // CHIROYLI SHRIFT
        val fancySec = section(col, "CHIROYLI SHRIFT",
            "Tanlangan uslubda yoziladi — Instagram nik va bio, Telegram uchun. Faqat lotin harflari va raqamlar oʻzgaradi. " +
                "Klaviaturada ☰ → “Chiroyli shrift” bosib ham almashtirsa boʻladi.")
        buildFancyList(fancySec)

        // FON RASMI
        val bgSec = section(col, "FON RASMI",
            "Galereyadan istalgan rasmni klaviatura foniga qoʻying. “Parda” harflar yaxshi koʻrinishi uchun rasmni qoraytiradi (oq mavzuda — oqartiradi).")
        val bgRow = row(bgSec, gi(R.drawable.gi_wallpaper), "Rasm tanlash", bgStatusText(), chevron())
        bgSub = subtitleOf(bgRow)
        bgRow.setOnClickListener { pickBackground() }
        separator(bgSec)
        sliderRow(bgSec, gi(R.drawable.gi_dim), "Parda", 0, 80, prefs.bgDim, "%") { prefs.bgDim = it }
        separator(bgSec)
        switchRow(bgSec, gi(R.drawable.gi_liquid), "Rasmni xiralashtirish", null, prefs.bgBlur) { prefs.bgBlur = it }
        separator(bgSec)
        actionRow(bgSec, gi(R.drawable.gi_delete), "Fon rasmini olib tashlash", red) {
            if (!KeyboardBackground.exists(this)) {
                toast("Fon rasmi qoʻyilmagan")
                return@actionRow
            }
            KeyboardBackground.remove(this)
            prefs.bgStamp = 0L
            bgSub?.text = bgStatusText()
            toast("Olib tashlandi")
        }

        // SHAXSIY SHRIFT
        val fontSec = section(col, "SHAXSIY SHRIFT",
            "Telefoningizdagi .ttf yoki .otf emoji shriftini tanlang — u klaviaturaning emoji panelida ishlatiladi. " +
                "Boshqa ilovalarning matn maydonida emoji oʻsha ilovaning shriftida koʻrinadi.")
        val fontRow = row(fontSec, gi(R.drawable.gi_font), "TTF fayl yuklash",
            fontStatusText(), chevron())
        fontSub = subtitleOf(fontRow)
        fontRow.setOnClickListener { pickFont() }
        separator(fontSec)
        actionRow(fontSec, gi(R.drawable.gi_delete), "Shriftni oʻchirish", red) {
            if (!CustomFont.exists(this)) {
                toast("Shrift yuklanmagan")
                return@actionRow
            }
            CustomFont.remove(this)
            prefs.fontStamp = System.currentTimeMillis()
            if (prefs.emojiStyle == 2) prefs.emojiStyle = 0
            emojiSegPaint?.invoke(prefs.emojiStyle)
            fontSub?.text = fontStatusText()
            toast("Oʻchirildi")
        }

        // O'LCHAM
        val size = section(col, "OʻLCHAM VA JOYLASHUV", "Klaviatura telefonning pastki tugmalariga tegib qolsa, “Pastdan masofa”ni oshiring.")
        sliderRow(size, gi(R.drawable.gi_height), "Balandlik",
            80, 140, prefs.heightPercent, "%") { prefs.heightPercent = it }
        separator(size)
        sliderRow(size, gi(R.drawable.gi_offset), "Pastdan masofa",
            0, 48, prefs.bottomOffset, " dp") { prefs.bottomOffset = it }

        // YOZISH
        val typing = section(col, "YOZISH", "Nuqtani bosib turing — .com .uz .ru mail.ru @gmail.com kabi domenlar chiqadi. " +
            "Yuqoridagi ⌶ tugmasi — matn tahrirlash paneli: belgilash, nusxa, kesish, qoʻyish, bekor qilish. " +
                "Boʻshliqni bosib turing — iOS kabi trackpad: barmoqni oʻngga, chapga, tepaga, pastga surib kursorni yuring.")
        switchRow(typing, gi(R.drawable.gi_autocap), "Avtomatik bosh harf", null, prefs.autoCap) { prefs.autoCap = it }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_space), "Ikki boʻshliq = nuqta", null, prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_bulb), "Soʻz takliflari", null, prefs.suggestions) { prefs.suggestions = it }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_emoji), "Emoji takliflari",
            "Soʻz yozilganda yonida emoji chiqadi: salom → 👋, yurak → ❤️", prefs.emojiSuggest) { prefs.emojiSuggest = it }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_brain), "Soʻzlarni oʻrganish",
            "Siz yozgan soʻzlar takliflarga qoʻshiladi", prefs.learnWords) { prefs.learnWords = it }
        separator(typing)
        segmentRow(typing, gi(R.drawable.gi_quote), "Tutuq belgisi", listOf("oʻ gʻ", "o' g'"), prefs.apostropheStyle) {
            prefs.apostropheStyle = it
        }
        separator(typing)
        segmentRow(typing, gi(R.drawable.gi_space), "Boʻshliqni bosib turish", listOf("Kursor (iOS)", "Tillar"), prefs.spaceLongPress) {
            prefs.spaceLongPress = it
        }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_numbers), "Karta va telefon raqamlari",
            "8600123456789012 → 8600 1234 5678 9012, 998901234567 → +998 90 123 45 67. ⌫ — asliga qaytaradi", prefs.numberFormat) {
            prefs.numberFormat = it
        }
        separator(typing)
        switchRow(typing, gi(R.drawable.gi_calc), "Kalkulyator",
            "5+7= yozing — javob (12) taklif qatorida chiqadi, bossangiz yoziladi", prefs.calculator) { prefs.calculator = it }

        // BUFER
        val clip = section(col, "BUFER",
            "Yozuvni bosib turing — qadash, tahrirlash yoki oʻchirish. Uzun matnda istalgan joyni bosib tahrirlang. " +
                "Rasmni bosing — chatga qoʻyiladi (ilova klaviaturadan rasm qabul qilmasa — nusxalanadi, “Qoʻyish” bilan qoʻying); bosib turing — oʻchirish. " +
                "Oxirgi ${ClipImages.MAX_TEXTS} ta matn va ${ClipImages.MAX} ta rasm saqlanadi (qadalganlar alohida, ular oʻchmaydi).")
        switchRow(clip, gi(R.drawable.gi_clipstrip), "Oxirgi nusxa taklif qatorida",
            "Nusxa olingan matn bir bosishda joylanadi", prefs.clipStrip) { prefs.clipStrip = it }
        separator(clip)
        switchRow(clip, iconImage(), "Rasmlarni ham saqlash",
            "Nusxa olingan rasmlar buferda turadi — bosing, chatga qoʻyiladi", prefs.clipImages) { prefs.clipImages = it }
        separator(clip)
        val (gSw, _) = switchRowRef(clip, iconImage(), "Galereyadagi oxirgi rasm",
            "Yangi skrinshot yoki saqlangan rasm buferga oʻzi tushadi (galereyaga ruxsat kerak)",
            prefs.galleryLatest && ClipImages.hasGalleryPermission(this)) { on ->
            if (on && !ClipImages.hasGalleryPermission(this)) {
                try {
                    requestPermissions(ClipImages.galleryPermissions(), REQ_GALLERY)
                } catch (_: Exception) {
                    gallerySwitch?.setChecked(false, true)
                }
            } else {
                prefs.galleryLatest = on
                if (on) {
                    prefs.galleryLastId = 0L
                    toast("Yoqildi ✓ Klaviaturada 📋 bufer ochilganda oxirgi rasm chiqadi")
                }
            }
        }
        gallerySwitch = gSw
        separator(clip)
        actionRow(clip, gi(R.drawable.gi_clipboard), "Bufer tarixini tozalash", red) {
            prefs.clips = emptyList()
            ClipImages.clear(this)
            toast("Tozalandi (qadalganlar qoldi)")
        }

        // SEZGI
        val feel = section(col, "TOVUSH VA TEBRANISH", null)
        switchRow(feel, gi(R.drawable.gi_vibrate), "Tebranish", null, prefs.vibrate) { prefs.vibrate = it }
        separator(feel)
        segmentRow(feel, gi(R.drawable.gi_strength), "Tebranish kuchi",
            listOf("Yengil", "Oʻrta", "Kuchli"), prefs.vibrateStrength) { prefs.vibrateStrength = it }
        separator(feel)
        switchRow(feel, gi(R.drawable.gi_sound), "Tugma ovozi", null, prefs.sound) { prefs.sound = it }
        separator(feel)
        sliderRow(feel, gi(R.drawable.gi_tune), "Ovoz balandligi",
            10, 100, prefs.soundVolume, "%") { prefs.soundVolume = it }

        // OVOZ TURI
        val packs = section(col, "TUGMA OVOZI TURI", "Mexanik klaviatura, yozuv mashinkasi va boshqa ovozlar. Bosing — eshitib koʻring. " +
            "Ovozlar ilovaning oʻzida yaratiladi, internet kerak emas.")
        buildSoundPacks(packs)

        // SINOV
        val test = section(col, "SINAB KOʻRING", null)
        val testEdit = EditText(this).apply {
            hint = "Shu yerga yozib koʻring…"
            setTextColor(textColor)
            setHintTextColor(subColor)
            textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            gravity = Gravity.TOP
            background = null
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        }
        test.addView(testEdit)
        searchIndex[testEdit] = "sinab koʻring yozib test"

        // MA'LUMOTLAR
        val data = section(col, "MAʼLUMOTLAR", null)
        actionRow(data, gi(R.drawable.gi_delete), "Oʻrganilgan soʻzlarni tozalash", red) {
            prefs.sp.edit().putLong("learn_reset", System.currentTimeMillis()).apply()
            SuggestionEngine(this).clearLearned()
            toast("Tozalandi")
        }
        separator(data)
        actionRow(data, gi(R.drawable.gi_history), "Soʻnggi emojilarni tozalash", red) {
            prefs.recentEmoji = emptyList()
            toast("Tozalandi")
        }
        separator(data)
        actionRow(data, gi(R.drawable.gi_kaomoji), "Soʻnggi kaomojilarni tozalash", red) {
            prefs.recentKaomoji = emptyList()
            toast("Tozalandi")
        }

        // ZAXIRA NUSXA
        val bak = section(col, "ZAXIRA NUSXA",
            "Sozlamalar, oʻrganilgan soʻzlar, bufer va fon rasmi bitta faylga saqlanadi. Yangi telefonda “Zaxiradan tiklash” ni bosing. " +
                "Faylni Telegram “Saqlangan xabarlar” yoki Google Drive’ga yuborib qoʻying.")
        row(bak, gi(R.drawable.gi_backup), "Zaxira yaratish", "JSON fayl sifatida saqlash", chevron()).setOnClickListener {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.suggestedName())
            try {
                startActivityForResult(i, REQ_BACKUP)
            } catch (_: Exception) {
                toast("Fayl saqlash oynasini ochib boʻlmadi")
            }
        }
        separator(bak)
        row(bak, gi(R.drawable.gi_restore), "Zaxiradan tiklash", "Avval saqlangan faylni tanlang", chevron()).setOnClickListener {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            try {
                startActivityForResult(i, REQ_RESTORE)
            } catch (_: Exception) {
                toast("Fayl tanlash oynasini ochib boʻlmadi")
            }
        }

        // INFO
        val info = section(col, "INFO",
            "3D emoji: Google Noto 3D Emoji (SIL OFL 1.1) · Ikonkalar: Material Symbols (Apache 2.0)")
        row(info, gi(R.drawable.gi_verified), "MROS Keyboard",
            "Versiya: ${Updater.currentVersionName(this)}", null)
        separator(info)
        row(info, gi(R.drawable.gi_send), "Telegram kanal",
            "t.me/mrosapp", chevron()).setOnClickListener { openTelegram("mrosapp") }
        separator(info)
        row(info, gi(R.drawable.gi_person), "Creator: mvhammadiso",
            "t.me/mvhammadiso", chevron()).setOnClickListener { openTelegram("mvhammadiso") }

        setContentView(root)
        applySystemBars()
    }

    private fun isDarkTheme(): Boolean = when (prefs.theme) {
        1 -> false
        2 -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (dark) Color.BLACK else 0xFFEEF2FB.toInt()))
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
        } else {
            var f = window.decorView.systemUiVisibility
            f = if (dark) f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            else f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = f
        }
    }

    // ======================= qidiruv =======================

    private fun norm(s: String): String = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }

    private fun applyFilter(raw: String) {
        val q = norm(raw).trim()
        val searching = q.isNotEmpty()
        statusCard?.visibility = if (searching) View.GONE else View.VISIBLE
        var any = false
        for (sec in sections) {
            val secHit = searching && norm(sec.title).contains(q)
            var n = 0
            for (i in 0 until sec.card.childCount) {
                val v = sec.card.getChildAt(i)
                val text = searchIndex[v]
                if (text == null) {
                    // ajratuvchi chiziqlar — qidiruvda yashiriladi
                    v.visibility = if (searching && !secHit) View.GONE else View.VISIBLE
                    continue
                }
                val show = !searching || secHit || norm(text).contains(q)
                v.visibility = if (show) View.VISIBLE else View.GONE
                if (show) n++
            }
            sec.wrap.visibility = if (n > 0) View.VISIBLE else View.GONE
            sec.footer?.visibility = if (searching) View.GONE else View.VISIBLE
            if (n > 0) any = true
        }
        emptyView?.visibility = if (searching && !any) View.VISIBLE else View.GONE
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        val m = morph
        if (m != null && m.isOpen) {
            m.close()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun buildStatusCard(col: LinearLayout) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
        val r = dp(24f).toFloat()
        val grad = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (dark) intArrayOf(0xFF1D3B8F.toInt(), 0xFF4A1D8F.toInt()) else intArrayOf(0xFF4FACFE.toInt(), 0xFF7B61FF.toInt())
        ).apply { cornerRadius = r }
        // shisha yaltirashi: tepada oq nur, qirrada nozik oq chiziq
        val gloss = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x47FFFFFF, 0x0DFFFFFF, 0x00FFFFFF)).apply { cornerRadius = r }
        val rim = GradientDrawable().apply {
            cornerRadius = r
            setColor(Color.TRANSPARENT)
            setStroke(maxOf(1, dp(1f)), 0x66FFFFFF)
        }
        card.background = android.graphics.drawable.LayerDrawable(arrayOf(grad, gloss, rim))
        card.elevation = dp(8f).toFloat()
        card.outlineSpotShadowColorCompat(if (dark) 0xFF4A1D8F.toInt() else 0xFF5B7CFF.toInt())

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(GlassIcon(this, R.drawable.gi_frost_keyboard, 64f))
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(10f), 0, 0, 0)
        statusTitle = TextView(this).apply {
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        statusSub = TextView(this).apply {
            textSize = 14f
            setTextColor(0xD9FFFFFF.toInt())
        }
        texts.addView(statusTitle)
        texts.addView(statusSub)
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(top)

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(0, dp(14f), 0, 0)
        step1Btn = pillButton("1. Yoqish") {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (_: Exception) {
            }
        }
        step2Btn = pillButton("2. Tanlash") {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
        buttons.addView(step1Btn, LinearLayout.LayoutParams(0, dp(44f), 1f).apply { rightMargin = dp(6f) })
        buttons.addView(step2Btn, LinearLayout.LayoutParams(0, dp(44f), 1f).apply { leftMargin = dp(6f) })
        card.addView(buttons)
        statusCard = card
        col.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun View.outlineSpotShadowColorCompat(c: Int) {
        if (Build.VERSION.SDK_INT >= 28) {
            outlineSpotShadowColor = c
            outlineAmbientShadowColor = c
        }
    }

    private fun pillButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 15.5f
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(0xFF0A3D91.toInt())
        // shisha tugma: oq yaltiroq gradient, oq qirra va soya
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xF2FFFFFF.toInt(), 0xD1EAF1FF.toInt())).apply {
            cornerRadius = dp(22f).toFloat()
            setStroke(maxOf(1, dp(1f)), 0xB3FFFFFF.toInt())
        }
        elevation = dp(3f).toFloat()
        stateListAnimator = null
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
            }
            false
        }
        setOnClickListener { onClick() }
    }

    private fun refreshStatus() {
        if (!::statusTitle.isInitialized) return
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm?.enabledInputMethodList?.any { it.packageName == packageName } == true
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        val selected = current.startsWith("$packageName/")
        when {
            enabled && selected -> {
                statusTitle.text = "Hammasi tayyor ✓"
                statusSub.text = "MROS Klaviatura ishlayapti"
            }
            enabled -> {
                statusTitle.text = "Deyarli tayyor"
                statusSub.text = "Endi klaviaturani tanlang"
            }
            else -> {
                statusTitle.text = "Oʻrnatish"
                statusSub.text = "Ikki qadam: yoqing va tanlang"
            }
        }
        step1Btn.text = if (enabled) "✓ Yoqilgan" else "1. Yoqish"
        step1Btn.alpha = if (enabled) 0.7f else 1f
        step2Btn.text = if (selected) "✓ Tanlangan" else "2. Tanlash"
        step2Btn.alpha = if (selected) 0.7f else 1f
        micSub?.text = micText()
    }

    // ======================= qatorlar =======================

    /** Klaviatura (IME) egallagan pastki joy; Android 11 dan eskisida oyna o'zi kichrayadi — 0 */
    private fun imeBottom(insets: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.ime()).bottom else 0

    @Suppress("DEPRECATION")
    private fun systemPadding(insets: WindowInsets): IntArray {
        return if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            intArrayOf(i.top, i.bottom)
        } else {
            intArrayOf(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
        }
    }

    private fun tileRes(color: Int): Int = when (color) {
        cBlue -> R.drawable.gi_tile_blue
        cTeal -> R.drawable.gi_tile_teal
        cRed -> R.drawable.gi_tile_red
        cIndigo -> R.drawable.gi_tile_indigo
        cOrange, cYellow -> R.drawable.gi_tile_orange
        cGreen -> R.drawable.gi_tile_green
        cPurple -> R.drawable.gi_tile_purple
        cPink -> R.drawable.gi_tile_pink
        else -> R.drawable.gi_tile_gray
    }

    /** Shisha plastinka + ustiga chizilgan belgi (matn yoki vektor) */
    private fun tile(color: Int, draw: (Canvas, Float, Float, Float, Paint) -> Unit) = GlassIcon(this, tileRes(color), 40f, draw)

    /** Tayyor 3D shisha ikonka */
    private fun gi(res: Int) = GlassIcon(this, res, 40f)

    private fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this,
        if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)

    private fun section(parent: LinearLayout, title: String, footer: String?): LinearLayout {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 12.5f
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(subColor)
            setPadding(dp(16f), dp(24f), 0, dp(8f))
        })
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = GlassCard(dark, dp(22f).toFloat(), density)
        card.setPadding(0, dp(3f), 0, dp(3f))
        wrap.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        var foot: TextView? = null
        if (footer != null) {
            foot = TextView(this).apply {
                text = footer
                textSize = 13f
                setTextColor(subColor)
                setPadding(dp(16f), dp(8f), dp(16f), 0)
            }
            wrap.addView(foot)
        }
        parent.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val ref = SectionRef(title, wrap, card, foot)
        sections.add(ref)
        curSection = ref
        return card
    }

    private fun separator(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(sepColor)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(0.5f)))
        lp.leftMargin = dp(66f)
        lp.rightMargin = dp(14f)
        parent.addView(v, lp)
    }

    /** Umumiy qator: ikonka + sarlavha (+ izoh) + o'ng tomondagi element */
    private fun row(parent: LinearLayout, icon: View, title: String, sub: String?, accessory: View?): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12f), dp(if (sub == null) 7f else 6f), dp(14f), dp(if (sub == null) 7f else 6f))
        row.background = pressable()
        row.addView(icon)
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(12f), 0, dp(8f), 0)
        texts.addView(TextView(this).apply {
            text = title
            textSize = 16.5f
            setTextColor(textColor)
        })
        if (sub != null) texts.addView(TextView(this).apply {
            text = sub
            textSize = 13f
            setTextColor(subColor)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (accessory != null) row.addView(accessory)
        parent.addView(row)
        if (parent === curSection?.card) searchIndex[row] = title + " " + (sub ?: "")
        return row
    }

    /** Bosilganda yengil shisha tus */
    private fun pressable(): android.graphics.drawable.Drawable {
        val sl = android.graphics.drawable.StateListDrawable()
        sl.addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(if (dark) 0x1AFFFFFF else 0x0F000000))
        sl.addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        sl.setExitFadeDuration(180)
        return sl
    }

    private fun switchRow(parent: LinearLayout, icon: View, title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) {
        val sw = IosSwitch(this, dark)
        sw.setChecked(value, false)
        sw.onChange = onChange
        val r = row(parent, icon, title, sub, sw)
        r.setOnClickListener { sw.toggle() }
    }

    private fun actionRow(parent: LinearLayout, icon: View, title: String, color: Int, onClick: () -> Unit) {
        val r = row(parent, icon, title, null, null)
        val tv = (r.getChildAt(1) as LinearLayout).getChildAt(0) as TextView
        tv.setTextColor(color)
        r.setOnClickListener { onClick() }
    }

    private fun segmentRow(
        parent: LinearLayout, icon: View, title: String, options: List<String>, selected: Int,
        canSelect: (Int) -> Boolean = { true }, onSelect: (Int) -> Unit,
    ): (Int) -> Unit {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        row(wrap, icon, title, null, null)
        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
        seg.background = GradientDrawable().apply {
            cornerRadius = dp(12f).toFloat()
            setColor(if (dark) 0x1FFFFFFF else 0x14000000)
        }
        val buttons = ArrayList<TextView>()
        fun paint(sel: Int) {
            buttons.forEachIndexed { i, b ->
                if (i == sel) {
                    // tanlangan — shisha "tabletka"
                    b.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        if (dark) intArrayOf(0xFF6B6B72.toInt(), 0xFF55555B.toInt()) else intArrayOf(Color.WHITE, 0xFFF7F8FB.toInt())).apply {
                        cornerRadius = dp(9f).toFloat()
                        setStroke(maxOf(1, dp(0.6f)), if (dark) 0x40FFFFFF else 0x14000000)
                    }
                    b.elevation = dp(1.5f).toFloat()
                    b.setTextColor(textColor)
                    b.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                } else {
                    b.background = null
                    b.elevation = 0f
                    b.setTextColor(subColor)
                    b.typeface = Typeface.DEFAULT
                }
            }
        }
        options.forEachIndexed { i, o ->
            val b = TextView(this)
            b.text = o
            b.textSize = 13.5f
            b.gravity = Gravity.CENTER
            b.setPadding(dp(4f), dp(7f), dp(4f), dp(7f))
            b.setOnClickListener {
                if (!canSelect(i)) return@setOnClickListener
                onSelect(i)
                paint(i)
                b.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            }
            buttons.add(b)
            seg.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        paint(selected)
        wrap.addView(seg, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(64f)
            rightMargin = dp(14f)
            bottomMargin = dp(12f)
        })
        parent.addView(wrap)
        if (parent === curSection?.card) searchIndex[wrap] = title + " " + options.joinToString(" ")
        return { sel -> paint(sel) }
    }

    private fun sliderRow(parent: LinearLayout, icon: View, title: String, min: Int, max: Int, value: Int, unit: String, onChange: (Int) -> Unit) {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val valueText = TextView(this).apply {
            textSize = 16f
            setTextColor(subColor)
        }
        fun setValue(v: Int) {
            valueText.text = "$v$unit"
        }
        setValue(value)
        row(wrap, icon, title, null, valueText)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = (value - min).coerceIn(0, max - min)
        sb.progressTintList = ColorStateList.valueOf(accent)
        sb.progressBackgroundTintList = ColorStateList.valueOf(if (dark) 0x40FFFFFF else 0x26000000)
        sb.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = min + progress
                setValue(v)
                if (fromUser) onChange(v)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        wrap.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(50f)
            rightMargin = dp(6f)
            bottomMargin = dp(12f)
        })
        parent.addView(wrap)
        if (parent === curSection?.card) searchIndex[wrap] = title
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun chevron(): TextView = TextView(this).apply {
        text = "›"
        textSize = 24f
        setTextColor(if (dark) 0x66EBEBF5 else 0x4D3C3C43)
    }

    private fun subtitleOf(row: LinearLayout): TextView? =
        (row.getChildAt(1) as? LinearLayout)?.getChildAt(1) as? TextView

    // ======================= ovoz, tarjimon, game =======================

    private var micSub: TextView? = null
    private var micFromKeyboard = false

    private fun micText(): String =
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
            "Berilgan ✓" else "Berilmagan — bosing"

    private fun voiceLangText(): String =
        if (prefs.voiceLang == "auto" || prefs.voiceLang.isBlank()) "Avto — klaviatura tiliga qarab" else VoiceInput.nameOf(prefs.voiceLang)

    private fun pickCorner(sub: TextView?) {
        dialog().setTitle("Klaviatura burchaklari")
            .setSingleChoiceItems(Corners.LABELS.toTypedArray(), prefs.cornerStyle) { d, i ->
                prefs.cornerStyle = i
                sub?.text = Corners.label(i)
                d.dismiss()
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun pickVoiceLang(sub: TextView?) {
        val opts = listOf("auto" to "Avto (klaviatura tiliga qarab)") + VoiceInput.choices
        val cur = opts.indexOfFirst { it.first == prefs.voiceLang }.coerceAtLeast(0)
        dialog().setTitle("Ovozli yozish tili")
            .setSingleChoiceItems(opts.map { it.second }.toTypedArray(), cur) { d, i ->
                prefs.voiceLang = opts[i].first
                sub?.text = voiceLangText()
                d.dismiss()
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun pickTranslateLang(from: Boolean, sub: TextView?) {
        val codes = (if (from) listOf(Translator.AUTO) else emptyList()) + Translator.languages.map { it.code }
        val cur = codes.indexOf(if (from) prefs.translateFrom else prefs.translateTo).coerceAtLeast(0)
        dialog().setTitle(if (from) "Qaysi tildan" else "Qaysi tilga")
            .setSingleChoiceItems(codes.map { Translator.nameOf(it) }.toTypedArray(), cur) { d, i ->
                if (from) prefs.translateFrom = codes[i] else prefs.translateTo = codes[i]
                sub?.text = Translator.nameOf(codes[i])
                d.dismiss()
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun wmsListText(): String {
        val n = prefs.wmsApps.size
        return if (n == 0) "Hali yoʻq — klaviaturada ☰ → WMS → “Bu ilova”" else "$n ta ilovada yoqilgan · tozalash"
    }

    private fun wmsAppNames(): String = prefs.wmsApps.joinToString("\n") { pkg ->
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun gameListText(): String {
        val on = prefs.gameApps.size
        val off = prefs.noGameApps.size
        return if (on == 0 && off == 0) "Oʻyinlar avtomatik aniqlanadi" else "Qoʻlda: $on ta yoqilgan, $off ta oʻchirilgan · tozalash"
    }

    /** Telegram ilovasini to'g'ridan-to'g'ri ochadi; Telegram o'rnatilmagan bo'lsa — brauzerda. */
    private fun openTelegram(username: String) {
        val app = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$username"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(app)
            return
        } catch (_: Exception) {
        }
        openLink("https://t.me/$username")
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast("Havolani ochib boʻlmadi")
        }
    }

    private fun askMicPermission(fromKeyboard: Boolean) {
        micFromKeyboard = fromKeyboard
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            toast("Mikrofonga ruxsat bor ✓ Klaviaturadagi 🎤 ni bosing")
            if (fromKeyboard) finishSoon()
            return
        }
        try {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        } catch (_: Exception) {
        }
    }

    /** Ruxsat berilgach — foydalanuvchi yozayotgan ilovasiga qaytadi */
    private fun finishSoon() {
        window.decorView.postDelayed({ if (!isFinishing) moveTaskToBack(true) }, 600L)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.any { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (requestCode == REQ_GALLERY) {
            if (granted) {
                prefs.galleryLatest = true
                prefs.galleryLastId = 0L
                gallerySwitch?.setChecked(true, true)
                toast("Ruxsat berildi ✓ Klaviaturada 📋 bufer ochilganda oxirgi rasm chiqadi")
            } else {
                prefs.galleryLatest = false
                gallerySwitch?.setChecked(false, true)
                toast("Ruxsatsiz galereyadagi rasmni olib boʻlmaydi")
            }
            return
        }
        if (requestCode == REQ_LOC) {
            if (granted) useMyLocation() else toast("Ruxsat berilmadi — shaharni roʻyxatdan tanlang")
            return
        }
        if (requestCode != REQ_MIC) return
        micSub?.text = micText()
        if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            toast("Ruxsat berildi ✓ Endi klaviaturadagi 🎤 ni bosing")
            if (micFromKeyboard) finishSoon()
        } else {
            toast("Ruxsatsiz ovozli yozish ishlamaydi. Sozlamalar → Ilovalar → MROS → Ruxsatlar")
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canPost(this)) {
            try {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            } catch (_: Exception) {
            }
        }
    }

    // ======================= mavzular va chiroyli shrift =======================

    private val themePreviews = ArrayList<ThemePreview>()

    /** Mavzular galereyasi: 3 ustunli namunalar, tanlangani ko'k ramkada */
    // ======================= ob-havo, mushuk, rasmlar =======================

    private var weatherSwitch: IosSwitch? = null
    private var weatherSub: TextView? = null
    private var weatherCitySub: TextView? = null
    private var petStatusSub: TextView? = null
    private var gallerySwitch: IosSwitch? = null

    /** switchRow, lekin kalit va izoh matnini qaytaradi (keyin yangilash uchun) */
    private fun switchRowRef(parent: LinearLayout, icon: View, title: String, sub: String?, value: Boolean, night: Boolean = false,
                             onChange: (Boolean) -> Unit): Pair<IosSwitch, TextView?> {
        val sw = IosSwitch(this, dark, night)
        sw.setChecked(value, false)
        sw.onChange = onChange
        val r = row(parent, icon, title, sub, sw)
        r.setOnClickListener { sw.toggle() }
        return sw to subtitleOf(r)
    }

    private fun iconWeather() = tile(cBlue) { c, x, y, s, p ->
        p.style = Paint.Style.FILL
        val r = s * 0.2f
        c.drawCircle(x - s * 0.18f, y, r, p)
        c.drawCircle(x + s * 0.05f, y - s * 0.12f, r * 1.3f, p)
        c.drawCircle(x + s * 0.27f, y + s * 0.02f, r * 0.95f, p)
        c.drawRoundRect(x - s * 0.38f, y, x + s * 0.45f, y + s * 0.2f, s * 0.1f, s * 0.1f, p)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0..2) {
            val dx = x - s * 0.2f + i * s * 0.2f
            c.drawLine(dx, y + s * 0.32f, dx - s * 0.07f, y + s * 0.48f, p)
        }
        p.style = Paint.Style.FILL
    }

    private fun drawCatFace(c: Canvas, x: Float, y: Float, s: Float, p: Paint) {
        p.style = Paint.Style.FILL
        val path = android.graphics.Path()
        path.moveTo(x - s * 0.42f, y - s * 0.05f)
        path.lineTo(x - s * 0.36f, y - s * 0.5f)
        path.lineTo(x - s * 0.08f, y - s * 0.28f)
        path.close()
        path.moveTo(x + s * 0.42f, y - s * 0.05f)
        path.lineTo(x + s * 0.36f, y - s * 0.5f)
        path.lineTo(x + s * 0.08f, y - s * 0.28f)
        path.close()
        c.drawPath(path, p)
        c.drawOval(x - s * 0.45f, y - s * 0.34f, x + s * 0.45f, y + s * 0.38f, p)
        val old = p.color
        p.color = 0xFF3A3A3C.toInt()
        c.drawCircle(x - s * 0.17f, y, s * 0.07f, p)
        c.drawCircle(x + s * 0.17f, y, s * 0.07f, p)
        p.color = 0xFFF4A1B4.toInt()
        c.drawCircle(x, y + s * 0.13f, s * 0.05f, p)
        p.color = old
    }

    private fun iconCat() = tile(cOrange) { c, x, y, s, p -> drawCatFace(c, x, y, s, p) }

    private fun iconImage() = tile(cPurple) { c, x, y, s, p ->
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        c.drawRoundRect(x - s * 0.42f, y - s * 0.32f, x + s * 0.42f, y + s * 0.32f, s * 0.1f, s * 0.1f, p)
        p.style = Paint.Style.FILL
        c.drawCircle(x + s * 0.17f, y - s * 0.1f, s * 0.08f, p)
        val path = android.graphics.Path()
        path.moveTo(x - s * 0.34f, y + s * 0.25f)
        path.lineTo(x - s * 0.1f, y - s * 0.02f)
        path.lineTo(x + s * 0.06f, y + s * 0.14f)
        path.lineTo(x + s * 0.16f, y + s * 0.06f)
        path.lineTo(x + s * 0.34f, y + s * 0.25f)
        path.close()
        c.drawPath(path, p)
    }

    private fun refreshWeatherUi() {
        weatherSub?.text = Weather.statusText(prefs)
        weatherCitySub?.text = prefs.weatherCity.ifEmpty { "Tanlanmagan" }
    }

    private fun refreshWeatherNow() {
        val lat = prefs.weatherLat
        val lon = prefs.weatherLon
        weatherSub?.text = "Yangilanmoqda…"
        Thread {
            val n = Weather.fetch(lat, lon)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (n != null) Weather.save(prefs, n) else toast("Ob-havoni olib boʻlmadi — internetni tekshiring")
                refreshWeatherUi()
            }
        }.start()
    }

    private fun setWeatherPlace(name: String, lat: Double, lon: Double) {
        // ~1 km aniqlik yetarli — aniq joylashuv yuborilmaydi
        prefs.weatherLat = Math.round(lat * 100.0) / 100.0
        prefs.weatherLon = Math.round(lon * 100.0) / 100.0
        prefs.weatherCity = name
        prefs.weatherTime = 0L
        prefs.weatherOn = true
        weatherSwitch?.setChecked(true, true)
        refreshWeatherUi()
        refreshWeatherNow()
    }

    private fun pickWeatherCity() {
        val names = listOf("📍 Joylashuvim", "🔎 Boshqa shahar…") + Weather.CITIES.map { it.name }
        dialog().setTitle("Shahar")
            .setItems(names.toTypedArray()) { _, i ->
                when (i) {
                    0 -> askLocation()
                    1 -> searchCityDialog()
                    else -> Weather.CITIES[i - 2].let { setWeatherPlace(it.name, it.lat, it.lon) }
                }
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun searchCityDialog() {
        val input = EditText(this).apply {
            hint = "Masalan: Chirchiq, Seul, Moskva"
            setSingleLine()
            setPadding(dp(20f), dp(14f), dp(20f), dp(14f))
        }
        dialog().setTitle("Shahar qidirish")
            .setView(input)
            .setPositiveButton("Qidirish") { _, _ ->
                val q = input.text.toString().trim()
                if (q.length < 2) {
                    toast("Kamida 2 ta harf yozing")
                    return@setPositiveButton
                }
                toast("Qidirilmoqda…")
                Thread {
                    val res = Weather.search(q)
                    runOnUiThread {
                        if (isFinishing) return@runOnUiThread
                        when {
                            res == null -> toast("Internetga ulanib boʻlmadi")
                            res.isEmpty() -> toast("“$q” topilmadi")
                            else -> dialog().setTitle("Natijalar")
                                .setItems(res.map { if (it.region.isEmpty()) it.name else it.name + " — " + it.region }.toTypedArray()) { _, k ->
                                    res[k].let { setWeatherPlace(it.name, it.lat, it.lon) }
                                }
                                .setNegativeButton("Bekor", null)
                                .show()
                        }
                    }
                }.start()
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun askLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            useMyLocation()
            return
        }
        try {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOC)
        } catch (_: Exception) {
            toast("Ruxsat soʻrab boʻlmadi — shaharni roʻyxatdan tanlang")
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun useMyLocation() {
        val lm = getSystemService(android.location.LocationManager::class.java) ?: return
        try {
            var best: android.location.Location? = null
            for (prov in lm.getProviders(true)) {
                val l = try {
                    lm.getLastKnownLocation(prov)
                } catch (_: SecurityException) {
                    null
                }
                if (l != null && (best == null || l.time > best.time)) best = l
            }
            val last = best
            if (last != null && System.currentTimeMillis() - last.time < 6 * 3600_000L) {
                setWeatherPlace("Joylashuvim", last.latitude, last.longitude)
                return
            }
            val enabled = lm.getProviders(true)
            val prov = listOf("fused", android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER)
                .firstOrNull { it in enabled }
            if (prov == null) {
                if (last != null) setWeatherPlace("Joylashuvim", last.latitude, last.longitude)
                else toast("Joylashuv xizmati oʻchiq — telefon sozlamalarida yoqing yoki shaharni tanlang")
                return
            }
            toast("Joylashuv aniqlanmoqda…")
            val onLoc = { l: android.location.Location? ->
                val use = l ?: last
                if (use != null) setWeatherPlace("Joylashuvim", use.latitude, use.longitude)
                else toast("Joylashuvni aniqlab boʻlmadi — shaharni roʻyxatdan tanlang")
            }
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(prov, null, mainExecutor) { l -> if (!isFinishing) onLoc(l) }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(prov, object : android.location.LocationListener {
                    override fun onLocationChanged(location: android.location.Location) {
                        if (!isFinishing) onLoc(location)
                    }
                    @Deprecated("eski API")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }, android.os.Looper.getMainLooper())
            }
        } catch (_: Exception) {
            toast("Joylashuvni aniqlab boʻlmadi — shaharni roʻyxatdan tanlang")
        }
    }


    /** "Bayram mavzusi" segmentini tashqaridan yangilash (mavzu tanlanganda — O'chiq) */
    private var festiveSeg: ((Int) -> Unit)? = null

    private fun buildThemeGallery(card: LinearLayout) {
        themePreviews.clear()
        val ids = listOf("") + Themes.all.map { it.id }
        val frames = ArrayList<Pair<String, View>>()
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        grid.setPadding(dp(10f), dp(10f), dp(10f), dp(6f))
        fun paintSel() {
            for ((id, v) in frames) {
                v.background = GradientDrawable().apply {
                    cornerRadius = dp(15f).toFloat()
                    if (id == prefs.themePreset) setStroke(dp(2.5f), accent) else setStroke(maxOf(1, dp(0.6f)), sepColor)
                }
            }
        }
        var rowL: LinearLayout? = null
        ids.forEachIndexed { i, id ->
            if (i % 3 == 0) {
                rowL = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(rowL)
            }
            val preset = Themes.byId(id)
            val tileBox = LinearLayout(this)
            tileBox.orientation = LinearLayout.VERTICAL
            tileBox.gravity = Gravity.CENTER_HORIZONTAL
            tileBox.setPadding(dp(4f), dp(4f), dp(4f), dp(6f))
            val frame = FrameLayout(this)
            frame.setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
            val pv = ThemePreview(this, preset, dark) { prefs.rgbKeys }
            themePreviews.add(pv)
            frame.addView(pv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(66f)))
            tileBox.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            tileBox.addView(TextView(this).apply {
                text = preset?.name ?: "Standart"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                setPadding(0, dp(4f), 0, 0)
            })
            tileBox.setOnClickListener {
                prefs.themePreset = id
                if (Festive.active(prefs.festiveMode) != null) {
                    prefs.festiveMode = 1
                    festiveSeg?.invoke(1)
                    toast("Bayram mavzusi oʻchirildi — tanlangan mavzu koʻrinadi")
                }
                paintSel()
                it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            }
            frames.add(id to frame)
            rowL?.addView(tileBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        // oxirgi qator to'lmasa — bo'sh joy
        val rest = (3 - ids.size % 3) % 3
        repeat(rest) { rowL?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
        paintSel()
        card.addView(grid)
        searchIndex[grid] = "mavzu mavzular rang gradient tema " + Themes.all.joinToString(" ") { it.name }
    }

    /** Chiroyli shrift uslublari: har biri namunasi bilan, tanlangani ✓ */
    private fun buildFancyList(card: LinearLayout) {
        val checks = ArrayList<TextView>()
        FancyText.styles.forEachIndexed { i, st ->
            if (i > 0) separator(card)
            val check = TextView(this).apply {
                text = "✓"
                textSize = 19f
                setTextColor(accent)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                visibility = if (prefs.fancyStyle == i) View.VISIBLE else View.INVISIBLE
            }
            checks.add(check)
            val sample = FancyText.apply(i, if (i == 0) "Oddiy yozuv" else "MROS Keyboard 2026")
            val icon = if (i == 0) gi(R.drawable.gi_fancy) else tile(cIndigo) { c, x, y, sz, p ->
                p.textSize = sz * 0.56f
                p.style = Paint.Style.FILL
                val a = FancyText.apply(i, "Aa")
                c.drawText(a, x, y - (p.descent() + p.ascent()) / 2f, p)
            }
            val r = row(card, icon, sample, st.name, check)
            searchIndex[r] = "shrift chiroyli uslub font " + st.name
            r.setOnClickListener {
                prefs.fancyStyle = i
                checks.forEachIndexed { j, cv -> cv.visibility = if (j == i) View.VISIBLE else View.INVISIBLE }
                toast(if (i == 0) "Oddiy yozuv" else "Tanlandi: ${st.name}")
            }
        }
    }

    // ======================= tugma ovozlari =======================

    private val previewThread by lazy { android.os.HandlerThread("mros-sound-preview").also { it.start() } }
    private val previewHandler by lazy { android.os.Handler(previewThread.looper) }
    private var previewSounds: KeySounds? = null

    override fun onDestroy() {
        super.onDestroy()
        val s = previewSounds ?: return
        previewSounds = null
        previewHandler.removeCallbacksAndMessages(null)
        previewHandler.post {
            s.release()
            previewThread.quitSafely()
        }
    }

    private fun buildSoundPacks(card: LinearLayout) {
        val checks = ArrayList<TextView>()
        val icons = arrayOf("📱", "⌨️", "🔘", "🔔", "🫧")
        val colors = intArrayOf(cIndigo, cOrange, cIndigo, cOrange, cIndigo)
        KeySynth.NAMES.forEachIndexed { i, name ->
            if (i > 0) separator(card)
            val check = TextView(this).apply {
                text = "✓"
                textSize = 19f
                setTextColor(accent)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                visibility = if (prefs.soundPack == i) View.VISIBLE else View.INVISIBLE
            }
            checks.add(check)
            val icon = tile(colors[i]) { c, x, y, sz, p ->
                p.textSize = sz * 0.6f
                p.style = Paint.Style.FILL
                c.drawText(icons[i], x, y - (p.descent() + p.ascent()) / 2f, p)
            }
            val r = row(card, icon, name, KeySynth.SUBTITLES[i], check)
            searchIndex[r] = "ovoz tovush mexanik klaviatura yozuv mashinkasi sound $name"
            r.setOnClickListener {
                prefs.soundPack = i
                if (!prefs.sound) prefs.sound = true
                checks.forEachIndexed { j, cv -> cv.visibility = if (j == i) View.VISIBLE else View.INVISIBLE }
                previewPack(i)
            }
        }
    }

    /** Tanlangan ovozni eshittirish: bir nechta harf, bo'shliq va Enter */
    private fun previewPack(pack: Int) {
        val vol = prefs.soundVolume.coerceIn(10, 100) / 100f
        val seq = arrayOf(KeyType.CHAR, KeyType.CHAR, KeyType.CHAR, KeyType.SPACE, KeyType.CHAR, KeyType.CHAR, KeyType.ENTER)
        previewHandler.removeCallbacksAndMessages(null)
        previewHandler.post {
            if (pack > 0) {
                val s = previewSounds ?: KeySounds(this).also { previewSounds = it }
                s.prepare(pack)
            }
        }
        val audio = getSystemService(android.media.AudioManager::class.java)
        seq.forEachIndexed { n, t ->
            previewHandler.postDelayed({
                if (pack > 0) previewSounds?.play(pack, t, vol)
                else audio?.playSoundEffect(
                    when (t) {
                        KeyType.SPACE -> android.media.AudioManager.FX_KEYPRESS_SPACEBAR
                        KeyType.ENTER -> android.media.AudioManager.FX_KEYPRESS_RETURN
                        else -> android.media.AudioManager.FX_KEYPRESS_STANDARD
                    }, vol
                )
            }, 180L + n * 125L)
        }
    }

    // ======================= zaxira nusxa =======================

    private fun makeBackup(uri: Uri) {
        toast("Saqlanmoqda…")
        Thread {
            val err = Backup.export(this, uri)
            runOnUiThread { toast(err ?: "Zaxira saqlandi ✓") }
        }.start()
    }

    private fun askRestore(uri: Uri) {
        Thread {
            val (root, err) = Backup.read(this, uri)
            runOnUiThread {
                if (root == null) {
                    toast(err ?: "Fayl notoʻgʻri")
                    return@runOnUiThread
                }
                val info = Backup.info(root)
                val date = if (info.created > 0)
                    java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale("uz")).format(java.util.Date(info.created)) else "—"
                val msg = "Sana: $date\nVersiya: ${info.version.ifBlank { "—" }}\nOʻrganilgan soʻzlar: ${info.words}" +
                    (if (info.hasBackground) "\nFon rasmi: bor" else "") +
                    "\n\nHozirgi sozlamalar zaxiradagilar bilan almashtiriladi."
                dialog().setTitle("Zaxiradan tiklash?")
                    .setMessage(msg)
                    .setPositiveButton("Tiklash") { _, _ ->
                        Thread {
                            val e2 = Backup.restore(this, root)
                            runOnUiThread {
                                if (e2 != null) {
                                    toast(e2)
                                } else {
                                    toast("Tiklandi ✓")
                                    window.decorView.postDelayed({ if (!isFinishing) recreate() }, 300L)
                                }
                            }
                        }.start()
                    }
                    .setNegativeButton("Bekor", null)
                    .show()
            }
        }.start()
    }

    // ======================= shaxsiy shrift =======================

    private fun fontStatusText(): String {
        val f = CustomFont.file(this)
        if (!f.exists()) return "Fayl tanlanmagan"
        val mb = f.length() / (1024.0 * 1024.0)
        return "Yuklangan (%.1f MB)".format(mb) + if (prefs.emojiStyle == 2) " · faol" else ""
    }

    private fun pickFont() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, REQ_FONT)
        } catch (_: Exception) {
            toast("Fayl tanlash oynasini ochib boʻlmadi")
        }
    }

    // ======================= fon rasmi =======================

    private fun bgStatusText(): String =
        if (KeyboardBackground.exists(this) && prefs.bgStamp != 0L) "Rasm qoʻyilgan · oʻzgartirish" else "Rasm tanlanmagan"

    private fun pickBackground() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try {
            startActivityForResult(i, REQ_BG)
        } catch (_: Exception) {
            toast("Rasm tanlash oynasini ochib boʻlmadi")
        }
    }

    private fun importBackground(uri: Uri) {
        bgSub?.text = "Yuklanmoqda…"
        Thread {
            val err = KeyboardBackground.import(this, uri)
            runOnUiThread {
                if (err != null) {
                    toast(err)
                } else {
                    prefs.bgStamp = System.currentTimeMillis()
                    toast("Fon rasmi qoʻyildi ✓")
                }
                bgSub?.text = bgStatusText()
            }
        }.start()
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BG) {
            val u = data?.data
            if (resultCode == RESULT_OK && u != null) importBackground(u)
            return
        }
        if (requestCode == REQ_BACKUP || requestCode == REQ_RESTORE) {
            val u = data?.data
            if (resultCode != RESULT_OK || u == null) return
            if (requestCode == REQ_BACKUP) makeBackup(u) else askRestore(u)
            return
        }
        if (requestCode != REQ_FONT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        fontSub?.text = "Yuklanmoqda…"
        Thread {
            val err = CustomFont.import(this, uri)
            runOnUiThread {
                if (err != null) {
                    toast(err)
                } else {
                    prefs.fontStamp = System.currentTimeMillis()
                    prefs.emojiStyle = 2
                    emojiSegPaint?.invoke(2)
                    toast("Shrift oʻrnatildi ✓ Emoji panelini ochib koʻring")
                }
                fontSub?.text = fontStatusText()
            }
        }.start()
    }

    // ======================= yangilanishlar =======================

    /** Har doim oxirgi (ma'lum) versiyani ko'rsatadi — tekshiruv hozir bo'lmasa ham */
    private fun updateStatusText(): String {
        val cur = Updater.currentVersion(this)
        val mine = Updater.currentVersionName(this)
        return when {
            Updater.repo.isBlank() -> "Manba sozlanmagan"
            prefs.latestVersion > cur -> "Yangi versiya bor: ${Updater.shownTag(prefs.latestTag)} (sizda $mine)"
            prefs.latestVersion == cur -> "Oxirgi versiya: ${Updater.shownTag(prefs.latestTag)} — sizda shu ✓"
            else -> "Sizdagi versiya: $mine"
        }
    }

    private fun setUpdateBusy(busy: Boolean, text: String?) {
        updateTile?.fast = busy
        if (text != null) updateSub?.text = text
    }

    private fun checkUpdates(user: Boolean) {
        if (checking || installing) return
        if (Updater.repo.isBlank()) {
            toast("Yangilanish manbasi sozlanmagan (README'ga qarang)")
            return
        }
        checking = true
        setUpdateBusy(true, "Tekshirilmoqda…")
        Thread {
            try {
                val r = Updater.fetchLatest(this)
                Updater.remember(this, r)
                runOnUiThread {
                    checking = false
                    if (isFinishing) return@runOnUiThread
                    setUpdateBusy(false, updateStatusText())
                    if (r.version > Updater.currentVersion(this)) {
                        showUpdateDialog(r)
                    } else {
                        if (user) toast("Sizda oxirgi versiya: ${Updater.shownTag(r.tag)}")
                    }
                }
            } catch (e: Exception) {
                // "Internetni tekshiring" faqat haqiqatan ulanish bo'lmaganda — aks holda asl sababini aytamiz
                val offline = e is java.net.UnknownHostException || e is java.net.ConnectException ||
                    e is java.net.SocketTimeoutException || e is javax.net.ssl.SSLException
                val msg = if (offline) "Internetga ulanib boʻlmadi" else (e.message ?: "Tekshirib boʻlmadi")
                runOnUiThread {
                    checking = false
                    if (isFinishing) return@runOnUiThread
                    val known = Updater.cached(this)
                    if (known != null && known.version > Updater.currentVersion(this)) {
                        // hozir tekshirib bo'lmadi, lekin yangi versiya avvaldan ma'lum — baribir yangilash mumkin
                        setUpdateBusy(false, updateStatusText())
                        if (user) showUpdateDialog(known)
                    } else {
                        setUpdateBusy(false, if (known != null) "$msg · oxirgi maʼlum: ${Updater.shownTag(known.tag)}" else msg)
                        if (user) showCheckFailed(if (offline) "Internetga ulanib boʻlmadi." else msg)
                    }
                }
            }
        }.start()
    }

    /** Tekshirib bo'lmadi — sababini aytamiz va oxirgi versiyani brauzerda ochishni taklif qilamiz */
    private fun showCheckFailed(reason: String) {
        dialog()
            .setTitle("Tekshirib boʻlmadi")
            .setMessage("$reason\n\nOxirgi versiyani brauzerda ochib, oʻzingiz yuklab olishingiz mumkin.")
            .setPositiveButton("Brauzerda ochish") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Updater.repo}/releases/latest")))
                } catch (_: Exception) {
                    toast("Brauzer topilmadi")
                }
            }
            .setNegativeButton("Yopish", null)
            .show()
    }

    private fun showUpdateDialog(r: Updater.Release) {
        val size = if (r.size > 0) "\n\nHajmi: %.1f MB".format(r.size / (1024.0 * 1024.0)) else ""
        val notes = r.notes.ifBlank { "Yangi versiyani oʻrnatasizmi?" }
        dialog()
            .setTitle("Yangi versiya: ${Updater.shownTag(r.tag)}")
            .setMessage(notes + size)
            .setPositiveButton("Yangilash") { _, _ -> startInstall(r) }
            .setNegativeButton("Keyinroq", null)
            .show()
    }

    private fun startInstall(r: Updater.Release) {
        if (installing) return
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstall = r
            toast("“Nomaʼlum ilovalarni oʻrnatish”ga ruxsat bering")
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
            }
            return
        }
        pendingInstall = null
        installing = true
        setUpdateBusy(true, "Yuklanmoqda… 0%")
        Thread {
            try {
                Updater.install(this, r, fromUser = true) { pct -> runOnUiThread { updateSub?.text = "Yuklanmoqda… $pct%" } }
                runOnUiThread {
                    installing = false
                    setUpdateBusy(false, "Oʻrnatish oynasida “Yangilash”ni bosing")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    installing = false
                    setUpdateBusy(false, "Yuklab boʻlmadi: ${e.message ?: "xato"}")
                }
            }
        }.start()
    }

    // ======================= yangiliklar, qo'llanma, hisobot =======================

    /** Birinchi o'rnatishda — qo'llanma, yangilangandan keyin — faqat yangiliklar */
    private fun maybeShowGuide() {
        val cur = Updater.currentVersion(this)
        if (prefs.lastSeenVersion == cur) {
            AppNotice.updated(this, null)   // telefon Android 17 ga o'tgan bo'lsa
            return
        }
        val updated = prefs.lastSeenVersion != 0L
        prefs.lastSeenVersion = cur
        // avval "Android 17 uchun yangilanish" kartasi (bo'lsa), yopilgach — yangiliklar (yangi o'rnatilganda — qo'llanma)
        val next = { if (!isFinishing) { if (updated) showNews(true) else showGuide() } }
        if (!AppNotice.updated(this) { next() }) next()
    }

    /** Sarlavha va versiya qatori bilan bo'sh oyna tanasi */
    private fun infoBox(title: String, sub: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22f), dp(20f), dp(22f), dp(8f))
        box.addView(TextView(this).apply {
            text = title
            textSize = 24f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textColor)
        })
        box.addView(TextView(this).apply {
            text = sub
            textSize = 14f
            setTextColor(subColor)
            setPadding(0, dp(2f), 0, dp(12f))
        })
        return box
    }

    private fun scrolled(box: LinearLayout): ScrollView = ScrollView(this).also { it.addView(box) }

    /** Yangiliklar: FAQAT shu versiyada qo'shilgan/o'zgargan narsalar. Hammasi — qo'llanmada */
    private fun showNews(updated: Boolean) {
        val cur = Updater.currentVersion(this)
        val box = infoBox(if (updated) "Yangilandi! 🎉" else "Yangiliklar",
            "MROS Keyboard ${Updater.currentVersionName(this)} — nima yangi")
        // GitHub'dagi reliz matni (shu versiyaniki bo'lsa), aks holda ilova ichidagisi
        val fromRelease = if (prefs.latestVersion == cur) prefs.latestNotes.trim() else ""
        val notes = fromRelease.lines().dropWhile { it.isBlank() || it.startsWith("MROS Keyboard") }.joinToString("\n").trim()
            .ifEmpty { WHATS_NEW }
        box.addView(TextView(this).apply {
            text = notes
            textSize = 15f
            setTextColor(textColor)
            setLineSpacing(0f, 1.2f)
        })
        box.addView(TextView(this).apply {
            text = "Klaviaturaning hamma imkoniyatlari — “Qoʻllanma”da."
            textSize = 13.5f
            setTextColor(subColor)
            setPadding(0, dp(14f), 0, 0)
        })
        dialog()
            .setView(scrolled(box))
            .setPositiveButton("Tushunarli", null)
            .setNeutralButton("Qoʻllanma") { _, _ -> showGuide() }
            .show()
    }

    private fun textIcon(t: String, scale: Float = 0.5f): (Canvas, Float, Float, Float, Paint) -> Unit = { c, x, y, s, p ->
        p.textSize = s * scale
        p.style = Paint.Style.FILL
        c.drawText(t, x, y - (p.descent() + p.ascent()) / 2f, p)
    }

    /** Qo'llanma: klaviaturaning BARCHA imkoniyatlari (hamma yangiliklar jamlanmasi), bo'limlarga ajratilgan */
    private fun showGuide() {
        val box = infoBox("Qoʻllanma", "MROS Keyboard ${Updater.currentVersionName(this)} · barcha imkoniyatlar")

        guideHeader(box, "ASOSIY")
        guideTip(box, cBlue, { c, x, y, s, p -> Icons.keyboard(c, x, y, s, p) }, "Yoqish",
            "Sozlamalar tepasidagi “1. Yoqish” va “2. Tanlash” tugmalari.")
        guideTip(box, cIndigo, { c, x, y, s, p -> Icons.globe(c, x, y, s, p) }, "Tilni almashtirish",
            "Yuqoridagi 🌐 UZ belgisini bosing. (Sozlamalarda “Boʻshliqni bosib turish → Tillar” tanlansa — boʻsh joyni bosib turib ham.)")
        guideTip(box, cPurple, textIcon("oʻ", 0.62f), "Qoʻshimcha harflar",
            "Harfni bosib turing: o → oʻ, g → gʻ, у → ў, tepada — raqamlar.")
        guideTip(box, cGray, { c, x, y, s, p -> Icons.shift(c, x, y, s, p, 2) }, "CAPS LOCK",
            "Shift’ni ikki marta tez bosing.")
        guideTip(box, cGreen, { c, x, y, s, p ->
            p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textIcon("123", 0.52f)(c, x, y, s, p)
        }, "Raqamlar", "?123 → 123: katta raqam paneli (1 2 3 … * 0 #).")
        guideTip(box, cBlue, { c, x, y, s, p ->
            p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            textIcon(".com", 0.42f)(c, x, y, s, p)
        }, "Domenlar", "Nuqtani bosib turing: .com .uz .ru mail.ru @gmail.com")
        guideTip(box, cTeal, { c, x, y, s, p -> Icons.arrowRight(c, x, y, s, p) }, "Kursorni siljitish",
            "Boʻsh joy ustida barmoqni chapga-oʻngga suring. Yoki boʻsh joyni bosib turing — iOS kabi trackpad: harflar yoʻqoladi, " +
                "barmoqni oʻngga, chapga, tepaga, pastga surib kursorni yuring.")
        guideTip(box, cGray, { c, x, y, s, p -> Icons.menu(c, x, y, s, p) }, "☰ Menyu",
            "Yuqoridagi ☰ ni bosing yoki 😊 ni bosib turing — orqa fon, ovoz, tebranish, inkognito, chiroyli shrift, " +
                "suzuvchi va bir qoʻlda rejim, WMS. Qolgani — shu ilovada.")

        guideHeader(box, "YOZISH")
        guideTip(box, cYellow, { c, x, y, s, p -> Icons.bulb(c, x, y, s, p) }, "Soʻz takliflari",
            "Yozayotganingizda tepada takliflar chiqadi — bossangiz, soʻz toʻliq yoziladi. Koʻp yozgan soʻzlaringizni " +
                "oʻrganib boradi (Sozlamalar → Yozish).")
        guideTip(box, cYellow, { c, x, y, s, p -> Icons.smiley(c, x, y, s, p) }, "Emoji takliflari",
            "salom → 👋, yurak → ❤️ — taklif qatorining oʻng chetida.")
        guideTip(box, cOrange, { c, x, y, s, p -> Icons.calculator(c, x, y, s, p) }, "Kalkulyator",
            "Gap ichida ham: 15+20+40-30= yozing — javob (45) taklif qatorida chiqadi, bossangiz yoziladi. 123 panelida ham ishlaydi.")
        guideTip(box, cGreen, textIcon("💳", 0.5f), "Karta va telefon raqami",
            "8600123456789012 yozing — taklif qatorida 8600 1234 5678 9012 chiqadi; +998901234567 → +998 90 123 45 67.")
        guideTip(box, cRed, { c, x, y, s, p -> Icons.mic(c, x, y, s, p) }, "Ovoz bilan yozish",
            "Yuqoridagi 🎤 tugmasi — gapiring, matn yoziladi. Tili — Sozlamalar → Ovoz va tarjimon.")
        guideTip(box, cTeal, { c, x, y, s, p -> Icons.translate(c, x, y, s, p) }, "Tarjimon",
            "Yuqoridagi tarjima tugmasi: yozing — tarjimasi maydonga darhol tushadi. Tillar — panelning oʻzida.")
        guideTip(box, cBlue, { c, x, y, s, p -> Icons.textCursor(c, x, y, s, p) }, "Matn tahrirlash",
            "Yuqoridagi ⌶ tugmasi: strelkalar, belgilash, hammasi, nusxa, kesish, qoʻyish, bekor qilish.")
        guideTip(box, cPink, textIcon(FancyText.apply(4, "Aa"), 0.5f), "Chiroyli shrift",
            "☰ menyu → “Chiroyli shrift” (har bosishda keyingisi) yoki Sozlamalar → Chiroyli shrift: " +
                "${FancyText.styles.size - 1} xil uslub. Yoqiq paytda takliflar chiqmaydi.")
        guideTip(box, cYellow, { c, x, y, s, p -> Icons.smiley(c, x, y, s, p) }, "Emoji",
            "😊 tugmasi, tepada — qidiruv. Emojini bosib turing — teri rangi; hamma emojilar uchun bir marta: Sozlamalar → Koʻrinish.")
        guideTip(box, cYellow, textIcon("(ツ)", 0.4f), "Kaomoji", "😊 emoji paneli → tepadagi (ツ) tugmasi.")

        guideHeader(box, "BUFER")
        guideTip(box, cOrange, { c, x, y, s, p -> Icons.clipboard(c, x, y, s, p) }, "Bufer",
            "Yuqoridagi 📋: oxirgi ${ClipImages.MAX_TEXTS} ta matn va ${ClipImages.MAX} ta rasm. Bosing — joylanadi.")
        guideTip(box, cOrange, { c, x, y, s, p -> Icons.pin(c, x, y, s, p) }, "Qadash va tahrirlash",
            "Buferda matnni bosib turing (yoki ⋯): qadash — hech qachon oʻchmaydi, tahrirlash, oʻchirish.")
        guideTip(box, cOrange, { c, x, y, s, p -> Icons.paste(c, x, y, s, p) }, "Oxirgi nusxa",
            "Biror joyda nusxa olsangiz — taklif qatorida chiqadi, bir bosishda joylanadi.")
        guideTip(box, cOrange, textIcon("🖼", 0.5f), "Rasmlar",
            "Nusxa olingan rasmlar va galereyadagi oxirgi rasm ham buferda turadi (Sozlamalar → Bufer).")

        guideHeader(box, "KOʻRINISH")
        guideTip(box, cPurple, { c, x, y, s, p -> Icons.drop(c, x, y, s, p) }, "Mavzular",
            "Sozlamalar → Mavzular: Tizim, Oq, Qora, gradientlar va RGB tugmalar (Toʻlqin, Nafas, Tarqalish).")
        guideTip(box, cTeal, textIcon("🏞", 0.5f), "Fon rasmi",
            "Sozlamalar → Fon rasmi: oʻz rasmingiz; xiralashtirish va qoraytirish bilan.")
        guideTip(box, cBlue, textIcon("🧊", 0.5f), "Orqa fonni olish",
            "☰ menyu → “Orqa fonni olish”: klaviatura shaffof shisha boʻladi, orqasidagi ilova koʻrinadi. " +
                "Shaffoflik pardasi — Sozlamalar → Koʻrinish.")
        guideTip(box, cBlue, textIcon("╭", 0.6f), "Burchaklar",
            "Sozlamalar → Koʻrinish → Klaviatura burchaklari: ${Corners.LABELS.size} xil shakl.")
        guideTip(box, cRed, textIcon("🎄", 0.5f), "Bayram mavzulari",
            "🎄 Yangi yil, 🌷 Navroʻz, 🌙 Ramazon — oʻz vaqtida oʻzi yoqiladi (Sozlamalar → Mavzular).")
        guideTip(box, cTeal, textIcon("🌦", 0.5f), "Ob-havo effekti",
            "Yomgʻir, qor, chaqmoq, tuman — klaviatura orqasida (Sozlamalar → Ob-havo effekti). " +
                "Bayram va ob-havo effektlari klaviatura ochilgach 6 soniya oʻynaydi va toʻxtaydi — yozish sekinlashmaydi.")
        guideTip(box, cOrange, textIcon("🐱", 0.5f), "Klaviatura mushugi",
            "Boʻsh joy tugmasida yashaydi, yozganingiz sari oʻsadi (Sozlamalar → Klaviatura mushugi).")
        guideTip(box, cGray, { c, x, y, s, p -> Icons.arrowsVertical(c, x, y, s, p) }, "Oʻlcham",
            "Sozlamalar → Oʻlcham va joylashuv: balandlik va pastdan masofa.")

        guideHeader(box, "OVOZ VA TEBRANISH")
        guideTip(box, cGreen, { c, x, y, s, p -> Icons.speaker(c, x, y, s, p) }, "Tugma ovozi",
            "☰ menyu yoki Sozlamalar. Turlari: Mexanik, Thock, Yozuv mashinkasi, Pufakcha; balandligi 0–100%.")
        guideTip(box, cPurple, { c, x, y, s, p -> Icons.vibrate(c, x, y, s, p) }, "Tebranish",
            "☰ menyu; kuchi — Sozlamalar → Tovush va tebranish.")

        guideHeader(box, "REJIMLAR")
        guideTip(box, cTeal, { c, x, y, s, p -> Icons.floating(c, x, y, s, p) }, "Suzuvchi klaviatura",
            "☰ menyu → “Suzuvchi klaviatura”. Pastki tutqichdan suring, oʻng burchakdan choʻzing, ⤓ — joyiga.")
        guideTip(box, cOrange, { c, x, y, s, p -> Icons.oneHand(c, x, y, s, p) }, "Bir qoʻlda yozish",
            "☰ menyu → “Bir qoʻlda” → Chap yoki Oʻng. Boʻsh tomonda: ⇄ — boshqa qoʻl, ↔ — toʻliq kenglik.")
        guideTip(box, cPurple, { c, x, y, s, p -> Icons.gamepad(c, x, y, s * 1.1f, p) }, "Game rejimi",
            "Oʻyinlarda oʻzi yoqiladi. Yuqoridagi 🎮 bosilsa — shu ilovada oʻchadi.")
        guideTip(box, cGray, { c, x, y, s, p -> Icons.incognito(c, x, y, s, p) }, "Inkognito",
            "☰ menyu → inkognito: hech narsa eslab qolinmaydi. Brauzerning maxfiy oynasida oʻzi yoqiladi.")
        guideTip(box, cBlue, { c, x, y, s, p ->
            p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            textIcon("WMS", 0.36f)(c, x, y, s, p)
        }, "WMS rejimi", "☰ menyu → WMS: faqat KATTA harflar — “Bu ilova” yoki “Hammasi”. Ombor ilovalaridagi kodlar uchun.")

        guideHeader(box, "BOSHQA")
        guideTip(box, cIndigo, { c, x, y, s, p -> Icons.font(c, x, y, s, p) }, "Shaxsiy shrift",
            "Sozlamalar → Shaxsiy shrift → “TTF fayl yuklash”.")
        guideTip(box, cGreen, textIcon("💾", 0.5f), "Zaxira nusxa",
            "Sozlamalar → Zaxira nusxa: sozlamalar, oʻrganilgan soʻzlar, bufer va fon rasmi bitta faylga. " +
                "Yangi telefonda — “Zaxiradan tiklash”.")
        guideTip(box, cGreen, { c, x, y, s, p -> Icons.sync(c, x, y, s, p) }, "Yangilanishlar",
            "Yangi versiya chiqsa bildirishnoma keladi — bir bosishda oʻrnatiladi. Nima yangiligi — “Yangiliklar”da. " +
                "Android 16 va undan eski telefonlarda versiya 16.9.9 deb koʻrinadi, Android 17 da — 17.x.")
        guideTip(box, cBlue, textIcon("✉", 0.5f), "Kamchilik yozish",
            "Sozlamalar → Kamchilik yozish: nima ishlamayotganini yozing — GitHub orqali yuboriladi (GitHub akkaunti kerak).")
        guideTip(box, cRed, { c, x, y, s, p -> Icons.info(c, x, y, s, p) }, "Xatoliklar hisoboti",
            "Muammo boʻlsa: Sozlamalar → Xatoliklar hisoboti → “Nusxa olish” va bizga yuboring. Yozgan matningiz unda boʻlmaydi.")

        dialog()
            .setView(scrolled(box))
            .setPositiveButton("Tushunarli", null)
            .show()
    }

    private fun diagSubtitle(): String {
        val n = Diag.errorCount(this)
        return if (n == 0) "Muammo boʻlsa — nusxa olib bizga yuboring" else "$n ta xato yozilgan · nusxa olib yuboring"
    }

    /** Diagnostika hisoboti: telefon, sozlamalar, klaviatura hisoblagichlari va xatolar — nusxa olish yoki ulashish */
    private fun showDiag(sub: TextView?) {
        val report = Diag.report(this, prefs)
        val box = infoBox("Xatoliklar hisoboti",
            "Nusxa olib, Telegram orqali yuboring — muammo tezroq topiladi. Yozgan matningiz hisobotda boʻlmaydi.")
        box.addView(TextView(this).apply {
            text = report
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(textColor)
            setTextIsSelectable(true)
        })
        dialog()
            .setView(scrolled(box))
            .setPositiveButton("Nusxa olish") { _, _ ->
                try {
                    getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("MROS hisobot", report))
                    toast("Nusxa olindi — endi Telegram’da yuboring")
                } catch (_: Exception) {
                    toast("Nusxa olib boʻlmadi")
                }
            }
            .setNeutralButton("Ulashish") { _, _ ->
                try {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                    startActivity(Intent.createChooser(send, "Hisobotni yuborish"))
                } catch (_: Exception) {
                    toast("Ulashib boʻlmadi")
                }
            }
            .setNegativeButton("Tozalash") { _, _ ->
                Diag.clear(this)
                sub?.text = diagSubtitle()
                toast("Tozalandi")
            }
            .show()
    }

    private fun guideHeader(box: LinearLayout, t: String) {
        box.addView(TextView(this).apply {
            text = t
            textSize = 12.5f
            setTextColor(subColor)
            setPadding(0, dp(16f), 0, dp(6f))
        })
    }

    private fun guideTip(box: LinearLayout, color: Int, draw: (Canvas, Float, Float, Float, Paint) -> Unit, title: String, text: String) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(0, dp(6f), 0, dp(6f))
        r.addView(GlassIcon(this, tileRes(color), 38f, draw))
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(dp(12f), 0, 0, 0)
        t.addView(TextView(this).apply {
            this.text = title
            textSize = 15.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(textColor)
        })
        t.addView(TextView(this).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(subColor)
        })
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(r)
    }

    companion object {
        private const val REQ_FONT = 71
        private const val REQ_NOTIF = 72
        private const val REQ_BG = 73
        private const val REQ_MIC = 74
        private const val REQ_BACKUP = 75
        private const val REQ_RESTORE = 76
        private const val REQ_LOC = 77
        private const val REQ_GALLERY = 78
        /** Klaviaturadan: mikrofon ruxsatini so'rash */
        const val OPEN_MIC = "mic"
        /** Faqat SHU versiyaning yangiliklari (eskilari — qo'llanmada) */
        private const val WHATS_NEW = "• Qoʻllanma va yangiliklar endi alohida: “Yangiliklar”da faqat yangi narsalar, " +
            "“Qoʻllanma”da — klaviaturaning hamma imkoniyatlari boʻlim-boʻlim\n" +
            "• Xatoliklar hisoboti (Sozlamalar → Yangilanishlar): muammo boʻlsa, nusxa olib yuboring — sababi tez topiladi\n" +
            "• Android 17: klaviatura ishga tushganda sozlamalar qotib qolib (ANR) yopilishi tuzatildi — klaviatura ham shu sababli toʻxtardi\n" +
            "• Android 15–17: sozlamalardagi “Sinab koʻring” maydoni endi klaviatura ostida qolmaydi\n" +
            "• Takliflar va kalkulyator ishonchliroq: ilova matnni bermasa ham ishlaydi, ichki xato klaviaturani yopib qoʻymaydi\n" +
            "• Samsung: yangilanish oʻrnatilmasa — sababi va yechimi koʻrsatiladi (Auto Blocker)"
    }
}
