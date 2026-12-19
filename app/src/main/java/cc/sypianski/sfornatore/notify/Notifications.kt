package cc.sypianski.sfornatore.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import cc.sypianski.sfornatore.MainActivity
import cc.sypianski.sfornatore.R

/**
 * Jedna Danusia od strony powiadomień: kanał "fresh-bake" + funkcja `notifyFreshBuilds`
 * którą wołają Worker i (opcjonalnie) UI po ręcznym skanie.
 */
object Notifications {

    private const val CHANNEL_ID = "fresh-bake"
    private const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        if (VERSION.SDK_INT < VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Świeże buildy",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Powiadomienie kiedy w folderze pojawi się nowy APK."
        }
        nm.createNotificationChannel(channel)
    }

    fun notifyFreshBuilds(context: Context, fresh: List<FreshBuild>) {
        if (fresh.isEmpty()) return
        ensureChannel(context)

        val title = when (fresh.size) {
            1 -> "Świeży build: ${fresh[0].label}"
            else -> "${fresh.size} nowych buildów"
        }
        val bigText = fresh.joinToString("\n") { f ->
            "${f.label} — ${f.versionName}-${f.versionCode}"
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(context, 0, openIntent, flags)

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(bigText.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif)
        } catch (_: SecurityException) {
            // API 33+: brak POST_NOTIFICATIONS. Milkniemy — user zobaczy nowe buildy w apce.
        }
    }
}

data class FreshBuild(
    val label: String,
    val folderName: String,
    val versionName: String,
    val versionCode: Long,
)
