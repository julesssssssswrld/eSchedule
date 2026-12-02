package com.eschedule.app.ui.classes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eschedule.app.R
import com.eschedule.app.data.minuteTicker
import com.eschedule.app.theme.AppTheme
import com.eschedule.app.theme.ClassCyan
import com.eschedule.app.theme.Spacing
import com.eschedule.app.ui.components.EmptyArt
import com.eschedule.app.ui.components.EmptyState
import com.eschedule.app.ui.components.FigmaTextMuted
import com.eschedule.app.ui.components.Motion
import com.eschedule.app.ui.components.PageTitle
import com.eschedule.app.ui.components.ScreenMargin
import com.eschedule.app.ui.components.pressScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// ── Geometry ───────────────────────────────────────────────────────────────────
//   Day header   : Poppins Regular 12, black
//   Grid         : 7 day columns (4dp gaps) right of a 48dp time-label column
//   Hour pitch   : 48dp at 1× zoom, hairlines black @ 10%
//   Class blocks : cyan #00C0E8, radius 2.5, height = hours × pitch − 1
//   Now marker   : red @ 50% line + 6.9 × 6 triangle
//
// Zoom: pinch with two fingers to scale the grid up to 3× around the point between the fingers
// (both axes; the time labels stay pinned while the days pan sideways). Dragging pans in both
// directions and flings with momentum. Pinching past either limit rubber-bands and springs back.
//
// Why a custom viewport instead of verticalScroll / horizontalScroll: with scroll containers every
// zoom step recomposed the whole grid and the "keep the pinch point still" correction could only
// be applied a frame later, so the grid wobbled while zooming. Here zoom and pan are plain state
// read only during layout and drawing, so each frame is a cheap re-layout with no recomposition,
// and the pinch point is held exactly in the same frame.
private val DAYS        = listOf("Mon", "Tue", "Wed", "Thur", "Fri", "Sat", "Sun")
private val HOUR_HEIGHT = 48.dp
private val LABEL_W     = 48.dp
private val COL_GAP     = 4.dp
private val GRID_TOP_PAD = 8.dp          // room so the first label isn't clipped by the viewport
private val GRID_BOTTOM_PAD = 140.dp     // room above the floating nav bar
private const val TIME_START     = 0     // midnight — full 24h
private const val TIME_END       = 24
private const val HOURS          = TIME_END - TIME_START
private const val SCROLL_TO_HOUR = 6     // default view: 6 AM

private const val MIN_ZOOM = 1f          // original size: the maximum zoom-out
private const val MAX_ZOOM = 3f
private const val RUBBER_MIN = 0.85f     // how far a pinch may overshoot either limit before it stops
private const val RUBBER_MAX = 3.4f
private const val RUBBER_RESISTANCE = 0.35f

/** One block on the weekly schedule grid */
data class ClassBlock(
    val id: String,
    val classId: Long,
    val subjectCode: String,
    val dayIndex: Int,          // 0 = Mon … 6 = Sun
    val startHour: Float,       // e.g. 8.0 for 8:00 AM
    val durationHours: Float,
)

