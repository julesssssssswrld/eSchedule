package com.eschedule.app

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eschedule.app.data.ThemeMode
import com.eschedule.app.notify.Notifier
import com.eschedule.app.theme.EScheduleTheme
import com.eschedule.app.ui.AppScaffold

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = (application as EScheduleApp).container.settings
        setContent {
            var showNotificationReminder by rememberSaveable {
                mutableStateOf(
                    !Notifier.canPost(this@MainActivity) &&
                        !Notifier.shouldRequestPermission(this@MainActivity)
                )
            }
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}
            LaunchedEffect(Unit) {
                if (Notifier.shouldRequestPermission(this@MainActivity)) {
                    Notifier.markPermissionRequested(this@MainActivity)
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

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
                if (showNotificationReminder) {
                    AlertDialog(
                        onDismissRequest = { showNotificationReminder = false },
                        title = { Text("Notifications are off") },
                        text = {
                            Text(
                                "eSchedule can't send class or reminder alerts until notifications are allowed. " +
                                    "You can enable them now or later in your phone settings."
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showNotificationReminder = false
                                    if (Notifier.shouldRequestPermission(this@MainActivity)) {
                                        Notifier.markPermissionRequested(this@MainActivity)
                                        notificationPermissionLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    } else {
                                        startActivity(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(
                                                    Settings.EXTRA_APP_PACKAGE,
                                                    packageName,
                                                )
                                        )
                                    }
                                }
                            ) {
                                Text("Allow notifications")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showNotificationReminder = false }) {
                                Text("Not now")
                            }
                        },
                    )
                }
            }
        }
    }
}
