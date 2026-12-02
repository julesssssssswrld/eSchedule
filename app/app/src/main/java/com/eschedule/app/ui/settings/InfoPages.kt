package com.eschedule.app.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.eschedule.app.R
import com.eschedule.app.theme.AppTheme
import com.eschedule.app.theme.Spacing
import com.eschedule.app.ui.components.EmptyAction
import com.eschedule.app.ui.components.FigmaTextMuted
import com.eschedule.app.ui.components.ScreenMargin
import com.eschedule.app.ui.components.appShadow
import com.eschedule.app.widget.WidgetPinner

// ─────────────────────────────────────────────────────────────────────────────
// The read-mostly Settings pages: About us, Privacy policy and Widgets.
// ─────────────────────────────────────────────────────────────────────────────

// ── Shared bits ───────────────────────────────────────────────────────────────

@Composable
private fun BodyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        color = AppTheme.colors.text75,
        modifier = modifier,
    )
}

/** A circle with a letter or two in it, in the app's accent colour. */
@Composable
private fun Monogram(text: String, size: Int = 40) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(AppTheme.colors.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = (size * 0.36f).sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

// ── About us ──────────────────────────────────────────────────────────────────

private data class Developer(val name: String, val role: String) {
    /** First letter of the first and last name ("Jules Ian C. Tomacas" → "JT"). */
    val initials: String
        get() = name.split(" ").filter { it.isNotBlank() }.let { "${it.first().first()}${it.last().first()}" }
}

private val Developers = listOf(
    Developer("Jules Ian C. Tomacas", "Lead UI/UX & Developer"),
    Developer("Jovan P. Atencio", "Reminder, Testing & Integration"),
    Developer("Keniel Drew D. De Asis", "UI/UX & Frontend Developer"),
    Developer("Kent Jeanne S. De Leon", "Project Manager, Documentation & Requirements"),
)

private val AboutParagraphs = listOf(
    "eSchedule turns your class schedule into a clear, organized week. Snap a photo of a printed " +
        "or on-screen timetable and the app reads it for you, filling in every class with its " +
        "time, days and room so you never have to type a schedule out by hand.",
    "Add reminders for tasks and deadlines, get a heads-up before each class begins, and keep " +
        "your day in view from the home screen with a widget. Everything is stored on your " +
        "device, so your schedule stays private and works without an account.",
    "eSchedule is designed and built by a small team that believes staying organized should " +
        "take seconds, not setup.",
)

/** Space left under a page so its last line can scroll above the floating nav bar. */
private val BottomClearance = 140.dp

/** Size of the logo on the About page. */
private val LogoSize = 88.dp
private val LogoCorner = 22.dp

/**
 * The launcher icon, drawn from its two adaptive-icon layers (Compose can't load the
 * `<adaptive-icon>` XML itself). The layers are 108dp canvases of which only the middle 72dp is
 * meant to show, so they're drawn 1.5× larger than the box and clipped to it.
 */
@Composable
private fun AppLogo(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .appShadow(cornerRadius = LogoCorner)
            .size(LogoSize)
            .clip(RoundedCornerShape(LogoCorner)),
        contentAlignment = Alignment.Center,
    ) {
        val layerSize = LogoSize * 1.5f
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.requiredSize(layerSize),
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "eSchedule logo",
            modifier = Modifier.requiredSize(layerSize),
        )
    }
}

/** Read from the installed package so it always matches the build. */
private fun appVersion(context: Context): String? = runCatching {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= 33) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    "Version ${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
}.getOrNull()

@Composable
fun AboutContent() {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    Column(modifier = Modifier.padding(horizontal = ScreenMargin)) {
        Spacer(Modifier.height(Spacing.sm))
        AppLogo(modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = stringResource(R.string.app_name),
            fontSize = 20.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            color = AppTheme.colors.title,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.lg))
        AboutParagraphs.forEachIndexed { index, paragraph ->
            if (index > 0) Spacer(Modifier.height(Spacing.md))
            BodyText(paragraph)
        }

        Spacer(Modifier.height(Spacing.lg))
        GroupLabel("Meet the devs")
        SettingsCard {
            Developers.forEachIndexed { index, dev ->
                if (index > 0) HairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm + 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Monogram(dev.initials)
                    Spacer(Modifier.width(Spacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dev.name,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.text,
                        )
                        Text(
                            text = dev.role,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = FigmaTextMuted,
                        )
                    }
                }
            }
        }

        if (version != null) {
            Spacer(Modifier.height(Spacing.lg))
            Text(
                text = version,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = FigmaTextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(BottomClearance))
    }
}

@Composable
private fun HairlineDivider() {
    Box(
        Modifier
            .padding(horizontal = Spacing.md)
            .fillMaxWidth()
            .height(1.dp)
            .background(AppTheme.colors.hairline),
    )
}

// ── Privacy policy ────────────────────────────────────────────────────────────

