package uz.mros.keyboard

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Yangilanish bildirishnomalari. */
object Notifier {
    /** Muhim kanal: bildirishnoma ekran tepasida qalqib chiqadi (eski "updates" kanali o'rniga) */
    private const val CHANNEL = "updates_important"
    private const val OLD_CHANNEL = "updates"
    const val EXTRA_OPEN = "open"
    const val OPEN_UPDATE = "update"
    const val OPEN_GUIDE = "guide"

    private fun manager(ctx: Context): NotificationManager? = ctx.getSystemService(NotificationManager::class.java)

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(ctx: Context) {
        val m = manager(ctx) ?: return
        if (m.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Yangilanishlar", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "MROS Keyboard yangi versiyalari haqida"
            m.createNotificationChannel(ch)
            try {
                m.deleteNotificationChannel(OLD_CHANNEL)
            } catch (_: Exception) {
            }
        }
    }

    private fun post(ctx: Context, id: Int, title: String, text: String, open: String) {
        val i = Intent(ctx, SettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN, open)
        post(ctx, id, title, text, i)
    }

    private fun post(ctx: Context, id: Int, title: String, text: String, target: Intent, action: String? = null) {
        if (!canPost(ctx)) return
        try {
            ensureChannel(ctx)
            val pi = PendingIntent.getActivity(ctx, id, target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_update)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setColor(0xFF0A84FF.toInt())
                .setAutoCancel(true)
                .setContentIntent(pi)
            if (action != null) {
                b.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, action, pi).build())
            }
            manager(ctx)?.notify(id, b.build())
        } catch (_: Exception) {
        }
    }

    fun newVersion(ctx: Context, r: Updater.Release) {
        // "Nima yangi" ning dastlabki 2 bandi
        val points = r.notes.lineSequence().map { it.trim().trimStart('-', '*', '•', ' ') }
            .filter { it.isNotBlank() && !it.startsWith("MROS Keyboard") }.take(2).toList()
        val text = "Yangilashni tavsiya qilamiz." + if (points.isNotEmpty()) "\n• " + points.joinToString("\n• ") else ""
        val i = Intent(ctx, SettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN, OPEN_UPDATE)
        post(ctx, 1, "Yangi versiya chiqdi: ${Updater.shownTag(r.tag)}", text, i, "Yangilash")
    }

    fun updated(ctx: Context, version: String) {
        post(ctx, 2, "MROS Keyboard yangilandi ✓", "Versiya $version. Nima yangi va qanday ishlatish — koʻrish uchun bosing.", OPEN_GUIDE)
    }

    /** Yangilanish yuklab olindi, tizim tasdiqlashni so'rayapti */
    fun readyToInstall(ctx: Context, confirm: Intent) {
        post(ctx, 4, "Yangilanish tayyor", "Oʻrnatish uchun bosing — bir soniya oladi.", confirm)
    }

    fun installFailed(ctx: Context, msg: String) {
        post(ctx, 3, "Yangilanish oʻrnatilmadi", msg, OPEN_UPDATE)
    }
}
