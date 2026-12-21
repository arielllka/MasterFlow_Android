package com.ariellka.masterflow.background

import com.ariellka.masterflow.MainActivity
import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.R

import android.Manifest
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
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncNotifications @Inject constructor(@param:ApplicationContext private val context: Context) {
    fun createChannel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.sync_channel), NotificationManager.IMPORTANCE_LOW))
    }

    fun enabled(): Boolean = context.getSystemService(NotificationManager::class.java)
        .getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE &&
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun builder(): NotificationCompat.Builder {
        createChannel()
        val intent = Intent(context, MainActivity::class.java).setData(Uri.parse(AppLinks.SYNC_LINK))
        val pending = PendingIntent.getActivity(context, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_refresh)
            .setContentTitle(context.getString(R.string.background_sync)).setContentIntent(pending)
            .setOnlyAlertOnce(true)
    }

    fun showRunning(progress: Int) {
        if (!enabled()) return
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder()
                .setContentText(context.getString(R.string.sync_progress, progress))
                .setProgress(100, progress, false).setOngoing(true).build())
        } catch (_: SecurityException) { }
    }

    fun showResult(operation: BackgroundSyncOperation): Boolean {
        if (!enabled()) return false
        return try {
            val message = when (operation.status) {
                SyncStatus.SUCCEEDED -> R.string.sync_succeeded
                SyncStatus.CANCELLED -> R.string.sync_cancelled
                else -> R.string.sync_failed
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder()
                .setContentText(context.getString(message)).setAutoCancel(true).setOngoing(false).build())
            true
        } catch (_: SecurityException) { false }
    }

    companion object {
        const val CHANNEL_ID = "schedule_sync"
        const val NOTIFICATION_ID = 310
    }
}