@Composable
fun ClassesScreen(
    blocks: List<ClassBlock>,
    /** Any class exists at all — tells "no classes yet" apart from "none this week". */
    hasAnyClasses: Boolean,
    onClassClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Current time in fractional hours (e.g. 12.5 = 12:30 PM)
    val now by remember { minuteTicker() }.collectAsState(initial = LocalDateTime.now())
    val currentHour = now.hour + now.minute / 60f
    val todayIndex = now.dayOfWeek.value - 1      // 0 = Mon … 6 = Sun

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Offset>()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val geometry = with(density) {
            GridGeometry(
                dayAreaW = (maxWidth - ScreenMargin * 2 - LABEL_W).toPx().coerceAtLeast(0f),
                hourPx = HOUR_HEIGHT.toPx(),
                gapPx = COL_GAP.toPx(),
                topPadPx = GRID_TOP_PAD.toPx(),
                bottomPadPx = GRID_BOTTOM_PAD.toPx(),
            )
        }
        val vp = remember { GridViewport(scope, geometry, initialPanY = geometry.hourPx * SCROLL_TO_HOUR) }
        SideEffect { vp.geometry = geometry }

        Column(modifier = Modifier.fillMaxSize()) {

            PageTitle(title = "Class Schedule")

            if (blocks.isEmpty()) {
                EmptyState(
                    art = EmptyArt.Calendar,
                    title = if (hasAnyClasses) "No classes this week" else "No classes yet",
                    message = if (hasAnyClasses) "Your classes will appear here as soon as they start."
                    else "Tap + to add your first class and build your weekly schedule.",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 96.dp),
                )
            } else {
                // ── Day header (sticky vertically, follows the grid's horizontal pan)
                DayHeader(
                    vp = vp,
                    todayIndex = todayIndex,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = ScreenMargin + LABEL_W, end = ScreenMargin),
                )

                Spacer(Modifier.height(Spacing.sm))

                // ── Pannable, pinch-zoomable 24h grid
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { vp.viewportH = it.height.toFloat() }
                        .gridGestures(vp, decay, dayAreaLeft = with(density) { (ScreenMargin + LABEL_W).toPx() }),
                ) {
                    TimeLabels(
                        vp = vp,
                        currentHour = currentHour,
                        modifier = Modifier
                            .padding(start = ScreenMargin)
                            .width(LABEL_W)
                            .fillMaxHeight(),
                    )
                    DayArea(
                        vp = vp,
                        blocks = blocks,
                        currentHour = currentHour,
                        onBlockClick = onClassClick,
                        modifier = Modifier
                            .padding(start = ScreenMargin + LABEL_W, end = ScreenMargin)
                            .fillMaxSize()
                            .clipToBounds(),
                    )
                }
            }
        }

        // ── Reset-zoom pill, only while zoomed in
        val zoomedIn by remember { derivedStateOf { vp.zoom > 1.02f } }
        AnimatedVisibility(
            visible = zoomedIn && blocks.isNotEmpty(),
            enter = fadeIn(Motion.enter(220)) + scaleIn(Motion.enter(260), initialScale = 0.8f),
            exit = fadeOut(Motion.exit(150)) + scaleOut(Motion.exit(150), targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = Spacing.lg, bottom = 104.dp),
        ) {
            val percent by remember { derivedStateOf { (vp.zoom * 100).roundToInt() } }
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .pressScale(interaction)
                    .size(width = 96.dp, height = 40.dp)
                    .background(AppTheme.colors.primary, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(interactionSource = interaction, indication = null) { vp.resetZoom() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$percent% · Reset",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Viewport — zoom + pan of the grid. All positions below come from this one mapping, so labels,
// hairlines, blocks and the now-marker can never drift apart.
// ─────────────────────────────────────────────────────────────────────────────

/** Grid measurements in px at 1× zoom. */
private data class GridGeometry(
    val dayAreaW: Float,
    val hourPx: Float,
    val gapPx: Float,
    val topPadPx: Float,
    val bottomPadPx: Float,
)

@Stable
private class GridViewport(
    private val scope: CoroutineScope,
    initialGeometry: GridGeometry,
    initialPanY: Float,
) {
    var zoom by mutableFloatStateOf(1f)
        private set
    /** How far the content is scrolled, in px (0 = left / top edge). */
    var panX by mutableFloatStateOf(0f)
        private set
    var panY by mutableFloatStateOf(initialPanY)
        private set

    private var _geometry by mutableStateOf(initialGeometry)
    var geometry: GridGeometry
        get() = _geometry
        set(value) {
            if (value != _geometry) {
                _geometry = value
                clampPan()
            }
        }

    private var _viewportH by mutableFloatStateOf(0f)
    var viewportH: Float
        get() = _viewportH
        set(value) {
            if (value != _viewportH) {
                _viewportH = value
                clampPan()
            }
        }

    private var animation: Job? = null

    // ── Mapping (content px at the current zoom, before panning) ──────────────
    fun hourHeight(z: Float = zoom) = geometry.hourPx * z
    fun colWidth(z: Float = zoom) = ((geometry.dayAreaW * z - geometry.gapPx * 6) / 7).coerceAtLeast(0f)
    fun xOfDay(day: Int, z: Float = zoom) = (colWidth(z) + geometry.gapPx) * day
    fun yOfHour(hour: Float, z: Float = zoom) = geometry.topPadPx + hourHeight(z) * (hour - TIME_START)

    private fun maxPanX(z: Float) = max(0f, geometry.dayAreaW * z - geometry.dayAreaW)
    private fun maxPanY(z: Float) =
        max(0f, geometry.topPadPx + hourHeight(z) * HOURS + geometry.bottomPadPx - viewportH)

    val outOfBounds: Boolean get() = zoom < MIN_ZOOM || zoom > MAX_ZOOM

    private fun clampPan() {
        panX = panX.coerceIn(0f, maxPanX(zoom))
        if (viewportH > 0f) panY = panY.coerceIn(0f, maxPanY(zoom))
    }

    /** Moves the content with a finger by [delta]; returns how far it actually moved. */
    fun panBy(delta: Offset): Offset {
        val nx = (panX - delta.x).coerceIn(0f, maxPanX(zoom))
        val ny = (panY - delta.y).coerceIn(0f, maxPanY(zoom))
        val moved = Offset(panX - nx, panY - ny)
        panX = nx
        panY = ny
        return moved
    }

    /** Sets the zoom while keeping the content point under [focus] (day-area px) exactly still. */
    fun zoomTo(target: Float, focus: Offset) {
        val old = zoom
        if (target == old) return
        val g = geometry
        val fracX = if (g.dayAreaW > 0f) (panX + focus.x) / (g.dayAreaW * old) else 0f
        val hourAtFocus = (panY + focus.y - g.topPadPx) / (g.hourPx * old)
        zoom = target
        panX = (fracX * g.dayAreaW * target - focus.x).coerceIn(0f, maxPanX(target))
        panY = (g.topPadPx + hourAtFocus * g.hourPx * target - focus.y).coerceIn(0f, maxPanY(target))
    }

    /** One step of a two-finger gesture: zoom around the fingers and follow their movement. */
    fun pinch(change: Float, pan: Offset, focus: Offset) {
        var c = change
        // Past a limit the grid resists, so overshooting feels elastic rather than hitting a wall.
        if ((zoom <= MIN_ZOOM && c < 1f) || (zoom >= MAX_ZOOM && c > 1f)) c = c.pow(RUBBER_RESISTANCE)
        zoomTo((zoom * c).coerceIn(RUBBER_MIN, RUBBER_MAX), focus)
        panBy(pan)
    }

    fun stopAnimation() {
        animation?.cancel()
        animation = null
    }

    /** After a pinch that overshot a limit: spring back to it around the last pinch point. */
    fun settle(focus: Offset) {
        val target = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        animateZoom(target, focus, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f))
    }

    /** The Reset pill: glide back to 1× around the middle of the screen. */
    fun resetZoom() {
        val focus = Offset(geometry.dayAreaW / 2f, viewportH / 2f)
        animateZoom(MIN_ZOOM, focus, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow))
    }

    private fun animateZoom(target: Float, focus: Offset, spec: AnimationSpec<Float>) {
        stopAnimation()
        if (zoom == target) return
        animation = scope.launch {
            animate(zoom, target, animationSpec = spec) { v, _ -> zoomTo(v, focus) }
        }
    }

    /** Momentum after a drag. Each axis stops on its own when it reaches an edge. */
    fun fling(velocity: Velocity, decay: DecayAnimationSpec<Offset>) {
        stopAnimation()
        if (abs(velocity.x) < 50f && abs(velocity.y) < 50f) return
        animation = scope.launch {
            var last = Offset.Zero
            AnimationState(Offset.VectorConverter, Offset.Zero, Offset(velocity.x, velocity.y))
                .animateDecay(decay) {
                    val delta = value - last
                    last = value
                    val moved = panBy(delta)
                    if (abs(moved.x) < 0.5f && abs(moved.y) < 0.5f) cancelAnimation()
                }
        }
    }
}

// ── Gestures ──────────────────────────────────────────────────────────────────

/**
 * One finger pans (after touch slop, so taps on class blocks still work) and flings; two fingers
 * zoom around their midpoint and pan together. Lifting one finger mid-pinch keeps panning with the
 * other. Any new touch stops a running fling or zoom animation, like a native scroll view.
 */
private fun Modifier.gridGestures(
    vp: GridViewport,
    decay: DecayAnimationSpec<Offset>,
    dayAreaLeft: Float,
): Modifier = pointerInput(vp, decay, dayAreaLeft) {
    fun focusOf(p: Offset) = Offset((p.x - dayAreaLeft).coerceAtLeast(0f), p.y)
    val maxVelocity = viewConfiguration.maximumFlingVelocity

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        vp.stopAnimation()

        val tracker = VelocityTracker()
        var trackedId: PointerId? = down.id
        tracker.addPosition(down.uptimeMillis, down.position)

        var dragging = false
        var pinched = false
        var slop = Offset.Zero
        var lastCentroid = down.position

        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break

            if (pressed.size >= 2) {
                val zoomChange = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoomChange != 1f || pan != Offset.Zero) {
                    pinched = true
                    dragging = true
                    lastCentroid = event.calculateCentroid(useCurrent = true)
                    vp.pinch(zoomChange, pan, focusOf(lastCentroid))
                }
                if (pinched) event.changes.forEach { if (it.positionChanged()) it.consume() }
                trackedId = null                    // no fling from a pinch
                tracker.resetTracking()
            } else {
                val c = pressed[0]
                if (c.id != trackedId) {
                    trackedId = c.id
                    tracker.resetTracking()
                }
                tracker.addPosition(c.uptimeMillis, c.position)
                val delta = c.positionChange()
                if (!dragging) {
                    slop += delta
                    if (slop.getDistance() > viewConfiguration.touchSlop) {
                        dragging = true
                        c.consume()
                    }
                } else {
                    vp.panBy(delta)
                    c.consume()
                    lastCentroid = c.position
                }
            }
        }

        when {
            vp.outOfBounds -> vp.settle(focusOf(lastCentroid))
            dragging && trackedId != null -> {
                val v = tracker.calculateVelocity()
                vp.fling(
                    Velocity(
                        x = v.x.coerceIn(-maxVelocity, maxVelocity),
                        y = v.y.coerceIn(-maxVelocity, maxVelocity),
                    ),
                    decay,
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Day header — 7 labels laid out from the viewport (re-laid-out, never recomposed, while zooming)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun DayHeader(vp: GridViewport, todayIndex: Int, modifier: Modifier = Modifier) {
    Layout(
        modifier = modifier.clipToBounds(),
        content = {
            DAYS.forEachIndexed { index, day ->
                val isToday = index == todayIndex
                Text(
                    text = day,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isToday) AppTheme.colors.title else AppTheme.colors.text,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .background(
                            if (isToday) AppTheme.colors.primary.copy(alpha = 0.16f) else Color.Transparent,
                            RoundedCornerShape(9.dp),
                        )
                        .padding(vertical = 2.dp),
                )
            }
        },
    ) { measurables, constraints ->
        val colW = vp.colWidth().roundToInt()
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(colW)) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            val panX = vp.panX.roundToInt()
            placeables.forEachIndexed { day, p -> p.place(vp.xOfDay(day).roundToInt() - panX, 0) }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Time labels (pinned on the left) + the now-marker triangle
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun TimeLabels(vp: GridViewport, currentHour: Float, modifier: Modifier = Modifier) {
    val inNow = currentHour in TIME_START.toFloat()..TIME_END.toFloat()
    val density = LocalDensity.current
    val labelLift = with(density) { 7.5.dp.toPx() }
    val markerLift = with(density) { 2.5.dp.toPx() }
    val markerX = with(density) { (LABEL_W - 6.dp).roundToPx() }

    Layout(
        modifier = modifier,
        content = {
            for (hour in TIME_START until TIME_END) {
                Text(
                    text = hourLabel(hour),
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = FigmaTextMuted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (inNow) {
                Image(
                    painter = painterResource(R.drawable.ic_time_marker),
                    contentDescription = null,
                    modifier = Modifier
                        .size(width = 6.9282.dp, height = 6.dp)
                        .rotate(90f),
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Zoom / pan are read only here, so moving the grid just re-places these labels.
            val panY = vp.panY.roundToInt()
            val viewH = constraints.maxHeight
            for (i in 0 until HOURS) {
                val p = placeables[i]
                val y = (vp.yOfHour((TIME_START + i).toFloat()) - labelLift).roundToInt() - panY
                if (y + p.height >= 0 && y <= viewH) p.place(0, y)
            }
            if (inNow && placeables.size > HOURS) {
                placeables[HOURS].place(markerX, (vp.yOfHour(currentHour) - markerLift).roundToInt() - panY)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Day area — hairlines and the now-line are drawn; class blocks are laid out from the viewport.
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun DayArea(
    vp: GridViewport,
    blocks: List<ClassBlock>,
    currentHour: Float,
    onBlockClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inNow = currentHour in TIME_START.toFloat()..TIME_END.toFloat()
    val hairline = AppTheme.colors.hairline
    val nowColor = Color(0xCCFF0000) // opaque enough to stay visible over a class block
    val density = LocalDensity.current
    val oneDp = with(density) { 1.dp.toPx() }
    val gapBelow = with(density) { 1.dp.roundToPx() }

    // Block labels grow a little with zoom; stepped by 0.5sp so zooming only recomposes them a
    // handful of times instead of every frame.
    val labelSize by remember(vp) {
        derivedStateOf { ((9f + (vp.zoom - 1f) * 2f).coerceIn(9f, 12f) * 2f).roundToInt() / 2f }
    }

    Layout(
        modifier = modifier.drawBehind {
            val panX = vp.panX.roundToInt()
            val panY = vp.panY.roundToInt()
            val width = vp.geometry.dayAreaW * vp.zoom
            val lineH = max(1f, oneDp.roundToInt().toFloat())
            for (hour in TIME_START until TIME_END) {
                val y = (vp.yOfHour(hour.toFloat()).roundToInt() - panY).toFloat()
                if (y < -lineH || y > size.height) continue
                drawRect(hairline, Offset(-panX.toFloat(), y), Size(width, lineH))
            }
        }.drawWithContent {
            // Drawn after the class blocks so the now-line is never hidden underneath one.
            drawContent()
            if (inNow) {
                val panX = vp.panX.roundToInt()
                val panY = vp.panY.roundToInt()
                val width = vp.geometry.dayAreaW * vp.zoom
                val lineH = max(1f, oneDp.roundToInt().toFloat())
                val y = (vp.yOfHour(currentHour).roundToInt() - panY).toFloat()
                drawRect(nowColor, Offset(-panX.toFloat(), y), Size(width, lineH))
            }
        },
        content = {
            blocks.forEach { block ->
                key(block.id) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.5.dp))
                            .background(ClassCyan)
                            .clickable { onBlockClick(block.classId) },
                    ) {
                        Text(
                            text = block.subjectCode,
                            fontSize = labelSize.sp,
                            lineHeight = (labelSize + 3f).sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White,
                            // A title longer than the block ends in "…" instead of being cut off mid-letter.
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp, end = 2.dp, top = 2.dp),
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        // Edges are rounded separately so neighbouring blocks and hairlines stay pixel-aligned.
        val colW = vp.colWidth()
        val rects = blocks.map { b ->
            val left = vp.xOfDay(b.dayIndex).roundToInt()
            val right = (vp.xOfDay(b.dayIndex) + colW).roundToInt()
            val top = vp.yOfHour(b.startHour).roundToInt()
            val bottom = vp.yOfHour(b.startHour + b.durationHours).roundToInt() - gapBelow
            intArrayOf(left, top, max(0, right - left), max(0, bottom - top))
        }
        val placeables = measurables.mapIndexed { i, m ->
            val r = rects[i]
            m.measure(Constraints.fixed(r[2], r[3]))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val panX = vp.panX.roundToInt()
            val panY = vp.panY.roundToInt()
            val viewW = constraints.maxWidth
            val viewH = constraints.maxHeight
            placeables.forEachIndexed { i, p ->
                val r = rects[i]
                val x = r[0] - panX
                val y = r[1] - panY
                // Off-screen blocks aren't placed at all (nothing to draw, nothing to hit).
                if (x + r[2] >= 0 && x <= viewW && y + r[3] >= 0 && y <= viewH) p.place(x, y)
            }
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────
private fun hourLabel(hour: Int): String = when {
    hour == 0  -> "12:00 AM"
    hour < 12  -> "$hour:00 AM"
    hour == 12 -> "12:00 PM"
    else       -> "${hour - 12}:00 PM"
}
