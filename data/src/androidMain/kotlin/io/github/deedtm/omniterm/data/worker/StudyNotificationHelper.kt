package io.github.deedtm.omniterm.data.worker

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

/**
 * Posts concise, non-spammy Android notifications for:
 * 1) Background study digests (new Telegram folder / sheet updates)
 * 2) Timely reminders (upcoming tests/exams + "Did you submit? Drop an update!")
 */
class StudyNotificationHelper(
    private val context: Context,
) {
    fun ensureChannels() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val digestChannel = NotificationChannel(
            CHANNEL_DIGEST,
            "Учебный дайджест",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Новые важные обновления из таблиц и учебной папки Telegram"
        }
        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Напоминания о сроках",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Напоминания о приближающихся тестах, экзаменах и вбросах после сдачи"
        }
        val aiRunningChannel = NotificationChannel(
            CHANNEL_AI_RUNNING,
            "Работа ИИ в фоне",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Поддерживает обработку запросов ИИ при сворачивании приложения"
            setShowBadge(false)
        }
        val aiDoneChannel = NotificationChannel(
            CHANNEL_AI_DONE,
            "Завершение обработки ИИ",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Уведомление о готовности ответа ИИ, если приложение свёрнуто"
        }
        nm.createNotificationChannel(digestChannel)
        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(aiRunningChannel)
        nm.createNotificationChannel(aiDoneChannel)
    }

    fun buildOngoingAiNotification(label: String): android.app.Notification {
        ensureChannels()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                AI_RUNNING_NOTIFICATION_ID,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return NotificationCompat.Builder(context, CHANNEL_AI_RUNNING)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("OmniTerm · обработка в фоне")
            .setContentText(label)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .build()
    }

    fun postAiJobFinished(title: String, body: String) {
        post(
            channelId = CHANNEL_AI_DONE,
            title = title,
            body = body,
            openInbox = false,
            notificationId = AI_DONE_NOTIFICATION_ID,
        )
    }

    fun cancelAiJobFinished() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(AI_DONE_NOTIFICATION_ID)
        }
    }

    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun postDigest(title: String, body: String, notificationId: Int = 1001) {
        post(
            channelId = CHANNEL_DIGEST,
            title = title,
            body = body,
            openInbox = false,
            notificationId = notificationId,
        )
    }

    fun postReminder(title: String, body: String, openInbox: Boolean, notificationId: Int) {
        post(
            channelId = CHANNEL_REMINDERS,
            title = title,
            body = body,
            openInbox = openInbox,
            notificationId = notificationId,
        )
    }

    private fun post(
        channelId: String,
        title: String,
        body: String,
        openInbox: Boolean,
        notificationId: Int,
    ) {
        if (!canPost()) return
        ensureChannels()

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openInbox) putExtra(EXTRA_OPEN_INBOX, true)
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                notificationId,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently by the user.
        }
    }

    companion object {
        const val CHANNEL_DIGEST = "omniterm_digest"
        const val CHANNEL_REMINDERS = "omniterm_reminders"
        const val CHANNEL_AI_RUNNING = "omniterm_ai_running"
        const val CHANNEL_AI_DONE = "omniterm_ai_done"
        const val EXTRA_OPEN_INBOX = "omniterm_open_inbox"
        const val AI_RUNNING_NOTIFICATION_ID = 1098
        const val AI_DONE_NOTIFICATION_ID = 1099
    }
}
