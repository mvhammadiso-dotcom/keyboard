package uz.mros.keyboard

import android.content.Context
import android.content.SharedPreferences

/** Barcha sozlamalar bitta joyda. */
class Prefs(context: Context) {
    val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("mros_keyboard", Context.MODE_PRIVATE)

    private fun b(key: String, def: Boolean) = sp.getBoolean(key, def)
    private fun setB(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()
    private fun i(key: String, def: Int) = sp.getInt(key, def)
    private fun setI(key: String, v: Int) = sp.edit().putInt(key, v).apply()
    private fun l(key: String, def: Long) = sp.getLong(key, def)
    private fun setL(key: String, v: Long) = sp.edit().putLong(key, v).apply()
    private fun s(key: String, def: String) = sp.getString(key, def) ?: def
    private fun setS(key: String, v: String) = sp.edit().putString(key, v).apply()

    /** 0 = tizimga qarab, 1 = yorug', 2 = qorong'i */
    var theme: Int
        get() = i("theme", 0)
        set(v) = setI("theme", v)

    var sound: Boolean
        get() = b("sound", false)
        set(v) = setB("sound", v)

    /** Tugma ovozi balandligi, % (50 ≈ tizimdagi odatiy ovoz) */
    var soundVolume: Int
        get() = i("sound_volume", 50)
        set(v) = setI("sound_volume", v)

    var vibrate: Boolean
        get() = b("vibrate", true)
        set(v) = setB("vibrate", v)

    /** 0 yengil, 1 o'rta, 2 kuchli */
    var vibrateStrength: Int
        get() = i("vibrate_strength", 0)
        set(v) = setI("vibrate_strength", v)

    var numberRow: Boolean
        get() = b("number_row", false)
        set(v) = setB("number_row", v)

    var keyPopup: Boolean
        get() = b("key_popup", true)
        set(v) = setB("key_popup", v)

    var blur: Boolean
        get() = b("blur", false)
        set(v) = setB("blur", v)

    /** Bir martalik xabar ko'rsatildi (xabar ID si) — qayta chiqmaydi */
    var announceSeen: String
        get() = s("announce_seen", "")
        set(v) = setS("announce_seen", v)

    /** Klaviatura yuqori burchaklari: 0 — to'g'ri, 1..6 — [Corners.LABELS] */
    var cornerStyle: Int
        get() = i("corner_style", Corners.DEFAULT).coerceIn(0, Corners.LABELS.size - 1)
        set(v) = setI("corner_style", v)

    /** Orqa fon olingan: klaviatura shaffof shisha — orqasidagi ilova ko'rinadi */
    var clearBg: Boolean
        get() = b("clear_bg", false)
        set(v) = setB("clear_bg", v)

    /** Shaffof fondagi parda, % (0 — butunlay shaffof; ko'proq — harflar yaxshiroq o'qiladi) */
    var clearBgVeil: Int
        get() = i("clear_bg_veil", 40)
        set(v) = setI("clear_bg_veil", v)

    /** Suyuq shisha effektlari: jele animatsiya, suv to'lqini, yorug'lik */
    var liquidEffects: Boolean
        get() = b("liquid", true)
        set(v) = setB("liquid", v)

    /** Navigatsiya paneli ustidan qo'shimcha masofa (dp) */
    var bottomOffset: Int
        get() = i("bottom_offset", 6)
        set(v) = setI("bottom_offset", v)

    // ---- yangilanishlar ----
    /** Yangi versiyani o'zi yuklab o'rnatish (Wi-Fi'da) */
    var autoUpdate: Boolean
        get() = b("auto_update", true)
        set(v) = setB("auto_update", v)

    var autoInstalledVersion: Long
        get() = l("auto_installed_version", 0L)
        set(v) = setL("auto_installed_version", v)

    var updateNotify: Boolean
        get() = b("update_notify", true)
        set(v) = setB("update_notify", v)

    /** Qo'llanma oxirgi marta ko'rsatilgan versiya */
    var lastSeenVersion: Long
        get() = l("last_seen_version", 0L)
        set(v) = setL("last_seen_version", v)

    /** Qaysi versiya haqida bildirishnoma yuborilgan */
    var notifiedVersion: Long
        get() = l("notified_version", 0L)
        set(v) = setL("notified_version", v)

    var lastUpdateCheck: Long
        get() = l("last_update_check", 0L)
        set(v) = setL("last_update_check", v)

    var latestVersion: Long
        get() = l("latest_version", 0L)
        set(v) = setL("latest_version", v)

    var latestTag: String
        get() = s("latest_tag", "")
        set(v) = setS("latest_tag", v)

    var latestNotes: String
        get() = s("latest_notes", "")
        set(v) = setS("latest_notes", v)

    /** Oxirgi versiya APK havolasi (hozir tekshirib bo'lmasa ham yangilash mumkin bo'lsin) */
    var latestApk: String
        get() = s("latest_apk", "")
        set(v) = setS("latest_apk", v)

    /** Shaxsiy shrift o'zgargan vaqt (keshni yangilash uchun) */
    var fontStamp: Long
        get() = l("font_stamp", 0L)
        set(v) = setL("font_stamp", v)

    /** 0 = 3D emoji (bor bo'lsa), 1 = tizim emojisi, 2 = shaxsiy shrift */
    var emojiStyle: Int
        get() = i("emoji_style", 0)
        set(v) = setI("emoji_style", v)

    // ---- fon rasmi ----
    /** Fon rasmi o'zgargan vaqt; 0 — rasm yo'q */
    var bgStamp: Long
        get() = l("bg_stamp", 0L)
        set(v) = setL("bg_stamp", v)

    /** Rasm ustidagi qoraytirish (qorong'i) / oqartirish (yorug'), % */
    var bgDim: Int
        get() = i("bg_dim", 30)
        set(v) = setI("bg_dim", v)

    var bgBlur: Boolean
        get() = b("bg_blur", false)
        set(v) = setB("bg_blur", v)

    /** Ovozli yozish tili: "auto" — klaviatura tiliga qarab, yoki "uz-UZ" kabi nutq tili */
    var voiceLang: String
        get() = s("voice_lang", "auto")
        set(v) = setS("voice_lang", v)

    // ---- game rejimi ----
    /** 0 = avtomatik (o'yinlarda va o'zingiz tanlagan ilovalarda), 1 = doim yoqiq, 2 = o'chiq */
    var gameMode: Int
        get() = i("game_mode", 0)
        set(v) = setI("game_mode", v)

    /** Game rejimi qo'lda yoqilgan ilovalar */
    var gameApps: Set<String>
        get() = s("game_apps", "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) = setS("game_apps", v.joinToString(","))

    /** Game rejimi qo'lda o'chirilgan ilovalar (o'yin bo'lsa ham) */
    var noGameApps: Set<String>
        get() = s("no_game_apps", "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) = setS("no_game_apps", v.joinToString(","))

    /** WMS rejimi hamma ilovalarda: faqat KATTA harflar */
    var wmsAll: Boolean
        get() = b("wms_all", false)
        set(v) = setB("wms_all", v)

    /** WMS rejimi yoqilgan ilovalar */
    var wmsApps: Set<String>
        get() = s("wms_apps", "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) = setS("wms_apps", v.joinToString(","))

    fun wmsFor(pkg: String?): Boolean = wmsAll || (pkg != null && pkg in wmsApps)

    /** Game rejimida klaviatura ixcham (pastroq) — o'yin ekrani kamroq to'siladi */
    var gameCompact: Boolean
        get() = b("game_compact", true)
        set(v) = setB("game_compact", v)

    // ---- suzuvchi klaviatura ----
    var floating: Boolean
        get() = b("floating", false)
        set(v) = setB("floating", v)

    /** Suzuvchi klaviatura kengligi, ekran kengligidan % */
    var floatScale: Int
        get() = i("float_scale", 78)
        set(v) = setI("float_scale", v)

    /** Joylashuv: chap chet (0..1 — bo'sh joyning ulushi) */
    var floatX: Float
        get() = sp.getFloat("float_x", 0.5f)
        set(v) = sp.edit().putFloat("float_x", v).apply()

    /** Joylashuv: pastdan masofa (0..1 — bo'sh joyning ulushi, 0 = eng pastda) */
    var floatY: Float
        get() = sp.getFloat("float_y", 0.12f)
        set(v) = sp.edit().putFloat("float_y", v).apply()

    /** Sozlamalar oynasida suzuvchi o'lcham/joy o'zgartirilgan vaqt — klaviatura qayta hisoblaydi */
    var floatStamp: Long
        get() = l("float_stamp", 0L)
        set(v) = setL("float_stamp", v)

    /** Oxirgi nusxa olingan matn taklif qatorida ko'rsatilsinmi */
    var clipStrip: Boolean
        get() = b("clip_strip", true)
        set(v) = setB("clip_strip", v)

    /** Ovozli yozish usuli: 0 = klaviaturaning o'zida, 1 = Google ovoz oynasi */
    var voiceMode: Int
        get() = i("voice_mode", 0)
        set(v) = setI("voice_mode", v)

    // ---- mavzular to'plami ----
    /** Tayyor mavzu id'si (Themes.all); "" — standart (Tizim / Oq / Qora) */
    var themePreset: String
        get() = s("theme_preset", "")
        set(v) = setS("theme_preset", v)

    /** Tugmalar atrofida RGB (kamalak) yorug'lik */
    var rgbKeys: Boolean
        get() = b("rgb_keys", false)
        set(v) = setB("rgb_keys", v)

    /** Chiroyli shrift uslubi (FancyText.styles indeksi); 0 — oddiy */
    /** RGB effekti: 0 statik, 1 to'lqin, 2 nafas, 3 tarqalish */
    var rgbMode: Int
        get() = i("rgb_mode", 0)
        set(v) = setI("rgb_mode", v)

    // ---------------- ob-havo ----------------
    var weatherOn: Boolean
        get() = b("weather_on", false)
        set(v) = setB("weather_on", v)
    var weatherCity: String
        get() = s("weather_city", "")
        set(v) = setS("weather_city", v)
    var weatherLat: Double
        get() = s("weather_lat", "0").toDoubleOrNull() ?: 0.0
        set(v) = setS("weather_lat", v.toString())
    var weatherLon: Double
        get() = s("weather_lon", "0").toDoubleOrNull() ?: 0.0
        set(v) = setS("weather_lon", v.toString())
    var weatherCode: Int
        get() = i("weather_code", 0)
        set(v) = setI("weather_code", v)
    var weatherDay: Boolean
        get() = b("weather_day", true)
        set(v) = setB("weather_day", v)
    var weatherTemp: Int
        get() = i("weather_temp", 0)
        set(v) = setI("weather_temp", v)
    var weatherWind: Int
        get() = i("weather_wind", 0)
        set(v) = setI("weather_wind", v)
    var weatherTime: Long
        get() = l("weather_time", 0L)
        set(v) = setL("weather_time", v)

    // ---------------- klaviatura mushugi ----------------
    var petOn: Boolean
        get() = b("pet_on", true)
        set(v) = setB("pet_on", v)
    /** 0 malla, 1 kulrang, 2 qora, 3 oq */
    var petCoat: Int
        get() = i("pet_coat", 0)
        set(v) = setI("pet_coat", v)
    /** Mushuk "yegan" harflar soni — shunga qarab o'sadi */
    var petChars: Long
        get() = l("pet_chars", 0L)
        set(v) = setL("pet_chars", v)

    // ---------------- buferdagi rasmlar ----------------
    var clipImages: Boolean
        get() = b("clip_images", true)
        set(v) = setB("clip_images", v)
    /** Galereyadagi oxirgi rasmni buferga olish (ruxsat kerak) */
    var galleryLatest: Boolean
        get() = b("gallery_latest", false)
        set(v) = setB("gallery_latest", v)
    /** Galereyadan oxirgi olingan rasm id'si — qayta olinmasin */
    var galleryLastId: Long
        get() = l("gallery_last_id", 0L)
        set(v) = setL("gallery_last_id", v)

    /** Bayram mavzusi: 0 avto (o'z vaqtida), 1 o'chiq, 2 Yangi yil, 3 Navro'z, 4 Ramazon */
    var festiveMode: Int
        get() = i("festive_mode", 0)
        set(v) = setI("festive_mode", v)

    var fancyStyle: Int
        get() = i("fancy_style", 0)
        set(v) = setI("fancy_style", v)

    /** Bir qo'lda yozish: 0 o'chiq, 1 chap qo'l, 2 o'ng qo'l */
    var oneHand: Int
        get() = i("one_hand", 0)
        set(v) = setI("one_hand", v)

    /** Bir qo'l rejimida klaviatura kengligi, % */
    var oneHandWidth: Int
        get() = i("one_hand_width", 80)
        set(v) = setI("one_hand_width", v)

    /** Inkognito: qo'lda yoqilgan (so'z o'rganmaydi, buferga saqlamaydi) */
    var incognito: Boolean
        get() = b("incognito", false)
        set(v) = setB("incognito", v)

    /** Brauzerning maxfiy oynasida inkognito o'zi yoqilsin */
    var incognitoAuto: Boolean
        get() = b("incognito_auto", true)
        set(v) = setB("incognito_auto", v)

    /** "12+5=" yozilganda javob taklif qatorida chiqsin */
    /** Bo'shliqni bosib turish: 0 — kursor (iOS trackpad), 1 — tillar ro'yxati */
    var spaceLongPress: Int
        get() = i("space_long", 0)
        set(v) = setI("space_long", v)

    /** Tugma ovozi turi: 0 tizim, 1 mexanik (Blue), 2 yumshoq (thock), 3 yozuv mashinkasi, 4 pufakcha */
    var soundPack: Int
        get() = i("sound_pack", 0)
        set(v) = setI("sound_pack", v)

    /** Karta va telefon raqamlarini chiroyli yozish (8600 1234 5678 9012, +998 90 123 45 67) */
    var numberFormat: Boolean
        get() = b("number_format", true)
        set(v) = setB("number_format", v)

    var calculator: Boolean
        get() = b("calculator", true)
        set(v) = setB("calculator", v)

    var recentKaomoji: List<String>
        get() = s("recent_kaomoji", "").split(SEP).filter { it.isNotEmpty() }
        set(v) = setS("recent_kaomoji", v.joinToString(SEP))

    // ---- tarjimon ----
    /** "auto" yoki til kodi */
    var translateFrom: String
        get() = s("tr_from", "auto")
        set(v) = setS("tr_from", v)

    var translateTo: String
        get() = s("tr_to", "en")
        set(v) = setS("tr_to", v)

    var heightPercent: Int
        get() = i("height_pct", 100)
        set(v) = setI("height_pct", v)

    var autoCap: Boolean
        get() = b("auto_cap", true)
        set(v) = setB("auto_cap", v)

    var doubleSpacePeriod: Boolean
        get() = b("double_space", true)
        set(v) = setB("double_space", v)

    var suggestions: Boolean
        get() = b("suggestions", true)
        set(v) = setB("suggestions", v)

    var learnWords: Boolean
        get() = b("learn", true)
        set(v) = setB("learn", v)

    /** 0 = rasmiy (oʻ gʻ maʼno), 1 = oddiy apostrof (o' g') */
    var apostropheStyle: Int
        get() = i("apostrophe", 0)
        set(v) = setI("apostrophe", v)

    var languages: List<Lang>
        get() {
            val list = s("langs", "uz,ru,en").split(',').mapNotNull { Lang.of(it.trim()) }.distinct()
            return list.ifEmpty { listOf(Lang.UZ) }
        }
        set(v) = setS("langs", v.joinToString(",") { it.code })

    var currentLang: Lang
        get() {
            val langs = languages
            val c = Lang.of(s("cur_lang", langs.first().code))
            return if (c != null && c in langs) c else langs.first()
        }
        set(v) = setS("cur_lang", v.code)

    var recentEmoji: List<String>
        get() = s("recent_emoji", "").split(SEP).filter { it.isNotEmpty() }
        set(v) = setS("recent_emoji", v.joinToString(SEP))

    var clips: List<String>
        get() = s("clips", "").split(SEP).filter { it.isNotEmpty() }
        set(v) = setS("clips", v.joinToString(SEP))

    /** Qadalgan (o'chmaydigan) bufer yozuvlari */
    var pinnedClips: List<String>
        get() = s("pinned_clips", "").split(SEP).filter { it.isNotEmpty() }
        set(v) = setS("pinned_clips", v.joinToString(SEP))

    /** Oxirgi nusxa olingan vaqt (taklif qatorida ko'rsatish uchun) */
    var clipTime: Long
        get() = l("clip_time", 0L)
        set(v) = setL("clip_time", v)

    /** Taklif qatoridagi bufer yopilgan (✕) yoki joylangan vaqt */
    var clipDismissed: Long
        get() = l("clip_dismissed", 0L)
        set(v) = setL("clip_dismissed", v)

    /** Yangilanish haqida oxirgi marta eslatilgan vaqt */
    var notifiedAt: Long
        get() = l("notified_at", 0L)
        set(v) = setL("notified_at", v)

    /** Emoji teri rangi: avval shu emoji uchun tanlangani, bo'lmasa — umumiy (0 — sariq) */
    fun toneFor(base: String): Int = sp.getInt("tone_$base", -1).let { if (it < 0) defaultTone else it }
    fun setTone(base: String, tone: Int) = sp.edit().putInt("tone_$base", tone).apply()

    /** Barcha emojilar uchun teri rangi (0 — sariq, 1..5) */
    var defaultTone: Int
        get() = i("default_tone", 0)
        set(v) = setI("default_tone", v)

    /** Umumiy rang tanlanganda — har bir emoji uchun alohida tanlanganlar o'chiriladi */
    fun setAllTones(tone: Int) {
        val e = sp.edit()
        for (k in sp.all.keys) if (k.startsWith("tone_")) e.remove(k)
        e.putInt("default_tone", tone).apply()
    }

    /** So'z yozilganda taklif qatorida emoji (salom → 👋) */
    var emojiSuggest: Boolean
        get() = b("emoji_suggest", true)
        set(v) = setB("emoji_suggest", v)

    companion object {
        const val SEP = "\u0001"
    }
}
