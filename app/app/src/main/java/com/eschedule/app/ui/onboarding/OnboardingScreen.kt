package com.eschedule.app.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.eschedule.app.theme.AppColors
import com.eschedule.app.theme.AppTheme
import com.eschedule.app.theme.ClassCyan
import com.eschedule.app.theme.Spacing
import com.eschedule.app.ui.components.pressScale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// First-run walkthrough: three short slides, shown once per install.
//
// There is no Skip and no swiping ahead: each slide's Next button fills up over a few seconds
// before it can be pressed, so nobody taps through without reading. The whole thing takes about
// ten seconds of waiting. The notification permission is asked for from the Alerts slide, and the
// walkthrough carries on whatever the answer is (it can be changed later in Settings).
// ─────────────────────────────────────────────────────────────────────────────

private enum class Step(val title: String, val body: String, val readMillis: Int) {
    Schedule(
        title = "Your week, sorted",
        body = "Snap a photo of your timetable and eSchedule fills in every class with its time, " +
            "days and room, so you never type a schedule out by hand.",
        readMillis = 3500,
    ),
    Alerts(
        title = "Never miss a class",
        body = "Get a heads-up before each class and when a reminder is due. Allow notifications " +
            "so alerts can reach you. You can change this any time in Settings.",
        readMillis = 3500,
    ),
    Widgets(
        title = "Keep it on your home screen",
        body = "Press and hold an empty spot on your home screen, tap Widgets, then pick eSchedule " +
            "to see your day at a glance.",
        readMillis = 4000,
    ),
}

private val Steps = Step.entries

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val reduceMotion = rememberReduceMotion()

    var page by rememberSaveable { mutableIntStateOf(0) }
    // The furthest slide whose timer has finished; going back never re-locks a slide.
    var unlocked by rememberSaveable { mutableIntStateOf(-1) }

    val progress = remember(page) { Animatable(if (unlocked >= page) 1f else 0f) }
    LaunchedEffect(page) {
        if (unlocked < page) {
            progress.animateTo(1f, tween(Steps[page].readMillis, easing = LinearEasing))
            unlocked = max(unlocked, page)
        }
    }

    val needsAsking = remember(page) { notificationsNeedAsking(context) }
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Allowed or not, on to the last slide.
        page = Steps.lastIndex
    }

    BackHandler(enabled = page > 0) { page -= 1 }

    val step = Steps[page]
    val label = when {
        page == Steps.lastIndex -> "Get started"
        step == Step.Alerts && needsAsking -> "Allow alerts"
        else -> "Next"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Spacing.md))
        PageDots(count = Steps.size, selected = page)

        AnimatedContent(
            targetState = page,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(340)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(340))) togetherWith
                    (slideOutHorizontally(tween(240)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(200)))
            },
            label = "onboardingPage",
        ) { index ->
            StepContent(Steps[index], reduceMotion)
        }

        ContinueButton(
            label = label,
            progress = { progress.value },
            ready = unlocked >= page,
            onClick = {
                when {
                    page == Steps.lastIndex -> onFinished()
                    step == Step.Alerts && notificationsNeedAsking(context) ->
                        askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> page += 1
                }
            },
        )
        Spacer(Modifier.height(Spacing.lg))
    }
}

/** Android 13+ keeps notifications off until the user allows them; before that there's nothing to ask. */
private fun notificationsNeedAsking(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

/** True when the user turned animations off in Developer options / accessibility; the art then holds still. */
@Composable
private fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

// ── Pieces ────────────────────────────────────────────────────────────────────

@Composable
private fun StepContent(step: Step, reduceMotion: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = Spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            val art = Modifier
                .widthIn(max = 340.dp)
                .aspectRatio(1.1f)
            when (step) {
                Step.Schedule -> ScheduleArt(art, reduceMotion)
                Step.Alerts -> AlertsArt(art, reduceMotion)
                Step.Widgets -> WidgetsArt(art, reduceMotion)
            }
        }
        Column(
            modifier = Modifier.heightIn(min = 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = step.title,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                color = AppTheme.colors.title,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = step.body,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = AppTheme.colors.text75,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun PageDots(count: Int, selected: Int) {
    val colors = AppTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            val width by animateDpAsState(if (index == selected) 24.dp else 8.dp, tween(250), label = "dotWidth")
            Box(
                Modifier
                    .width(width)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(if (index == selected) colors.primary else colors.placeholder),
            )
        }
    }
}

/**
 * The big pill under each slide. While [ready] is false it's a locked track that fills left to
 * right as [progress] runs 0→1; once ready it turns solid and can be pressed.
 */
@Composable
private fun ContinueButton(label: String, progress: () -> Float, ready: Boolean, onClick: () -> Unit) {
    val colors = AppTheme.colors
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    val readyAmount by animateFloatAsState(if (ready) 1f else 0f, tween(300), label = "buttonReady")
    val track = colors.primary.copy(alpha = 0.16f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .pressScale(interaction, pressedScale = 0.97f)
            .clip(shape)
            .drawBehind {
                drawRect(lerp(track, colors.primary, readyAmount))
                if (readyAmount < 1f) {
                    drawRect(
                        color = colors.primary.copy(alpha = 0.5f * (1f - readyAmount)),
                        size = Size(size.width * progress().coerceIn(0f, 1f), size.height),
                    )
                }
            }
            .then(
                if (ready) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier.semantics { disabled() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = lerp(colors.title.copy(alpha = 0.75f), Color.White, readyAmount),
        )
    }
}

// ── Illustrations (all drawn in code, in the app's palette, light and dark) ───

/** A looping 0→1 value. With reduced motion it's a fixed [rest] value instead, so the art holds still. */
@Composable
private fun rememberLoop(reduce: Boolean, millis: Int, reverse: Boolean = false, rest: Float = 0.5f): State<Float> {
    if (reduce) return remember { mutableFloatStateOf(rest) }
    val transition = rememberInfiniteTransition(label = "onboardingLoop")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(millis, easing = LinearEasing),
            repeatMode = if (reverse) RepeatMode.Reverse else RepeatMode.Restart,
        ),
        label = "loop",
    )
}

