package com.eschedule.app.ui.settings

import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.eschedule.app.data.AlertTone
import com.eschedule.app.data.NotificationPrefs
import com.eschedule.app.notify.BackgroundDelivery
import com.eschedule.app.notify.Notifier
import com.eschedule.app.theme.AppTheme
import com.eschedule.app.theme.Spacing
import com.eschedule.app.ui.components.FigmaTextMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The Alert style and Delivery cards of Settings ▸ Notification & Reminder.

/** Same expand / collapse as the other option rows in Settings. */
private val revealIn = fadeIn(tween(200)) + expandVertically(tween(220))
private val revealOut = fadeOut(tween(160)) + shrinkVertically(tween(200))

@Composable
internal fun AlertStyleCard(prefs: NotificationPrefs, onChange: ((NotificationPrefs) -> NotificationPrefs) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // One preview at a time; stopped when another tone is picked, sound is turned off or the page closes.
    var preview by remember { mutableStateOf<Ringtone?>(null) }
    DisposableEffect(Unit) { onDispose { preview?.stop() } }
    LaunchedEffect(prefs.sound) { if (!prefs.sound) preview?.stop() }

    // The phone's own sound, named under "Phone default". Looked up again on return from system settings.
    var phoneSound by remember { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { phoneSound = withContext(Dispatchers.IO) { phoneSoundLabel(context) } }
    }

    SettingsCard {
        ToggleRow(
            title = "Sound",
            subtitle = null,
            checked = prefs.sound,
            onCheckedChange = { v -> onChange { it.copy(sound = v) } },
        )
        AnimatedVisibility(visible = prefs.sound, enter = revealIn, exit = revealOut) {
            Column(modifier = Modifier.padding(bottom = Spacing.xs)) {
                AlertTone.entries.forEach { tone ->
                    ToneRow(
                        label = tone.label,
                        detail = if (tone == AlertTone.PhoneDefault) phoneSound else null,
                        selected = tone == prefs.tone,
                        onClick = {
                            preview?.stop()
                            preview = Notifier.preview(context, tone)
                            onChange { it.copy(tone = tone) }
                        },
                    )
                }
            }
        }
        ToggleRow(
            title = "Vibrate",
            subtitle = null,
            checked = prefs.vibrate,
            onCheckedChange = { v -> onChange { it.copy(vibrate = v) } },
        )
    }
}

/** One choice in the tone list; tapping it selects the tone and plays it. */
@Composable
private fun ToneRow(label: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioDot(selected = selected)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, fontSize = 12.sp, lineHeight = 18.sp, color = AppTheme.colors.text)
            if (detail != null) {
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = FigmaTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The name of the phone's notification sound ("Pixie Dust"), or what to show when there isn't one. */
private fun phoneSoundLabel(context: Context): String {
    val uri = runCatching {
        RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION)
    }.getOrNull() ?: return "Silent on this phone"
    // Reading the title can fail for sounds stored where the app can't look (it needs no storage access).
    return runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: "Your phone's notification sound"
}

/**
 * How alerts reach a closed app: the alarm-clock switch, plus a row for each phone setting that can
 * still hold alerts back. Each row leaves once its setting is fixed (checked again on return).
 */
@Composable
internal fun DeliveryCard(prefs: NotificationPrefs, onChange: ((NotificationPrefs) -> NotificationPrefs) -> Unit) {
    val context = LocalContext.current
    var batteryOptimized by remember { mutableStateOf(BackgroundDelivery.batteryOptimized(context)) }
    var exactAllowed by remember { mutableStateOf(BackgroundDelivery.exactAlarmsAllowed(context)) }
    val maker = remember { BackgroundDelivery.restrictiveMaker }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        batteryOptimized = BackgroundDelivery.batteryOptimized(context)
        exactAllowed = BackgroundDelivery.exactAlarmsAllowed(context)
    }

    SettingsCard {
        ToggleRow(
            title = "Alarm-grade delivery",
            subtitle = "Rings on time even in battery saver, with an alarm icon in the status bar",
            checked = prefs.alarmClockDelivery,
            onCheckedChange = { v -> onChange { it.copy(alarmClockDelivery = v) } },
        )
        AnimatedVisibility(visible = !exactAllowed, enter = revealIn, exit = revealOut) {
            ActionRow(
                title = "Alarms & reminders",
                subtitle = "Off for eSchedule, so alerts may arrive a few minutes late",
                action = "Allow",
                onClick = { BackgroundDelivery.openExactAlarmSettings(context) },
            )
        }
        AnimatedVisibility(visible = batteryOptimized, enter = revealIn, exit = revealOut) {
            ActionRow(
                title = "Background use",
                subtitle = "Battery optimization can hold alerts back while the app is closed",
                action = "Allow",
                onClick = { BackgroundDelivery.requestBatteryExemption(context) },
            )
        }
        if (maker != null) {
            ActionRow(
                title = "Autostart",
                subtitle = "$maker phones may stop closed apps. Allow Autostart in App info",
                action = "Open",
                onClick = { BackgroundDelivery.openAppInfo(context) },
            )
        }
    }
}

/** A phone setting that affects alerts, laid out like a [ToggleRow] with a text button in place of the switch. */
@Composable
private fun ActionRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 12.sp, lineHeight = 18.sp, color = AppTheme.colors.text)
            Text(text = subtitle, fontSize = 11.sp, lineHeight = 16.sp, color = FigmaTextMuted)
        }
        Spacer(Modifier.width(Spacing.md))
        Text(
            text = action,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppTheme.colors.title,
        )
    }
}
