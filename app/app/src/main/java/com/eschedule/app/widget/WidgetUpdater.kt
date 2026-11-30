package com.eschedule.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.eschedule.app.MainActivity
import com.eschedule.app.R
import com.eschedule.app.appContainer
import com.eschedule.app.data.model.Reminder
import com.eschedule.app.data.model.SchoolClass
import com.eschedule.app.notify.ReminderDoneReceiver
import com.eschedule.app.ui.display
import com.eschedule.app.ui.dueDetail
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Builds and pushes the content of the home-screen widgets ("Today" and "Reminders"). */
object WidgetUpdater {

    private const val DEFAULT_ROWS = 3
    private const val MAX_ROWS = 6
    private const val REFRESH_REQUEST_CODE = 7001
    private val headerDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    /**
     * Reminders ticked on the widget that are still being completed. Every redraw keeps them ticked,
     * so a second tick, or a redraw from elsewhere, can't briefly untick the first.
     */
    private val ticking: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** Shows reminder [id] ticked on the widget right away, before it is actually completed. */
    suspend fun showTicked(context: Context, id: Long) {
        ticking += id
        update(context)
    }

    /** Reminder [id] is completed (or failed to be): stop drawing it ticked. */
    fun clearTicked(id: Long) {
        ticking -= id
    }

    /** Redraws every placed widget. */
    suspend fun update(context: Context) {
        val checkedIds = ticking.toSet()
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val todayIds = manager.getAppWidgetIds(ComponentName(app, TodayWidgetProvider::class.java))
        val reminderIds = manager.getAppWidgetIds(ComponentName(app, RemindersWidgetProvider::class.java))

        if (todayIds.isEmpty() && reminderIds.isEmpty()) {
            cancelRefresh(app)
            return
        }

        val container = app.appContainer
        val classes = if (todayIds.isNotEmpty()) container.classRepository.classes.first() else emptyList()
        val reminders = if (reminderIds.isNotEmpty()) container.reminderRepository.active.first() else emptyList()
        val now = LocalDateTime.now()

        todayIds.forEach { id ->
            manager.updateAppWidget(id, todayViews(app, classes, now, todayRowsFor(app, manager, id)))
        }
        reminderIds.forEach { id ->
            manager.updateAppWidget(id, remindersViews(app, reminders, now, reminderRowsFor(app, manager, id), checkedIds))
        }
        scheduleRefresh(app, classes, reminders, now)
    }

    /**
     * How many rows of [rowDp] fit in widget [id] (header and "+N more" line reserved). Launchers report
     * the portrait height as the max and the landscape one as the min, so the current orientation picks.
     */
    private fun rowsFor(context: Context, manager: AppWidgetManager, id: Int, rowDp: Int, reservedDp: Int = 66): Int {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val option = if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        val heightDp = manager.getAppWidgetOptions(id).getInt(option, 0)
        return if (heightDp <= 0) DEFAULT_ROWS else ((heightDp - reservedDp) / rowDp).coerceIn(1, MAX_ROWS)
    }

    private fun todayRowsFor(context: Context, manager: AppWidgetManager, id: Int) = rowsFor(context, manager, id, rowDp = 34)
    private fun reminderRowsFor(context: Context, manager: AppWidgetManager, id: Int) = rowsFor(context, manager, id, rowDp = 50, reservedDp = 72)

    /** Shows the list, or [emptyText] in its place, and "+N more" for rows that don't fit. */
    private fun RemoteViews.showList(rowsId: Int, moreId: Int, emptyId: Int, total: Int, shown: Int, emptyText: String) {
        val empty = total == 0
        setViewVisibility(rowsId, if (empty) View.GONE else View.VISIBLE)
        setViewVisibility(emptyId, if (empty) View.VISIBLE else View.GONE)
        if (empty) setTextViewText(emptyId, emptyText)
        val hidden = total - shown
        setViewVisibility(moreId, if (hidden > 0) View.VISIBLE else View.GONE)
        if (hidden > 0) setTextViewText(moreId, "+$hidden more")
    }

    // ── Today ────────────────────────────────────────────────────────────────

    private fun todayViews(context: Context, classes: List<SchoolClass>, now: LocalDateTime, maxRows: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        val today = now.toLocalDate()
        val time = now.toLocalTime()

        views.setTextViewText(R.id.today_title, "Today")
        views.setTextViewText(R.id.today_date, today.format(headerDate))
        views.removeAllViews(R.id.today_rows)

        val allToday = classes.filter { it.meetsOn(today) }
        val remaining = allToday.filter { it.endTime > time }.sortedBy { it.startTime }
        val shown = remaining.take(maxRows)
        shown.forEach { cls -> views.addRow(R.id.today_rows, classRow(context, cls, live = cls.startTime <= time), cls.id) }
        views.showList(
            R.id.today_rows, R.id.today_more, R.id.today_empty, remaining.size, shown.size,
            emptyText = if (allToday.isEmpty()) "No classes today" else "You're all done for today",
        )
        views.setOnClickPendingIntent(R.id.today_root, MainActivity.openIntent(context))
        return views
    }

