package com.eschedule.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.StringRes
import com.eschedule.app.R

/** Asks the launcher to place one of the app's widgets on the home screen (Android 8+). */
object WidgetPinner {

    enum class Result { Requested, Unsupported }

    /** A double tap would otherwise open the launcher's "add widget" dialog twice. */
    private const val REPEAT_TAP_WINDOW_MS = 1_000L
    private var lastRequestAt = 0L

    fun pinToday(context: Context): Result =
        pin(context, TodayWidgetProvider::class.java, R.string.widget_added_today)

    fun pinReminders(context: Context): Result =
        pin(context, RemindersWidgetProvider::class.java, R.string.widget_added_reminders)

    /** How many eSchedule widgets are on the home screen(s) right now. */
    fun widgetCount(context: Context): Int {
        val manager = AppWidgetManager.getInstance(context)
        return listOf(TodayWidgetProvider::class.java, RemindersWidgetProvider::class.java)
            .sumOf { manager.getAppWidgetIds(ComponentName(context, it)).size }
    }

    private fun pin(context: Context, provider: Class<*>, @StringRes addedMessage: Int): Result {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Result.Unsupported
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return Result.Unsupported

        val now = SystemClock.elapsedRealtime()
        if (now - lastRequestAt < REPEAT_TAP_WINDOW_MS) return Result.Requested
        lastRequestAt = now

        // The launcher sends this once the widget is actually on the home screen.
        val onAdded = PendingIntent.getBroadcast(
            context,
            provider.name.hashCode(),
            Intent(context, WidgetPinSuccessReceiver::class.java)
                .putExtra(WidgetPinSuccessReceiver.EXTRA_MESSAGE, addedMessage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val accepted = manager.requestPinAppWidget(ComponentName(context, provider), null, onAdded)
        if (!accepted) lastRequestAt = 0L
        return if (accepted) Result.Requested else Result.Unsupported
    }
}
