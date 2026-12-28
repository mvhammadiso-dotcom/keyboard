package uz.mros.keyboard

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Avtomatik yangilanish: GitHub Releases'dan oxirgi versiyani tekshiradi,
 * APK'ni yuklab, tizim o'rnatuvchisi (PackageInstaller) orqali o'rnatadi.
 *
 * Manba: BuildConfig.UPDATE_REPO (workflow o'zi yozadi — odatda shu repo).
 * Repo yopiq bo'lsa — BuildConfig.UPDATE_TOKEN (faqat o'qish huquqli token) bilan kiradi.
 */
object Updater {

    class Release(
        val tag: String,
        val version: Long,
        val title: String,
        val notes: String,
        val apkUrl: String,
        val assetApiUrl: String,
        val size: Long,
    )

    val repo: String get() = BuildConfig.UPDATE_REPO
    private val token: String get() = BuildConfig.UPDATE_TOKEN

    @Volatile
    private var busy = false

    fun currentVersion(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else {
            @Suppress("DEPRECATION")
            pi.versionCode.toLong()
        }
    } catch (_: Exception) {
        0L
    }

    fun currentVersionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            ?.let { AppNotice.shown(it, currentVersion(ctx) % 10_000) } ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /** Haqiqiy versiya nomi (ekrandagi "16.9.9" ko'rinishi emas) — xatoliklar hisoboti uchun */
    fun realVersionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /** Ekranda ko'rsatish uchun: "v17.0.3" → "v17.0.3", Android 17 dan pastda "v16.9.9 (3)" */
    fun shownTag(tag: String): String = "v" + AppNotice.shown(tag.removePrefix("v"), versionFromTag(tag) % 10_000)

    /** "v10.0.5" -> 10*1_000_000 + 0*10_000 + 5 (build.gradle.kts dagi versionCode bilan bir xil formula) */
    fun versionFromTag(tag: String): Long {
        val m = Regex("(\\d+)\\.(\\d+)\\.(\\d+)").find(tag)
        if (m != null) {
            val (a, b, c) = m.destructured
            return a.toLong() * 1_000_000 + b.toLong() * 10_000 + c.toLong()
        }
        return Regex("(\\d+)\\D*$").find(tag)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    }

