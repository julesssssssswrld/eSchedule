package com.eschedule.app.data

import android.content.Context
import android.util.Log
import com.eschedule.app.data.model.Reminder
import com.eschedule.app.data.model.SchoolClass
import com.eschedule.app.data.local.AppDatabase
import com.eschedule.app.data.scan.GeminiClient
import com.eschedule.app.data.scan.GeminiScheduleScanner
import com.eschedule.app.data.scan.KeyHealthStore
import com.eschedule.app.data.scan.KeyRotator
import com.eschedule.app.notify.NotificationScheduler
import com.eschedule.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/**
 * Manual dependency container: one database and one repository of each kind for the whole app.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val database = AppDatabase.create(appContext)

    val classRepository = ClassRepository(database.classDao())
    val reminderRepository = ReminderRepository(database.reminderDao())
    val settings = SettingsRepository(appContext)
    val scanner: ScheduleScanner = GeminiScheduleScanner(KeyRotator(settings, KeyHealthStore(appContext)), GeminiClient())

    // ── Class / reminder alerts ──────────────────────────────────────────────
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notificationScheduler = NotificationScheduler(appContext)

    /**
     * Keeps the system alarms in step with the app: whenever the classes, the open reminders or the
     * notification settings change, the alarms are planned again. Started once, from the Application.
     */
    @OptIn(FlowPreview::class)
    fun startNotificationSync() {
        appScope.launch {
            combine(classRepository.classes, reminderRepository.active, settings.notifications) { classes, reminders, prefs ->
                Triple(classes, reminders, prefs)
            }
                .debounce(300)
                .collect { (classes, reminders, prefs) -> syncAlertsAndWidgets(classes, reminders, prefs) }
        }
    }

    /**
     * Plans the alarms and redraws the widgets right away, returning when done. For receivers (an
     * alarm fired, a reboot, a widget tick) that must finish before their broadcast ends.
     */
    suspend fun resyncNow() {
        syncAlertsAndWidgets(classRepository.classes.first(), reminderRepository.active.first(), settings.notifications.value)
    }

    private suspend fun syncAlertsAndWidgets(classes: List<SchoolClass>, reminders: List<Reminder>, prefs: NotificationPrefs) {
        runCatching { notificationScheduler.reschedule(classes, reminders, prefs) }
            .onFailure { Log.e(TAG, "Couldn't plan alerts", it) }
        // The home-screen widgets show the same classes and reminders, so they are redrawn together.
        runCatching { WidgetUpdater.update(appContext) }
            .onFailure { Log.e(TAG, "Couldn't update widgets", it) }
    }

    /**
     * Wipes everything the app stores: all classes and reminders, and the saved settings.
     * The UI updates by itself because it observes the database and the settings.
     */
    suspend fun resetAll() {
        withContext(Dispatchers.IO) { database.clearAllTables() }
        settings.reset()
    }

    private companion object {
        const val TAG = "AppContainer"
    }
}

/** Emits the current time now and then at the start of every minute (drives "now"-based UI). */
fun minuteTicker(): Flow<LocalDateTime> = flow {
    while (true) {
        val now = LocalDateTime.now()
        emit(now)
        delay((60 - now.second) * 1000L - now.nano / 1_000_000)
    }
}