    private fun classRow(context: Context, cls: SchoolClass, live: Boolean): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_today_row)
        row.setTextViewText(R.id.row_time, cls.startTime.display())
        row.setTextViewText(R.id.row_title, cls.title)
        row.setTextViewText(R.id.row_room, cls.location.ifBlank { "No room" })
        // Every property is set both ways: a kept row (see addRow) still has what it showed last time.
        row.setInt(R.id.row_root, "setBackgroundResource", if (live) R.drawable.widget_row_now else 0)
        val accent = ContextCompat.getColor(context, R.color.widget_accent_text)
        row.setTextColor(R.id.row_time, if (live) accent else color(context, R.color.widget_text_soft))
        row.setTextColor(R.id.row_title, if (live) accent else color(context, R.color.widget_text))
        return row
    }

    // ── Reminders ────────────────────────────────────────────────────────────

    /** Soonest first; an untimed reminder counts as due at the end of its day. */
    private val dueOrder = compareBy<Reminder>({ it.date }, { it.time ?: LocalTime.MAX })

    private fun remindersViews(
        context: Context,
        reminders: List<Reminder>,
        now: LocalDateTime,
        maxRows: Int,
        checkedIds: Set<Long>,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_reminders)
        val open = reminders.sortedWith(dueOrder)
        val stillOpen = open.count { it.id !in checkedIds }

        views.setTextViewText(R.id.rem_title, "Reminders")
        views.setTextViewText(R.id.rem_count, if (stillOpen == 0) "All done" else "$stillOpen open")
        views.removeAllViews(R.id.rem_rows)

        val shown = open.take(maxRows)
        shown.forEach { views.addRow(R.id.rem_rows, reminderRow(context, it, now, checked = it.id in checkedIds), it.id) }
        views.showList(R.id.rem_rows, R.id.rem_more, R.id.rem_empty, open.size, shown.size, emptyText = "No open reminders")
        views.setOnClickPendingIntent(R.id.rem_root, MainActivity.openIntent(context))
        return views
    }

    private fun reminderRow(context: Context, reminder: Reminder, now: LocalDateTime, checked: Boolean): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_reminder_row)
        row.setTextViewText(R.id.rrow_title, reminder.title)
        row.setTextViewText(R.id.rrow_due, reminder.dueDetail(now))
        // Ticked: dimmed while it is being completed, and not tappable again. Every property is set
        // both ways: a kept row (see addRow) still has what it showed last time.
        row.setImageViewResource(R.id.rrow_check, if (checked) R.drawable.widget_check_on else R.drawable.widget_check_off)
        row.setTextColor(R.id.rrow_title, color(context, if (checked) R.color.widget_muted else R.color.widget_text))
        val overdue = !checked && reminder.isOverdue(now)
        row.setTextColor(R.id.rrow_due, color(context, if (overdue) R.color.widget_overdue else R.color.widget_muted))
        row.setOnClickPendingIntent(
            R.id.rrow_check,
            if (checked) null else ReminderDoneReceiver.intent(context, reminder.id, fromWidget = true),
        )
        return row
    }

    private fun color(context: Context, @ColorRes id: Int) = ContextCompat.getColor(context, id)

    /**
     * Adds a list row. On Android 12+ the row keeps its view across updates (keyed by [key]), so the
     * list's animateLayoutChanges can fade out a row that left and slide the ones below up into place.
     */
    private fun RemoteViews.addRow(listId: Int, row: RemoteViews, key: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) addStableView(listId, row, key.toInt())
        else addView(listId, row)
    }

    // ── Refresh ──────────────────────────────────────────────────────────────

    private fun refreshIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REFRESH_REQUEST_CODE,
        Intent(context, WidgetRefreshReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelRefresh(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(refreshIntent(context))
    }

    /**
     * Wakes the widgets at the next moment their content changes: a class starting or ending, a
     * reminder turning overdue, or midnight ("Today" / "Tomorrow" move on).
     */
    private fun scheduleRefresh(context: Context, classes: List<SchoolClass>, reminders: List<Reminder>, now: LocalDateTime) {
        val today = now.toLocalDate()
        val classBoundaries = classes.filter { it.meetsOn(today) }
            .flatMap { listOf(it.startTime, it.endTime) }
            .map { today.atTime(it) }
        val reminderDue = reminders.mapNotNull { r -> r.time?.let { r.date.atTime(it) } }
        val midnight = today.plusDays(1).atStartOfDay()
        val next = (classBoundaries + reminderDue).filter { it.isAfter(now) }.plus(midnight).min()
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1_000L

        context.getSystemService(AlarmManager::class.java)
            ?.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, refreshIntent(context))
    }
}