    private fun open(url: String, accept: String, auth: Boolean): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("User-Agent", "MROS-Keyboard")
        if (auth && token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    /**
     * Oxirgi versiyani bilish. Tarmoq so'rovi — asosiy oqimda chaqirmang.
     *
     * Ochiq repoda GitHub API tokensiz soatiga atigi 60 so'rov beradi va bu IP bo'yicha hisoblanadi:
     * mobil operatorlarda bitta IP ortida juda ko'p odam bo'ladi, cheklov tez tugaydi
     * ("GitHub vaqtincha cheklov qo'ydi"). Shuning uchun versiyani oddiy sahifadan bilamiz (u bu cheklovga
     * kirmaydi), API'ni esa faqat yangi versiya chiqqanda — "nima yangi" matni uchun so'raymiz.
     */
    @Throws(IOException::class)
    fun fetchLatest(ctx: Context): Release {
        if (repo.isBlank()) throw IOException("Yangilanish manbasi sozlanmagan")
        // yopiq repo: faqat API orqali (token bilan cheklov soatiga 5000)
        if (token.isNotBlank()) return fetchApi()
        // 1) release sahifasi, 2) git teglari ro'yxati (git clone ishlatadigan yo'l), 3) API —
        // biri cheklansa ham boshqasi bilan oxirgi versiya baribir topiladi
        val tag = try {
            latestTagWeb()
        } catch (_: IOException) {
            try {
                latestTagGit()
            } catch (_: IOException) {
                return fetchApi()
            }
        }
        val web = releaseFor(tag)
        if (web.version <= currentVersion(ctx)) return web
        return try {
            val api = fetchApi()
            if (api.tag == web.tag) api else web
        } catch (_: Exception) {
            web   // izohsiz bo'lsa ham yangilash ishlaydi
        }
    }

    /** API'siz: github.com/<repo>/releases/latest sahifasi .../releases/tag/<tag> ga yo'naltiradi */
    @Throws(IOException::class)
    private fun latestTagWeb(): String {
        val c = open("https://github.com/$repo/releases/latest", "text/html", false)
        c.instanceFollowRedirects = false
        val loc = try {
            val code = c.responseCode
            if (code !in 300..399) throw IOException("GitHub javobi: $code")
            c.getHeaderField("Location") ?: throw IOException("Release topilmadi")
        } finally {
            c.disconnect()
        }
        return Regex("/releases/tag/([^/?#]+)").find(loc)?.groupValues?.get(1)
            ?: throw IOException("Release topilmadi")
    }

    /** Git orqali (git clone ishlatadigan yo'l, API cheklovi yo'q): repodagi v1.2.3 teglaridan eng kattasi */
    @Throws(IOException::class)
    private fun latestTagGit(): String {
        val c = open("https://github.com/$repo.git/info/refs?service=git-upload-pack", "*/*", false)
        try {
            val code = c.responseCode
            if (code != 200) throw IOException("GitHub javobi: $code")
            val text = c.inputStream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
            return Regex("refs/tags/(v\\d+\\.\\d+\\.\\d+)").findAll(text).map { it.groupValues[1] }
                .maxByOrNull { versionFromTag(it) } ?: throw IOException("Release topilmadi")
        } finally {
            c.disconnect()
        }
    }

    /** Teg bo'yicha release (izohsiz): APK nomi release sahifasidagi ro'yxatdan, topilmasa — odatiy nom */
    private fun releaseFor(tag: String): Release =
        Release(tag, versionFromTag(tag), "MROS Keyboard $tag", "", downloadUrl(tag, findApk(tag) ?: "MROS-Keyboard-$tag.apk"), "", 0L)

    private fun downloadUrl(tag: String, apk: String) = "https://github.com/$repo/releases/download/$tag/$apk"

    /** Oldingi muvaffaqiyatli tekshiruvdan ma'lum oxirgi versiya — hozir tekshirib bo'lmasa ham ko'rsatish va yangilash uchun */
    fun cached(ctx: Context): Release? {
        val p = Prefs(ctx)
        val tag = p.latestTag
        if (repo.isBlank() || tag.isBlank() || p.latestVersion <= 0L) return null
        val url = p.latestApk.ifBlank { downloadUrl(tag, "MROS-Keyboard-$tag.apk") }
        return Release(tag, p.latestVersion, "MROS Keyboard $tag", p.latestNotes, url, "", 0L)
    }

    /** Release'dagi APK fayl nomi (release sahifasidagi fayllar ro'yxatidan); topilmasa — null */
    private fun findApk(tag: String): String? = try {
        val c = open("https://github.com/$repo/releases/expanded_assets/$tag", "text/html", false)
        try {
            if (c.responseCode != 200) null
            else {
                val html = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                Regex("/releases/download/[^\"/]+/([^\"/]+\\.apk)\"").find(html)?.groupValues?.get(1)
            }
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    @Throws(IOException::class)
    private fun fetchApi(): Release {
        val conn = open("https://api.github.com/repos/$repo/releases/latest", "application/vnd.github+json", true)
        try {
            val code = conn.responseCode
            if (code == 404) {
                throw IOException(
                    if (token.isBlank()) "Repo yopiq: reponi ochiq qiling yoki UPDATE_TOKEN qoʻshing"
                    else "Release topilmadi yoki token huquqi yetmaydi"
                )
            }
            if (code == 401) throw IOException("Token yaroqsiz yoki muddati tugagan")
            if (code == 403 || code == 429) throw IOException("GitHub vaqtincha cheklov qoʻydi, keyinroq urinib koʻring")
            if (code != 200) throw IOException("GitHub javobi: $code")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val o = JSONObject(text)
            val tag = o.optString("tag_name")
            var url = ""
            var api = ""
            var size = 0L
            val assets = o.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        url = a.optString("browser_download_url")
                        api = a.optString("url")
                        size = a.optLong("size")
                        break
                    }
                }
            }
            if (url.isEmpty() && api.isEmpty()) throw IOException("Oxirgi releaseda APK fayl yoʻq")
            val title = o.optString("name").ifBlank { tag }
            return Release(tag, versionFromTag(tag), title, o.optString("body"), url, api, size)
        } finally {
            conn.disconnect()
        }
    }

