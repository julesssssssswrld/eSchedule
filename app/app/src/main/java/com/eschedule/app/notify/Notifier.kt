package com.eschedule.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.eschedule.app.MainActivity
import com.eschedule.app.R
import com.eschedule.app.data.AlertTone
import com.eschedule.app.data.NotificationPrefs

/** Builds and posts the class / reminder notifications, and owns their channels and tones. */
object Notifier {

    private const val TAG = "Notifier"

    enum class Kind(val id: String, val channelName: String, val channelDescription: String) {
        Class("class", "Class reminders", "A heads-up before a class starts"),
        Reminder("reminder", "Reminder alerts", "When one of your reminders is due"),
    }

    /** An item's notice and due alerts share an id, so the due alert replaces the notice. */
    fun notificationId(kind: Kind, itemId: Long): Int = (kind.id.hashCode() * 31 + itemId).toInt()

    /** Notifications are allowed: the runtime permission (Android 13+) and the system switch. */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    // ── Tones ─────────────────────────────────────────────────────────────────

    private val alertAudio: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * The sound file for [tone]. App tones are addressed by name, not resource id: channels keep
     * this URI forever, and a name stays valid across app updates where an id may not.
     */
    fun soundUri(context: Context, tone: AlertTone): Uri =
        tone.rawName?.let { Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/$it") }
            ?: Settings.System.DEFAULT_NOTIFICATION_URI

    /** Plays [tone] once, for the Settings preview. The caller stops the returned ringtone. */
    fun preview(context: Context, tone: AlertTone): Ringtone? = runCatching {
        RingtoneManager.getRingtone(context, soundUri(context, tone))?.apply {
            audioAttributes = alertAudio
            play()
        }
    }.onFailure { Log.w(TAG, "Couldn't preview $tone", it) }.getOrNull()

    // ── Channels ──────────────────────────────────────────────────────────────

    /** A channel's sound and vibration are fixed once created, so the choice is part of its id. */
    private fun channelId(kind: Kind, prefs: NotificationPrefs): String {
        val sound = if (prefs.sound) prefs.tone.name.lowercase() else "silent"
        val vibrate = if (prefs.vibrate) "vibrate" else "still"
        return "${kind.id}_${sound}_$vibrate"
    }

    /**
     * Creates the channels the current settings use and deletes every other one, so the phone's
     * notification settings list exactly one channel per kind instead of one per combination ever
     * picked. Called whenever alerts are planned.
     */
    fun syncChannels(context: Context, prefs: NotificationPrefs) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val wanted = Kind.entries.associateBy { channelId(it, prefs) }
        manager.notificationChannels
            .filter { it.id !in wanted }
            .forEach { manager.deleteNotificationChannel(it.id) }
        wanted.forEach { (id, kind) -> ensureChannel(context, manager, id, kind, prefs) }
    }

    private fun ensureChannel(context: Context, manager: NotificationManager, id: String, kind: Kind, prefs: NotificationPrefs) {
        if (Build.VERSION.SDK_INT < 26 || manager.getNotificationChannel(id) != null) return
        val channel = NotificationChannel(id, kind.channelName, NotificationManager.IMPORTANCE_HIGH).apply {
            description = kind.channelDescription
            setSound(if (prefs.sound) soundUri(context, prefs.tone) else null, alertAudio)
            enableVibration(prefs.vibrate)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    // ── Posting ───────────────────────────────────────────────────────────────

    /**
     * Posts an alert with the sound and vibration in [prefs]. Reminder alerts get a "Done" button
     * that completes the reminder without opening the app. Returns false when notifications aren't
     * allowed.
     */
    @SuppressLint("MissingPermission")
    fun show(
        context: Context,
        kind: Kind,
        itemId: Long,
        title: String,
        text: String,
        prefs: NotificationPrefs,
    ): Boolean {
        if (!canPost(context)) {
            Log.w(TAG, "Notifications are off; dropped the $kind alert for item $itemId")
            return false
        }

        val channel = channelId(kind, prefs)
        if (Build.VERSION.SDK_INT >= 26) {
            ensureChannel(context, context.getSystemService(NotificationManager::class.java), channel, kind, prefs)
        }

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (kind == Kind.Class) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(MainActivity.openIntent(context))

        if (kind == Kind.Reminder) {
            builder.addAction(R.drawable.ic_notification, "Done", ReminderDoneReceiver.intent(context, itemId, fromWidget = false))
        }

        if (Build.VERSION.SDK_INT < 26) {
            // Before channels existed, sound and vibration are set per notification.
            if (prefs.sound) builder.setSound(soundUri(context, prefs.tone))
            if (prefs.vibrate) builder.setDefaults(NotificationCompat.DEFAULT_VIBRATE)
        }

        NotificationManagerCompat.from(context).notify(notificationId(kind, itemId), builder.build())
        return true
    }
}
