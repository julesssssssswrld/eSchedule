package com.eschedule.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.eschedule.app.MainActivity
import com.eschedule.app.R

/** Builds and posts the class / reminder notifications. */
object Notifier {

    private const val PERMISSION_PREFS = "notification_permission_v2"
    private const val KEY_PERMISSION_REQUESTED = "requested"

    data class SoundTone(val uri: String, val label: String, val resourceId: Int)

    enum class Kind(val id: String, val channelName: String, val channelDescription: String) {
        Class("class", "Class reminders", "A heads-up before a class starts"),
        Reminder("reminder", "Reminder alerts", "When one of your reminders is due"),
    }

    /** Notifications are allowed: the runtime permission (Android 13+) and the system switch. */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Whether Android's notification permission has already been requested by this app. */
    fun hasRequestedPermission(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PERMISSION_REQUESTED, false)

    /** Whether the runtime prompt should be shown instead of sending the user to system settings. */
    fun shouldRequestPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED &&
            !hasRequestedPermission(context)

    /** Persist the request before showing the system dialog to prevent repeat prompts on relaunch. */
    fun markPermissionRequested(context: Context) {
        context.applicationContext
            .getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PERMISSION_REQUESTED, true)
            .apply()
    }

    /** The three notification tones bundled with the app. */
    fun notificationTones(context: Context): List<SoundTone> = listOf(
        SoundTone(
            uri = Uri.parse("android.resource://${context.packageName}/${R.raw.notification_tone_040}").toString(),
            label = "Notification 040",
            resourceId = R.raw.notification_tone_040,
        ),
        SoundTone(
            uri = Uri.parse("android.resource://${context.packageName}/${R.raw.notification_tone_051}").toString(),
            label = "Notification 051",
            resourceId = R.raw.notification_tone_051,
        ),
        SoundTone(
            uri = Uri.parse("android.resource://${context.packageName}/${R.raw.notification_tone_017}").toString(),
            label = "Notification 017",
            resourceId = R.raw.notification_tone_017,
        ),
    )

    /**
     * Channel settings can't be changed once created, so the sound / vibrate choice is part of the
     * channel id: each combination gets its own channel and the right one is picked per alert.
     */
    private fun selectedSoundUri(context: Context, soundToneUri: String?): Uri? =
        soundToneUri?.let { Uri.parse(it) }
            ?: notificationTones(context).firstOrNull()?.uri?.let { Uri.parse(it) }

    private fun channelFor(
        context: Context,
        kind: Kind,
        sound: Boolean,
        vibrate: Boolean,
        soundToneUri: String?,
    ): String {
        val uri = if (sound) selectedSoundUri(context, soundToneUri) else null
        val soundId = if (uri != null) "sound_${Integer.toHexString(uri.toString().hashCode())}" else "silent"
        val id = "${kind.id}_${soundId}_${if (vibrate) "vibrate" else "still"}"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(id) == null) {
                val details = buildList {
                    val soundLabel = notificationTones(context)
                        .firstOrNull { it.uri == uri?.toString() }
                        ?.label
                        ?: if (sound) "notification tone" else "silent"
                    add(soundLabel)
                    add(if (vibrate) "vibrate" else "no vibration")
                }.joinToString(", ")
                val channel = NotificationChannel(id, "${kind.channelName} ($details)", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = kind.channelDescription
                    if (sound) {
                        setSound(
                            uri,
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                    } else {
                        setSound(null, null)
                    }
                    enableVibration(vibrate)
                }
                manager.createNotificationChannel(channel)
            }
        }
        return id
    }

    /** Posts a notification; returns false when notifications aren't allowed. */
    @SuppressLint("MissingPermission")
    fun show(
        context: Context,
        notificationId: Int,
        kind: Kind,
        title: String,
        text: String,
        sound: Boolean,
        vibrate: Boolean,
        soundToneUri: String? = null,
    ): Boolean {
        if (!canPost(context)) return false

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(
            context,
            channelFor(context, kind, sound, vibrate, soundToneUri),
        )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (kind == Kind.Class) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp)

        if (Build.VERSION.SDK_INT < 26) {
            // Before channels existed, sound / vibration are per notification.
            builder.setSound(if (sound) selectedSoundUri(context, soundToneUri) else null)
            if (vibrate) builder.setDefaults(NotificationCompat.DEFAULT_VIBRATE)
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        return true
    }
}