    /** Natijani saqlab qo'yadi (sozlamalar va qo'llanma uchun). */
    fun remember(ctx: Context, r: Release) {
        val p = Prefs(ctx)
        p.lastUpdateCheck = System.currentTimeMillis()
        p.latestVersion = r.version
        // sahifa orqali bilinganda izoh bo'lmaydi — shu versiyaning avval olingan izohini o'chirmaymiz
        if (r.notes.isNotBlank() || p.latestTag != r.tag) p.latestNotes = r.notes
        p.latestTag = r.tag
        p.latestApk = r.apkUrl
    }

    private fun isMetered(ctx: Context): Boolean = try {
        ctx.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true
    } catch (_: Exception) {
        true
    }

    /**
     * Fon tekshiruvi. Yangi versiya bo'lsa:
     *  - "Avtomatik yangilash" yoqilgan va Wi-Fi bo'lsa — o'zi yuklab o'rnatadi;
     *  - aks holda bildirishnoma yuboradi.
     */
    fun backgroundCheck(ctx: Context) {
        val p = Prefs(ctx)
        if (repo.isBlank() || busy) return
        val r = fetchLatest(ctx)
        remember(ctx, r)
        if (r.version <= currentVersion(ctx)) return
        if (p.autoUpdate && p.autoInstalledVersion != r.version && !isMetered(ctx)) {
            p.autoInstalledVersion = r.version
            try {
                install(ctx, r, fromUser = false) {}
                return
            } catch (_: Exception) {
            }
        }
        // yangi versiya — darhol; e'tiborsiz qolsa — har kuni bir marta eslatamiz (3 martagacha)
        val now = System.currentTimeMillis()
        val remind = r.version == p.notifiedVersion && now - p.notifiedAt > 24L * 60 * 60 * 1000 &&
            p.sp.getInt("remind_count", 0) < 3
        if (p.updateNotify && (r.version != p.notifiedVersion || remind)) {
            Notifier.newVersion(ctx, r)
            if (r.version != p.notifiedVersion) p.sp.edit().putInt("remind_count", 0).apply()
            else p.sp.edit().putInt("remind_count", p.sp.getInt("remind_count", 0) + 1).apply()
            p.notifiedVersion = r.version
            p.notifiedAt = now
        }
    }

