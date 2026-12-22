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
 * The notification side of the app: the "fresh-bake" channel + the `notifyFreshBuilds` function
 * called by the Worker and (optionally) the UI after a manual scan.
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
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_description)
        }
        nm.createNotificationChannel(channel)
    }

    fun notifyFreshBuilds(context: Context, fresh: List<FreshBuild>) {
        if (fresh.isEmpty()) return
        ensureChannel(context)

        val title = when (fresh.size) {
            1 -> context.getString(R.string.notif_title_one, fresh[0].label)
            else -> context.getString(R.string.notif_title_many, fresh.size)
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
            // API 33+: no POST_NOTIFICATIONS. We stay silent — the user will see new builds in the app.
        }
    }
}

data class FreshBuild(
    val label: String,
    val folderName: String,
    val versionName: String,
    val versionCode: Long,
)