private val NowRed = Color(0xCCFF0000)

/** Two soft blobs behind the art. */
private fun DrawScope.backdrop(colors: AppColors) {
    drawCircle(colors.primary.copy(alpha = if (colors.dark) 0.14f else 0.08f), radius = size.minDimension * 0.46f, center = Offset(size.width * 0.28f, size.height * 0.32f))
    drawCircle(ClassCyan.copy(alpha = if (colors.dark) 0.12f else 0.10f), radius = size.minDimension * 0.38f, center = Offset(size.width * 0.74f, size.height * 0.7f))
}

/** A card with a faint drop shadow under it. */
private fun DrawScope.card(colors: AppColors, topLeft: Offset, size: Size, radius: Float, lift: Float) {
    drawRoundRect(
        color = Color.Black.copy(alpha = if (colors.dark) 0.35f else 0.09f),
        topLeft = topLeft + Offset(0f, lift),
        size = size,
        cornerRadius = CornerRadius(radius),
    )
    drawRoundRect(colors.surface, topLeft, size, CornerRadius(radius))
}

/** Slide 1: a week grid with class blocks and the red "now" line drifting down it. */
@Composable
private fun ScheduleArt(modifier: Modifier, reduce: Boolean) {
    val colors = AppTheme.colors
    val sweep = rememberLoop(reduce, millis = 5200, reverse = true)
    Canvas(modifier) {
        backdrop(colors)
        val w = size.width
        val h = size.height
        val dp = 1.dp.toPx()
        val cardTopLeft = Offset(w * 0.08f, h * 0.06f)
        val cardSize = Size(w * 0.84f, h * 0.88f)
        card(colors, cardTopLeft, cardSize, 22 * dp, lift = 6 * dp)

        val pad = 14 * dp
        val left = cardTopLeft.x + pad + 22 * dp          // after the time-label column
        val right = cardTopLeft.x + cardSize.width - pad
        val headerTop = cardTopLeft.y + pad
        val gridTop = headerTop + 26 * dp
        val gridBottom = cardTopLeft.y + cardSize.height - pad
        val gridH = gridBottom - gridTop
        val cols = 5
        val colW = (right - left) / cols

        // Day headings
        for (i in 0 until cols) {
            val cx = left + colW * (i + 0.5f)
            drawRoundRect(
                color = if (i == 2) colors.primary else colors.placeholder,
                topLeft = Offset(cx - colW * 0.28f, headerTop + 6 * dp),
                size = Size(colW * 0.56f, 8 * dp),
                cornerRadius = CornerRadius(4 * dp),
            )
        }
        // Hour lines and their time labels
        for (i in 0..4) {
            val y = gridTop + gridH * i / 4f
            drawRect(colors.hairline, Offset(left, y), Size(right - left, 1 * dp))
            drawRoundRect(
                color = colors.placeholder,
                topLeft = Offset(cardTopLeft.x + pad, y - 3 * dp),
                size = Size(16 * dp, 6 * dp),
                cornerRadius = CornerRadius(3 * dp),
            )
        }
        // Class blocks: column, start, end (fractions of the grid height)
        val blocks = listOf(
            Triple(0, 0.04f, 0.34f), Triple(0, 0.56f, 0.86f),
            Triple(1, 0.20f, 0.52f),
            Triple(2, 0.02f, 0.30f), Triple(2, 0.46f, 0.76f),
            Triple(3, 0.30f, 0.62f),
            Triple(4, 0.10f, 0.40f), Triple(4, 0.62f, 0.92f),
        )
        for ((col, start, end) in blocks) {
            val x = left + colW * col + 2 * dp
            val y = gridTop + gridH * start
            val bw = colW - 4 * dp
            val bh = gridH * (end - start)
            drawRoundRect(ClassCyan, Offset(x, y), Size(bw, bh), CornerRadius(6 * dp))
            drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(x + 4 * dp, y + 5 * dp), Size(bw * 0.62f, 4 * dp), CornerRadius(2 * dp))
            if (bh > 30 * dp) {
                drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(x + 4 * dp, y + 13 * dp), Size(bw * 0.4f, 3 * dp), CornerRadius(1.5f * dp))
            }
        }
        // The now line goes on top of the blocks, like it does in the app.
        val y = gridTop + gridH * (0.12f + 0.76f * sweep.value)
        drawRect(NowRed, Offset(left - 6 * dp, y), Size(right - left + 6 * dp, 2 * dp))
        drawCircle(NowRed, radius = 4 * dp, center = Offset(left - 6 * dp, y + dp))
    }
}

