package com.rollcalltrack.app.alerts

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rollcalltrack.app.MainActivity
import com.rollcalltrack.app.R
import com.rollcalltrack.app.data.AlertHit
import com.rollcalltrack.app.data.alertsOpenUri
import com.rollcalltrack.app.data.itemOpenUri

object AlertNotifier {
    const val CHANNEL_ID = "rollcalltrack_alerts"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Roll Call alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Watchlist votes, STOCK Act filings, and saved bill updates"
        }
        manager.createNotificationChannel(channel)
    }

    fun post(context: Context, hit: AlertHit) {
        val link = if (hit.id == "summary") alertsOpenUri() else itemOpenUri(hit.url, hit.openTitle)
        show(context, hit.id.hashCode(), hit.title, hit.text, link)
    }

    fun postTest(context: Context) {
        show(
            context = context,
            id = 1001,
            title = "Roll Call Track",
            text = "Alerts are working on this device.",
            link = alertsOpenUri(),
        )
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, id: Int, title: String, text: String, link: String) {
        if (!canPost(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(link)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