    /** Klaviatura ochilganda: oxirgi tekshiruvdan 30 daqiqa o'tgan bo'lsa — fonda tekshiradi. */
    fun maybeCheckInBackground(ctx: Context) {
        val p = Prefs(ctx)
        if (repo.isBlank() || busy) return
        if (!p.autoUpdate && !p.updateNotify) return
        if (System.currentTimeMillis() - p.lastUpdateCheck < 30L * 60 * 1000) return
        p.lastUpdateCheck = System.currentTimeMillis()
        val app = ctx.applicationContext
        Thread {
            try {
                backgroundCheck(app)
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun openDownload(r: Release): HttpURLConnection {
        if (token.isBlank() || r.assetApiUrl.isBlank()) {
            return open(r.apkUrl, "application/octet-stream", false)
        }
        // Yopiq repo: API orqali, token bilan; keyin imzolangan havolaga (tokensiz) o'tamiz
        val c = open(r.assetApiUrl, "application/octet-stream", true)
        c.instanceFollowRedirects = false
        val code = c.responseCode
        if (code in 300..399) {
            val loc = c.getHeaderField("Location")
            c.disconnect()
            if (loc.isNullOrBlank()) throw IOException("Yuklab olish havolasi topilmadi")
            return open(loc, "application/octet-stream", false)
        }
        if (code != 200) {
            c.disconnect()
            throw IOException("Yuklab boʻlmadi: $code")
        }
        return c
    }

    /** Samsung telefonimi ("Auto Blocker" yuklab olingan ilovalarni o'rnatishni to'sadi) */
    val isSamsung: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    const val SAMSUNG_HINT = "Samsung: Sozlamalar → Xavfsizlik va maxfiylik → Auto Blocker (Avto bloklovchi) ni vaqtincha " +
        "oʻchiring va qayta urinib koʻring."

    /** O'rnatish xatosi — tushunarli matn (tizimning inglizcha kodi o'rniga) */
    fun installErrorText(status: Int, raw: String?): String {
        val base = when (status) {
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Telefon oʻrnatishni toʻsib qoʻydi."
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Telefondagi nusxa boshqa imzo bilan oʻrnatilgan. Zaxira oling, eskisini " +
                "oʻchirib, yangisini oʻrnating."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Telefonda joy yetmadi — keraksiz fayllarni oʻchirib, qayta urinib koʻring."
            PackageInstaller.STATUS_FAILURE_INVALID -> "Fayl toʻliq yuklanmagan — qayta urinib koʻring."
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Bu versiya telefoningizga mos emas."
            else -> raw?.takeIf { it.isNotBlank() }?.let { "Xato: $it" } ?: "Nomaʼlum xato."
        }
        // Samsung'da eng ko'p sabab — Auto Blocker (One UI 6.1.1+ telefonlarda odatda yoqiq)
        val blockedLike = status == PackageInstaller.STATUS_FAILURE_BLOCKED || status == PackageInstaller.STATUS_FAILURE
        return if (isSamsung && blockedLike) "$base $SAMSUNG_HINT" else base
    }

    /**
     * APK'ni yuklab, o'rnatish sessiyasini ochadi. Android 12+ da ilovaning o'zi o'rnatgan bo'lsa,
     * keyingi yangilanishlar so'rovsiz o'rnatiladi; aks holda tizim tasdiqlash oynasi chiqadi.
     * Bloklovchi funksiya — fon oqimida chaqiring.
     */
    @Throws(Exception::class)
    fun install(ctx: Context, r: Release, fromUser: Boolean, progress: (Int) -> Unit) {
        busy = true
        try {
            val installer = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            if (Build.VERSION.SDK_INT >= 31) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            val session = installer.openSession(id)
            try {
                val conn = openDownload(r)
                val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else r.size
                conn.inputStream.use { input ->
                    session.openWrite("base.apk", 0, if (total > 0) total else -1).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var last = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                            if (pct != last) {
                                last = pct
                                progress(pct)
                            }
                        }
                        session.fsync(out)
                    }
                }
                conn.disconnect()
                val intent = Intent(ctx, InstallReceiver::class.java)
                    .setAction(InstallReceiver.ACTION)
                    .putExtra(InstallReceiver.EXTRA_FROM_USER, fromUser)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(ctx, id, intent, flags)
                session.commit(pending.intentSender)
            } catch (e: Exception) {
                try {
                    session.abandon()
                } catch (_: Exception) {
                }
                throw e
            } finally {
                session.close()
            }
        } finally {
            busy = false
        }
    }
}

/** O'rnatish natijasi: tasdiqlash oynasini ochadi (yoki bildirishnoma beradi) yoki xatoni bildiradi. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.getBooleanExtra(EXTRA_FROM_USER, false)) {
                    try {
                        context.startActivity(confirm)
                        return
                    } catch (_: Exception) {
                    }
                }
                Notifier.readyToInstall(context, confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            // foydalanuvchi "Bekor qilish"ni bosdi — xato emas
            PackageInstaller.STATUS_FAILURE_ABORTED -> {}
            else -> {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
                val raw = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Diag.error("yangilanishni oʻrnatish", IllegalStateException("status=$status: ${raw ?: "-"}"))
                Notifier.installFailed(context, Updater.installErrorText(status, raw))
            }
        }
    }

    companion object {
        const val ACTION = "uz.mros.keyboard.INSTALL_STATUS"
        const val EXTRA_FROM_USER = "from_user"
    }
}

/** Ilova yangilangandan keyin: "Yangilandi" bildirishnomasi + fon tekshiruvini qayta rejalash. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.updated(context, Updater.currentVersionName(context))
        UpdateJobService.ensureScheduled(context)
    }
}

/** Har 6 soatda yangilanishni tekshiruvchi fon vazifasi. */
class UpdateJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                Updater.backgroundCheck(app)
            } catch (_: Exception) {
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4201
        /** Har soatda tekshiriladi — yangi versiya chiqqach ko'pi bilan ~1 soatda hamma telefonga xabar boradi */
        private const val PERIOD_MS = 60L * 60 * 1000

        fun ensureScheduled(ctx: Context) {
            try {
                val js = ctx.getSystemService(JobScheduler::class.java) ?: return
                val p = Prefs(ctx)
                if ((!p.updateNotify && !p.autoUpdate) || Updater.repo.isBlank()) {
                    js.cancel(JOB_ID)
                    return
                }
                // eski versiyalar 6 soatlik ish qo'ygan — yangi oraliq bilan qayta qo'yamiz
                val pending = js.getPendingJob(JOB_ID)
                if (pending != null && pending.intervalMillis == PERIOD_MS) return
                val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .build()
                js.schedule(job)
            } catch (_: Exception) {
            }
        }
    }
}
