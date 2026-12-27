package uz.mros.keyboard

import android.Manifest
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Buferdagi rasmlar: nusxa olingan rasmlar va galereyadagi oxirgi saqlangan rasm.
 * Rasmlar ilovaning o'z papkasida saqlanadi (eng ko'pi [MAX] ta) va [ClipImageProvider] orqali
 * faqat qo'yilayotgan ilovaga vaqtincha ruxsat bilan beriladi.
 */
object ClipImages {
    /** Buferda eng ko'pi shuncha rasm turadi (eng yangilari) */
    const val MAX = 10
    /** Matnlar: oxirgi shuncha nusxa (qadalganlar bunga kirmaydi — ular alohida saqlanadi) */
    const val MAX_TEXTS = 30
    /** Klaviaturaning o'zi tizim buferiga qo'ygan rasm — qayta olinmasin */
    const val LABEL = "MROS rasm"
    private const val MAX_SIDE = 1600
    private val NAME = Regex("[0-9]+_[cg]\\.(png|jpg)")

    class Img(val file: File, val time: Long, val fromGallery: Boolean)

    fun dir(ctx: Context): File = File(ctx.filesDir, "clip_img").apply { mkdirs() }

    fun validName(name: String) = NAME.matches(name)

    fun authority(ctx: Context) = ctx.packageName + ".clipimages"

    fun uriOf(ctx: Context, f: File): Uri = Uri.parse("content://" + authority(ctx) + "/" + f.name)

    fun mimeOf(name: String) = if (name.endsWith(".png")) "image/png" else "image/jpeg"

    fun list(ctx: Context): List<Img> {
        val files = dir(ctx).listFiles()?.filter { validName(it.name) } ?: return emptyList()
        val all = files.map { f ->
            val t = f.name.substringBefore('_').toLongOrNull() ?: f.lastModified()
            Img(f, t, f.name.contains("_g."))
        }.sortedByDescending { it.time }
        if (all.size <= MAX) return all
        // chegaradan ortig'i (masalan, avval 12 ta saqlangan bo'lsa) — eng eskilari o'chadi
        for (i in all.drop(MAX)) delete(i)
        return all.take(MAX)
    }

    fun delete(img: Img) {
        thumbs.remove(img.file.name)
        img.file.delete()
    }

    fun clear(ctx: Context) {
        for (i in list(ctx)) delete(i)
    }

    /** Rasmni nusxalab olamiz (katta bo'lsa — kichraytiriladi). Asosiy oqimda chaqirmang. */
    fun importFrom(ctx: Context, uri: Uri, mimeHint: String?, gallery: Boolean): File? = try {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
        else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val bmp = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
            if (bmp == null) null
            else {
                val mime = mimeHint ?: bounds.outMimeType ?: ""
                // skrinshot, stiker (shaffof) — PNG; foto — JPEG
                val png = mime.contains("png") || mime.contains("webp") || mime.contains("gif") || bmp.hasAlpha()
                val f = File(dir(ctx), System.currentTimeMillis().toString() + (if (gallery) "_g" else "_c") + if (png) ".png" else ".jpg")
                FileOutputStream(f).use { out ->
                    bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, out)
                }
                bmp.recycle()
                trim(ctx)
                f
            }
        }
    } catch (_: Throwable) {
        null
    }

    private fun trim(ctx: Context) {
        val all = list(ctx)
        for (i in all.drop(MAX)) delete(i)
    }

    // ---------------- galereya ----------------

    fun galleryPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasGalleryPermission(ctx: Context): Boolean =
        galleryPermissions().any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Galereyadagi eng oxirgi rasm: (id, uri, mime) */
    private fun latestGallery(ctx: Context): Triple<Long, Uri, String?>? = try {
        val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE)
        ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null,
            MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c: Cursor ->
            if (!c.moveToFirst()) null
            else {
                val id = c.getLong(0)
                Triple(id, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), c.getString(1))
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** Yangi rasm saqlangan bo'lsa — buferga olamiz. true — yangi rasm qo'shildi. Asosiy oqimda chaqirmang. */
    fun syncGallery(ctx: Context, prefs: Prefs): Boolean {
        if (!prefs.galleryLatest || !hasGalleryPermission(ctx)) return false
        val (id, uri, mime) = latestGallery(ctx) ?: return false
        if (id == prefs.galleryLastId) return false
        prefs.galleryLastId = id
        return importFrom(ctx, uri, mime, true) != null
    }

    // ---------------- kichik nusxalar (panel uchun) ----------------

    private val thumbs = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pending = HashSet<String>()
    /** Ochilmagan (buzilgan) fayllar — qayta-qayta urinilmasin */
    private val failed = HashSet<String>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Tayyor bo'lsa — qaytaradi; bo'lmasa fonda tayyorlab, [onReady] ni chaqiradi */
    fun thumb(img: Img, sizePx: Int, onReady: () -> Unit): Bitmap? {
        val key = img.file.name
        thumbs.get(key)?.let { return it }
        if (key in failed || !pending.add(key)) return null
        worker.execute {
            val bmp = try {
                val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(img.file.path, b)
                var s = 1
                while (max(b.outWidth, b.outHeight) / (s * 2) >= sizePx) s *= 2
                BitmapFactory.decodeFile(img.file.path, BitmapFactory.Options().apply { inSampleSize = s })
            } catch (_: Throwable) {
                null
            }
            main.post {
                pending.remove(key)
                if (bmp != null) {
                    thumbs.put(key, bmp)
                    onReady()
                } else failed.add(key)
            }
        }
        return null
    }
}

/** Buferdagi rasmlarni qo'yilayotgan ilovaga beradi (faqat o'qish, faqat vaqtincha ruxsat bilan) */
class ClipImageProvider : ContentProvider() {
    override fun onCreate() = true

    private fun fileOf(uri: Uri): File? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (!ClipImages.validName(name)) return null
        val f = File(ClipImages.dir(ctx), name)
        return if (f.isFile) f else null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("faqat o'qish")
        val f = fileOf(uri) ?: throw java.io.FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = fileOf(uri)?.let { ClipImages.mimeOf(it.name) }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = fileOf(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols)
        c.addRow(cols.map {
            when (it) {
                OpenableColumns.DISPLAY_NAME -> "MROS_" + f.name
                OpenableColumns.SIZE -> f.length()
                else -> null
            }
        }.toTypedArray())
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
