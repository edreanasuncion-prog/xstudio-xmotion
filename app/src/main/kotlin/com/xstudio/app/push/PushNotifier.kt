package com.xstudio.app.push

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xstudio.app.MainActivity
import com.xstudio.app.R

/** Builds the system notification from a data-only FCM message. Works whether the app is open or not. */
object PushNotifier {
    const val CH_MESSAGES = "xs_messages"
    const val CH_SOCIAL = "xs_social"
    const val CH_UPDATES = "xs_updates"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "New direct messages and message requests" },
                NotificationChannel(CH_SOCIAL, "Activity", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Likes, comments, replies and new followers" },
                NotificationChannel(CH_UPDATES, "Updates and announcements", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "New app versions and news from X Studio" }
            )
        )
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, data: Map<String, String>) {
        val type = data["type"].orEmpty()
        val title = data["title"].orEmpty().ifBlank { "X Studio" }
        val body = data["body"].orEmpty()
        val route = data["route"].orEmpty()
        val url = data["url"].orEmpty()

        // Let open screens refresh themselves (feed counts, chat, announcement popup).
        DeepLinkBus.refresh.tryEmit(Unit)

        if (type == "message" && route == "chat:${DeepLinkBus.activeChat}") return
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        ensureChannels(ctx)

        val channel = when (type) {
            "message", "message_request" -> CH_MESSAGES
            "update", "announcement" -> CH_UPDATES
            else -> CH_SOCIAL
        }
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLinkBus.EXTRA_ROUTE, route)
            putExtra(DeepLinkBus.EXTRA_URL, url)
        }
        val tag = if (route.isNotBlank()) route else type
        val pending = PendingIntent.getActivity(
            ctx, tag.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_xstudio)
            .setColor(0xFFF08A3C.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (channel == CH_SOCIAL) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (channel == CH_MESSAGES) NotificationCompat.CATEGORY_MESSAGE else NotificationCompat.CATEGORY_SOCIAL)
            .build()
        // The same conversation or post replaces its previous notification instead of stacking.
        NotificationManagerCompat.from(ctx).notify(tag, 1, notification)
    }
}
