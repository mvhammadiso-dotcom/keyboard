package uz.mros.keyboard

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Ilova jarayoni: xatoliklar jurnali har qanday qismdan (klaviatura, sozlamalar, fon ishi) boshlanganda ham yoqiladi */
class MrosApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Diag.install(this)
    }
}

/**
 * Xatoliklar jurnali va diagnostika hisoboti (Sozlamalar → Xatoliklar hisoboti).
 * Telefonni qo'lda sinab bo'lmaganda muammoni topish uchun: qulash, ushlangan xatolar,
 * Android'ning ilovani yopish sabablari va klaviaturaning ichki hisoblagichlari.
 * Yozilgan matn HECH QACHON saqlanmaydi — faqat xato turi, joyi va sonlar.
 */
object Diag {

    private const val FILE = "errors.log"
    private const val MAX_BYTES = 48 * 1024
    private val QUOTED = Regex("\"[^\"]*\"|'[^']*'")

    @Volatile
    private var installed = false
    @Volatile
    private var app: Context? = null

    // bir xil xato ketma-ket takrorlansa jurnal to'lib ketmasin
    private var lastKey: String? = null
    private var lastAt = 0L
    private var repeats = 0

    // ---- klaviatura holati (faqat xotirada, jarayon qayta boshlansa nolga tushadi) ----
    /** Oxirgi maydon: ilova paketi, inputType, imeOptions */
    @Volatile
    var field = "—"
    /** Takliflar / kalkulyator ruxsati va o'chirilgan bo'lsa — sababi */
    @Volatile
    var flags = "—"
    val starts = AtomicInteger()
    /** Klaviatura oynasi kech yaratilib, maydon ma'lumoti keyin berilgan holatlar */
    val lateStarts = AtomicInteger()
    val textReads = AtomicInteger()
    /** Ilova kursordan oldingi matnni bermadi (null) */
    val textNull = AtomicInteger()
    val textFail = AtomicInteger()
    val suggestRuns = AtomicInteger()
    val suggestShown = AtomicInteger()
    val calcShown = AtomicInteger()

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                write("QULADI", "oqim: ${t.name}", e)
            } catch (_: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** Ushlangan xato: ilova ishlashda davom etadi, lekin jurnalga yoziladi */
    fun error(where: String, e: Throwable) {
        try {
            write("XATO", where, e)
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    private fun write(kind: String, where: String, e: Throwable) {
        val ctx = app ?: return
        val key = where + "|" + e.javaClass.name + "|" + (e.stackTrace.firstOrNull()?.toString() ?: "")
        val now = System.currentTimeMillis()
        if (kind != "QULADI" && key == lastKey && now - lastAt < 60_000L) {
            repeats++
            return
        }
        val sb = StringBuilder()
        if (repeats > 0) sb.append("   (oldingi xato yana ").append(repeats).append(" marta takrorlandi)\n")
        lastKey = key
        lastAt = now
        repeats = 0
        sb.append(stamp(now)).append("  ").append(kind).append("  v").append(Updater.realVersionName(ctx))
            .append("  ").append(where).append('\n')
        appendStack(sb, e)
        sb.append('\n')
        val f = File(ctx.filesDir, FILE)
        if (f.length() > MAX_BYTES) {
            // eskilarini tashlaymiz — oxirgi yarmi qoladi
            val keep = f.readText().takeLast(MAX_BYTES / 2)
            f.writeText("…\n" + keep.substring(keep.indexOf('\n') + 1))
        }
        f.appendText(sb.toString())
    }

    private fun appendStack(sb: StringBuilder, e: Throwable) {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth < 4) {
            if (depth > 0) sb.append("Sababi: ")
            // xabardagi qo'shtirnoq ichidagi qism (masalan, For input string: "...") yozilgan matn bo'lishi mumkin — yashiramiz
            val msg = (t.message ?: "").replace(QUOTED, "\"…\"").take(160)
            sb.append(t.javaClass.name).append(": ").append(msg).append('\n')
            for (el in t.stackTrace.take(if (depth == 0) 18 else 8)) sb.append("    at ").append(el).append('\n')
            t = t.cause
            depth++
        }
    }

    fun errorCount(ctx: Context): Int = try {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) 0 else f.readLines().count { it.contains("  XATO  ") || it.contains("  QULADI  ") }
    } catch (_: Exception) {
        0
    }

    fun clear(ctx: Context) {
        synchronized(this) {
            File(ctx.filesDir, FILE).delete()
            lastKey = null
            repeats = 0
        }
    }

    /** Foydalanuvchi nusxa olib yuboradigan to'liq hisobot */
    fun report(ctx: Context, prefs: Prefs): String {
        val sb = StringBuilder()
        sb.append("MROS Keyboard — xatoliklar hisoboti\n")
        sb.append("Vaqt: ").append(stamp(System.currentTimeMillis())).append('\n')
        val real = Updater.realVersionName(ctx)
        val shown = Updater.currentVersionName(ctx)
        sb.append("Versiya: ").append(real).append(if (shown != real) " (ekranda: $shown)" else "").append('\n')
        sb.append("Telefon: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        samsungPlatform()?.let { sb.append("Samsung platforma: ").append(it).append('\n') }
        sb.append("Proshivka: ").append(Build.DISPLAY).append('\n')
        sb.append("Klaviatura: ").append(imeStatus(ctx)).append('\n')

        sb.append("\n— Sozlamalar —\n")
        sb.append("Tillar: ").append(prefs.languages.joinToString(",") { it.code }).append(" · hozirgi: ").append(prefs.currentLang.code).append('\n')
        sb.append("Takliflar: ").append(yn(prefs.suggestions)).append(" · kalkulyator: ").append(yn(prefs.calculator))
            .append(" · oʻrganish: ").append(yn(prefs.learnWords)).append(" · emoji taklifi: ").append(yn(prefs.emojiSuggest)).append('\n')
        sb.append("Game: ").append(prefs.gameMode).append(" · WMS hammasi: ").append(yn(prefs.wmsAll))
            .append(" · chiroyli shrift: ").append(prefs.fancyStyle).append(" · inkognito: ").append(yn(prefs.incognito)).append('\n')
        sb.append("Suzuvchi: ").append(yn(prefs.floating)).append(" · bir qoʻlda: ").append(prefs.oneHand)
            .append(" · ovoz: ").append(yn(prefs.sound)).append("/").append(prefs.soundPack)
            .append(" · tebranish: ").append(yn(prefs.vibrate)).append('\n')
        sb.append("Mavzu: ").append(prefs.theme).append(" · orqa fon olingan: ").append(yn(prefs.clearBg))
            .append(" · xiralik: ").append(yn(prefs.bgBlur)).append(" · burchak: ").append(prefs.cornerStyle).append('\n')

        sb.append("\n— Klaviatura (jarayon boshlanganidan beri) —\n")
        sb.append("Maydon: ").append(field).append('\n')
        sb.append("Ruxsatlar: ").append(flags).append('\n')
        sb.append("Ishga tushish: ").append(starts.get()).append(" · kech: ").append(lateStarts.get()).append('\n')
        sb.append("Matn oʻqish: ").append(textReads.get()).append(" · javobsiz: ").append(textNull.get())
            .append(" · xato: ").append(textFail.get()).append('\n')
        sb.append("Takliflar hisoblandi: ").append(suggestRuns.get()).append(" · koʻrsatildi: ").append(suggestShown.get())
            .append(" · kalkulyator: ").append(calcShown.get()).append('\n')

        sb.append("\n— Android ilovani yopgan holatlar —\n")
        sb.append(exitReasons(ctx)).append('\n')

        sb.append("\n— Xatolar jurnali —\n")
        val log = try {
            File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()
        } catch (_: Exception) {
            null
        }
        sb.append(if (log.isNullOrBlank()) "Xato yozilmagan\n" else log)
        return sb.toString()
    }

    private fun yn(b: Boolean) = if (b) "ha" else "yoʻq"

    private fun stamp(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    /** Samsung'ning One UI platforma raqami (boshqa telefonlarda null) */
    private fun samsungPlatform(): String? = try {
        val f = Build.VERSION::class.java.getField("SEM_PLATFORM_INT")
        f.getInt(null).toString()
    } catch (_: Throwable) {
        null
    }

    private fun imeStatus(ctx: Context): String = try {
        val imm = ctx.getSystemService(InputMethodManager::class.java)
        val enabled = imm?.enabledInputMethodList?.any { it.packageName == ctx.packageName } == true
        val current = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        val selected = current.startsWith(ctx.packageName + "/")
        (if (enabled) "yoqilgan" else "YOQILMAGAN") + ", " + (if (selected) "tanlangan" else "tanlanmagan")
    } catch (_: Exception) {
        "nomaʼlum"
    }

    /** Android 11+: oxirgi yopilishlar (qulash, ANR, xotira yetmasligi, Android 17 xotira cheklovi va h.k.) */
    private fun exitReasons(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "Android 11 dan eski — maʼlumot yoʻq"
        return try {
            val am = ctx.getSystemService(ActivityManager::class.java) ?: return "—"
            val list = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 8)
            if (list.isEmpty()) return "Yoʻq"
            list.joinToString("\n") { e ->
                stamp(e.timestamp) + "  " + reasonName(e.reason) +
                    (e.description?.takeIf { it.isNotBlank() }?.let { "  ($it)" } ?: "") +
                    "  xotira: " + (e.pss / 1024) + " MB"
            }
        } catch (_: Throwable) {
            "Oʻqib boʻlmadi"
        }
    }

    private fun reasonName(r: Int): String = when (r) {
        1 -> "oʻzi yopildi"
        2 -> "signal"
        3 -> "xotira yetmadi"
        4 -> "QULADI"
        5 -> "QULADI (native)"
        6 -> "ANR (javob bermadi)"
        7 -> "ishga tushmadi"
        8 -> "ruxsat oʻzgardi"
        9 -> "resursni koʻp ishlatdi"
        10 -> "foydalanuvchi yopdi"
        11 -> "foydalanuvchi toʻxtatdi"
        12 -> "bogʻliq jarayon yopildi"
        13 -> "boshqa"
        14 -> "muzlatildi"
        15 -> "paket holati oʻzgardi"
        16 -> "yangilandi"
        17 -> "XOTIRA CHEKLOVI (Android 17)"
        else -> "nomaʼlum ($r)"
    }
}
