package com.arceusvault.strata.data.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.arceusvault.strata.MainActivity
import com.arceusvault.strata.R
import com.arceusvault.strata.StrataApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while transfers run, with one progress notification. The work itself
 * runs in [TransferManager]; this service only mirrors its state. Not exported.
 * The notification shows counts and progress only, never file names, since it can appear on the lock screen.
 */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(this, emptyList()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val transfers = (application as StrataApp).container.transfers
        scope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            transfers.items.sample(1000).collectLatest { list ->
                val nm = getSystemService(NotificationManager::class.java)
                if (list.none { it.state == TransferState.QUEUED || it.state == TransferState.RUNNING }) {
                    if (list.any { it.state == TransferState.WAITING_SIGN_IN }) nm.notify(SIGN_IN_ID, signInNotice(this@TransferService))
                    ServiceCompat.stopForeground(this@TransferService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    nm.notify(NOTIFICATION_ID, build(this@TransferService, list))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 caps dataSync time; stop cleanly and let the user resume from the app.
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "transfers"
        private const val NOTIFICATION_ID = 1

        fun intent(context: Context) = Intent(context, TransferService::class.java)

        private const val SIGN_IN_ID = 2

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.channel_transfers), NotificationManager.IMPORTANCE_LOW),
                )
            }
        }

        private fun openApp(context: Context) = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        /** Shown when Strata ended the session mid-transfer (a restart or the 7-day limit). */
        private fun signInNotice(context: Context): Notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notify_sign_in))
                .setContentText(context.getString(R.string.notify_sign_in_text))
                .setAutoCancel(true)
                .setContentIntent(openApp(context))
                .build()

        private fun build(context: Context, list: List<Transfer>): Notification {
            val active = list.filter { it.state == TransferState.QUEUED || it.state == TransferState.RUNNING }
            val total = active.sumOf { it.total ?: 0L }
            val done = active.sumOf { it.done }
            val ups = active.count { it.direction == Direction.UP }
            val downs = active.size - ups
            val title = when {
                ups > 0 && downs > 0 -> context.getString(R.string.notify_both, ups, downs)
                ups > 0 -> context.resources.getQuantityString(R.plurals.notify_uploading, ups, ups)
                else -> context.resources.getQuantityString(R.plurals.notify_downloading, downs, downs)
            }
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(if (total > 0) "$percent%" else null)
                .setProgress(100, percent, total <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(openApp(context))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}
