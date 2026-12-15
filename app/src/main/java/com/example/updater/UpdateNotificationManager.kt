package com.example.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object UpdateNotificationManager {

    const val CHANNEL_ID = "auraplay_updates"
    const val NOTIFICATION_ID = 4092
    const val EXTRA_TRIGGER_UPDATE_NOW = "extra_trigger_update_now"
    const val ACTION_UPDATE_LATER = "com.example.updater.ACTION_UPDATE_LATER"
    const val EXTRA_RELEASE_TAG = "extra_release_tag"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.update_notif_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.update_notif_channel_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun showUpdateAvailableNotification(context: Context, release: GitHubReleaseInfo) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val updateNowIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TRIGGER_UPDATE_NOW, true)
            putExtra(EXTRA_RELEASE_TAG, release.tagName)
        }
        val updateNowPending = PendingIntent.getActivity(
            context,
            101,
            updateNowIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val laterIntent = Intent(context, UpdateNotificationActionReceiver::class.java).apply {
            action = ACTION_UPDATE_LATER
            putExtra(EXTRA_RELEASE_TAG, release.tagName)
        }
        val laterPending = PendingIntent.getBroadcast(
            context,
            102,
            laterIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = release.releaseNotes
            .lineSequence()
            .map { it.trim().removePrefix("-").removePrefix("*").trim() }
            .firstOrNull { it.isNotBlank() }
            ?: "${release.title} (${release.tagName}) is ready to download."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${context.getString(R.string.update_available_title)}: ${release.title}")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(updateNowPending)
            .addAction(0, context.getString(R.string.update_now), updateNowPending)
            .addAction(0, context.getString(R.string.update_later), laterPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun cancelNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }
}
