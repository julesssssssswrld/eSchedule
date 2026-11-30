package com.eschedule.app.notify

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/**
 * What can stop alerts from arriving while the app is closed, and the system screens that fix it.
 * Android itself is covered by alarm-clock alarms; these are the switches only the user can flip.
 */
object BackgroundDelivery {

    private const val TAG = "BackgroundDelivery"

    /** Phone makers whose own battery managers stop closed apps unless "Autostart" is allowed. */
    private val restrictiveMakers = setOf(
        "xiaomi", "redmi", "poco", "oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor",
        "meizu", "asus", "tecno", "infinix", "itel", "letv", "nokia",
    )

    /** True while Android's battery optimization applies to the app (it can delay alerts in Doze). */
    fun batteryOptimized(context: Context): Boolean =
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** False when Android 12 / 12L's "Alarms & reminders" access is off: alerts may then come late. */
    fun exactAlarmsAllowed(context: Context): Boolean = NotificationScheduler.canScheduleExact(context)

    /** The phone's maker when it's known to kill closed apps ("Xiaomi"), else null. */
    val restrictiveMaker: String?
        get() = Build.MANUFACTURER.takeIf { it.lowercase() in restrictiveMakers }?.replaceFirstChar { it.uppercase() }

    /** Asks to exempt the app from battery optimization (one system dialog). */
    @SuppressLint("BatteryLife") // Alerts are this app's core job; the user decides in the system dialog.
    fun requestBatteryExemption(context: Context) {
        val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context))
        open(context, ask, fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /** Opens the "Alarms & reminders" switch for the app (Android 12+). */
    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        open(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context)), fallback = appInfo(context))
    }

    /** App info, where makers put their Autostart / background activity switches. */
    fun openAppInfo(context: Context) = open(context, appInfo(context), fallback = null)

    private fun packageUri(context: Context) = Uri.parse("package:${context.packageName}")

    private fun appInfo(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

    private fun open(context: Context, intent: Intent, fallback: Intent?) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            if (fallback != null) open(context, fallback, fallback = null)
            else Log.w(TAG, "No screen for ${intent.action}", e)
        }
    }
}
