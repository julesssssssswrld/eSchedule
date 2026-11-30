package com.eschedule.app

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eschedule.app.data.SettingsRepository
import com.eschedule.app.data.ThemeMode
import com.eschedule.app.theme.EScheduleTheme
import com.eschedule.app.ui.AppScaffold

class MainActivity : ComponentActivity() {

    // The answer needs no handling: Settings ▸ Notifications reads the permission when it opens.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = appContainer.settings
        if (savedInstanceState == null) askForNotificationsOnce(settings)

        setContent {
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = when (mode) {
                ThemeMode.System -> systemDark
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }

            // Status / navigation bar icons follow the chosen theme, not just the phone's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose { }
            }

            EScheduleTheme(darkTheme = dark) {
                AppScaffold()
            }
        }
    }

    /**
     * Android 13+ keeps notifications off until the user allows them, so ask once on first launch.
     * A "no" is respected — no asking on every start; Settings ▸ Notifications offers it again.
     */
    private fun askForNotificationsOnce(settings: SettingsRepository) {
        if (Build.VERSION.SDK_INT < 33 || settings.notificationPermissionAsked) return
        settings.notificationPermissionAsked = true
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(permission)
        }
    }

    companion object {
        /** Opens the app (or brings it back); used by notifications, alarm-clock alarms and widgets. */
        fun openIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