/** Slide 2: a bell that rings with expanding ripples, and a notification card floating above it. */
@Composable
private fun AlertsArt(modifier: Modifier, reduce: Boolean) {
    val colors = AppTheme.colors
    val phase = rememberLoop(reduce, millis = 2600)
    val bob = rememberLoop(reduce, millis = 2200, reverse = true)
    Canvas(modifier) {
        backdrop(colors)
        val w = size.width
        val h = size.height
        val dp = 1.dp.toPx()
        val t = phase.value

        // Notification card
        val nTop = h * 0.05f + (bob.value - 0.5f) * 6 * dp
        val nLeft = w * 0.1f
        val nSize = Size(w * 0.8f, 56 * dp)
        card(colors, Offset(nLeft, nTop), nSize, 16 * dp, lift = 5 * dp)
        drawRoundRect(ClassCyan, Offset(nLeft + 12 * dp, nTop + 12 * dp), Size(32 * dp, 32 * dp), CornerRadius(10 * dp))
        drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(nLeft + 20 * dp, nTop + 21 * dp), Size(16 * dp, 3 * dp), CornerRadius(1.5f * dp))
        drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(nLeft + 20 * dp, nTop + 27 * dp), Size(11 * dp, 3 * dp), CornerRadius(1.5f * dp))
        drawRoundRect(colors.text75, Offset(nLeft + 54 * dp, nTop + 15 * dp), Size(nSize.width * 0.5f, 6 * dp), CornerRadius(3 * dp))
        drawRoundRect(colors.placeholder, Offset(nLeft + 54 * dp, nTop + 28 * dp), Size(nSize.width * 0.34f, 5 * dp), CornerRadius(2.5f * dp))

        // Bell
        val cx = w / 2f
        val cy = h * 0.6f
        val bellH = h * 0.3f
        val hw = bellH * 0.5f
        val top = cy - bellH / 2f
        val bottom = cy + bellH / 2f

        // Ripples
        repeat(3) { i ->
            val p = (t + i / 3f) % 1f
            drawCircle(
                color = ClassCyan.copy(alpha = (1f - p) * 0.4f),
                radius = bellH * 0.55f + p * bellH * 0.9f,
                center = Offset(cx, cy),
                style = Stroke(2 * dp),
            )
        }

        val swing = (sin(t * 2f * PI.toFloat() * 3f) * 9f * (1f - t))
        rotate(degrees = swing, pivot = Offset(cx, top)) {
            val dark = lerp(ClassCyan, Color.Black, 0.16f)
            val dome = Path().apply {
                moveTo(cx - hw, bottom)
                cubicTo(cx - hw * 0.75f, bottom - bellH * 0.15f, cx - hw * 0.78f, bottom - bellH * 0.5f, cx - hw * 0.7f, bottom - bellH * 0.62f)
                cubicTo(cx - hw * 0.55f, top - bellH * 0.05f, cx + hw * 0.55f, top - bellH * 0.05f, cx + hw * 0.7f, bottom - bellH * 0.62f)
                cubicTo(cx + hw * 0.78f, bottom - bellH * 0.5f, cx + hw * 0.75f, bottom - bellH * 0.15f, cx + hw, bottom)
                close()
            }
            drawCircle(dark, radius = 6 * dp, center = Offset(cx, top - 2 * dp))
            drawPath(dome, ClassCyan)
            drawRoundRect(dark, Offset(cx - hw * 1.1f, bottom - 4 * dp), Size(hw * 2.2f, 9 * dp), CornerRadius(4.5f * dp))
            drawCircle(dark, radius = 7 * dp, center = Offset(cx, bottom + 12 * dp))
            drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(cx - hw * 0.5f, top + bellH * 0.22f), Size(6 * dp, bellH * 0.28f), CornerRadius(3 * dp))
        }
    }
}

