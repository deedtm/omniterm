package io.github.deedtm.omniterm.data.worker

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Lightweight dataSync Foreground Service that keeps network sockets and AI requests alive
 * when the user switches away from OmniTerm for >5 seconds while the model is thinking.
 */
class AiExecutionForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }

        val label = intent?.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() }
            ?: "ИИ обрабатывает запрос..."
        val helper = StudyNotificationHelper(applicationContext)
        val notification = helper.buildOngoingAiNotification(label)

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    StudyNotificationHelper.AI_RUNNING_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(StudyNotificationHelper.AI_RUNNING_NOTIFICATION_ID, notification)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "io.github.deedtm.omniterm.action.AI_FGS_START"
        private const val ACTION_STOP = "io.github.deedtm.omniterm.action.AI_FGS_STOP"
        private const val EXTRA_LABEL = "label"

        fun start(context: Context, label: String) {
            val intent = Intent(context, AiExecutionForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LABEL, label)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun update(context: Context, label: String) {
            start(context, label)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AiExecutionForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.stopService(intent)
            }
        }
    }
}
