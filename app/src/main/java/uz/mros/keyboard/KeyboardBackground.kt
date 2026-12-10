package uz.mros.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Klaviatura foni uchun foydalanuvchi tanlagan rasm.
 * Rasm ilovaning ichki papkasiga kichraytirilib (JPEG) saqlanadi; klaviatura uni fon oqimida o'qiydi.
 */
object KeyboardBackground {
    private const val MAX_SIDE = 1600

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var cached: Bitmap? = null

    @Volatile
    private var cachedKey = ""
    private var loadingKey = ""

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun file(ctx: Context) = File(ctx.filesDir, "keyboard_bg.jpg")

    fun exists(ctx: Context) = file(ctx).exists()

    /** Rasm tayyor bo'lsa qaytaradi, bo'lmasa fon oqimida yuklab, tayyor bo'lganda onReady chaqiradi. */
    fun cachedOrLoad(ctx: Context, stamp: Long, blur: Boolean, onReady: () -> Unit): Bitmap? {
        if (stamp == 0L) return null
        val key = "$stamp|$blur"
        if (key == cachedKey) return cached
        synchronized(this) {
            if (loadingKey == key) return null
            loadingKey = key
        }
        val app = ctx.applicationContext
        Thread {
            val bmp = try {
                load(file(app), blur)
            } catch (_: Throwable) {
                null
            }
            synchronized(this) {
                if (loadingKey == key) {
                    cached = bmp
                    cachedKey = key
                }
            }
            main.post { onReady() }
        }.start()
        return null
    }

    private fun load(f: File, blur: Boolean): Bitmap? {
        if (!f.exists()) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        return if (blur) blurred(bmp) else bmp
    }

    /** Arzon xiralashtirish: kichraytirib-kattalashtirish (ikki bosqich — tekis chiqadi). */
    private fun blurred(b: Bitmap): Bitmap {
        val w = b.width
        val h = b.height
        val small = Bitmap.createScaledBitmap(b, max(1, w / 24), max(1, h / 24), true)
        val mid = Bitmap.createScaledBitmap(small, max(1, w / 6), max(1, h / 6), true)
        val out = Bitmap.createScaledBitmap(mid, w / 2, h / 2, true)
        small.recycle()
        mid.recycle()
        return out
    }

    /**
     * Rasmni "center crop" qilib chizadi, ustiga mavzuga mos parda (qorong'ida qora, yorug'da oq) tortadi —
     * harflar har qanday rasmda o'qiladigan bo'lsin.
     */
    fun draw(c: Canvas, bmp: Bitmap, w: Int, h: Int, dark: Boolean, dimPercent: Int) {
        if (w <= 0 || h <= 0) return
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val scale = max(w / bw, h / bh)
        val cw = w / scale
        val ch = h / scale
        val left = ((bw - cw) / 2f).roundToInt()
        val top = ((bh - ch) / 2f).roundToInt()
        src.set(left, top, (left + cw).roundToInt(), (top + ch).roundToInt())
        dst.set(0f, 0f, w.toFloat(), h.toFloat())
        paint.alpha = 255
        c.drawBitmap(bmp, src, dst, paint)
        val a = (dimPercent.coerceIn(0, 90) * 255 / 100)
        if (a > 0) c.drawColor(((a shl 24) or (if (dark) 0x000000 else 0xFFFFFF)))
    }

    /** Rasmni import qiladi. Xato bo'lsa — xabar matni, muvaffaqiyatli bo'lsa — null. Fon oqimida chaqiring. */
    fun import(ctx: Context, uri: Uri): String? {
        try {
            val cr = ctx.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // inJustDecodeBounds rejimida decodeStream doim null qaytaradi — faqat o'lchamni o'qiymiz
            val opened = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
                true
            } ?: false
            if (!opened) return "Rasmni oʻqib boʻlmadi"
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return "Bu rasm fayli emas"
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return "Rasmni ochib boʻlmadi"
            // telefon kamerasi rasmlari: EXIF bo'yicha to'g'ri burchakka aylantiramiz
            val rotation = try {
                cr.openInputStream(uri)?.use { s ->
                    when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }
            val longSide = max(bmp.width, bmp.height)
            if (rotation != 0f || longSide > MAX_SIDE) {
                val m = Matrix()
                if (longSide > MAX_SIDE) {
                    val s = MAX_SIDE.toFloat() / longSide
                    m.postScale(s, s)
                }
                if (rotation != 0f) m.postRotate(rotation)
                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (r !== bmp) bmp.recycle()
                bmp = r
            }
            val tmp = File(ctx.filesDir, "keyboard_bg.tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bmp.recycle()
            val dstFile = file(ctx)
            dstFile.delete()
            if (!tmp.renameTo(dstFile)) {
                tmp.copyTo(dstFile, overwrite = true)
                tmp.delete()
            }
            return null
        } catch (e: OutOfMemoryError) {
            return "Rasm juda katta"
        } catch (e: Exception) {
            return "Xato: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun remove(ctx: Context) {
        file(ctx).delete()
        synchronized(this) {
            cached = null
            cachedKey = ""
            loadingKey = ""
        }
    }
}
