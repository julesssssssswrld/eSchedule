package com.eschedule.app.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.eschedule.app.notify.Notifier
import com.eschedule.app.theme.AppTheme
import com.eschedule.app.theme.Spacing
import com.eschedule.app.ui.components.CardRadius
import com.eschedule.app.ui.components.EmptyAction
import com.eschedule.app.ui.components.FigmaTextMuted
import com.eschedule.app.ui.components.appShadow

/**
 * Shown on the Dashboard on every launch while notifications are off, so a "Don't allow" on the
 * first-launch prompt doesn't go unnoticed. "Not now" hides it until the next launch.
 */
@Composable
fun NotificationsOffBanner(
    dismissed: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Notifier.canPost(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = Notifier.canPost(context)
    }
    // Coming back from the system settings: pick up any change.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = Notifier.canPost(context) }

    AnimatedVisibility(
        visible = !allowed && !dismissed,
        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
        modifier = modifier,
    ) {
        Column(Modifier.padding(bottom = Spacing.lg)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .appShadow(cornerRadius = CardRadius)
                    .background(AppTheme.colors.surface, RoundedCornerShape(CardRadius))
                    .padding(Spacing.md),
            ) {
                Text(
                    text = "Notifications are off",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.text,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Allow notifications for eSchedule, or class and reminder alerts won't show up.",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = FigmaTextMuted,
                )
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EmptyAction(
                        text = "Not now",
                        onClick = onDismiss,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    EmptyAction(
                        text = "Allow",
                        onClick = {
                            if (canAskAgain(context)) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                // Denied twice (or switched off in the system): only the settings can change it.
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Android still shows its own prompt after one "Don't allow"; after the second it never does. */
internal fun canAskAgain(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val permission = Manifest.permission.POST_NOTIFICATIONS
    if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) return false
    val activity = context.findActivity() ?: return false
    return ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
