package com.example.core.device

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object PhonePilotNotificationBridge {
    private val _stopRequested = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val stopRequested: SharedFlow<Unit> = _stopRequested.asSharedFlow()

    fun emitStopRequest() {
        _stopRequested.tryEmit(Unit)
    }
}

class PhonePilotActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_STOP_PHONE_PILOT) {
            PhonePilotNotificationBridge.emitStopRequest()
            PhonePilotNotificationHelper.dismiss(context)
        }
    }

    companion object {
        const val ACTION_STOP_PHONE_PILOT = "com.example.action.STOP_PHONE_PILOT"
    }
}

object PhonePilotNotificationHelper {
    private const val CHANNEL_ID = "astra_phone_pilot_channel"
    private const val NOTIFICATION_ID = 4401

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Phone Pilot Automation",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows active cross-app phone automation status and Stop control."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showProgress(context: Context, title: String, detail: String, ongoing: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getBroadcast(
            context,
            101,
            Intent(context, PhonePilotActionReceiver::class.java).apply {
                action = PhonePilotActionReceiver.ACTION_STOP_PHONE_PILOT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_icon_foreground_1796949364325)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (ongoing) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Phone Pilot",
                stopIntent
            )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }

    fun dismiss(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }
}
