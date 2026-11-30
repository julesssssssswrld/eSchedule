package com.eschedule.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.eschedule.app.runAsync

private const val TAG = "Widgets"

/** Every widget event redraws all widgets; it's cheap and keeps them in step with each other. */
abstract class BaseWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        redraw(context)

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = redraw(context)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = redraw(context)

    override fun onDisabled(context: Context) = redraw(context)
}

private fun BroadcastReceiver.redraw(context: Context) = runAsync(TAG) { WidgetUpdater.update(context) }

class TodayWidgetProvider : BaseWidgetProvider()

class RemindersWidgetProvider : BaseWidgetProvider()

/** Fires at the next class start / end, reminder due time or midnight so the widgets move on by themselves. */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = redraw(context)
}

/** The launcher placed a widget the app asked for: confirm it with a toast. */
class WidgetPinSuccessReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val message = intent.getIntExtra(EXTRA_MESSAGE, 0).takeIf { it != 0 } ?: return
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_MESSAGE = "message"
    }
}