/** Slide 3: a phone home screen with a widget, and a finger pressing and holding an empty spot. */
@Composable
private fun WidgetsArt(modifier: Modifier, reduce: Boolean) {
    val colors = AppTheme.colors
    val phase = rememberLoop(reduce, millis = 3200)
    Canvas(modifier) {
        backdrop(colors)
        val w = size.width
        val h = size.height
        val dp = 1.dp.toPx()
        val t = phase.value

        val phoneW = h * 0.56f
        val phoneH = h * 0.94f
        val phoneLeft = (w - phoneW) / 2f
        val phoneTop = h * 0.03f
        card(colors, Offset(phoneLeft, phoneTop), Size(phoneW, phoneH), 26 * dp, lift = 6 * dp)
        drawRoundRect(
            color = colors.placeholder,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(26 * dp),
            style = Stroke(3 * dp),
        )
        // Speaker slot
        drawRoundRect(colors.placeholder, Offset(w / 2f - 14 * dp, phoneTop + 10 * dp), Size(28 * dp, 5 * dp), CornerRadius(2.5f * dp))

        // The widget
        val inner = 14 * dp
        val wLeft = phoneLeft + inner
        val wWidth = phoneW - inner * 2
        val wTop = phoneTop + 30 * dp
        val wHeight = phoneH * 0.3f
        drawRoundRect(ClassCyan, Offset(wLeft, wTop), Size(wWidth, wHeight), CornerRadius(16 * dp))
        drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(wLeft + 12 * dp, wTop + 12 * dp), Size(wWidth * 0.46f, 5 * dp), CornerRadius(2.5f * dp))
        for (row in 0 until 3) {
            val ry = wTop + 28 * dp + row * ((wHeight - 36 * dp) / 3f)
            drawCircle(Color.White.copy(alpha = 0.9f), radius = 3 * dp, center = Offset(wLeft + 15 * dp, ry + 4 * dp))
            drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(wLeft + 24 * dp, ry + 1.5f * dp), Size(wWidth * (0.62f - row * 0.1f), 5 * dp), CornerRadius(2.5f * dp))
        }

        // App icons along the bottom
        val iconSize = (wWidth - 3 * 8 * dp) / 4f
        for (row in 0 until 2) {
            for (col in 0 until 4) {
                val ix = wLeft + col * (iconSize + 8 * dp)
                val iy = phoneTop + phoneH - 20 * dp - (2 - row) * (iconSize + 10 * dp) + 10 * dp
                val tint = if ((row + col) % 2 == 0) colors.primary else colors.title
                drawRoundRect(tint.copy(alpha = 0.22f), Offset(ix, iy), Size(iconSize, iconSize), CornerRadius(iconSize * 0.3f))
            }
        }

        // The finger: pressing an empty spot, with a ring that grows while it's held
        val touch = Offset(w / 2f, wTop + wHeight + (phoneH - wHeight - 30 * dp - 2 * (iconSize + 10 * dp)) * 0.3f)
        val hold = (t / 0.55f).coerceIn(0f, 1f)
        drawCircle(colors.title.copy(alpha = 0.22f * (1f - hold * 0.6f)), radius = 12 * dp + hold * 18 * dp, center = touch)
        drawCircle(colors.title.copy(alpha = 0.5f), radius = 9 * dp, center = touch)

        // The "Widgets" menu that pops up after the hold
        val pop = ((t - 0.5f) / 0.12f).coerceIn(0f, 1f) * (1f - ((t - 0.92f) / 0.08f).coerceIn(0f, 1f))
        if (pop > 0f) {
            val pw = 84 * dp
            val ph = 24 * dp
            val px = touch.x - pw / 2f
            val py = touch.y + 16 * dp - (1f - pop) * 6 * dp
            drawRoundRect(Color.Black.copy(alpha = 0.18f * pop), Offset(px, py + 3 * dp), Size(pw, ph), CornerRadius(14 * dp))
            drawRoundRect(colors.surface.copy(alpha = pop), Offset(px, py), Size(pw, ph), CornerRadius(14 * dp))
            drawRoundRect(ClassCyan.copy(alpha = pop), Offset(px + 9 * dp, py + 6 * dp), Size(12 * dp, 12 * dp), CornerRadius(3 * dp))
            drawRoundRect(colors.title.copy(alpha = 0.55f * pop), Offset(px + 28 * dp, py + 9 * dp), Size(pw - 40 * dp, 6 * dp), CornerRadius(3 * dp))
        }
    }
}
