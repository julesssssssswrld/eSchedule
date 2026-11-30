package com.eschedule.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.eschedule.app.appContainer
import com.eschedule.app.data.model.ReminderStatus
import com.eschedule.app.runAsync
import com.eschedule.app.widget.WidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Posts the notification for an alarm that just went off, then plans the next one. Everything runs
 * inside the broadcast ([runAsync]) so the process stays alive until the next alarm is set, even when
 * the app isn't open.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val kind = Notifier.Kind.entries.firstOrNull { it.id == intent.getStringExtra(EXTRA_KIND) } ?: return
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val lateKey = intent.getStringExtra(EXTRA_LATE_KEY)

        runAsync(TAG) {
            val container = context.appContainer
            if (stillWanted(context, kind, id)) {
                // Sound and vibration as set now, not as they were when the alarm was planned.
                Notifier.show(context, kind, id, title, text, container.settings.notifications.value)
            } else {
                Log.i(TAG, "Skipped the $kind alert for item $id: deleted or already done")
            }

            // A reminder that alerted late (added inside its notice time) must not alert again on re-plan.
            lateKey?.let { NotificationScheduler(context).markLateAlerted(it) }

            // A class repeats: plan its next meeting now that this one has been announced.
            container.resyncNow()
        }
    }

    /** Guards against an alarm for a class deleted, or a reminder finished, since it was planned. */
    private suspend fun stillWanted(context: Context, kind: Notifier.Kind, id: Long): Boolean {
        val container = context.appContainer
        return when (kind) {
            Notifier.Kind.Class -> container.classRepository.observe(id).first() != null
            Notifier.Kind.Reminder -> container.reminderRepository.observe(id).first()?.status == ReminderStatus.Open
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION = "com.eschedule.app.ALARM"
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_LATE_KEY = "late_key"
    }
}

/**
 * Reboot, app update, clock or time-zone change, or exact alarms allowed again: alarms are gone or
 * planned the wrong way, so plan them again before the broadcast ends.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runAsync(TAG) {
        Log.i(TAG, "Re-planning alerts after ${intent.action}")
        context.appContainer.resyncNow()
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}

/**
 * Marks a reminder done from outside the app: the widget's checkbox or the notification's "Done"
 * button. From the widget, the row shows ticked for a moment before it leaves the list.
 */
class ReminderDoneReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0L).takeIf { it > 0 } ?: return
        val fromWidget = intent.getBooleanExtra(EXTRA_FROM_WIDGET, false)

        runAsync(TAG) {
            NotificationManagerCompat.from(context).cancel(Notifier.notificationId(Notifier.Kind.Reminder, id))
            if (fromWidget) {
                WidgetUpdater.showTicked(context, id)
                delay(TICK_SHOWN_MS)
            }
            try {
                val container = context.appContainer
                container.reminderRepository.setStatus(id, ReminderStatus.Done)
                container.resyncNow()
            } finally {
                WidgetUpdater.clearTicked(id)
            }
        }
    }

    companion object {
        private const val TAG = "ReminderDoneReceiver"
        private const val EXTRA_ID = "id"
        private const val EXTRA_FROM_WIDGET = "from_widget"
        private const val TICK_SHOWN_MS = 450L

        /** Completes reminder [id]. Each reminder and source gets its own URI so intents never collide. */
        fun intent(context: Context, id: Long, fromWidget: Boolean): PendingIntent {
            val source = if (fromWidget) "widget" else "notification"
            val intent = Intent(context, ReminderDoneReceiver::class.java)
                .setData(Uri.parse("eschedule://reminder/$id/done/$source"))
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_FROM_WIDGET, fromWidget)
            return PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
