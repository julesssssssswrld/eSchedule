package com.eschedule.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.eschedule.app.R

/** Asks the launcher to place one of the app's widgets on the home screen (Android 8+). */
object WidgetPinner {

    enum class Result { Requested, AlreadyRequested, Unsupported }

    private const val DUPLICATE_REQUEST_WINDOW_MS = 300L
    private val lastRequests = mutableMapOf<ComponentName, Long>()

    fun pinToday(context: Context): Result =
        pin(context, TodayWidgetProvider::class.java, R.string.widget_added_today)

    fun pinReminders(context: Context): Result =
        pin(context, RemindersWidgetProvider::class.java, R.string.widget_added_reminders)

    private fun pin(context: Context, provider: Class<*>, successMessageRes: Int): Result {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Result.Unsupported
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return Result.Unsupported
        val component = ComponentName(context, provider)
        val now = SystemClock.elapsedRealtime()
        synchronized(lastRequests) {
            val lastRequest = lastRequests[component]
            if (lastRequest != null && now - lastRequest < DUPLICATE_REQUEST_WINDOW_MS) {
                return Result.AlreadyRequested
            }
            lastRequests[component] = now
        }
        val successCallback = PendingIntent.getBroadcast(
            context,
            provider.name.hashCode(),
            Intent(context, WidgetPinSuccessReceiver::class.java)
                .setAction(WidgetPinSuccessReceiver.ACTION)
                .putExtra(WidgetPinSuccessReceiver.EXTRA_MESSAGE_RES, successMessageRes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val accepted = try {
            manager.requestPinAppWidget(component, null, successCallback)
        } catch (error: RuntimeException) {
            synchronized(lastRequests) {
                lastRequests.remove(component)
            }
            throw error
        }
        if (!accepted) synchronized(lastRequests) { lastRequests.remove(component) }
        return if (accepted) Result.Requested else Result.Unsupported
    }
}