private data class PolicySection(val heading: String, val body: String)

private val PolicySections = listOf(
    PolicySection(
        "Your data stays on your phone",
        "Your classes, reminders and settings are saved on this device only. eSchedule has no " +
            "accounts and no servers of its own, so we never receive a copy of your schedule.",
    ),
    PolicySection(
        "Photos you scan",
        "When you scan a schedule, the photo is shrunk and sent over the internet to Google's " +
            "Gemini service so the text can be read. That is the only time a photo leaves your " +
            "phone. eSchedule doesn't keep the photo after reading it, and the service's own " +
            "handling of it is covered by Google's terms.",
    ),
    PolicySection(
        "Your API keys",
        "Keys you add under API keys are kept in the app's private storage on this device and " +
            "are only sent to Google when a scan runs. You can delete them any time, and Reset " +
            "app removes them along with everything else.",
    ),
    PolicySection(
        "Permissions we ask for",
        "Camera: to take a picture of your schedule. Notifications and alarms: to remind you " +
            "before a class or reminder is due. Internet: to read a scan. Nothing else.",
    ),
    PolicySection(
        "No tracking",
        "No ads, no analytics, no profiling and no selling or sharing of data.",
    ),
    PolicySection(
        "Deleting your data",
        "Reset app wipes your classes, reminders, settings and keys. Uninstalling eSchedule " +
            "removes whatever is left.",
    ),
    PolicySection(
        "Changes",
        "If this policy ever changes, the new version will be in this screen after you update.",
    ),
)

@Composable
fun PrivacyContent() {
    Column(modifier = Modifier.padding(horizontal = ScreenMargin)) {
        BodyText("The short version: eSchedule keeps your schedule to itself.")
        PolicySections.forEach { section ->
            Spacer(Modifier.height(Spacing.lg))
            Text(
                text = section.heading,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = AppTheme.colors.text,
            )
            Spacer(Modifier.height(Spacing.xs))
            BodyText(section.body)
        }
        Spacer(Modifier.height(BottomClearance))
    }
}

// ── Widgets ───────────────────────────────────────────────────────────────────

/** Time for the launcher's "Add widget?" dialog to come up before checking whether anything happened. */
private const val PIN_SETTLE_MS = 2_000L
/** The launcher binds the new widget just after its dialog closes. */
private const val PIN_BIND_MS = 500L

