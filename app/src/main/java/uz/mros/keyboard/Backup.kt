package uz.mros.keyboard

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zaxira nusxa: sozlamalar, o'rganilgan so'zlar, bufer (qadalganlar bilan) va fon rasmi bitta JSON faylga yoziladi.
 * Yangi telefonda shu fayldan tiklanadi. Shaxsiy emoji shrifti (katta fayl) zaxiraga kirmaydi.
 */
object Backup {
    private const val APP = "mros-keyboard"
    private const val FORMAT = 1
    private const val MAX_BG = 6L * 1024 * 1024

    /** Qurilmaga xos yoki vaqtinchalik qiymatlar — ko'chirilmaydi */
    private val SKIP = setOf(
        "auto_installed_version", "last_update_check", "latest_version", "latest_tag", "latest_notes",
        "notified_version", "notified_at", "last_seen_version", "notif_asked", "learn_reset", "learn_reload",
        "float_stamp", "font_stamp", "bg_stamp", "clip_time", "clip_dismissed",
    )

    fun suggestedName(): String =
        "mros-keyboard-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"

    /** Zaxira yaratadi; xato bo'lsa — matn, aks holda null */
    fun export(ctx: Context, uri: Uri): String? {
        return try {
            val prefs = Prefs(ctx)
            val root = JSONObject()
            root.put("app", APP)
            root.put("format", FORMAT)
            root.put("version", Updater.currentVersionName(ctx))
            root.put("created", System.currentTimeMillis())

            val p = JSONObject()
            for ((k, v) in prefs.sp.all) {
                if (k in SKIP || v == null) continue
                val e = JSONObject()
                when (v) {
                    is Boolean -> { e.put("t", "b"); e.put("v", v) }
                    is Int -> { e.put("t", "i"); e.put("v", v) }
                    is Long -> { e.put("t", "l"); e.put("v", v) }
                    is Float -> { e.put("t", "f"); e.put("v", v.toDouble()) }
                    is String -> { e.put("t", "s"); e.put("v", v) }
                    is Set<*> -> { e.put("t", "ss"); e.put("v", org.json.JSONArray(v.map { it.toString() })) }
                    else -> continue
                }
                p.put(k, e)
            }
            root.put("prefs", p)

            val learned = JSONObject()
            for (l in Lang.values()) {
                val f = File(ctx.filesDir, "user_${l.code}.txt")
                if (f.exists() && f.length() > 0) learned.put(l.code, f.readText(Charsets.UTF_8))
            }
            root.put("learned", learned)

            val bg = KeyboardBackground.file(ctx)
            if (bg.exists() && bg.length() in 1..MAX_BG && prefs.bgStamp != 0L) {
                root.put("background", Base64.encodeToString(bg.readBytes(), Base64.NO_WRAP))
            }

            val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: return "Faylni yozib boʻlmadi"
            out.use { it.write(root.toString().toByteArray(Charsets.UTF_8)) }
            null
        } catch (e: Exception) {
            "Zaxira yaratilmadi: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    class Info(val version: String, val created: Long, val words: Int, val hasBackground: Boolean)

    /** Faylni o'qib tekshiradi (tiklashdan oldin ko'rsatish uchun) */
    fun read(ctx: Context, uri: Uri): Pair<JSONObject?, String?> {
        return try {
            val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: return null to "Faylni ochib boʻlmadi"
            val root = JSONObject(text)
            if (root.optString("app") != APP) return null to "Bu MROS Keyboard zaxira fayli emas"
            if (root.optInt("format", 0) > FORMAT) return null to "Zaxira yangiroq versiyada yaratilgan — ilovani yangilang"
            root to null
        } catch (_: OutOfMemoryError) {
            null to "Fayl juda katta"
        } catch (_: Exception) {
            null to "Fayl buzilgan yoki notoʻgʻri"
        }
    }

    fun info(root: JSONObject): Info {
        val learned = root.optJSONObject("learned")
        var words = 0
        if (learned != null) for (k in learned.keys()) words += learned.optString(k).count { it == '\n' }
        return Info(root.optString("version"), root.optLong("created"), words, root.has("background"))
    }

    /** Tiklaydi; xato bo'lsa — matn, aks holda null */
    fun restore(ctx: Context, root: JSONObject): String? {
        return try {
            val prefs = Prefs(ctx)
            val ed = prefs.sp.edit()
            val p = root.optJSONObject("prefs")
            if (p != null) {
                for (k in p.keys()) {
                    if (k in SKIP) continue
                    val e = p.optJSONObject(k) ?: continue
                    when (e.optString("t")) {
                        "b" -> ed.putBoolean(k, e.optBoolean("v"))
                        "i" -> ed.putInt(k, e.optInt("v"))
                        "l" -> ed.putLong(k, e.optLong("v"))
                        "f" -> ed.putFloat(k, e.optDouble("v").toFloat())
                        "s" -> ed.putString(k, e.optString("v"))
                        "ss" -> {
                            val arr = e.optJSONArray("v") ?: continue
                            ed.putStringSet(k, (0 until arr.length()).map { arr.optString(it) }.toSet())
                        }
                    }
                }
            }
            val now = System.currentTimeMillis()
            // o'rganilgan so'zlar
            val learned = root.optJSONObject("learned")
            if (learned != null) {
                for (l in Lang.values()) {
                    val t = learned.optString(l.code, "")
                    if (t.isNotEmpty()) File(ctx.filesDir, "user_${l.code}.txt").writeText(t, Charsets.UTF_8)
                }
                ed.putLong("learn_reload", now)
            }
            // fon rasmi
            val bg = root.optString("background", "")
            if (bg.isNotEmpty()) {
                val bytes = Base64.decode(bg, Base64.DEFAULT)
                val tmp = File(ctx.filesDir, "keyboard_bg.tmp")
                tmp.writeBytes(bytes)
                val dst = KeyboardBackground.file(ctx)
                if (!tmp.renameTo(dst)) {
                    dst.writeBytes(bytes)
                    tmp.delete()
                }
                ed.putLong("bg_stamp", now)
            }
            ed.putLong("float_stamp", now)
            ed.commit()
            null
        } catch (e: Exception) {
            "Tiklab boʻlmadi: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}
