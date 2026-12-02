package com.eschedule.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eschedule.app.data.ThemeMode
import com.eschedule.app.theme.EScheduleTheme
import com.eschedule.app.ui.AppScaffold
import com.eschedule.app.ui.onboarding.OnboardingScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = appContainer.settings

        setContent {
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val onboarded by settings.onboardingDone.collectAsStateWithLifecycle()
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
                // First launch shows the walkthrough (which also asks for the notification permission).
                Crossfade(targetState = onboarded, label = "onboardingGate") { done ->
                    if (done) AppScaffold() else OnboardingScreen(onFinished = settings::completeOnboarding)
                }
            }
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