@Composable
fun WidgetsContent() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Bumped on every "Add to home screen" tap the launcher accepted; 0 = none yet on this visit.
    var pinRequest by remember { mutableIntStateOf(0) }
    var widgetsBefore by remember { mutableIntStateOf(0) }
    var showBlockedHint by remember { mutableStateOf(false) }

    // Some phones (Xiaomi, Oppo, Realme, Vivo…) silently drop the request once their own
    // "Home screen shortcuts" permission is denied, and never ask again. If no widget turns up
    // once the user is back on this page, point them to where that permission lives.
    LaunchedEffect(pinRequest) {
        if (pinRequest == 0) return@LaunchedEffect
        delay(PIN_SETTLE_MS)
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        delay(PIN_BIND_MS)
        showBlockedHint = WidgetPinner.widgetCount(context) <= widgetsBefore
    }
    // Added one by hand from the home screen in the meantime: the hint has done its job.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (showBlockedHint && WidgetPinner.widgetCount(context) > widgetsBefore) showBlockedHint = false
    }

    fun requestPin(pin: (Context) -> WidgetPinner.Result) {
        val before = WidgetPinner.widgetCount(context)
        if (pinWidget(context, pin)) {
            widgetsBefore = before
            pinRequest++
        }
    }

    Column(modifier = Modifier.padding(horizontal = ScreenMargin)) {
        BodyText("Keep your day on your home screen. Widgets update by themselves as classes start and end and reminders come due.")
        Spacer(Modifier.height(Spacing.md))

        SettingsCard {
            Column(modifier = Modifier.padding(Spacing.md)) {
                Text(
                    text = "Today's schedule",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.text,
                )
                Spacer(Modifier.height(Spacing.xs))
                BodyText("Every class you have left today in order, with the one in progress highlighted.")
                Spacer(Modifier.height(Spacing.md))
                EmptyAction(
                    text = "Add to home screen",
                    onClick = { requestPin(WidgetPinner::pinToday) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(Spacing.md))
        SettingsCard {
            Column(modifier = Modifier.padding(Spacing.md)) {
                Text(
                    text = "Open reminders",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.text,
                )
                Spacer(Modifier.height(Spacing.xs))
                BodyText("What's still open, soonest first, with when each is due. Tick the box to mark one done without opening the app.")
                Spacer(Modifier.height(Spacing.md))
                EmptyAction(
                    text = "Add to home screen",
                    onClick = { requestPin(WidgetPinner::pinReminders) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        AnimatedVisibility(
            visible = showBlockedHint,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
        ) {
            Column(Modifier.padding(top = Spacing.md)) {
                SettingsCard {
                    Column(modifier = Modifier.padding(Spacing.md)) {
                        Text(
                            text = "Widget didn't show up?",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.text,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        BodyText(
                            "Some phones block apps from adding to the home screen once \"Home screen " +
                                "shortcuts\" is denied. Open the permissions list, set \"Home screen " +
                                "shortcuts\" (or \"Create shortcut\" / \"Desktop shortcut\") to Allow, " +
                                "then try again. On Xiaomi, tap Other permissions first."
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        BodyText(
                            "Can't find it? This always works on any phone: press and hold an empty " +
                                "spot on your home screen, tap Widgets, then pick eSchedule."
                        )
                        Spacer(Modifier.height(Spacing.md))
                        EmptyAction(
                            text = "Open permissions",
                            onClick = { openPermissionSettings(context) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        EmptyAction(
                            text = "Open App info",
                            onClick = { openAppInfo(context) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.md))
        Text(
            text = "Can't see the button work? Press and hold an empty spot on your home screen, " +
                "tap Widgets and look for eSchedule. Widgets follow your phone's light or dark " +
                "setting.",
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = FigmaTextMuted,
        )
        Spacer(Modifier.height(BottomClearance))
    }
}

/** A vendor's own per-app permission screen, for phones whose Permissions page hides the shortcut toggle. */
private class VendorPermissionScreen(
    val manufacturers: Set<String>,
    val pkg: String,
    val activity: String,
    val action: String? = null,
    val packageExtra: String,
)

private val vendorPermissionScreens = listOf(
    // Xiaomi / Redmi / Poco (MIUI, HyperOS): "Home screen shortcuts"
    VendorPermissionScreen(
        setOf("xiaomi", "redmi", "poco"), "com.miui.securitycenter",
        "com.miui.permcenter.permissions.PermissionsEditorActivity",
        action = "miui.intent.action.APP_PERM_EDITOR", packageExtra = "extra_pkgname",
    ),
    VendorPermissionScreen(
        setOf("xiaomi", "redmi", "poco"), "com.miui.securitycenter",
        "com.miui.permcenter.permissions.AppPermissionsEditorActivity",
        action = "miui.intent.action.APP_PERM_EDITOR", packageExtra = "extra_pkgname",
    ),
    // Oppo / Realme / OnePlus (ColorOS, realme UI): "Create shortcut"
    VendorPermissionScreen(
        setOf("oppo", "realme", "oneplus"), "com.oplus.securitypermission",
        "com.oplus.securitypermission.permission.PermissionAppAllPermissionActivity",
        packageExtra = "packageName",
    ),
    VendorPermissionScreen(
        setOf("oppo", "realme", "oneplus"), "com.coloros.securitypermission",
        "com.coloros.securitypermission.permission.PermissionAppAllPermissionActivity",
        packageExtra = "packageName",
    ),
    // Vivo / iQOO (Funtouch OS, OriginOS): "Desktop shortcut"
    VendorPermissionScreen(
        setOf("vivo", "iqoo"), "com.vivo.permissionmanager",
        "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity",
        action = "secure.intent.action.softPermissionDetail", packageExtra = "packagename",
    ),
    VendorPermissionScreen(
        setOf("vivo", "iqoo"), "com.vivo.permissionmanager",
        "com.vivo.permissionmanager.activity.PurviewTabActivity",
        packageExtra = "packagename",
    ),
)

/**
 * Several Chinese Android skins keep the home-screen-shortcut toggle in their own permission
 * screen, which stock Android's Permissions page doesn't list. On those brands, try the vendor
 * screen directly; on everything else (or if the skin moved the screen) open the regular App
 * info page, which is where stock Android keeps its permissions.
 */
private fun openPermissionSettings(context: Context) {
    val maker = Build.MANUFACTURER.lowercase()
    for (screen in vendorPermissionScreens) {
        if (maker !in screen.manufacturers) continue
        val intent = (screen.action?.let { Intent(it) } ?: Intent())
            .setClassName(screen.pkg, screen.activity)
            .putExtra(screen.packageExtra, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
            // This version of the skin names or guards the screen differently: try the next one.
        }
    }
    openAppInfo(context)
}

/** Stock Android's App info page; present on every device, whatever the skin. */
private fun openAppInfo(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "Open Settings, then Apps, then eSchedule.",
            Toast.LENGTH_LONG,
        ).show()
    }
}

/** Asks the launcher for a widget; false (with a toast saying what to do instead) if it can't. */
private fun pinWidget(context: Context, pin: (Context) -> WidgetPinner.Result): Boolean {
    if (pin(context) == WidgetPinner.Result.Unsupported) {
        Toast.makeText(
            context,
            "Your launcher can't add widgets from here. Press and hold your home screen and pick eSchedule under Widgets.",
            Toast.LENGTH_LONG,
        ).show()
        return false
    }
    return true
}
