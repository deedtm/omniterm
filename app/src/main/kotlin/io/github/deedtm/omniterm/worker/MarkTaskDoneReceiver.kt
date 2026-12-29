package io.github.deedtm.omniterm.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import io.github.deedtm.omniterm.data.worker.StudyNotificationHelper
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class MarkTaskDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != StudyNotificationHelper.ACTION_MARK_TASK_DONE) return
        val itemId = intent.getStringExtra(StudyNotificationHelper.EXTRA_TASK_ITEM_ID)
            ?.takeIf { it.isNotBlank() } ?: return
        val notificationId = intent.getIntExtra(StudyNotificationHelper.EXTRA_NOTIFICATION_ID, 2003)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = GlobalContext.getOrNull()?.get<SubjectRepository>()
                repo?.toggleChecklistStatus(itemId, TaskStatus.DONE)
            } finally {
                runCatching {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
                pending.finish()
            }
        }
    }
}
