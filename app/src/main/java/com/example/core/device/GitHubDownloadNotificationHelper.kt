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

object GitHubDownloadNotificationBridge {
    private val _cancelRequested = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val cancelRequested: SharedFlow<String> = _cancelRequested.asSharedFlow()

    fun emitCancel(jobId: String) {
        _cancelRequested.tryEmit(jobId)
    }
}

class GitHubDownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_CANCEL_GITHUB_DOWNLOAD) {
            val jobId = intent.getStringExtra(EXTRA_JOB_ID).orEmpty()
            if (jobId.isNotBlank()) {
                GitHubDownloadNotificationBridge.emitCancel(jobId)
            }
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    companion object {
        const val ACTION_CANCEL_GITHUB_DOWNLOAD = "com.example.action.CANCEL_GITHUB_DOWNLOAD"
        const val EXTRA_JOB_ID = "extra_job_id"
        const val NOTIFICATION_ID = 4402
    }
}

object GitHubDownloadNotificationHelper {
    private const val CHANNEL_ID = "astra_github_downloads_channel"

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "GitHub Downloads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress for GitHub repository archives and release assets."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showProgress(
        context: Context,
        jobId: String,
        title: String,
        detail: String,
        progressPercent: Int,
        indeterminate: Boolean,
        ongoing: Boolean
    ) {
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
            200,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getBroadcast(
            context,
            201,
            Intent(context, GitHubDownloadActionReceiver::class.java).apply {
                action = GitHubDownloadActionReceiver.ACTION_CANCEL_GITHUB_DOWNLOAD
                putExtra(GitHubDownloadActionReceiver.EXTRA_JOB_ID, jobId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_icon_foreground_1796949364325)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (ongoing) {
            builder.setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelIntent
            )
        } else {
            builder.setProgress(0, 0, false)
        }

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(GitHubDownloadActionReceiver.NOTIFICATION_ID, builder.build())
        }
    }

    fun dismiss(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(GitHubDownloadActionReceiver.NOTIFICATION_ID)
        }
    }
}
