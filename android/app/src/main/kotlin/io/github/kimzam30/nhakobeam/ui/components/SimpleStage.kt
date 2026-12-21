package io.github.kimzam30.nhakobeam.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.kimzam30.nhakobeam.R
import io.github.kimzam30.nhakobeam.design.NhakoHaptic
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.model.Device
import io.github.kimzam30.nhakobeam.model.DeviceKind
import io.github.kimzam30.nhakobeam.model.Route
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.state.MAX_DEVICES
import io.github.kimzam30.nhakobeam.state.Sheet
import io.github.kimzam30.nhakobeam.state.ToastTone
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class BubbleMetrics(
    val orb: Dp,
    val itemWidth: Dp,
    val icon: Dp,
    val hGap: Dp,
    val vGap: Dp,
)

private fun adaptiveMetrics(count: Int, isCover: Boolean, isCompact: Boolean): BubbleMetrics {
    if (isCover) {
        return when {
            count <= 2 -> BubbleMetrics(72.dp, 94.dp, 28.dp, 16.dp, 14.dp)
            count <= 4 -> BubbleMetrics(60.dp, 80.dp, 24.dp, 12.dp, 12.dp)
            else -> BubbleMetrics(52.dp, 70.dp, 20.dp, 10.dp, 10.dp)
        }
    }
    return when {
        count <= 2 -> if (isCompact) {
            BubbleMetrics(110.dp, 136.dp, 40.dp, 24.dp, 28.dp)
        } else {
            BubbleMetrics(122.dp, 152.dp, 44.dp, 36.dp, 32.dp)
        }
        count <= 4 -> if (isCompact) {
            BubbleMetrics(90.dp, 114.dp, 33.dp, 20.dp, 24.dp)
        } else {
            BubbleMetrics(104.dp, 132.dp, 38.dp, 28.dp, 28.dp)
        }
        count <= 7 -> if (isCompact) {
            BubbleMetrics(74.dp, 96.dp, 27.dp, 14.dp, 18.dp)
        } else {
            BubbleMetrics(86.dp, 112.dp, 31.dp, 22.dp, 22.dp)
        }
        else -> if (isCompact) {
            BubbleMetrics(62.dp, 82.dp, 23.dp, 10.dp, 14.dp)
        } else {
            BubbleMetrics(74.dp, 96.dp, 27.dp, 16.dp, 18.dp)
        }
    }
}

/**
 * Apple Liquid Glass adaptive-bubble Home stage:
 * quiet atmospheric liquid-light backdrop, directional-rim frosted glass medallions,
 * adaptive density sizing, subtle organic droplet jiggle, and hold-and-drag rearrange.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimpleStage(
    app: AppState,
    selecting: Boolean,
    onSelectingChange: (Boolean) -> Unit,
    selectedIds: Set<String>,
    onSelectedIdsChange: (Set<String>) -> Unit,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nhako.colors
    val isDark = c.canvas.luminance() < 0.3f
    val reduced = Nhako.reducedMotion
    val still = Nhako.still
    val view = LocalView.current

    val liveDevices = app.radarDevices
    val savedOrder = app.prefs.bubbleOrder
    // Reconcile user's custom order with live devices so every active device is always visible once.
    val orderedDevices = remember(liveDevices, savedOrder) {
        if (savedOrder.isEmpty()) liveDevices
        else {
            val byId = liveDevices.associateBy { it.id }
            val out = ArrayList<Device>(liveDevices.size)
            val seen = HashSet<String>(liveDevices.size)
            for (id in savedOrder) {
                val d = byId[id]
                if (d != null && seen.add(id)) out.add(d)
            }
            for (d in liveDevices) {
                if (seen.add(d.id)) out.add(d)
            }
            out
        }
    }
    val sendableCount = remember(orderedDevices) { orderedDevices.count { it.reachable || it.wakeable } }

    // Prune selected IDs that went offline or disappeared.
    LaunchedEffect(liveDevices, selectedIds) {
        if (selectedIds.isNotEmpty()) {
            val valid = selectedIds.filterTo(LinkedHashSet()) { id ->
                val d = app.device(id)
                d != null && (d.reachable || d.wakeable)
            }
            if (valid.size != selectedIds.size) onSelectedIdsChange(valid)
        }
    }

    // Exit select mode if fewer than 2 sendable devices remain.
    LaunchedEffect(selecting, sendableCount) {
        if (selecting && sendableCount < 2) {
            onSelectingChange(false)
            onSelectedIdsChange(emptySet())
        }
    }

    // Single lightweight clock for the atmospheric liquid-light backdrop & subtle droplet breathing.
    // Pauses completely when reducedMotion or app.still is active (0% CPU when idle).
    var clock by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduced, still) {
        if (reduced || still) return@LaunchedEffect
        while (true) {
            delay(48L)
            clock += 0.048f
        }
    }

    // Live bounds of every visible bubble in root coordinates for accurate drag-to-rearrange.
    val bubbleBounds = remember { mutableMapOf<String, Rect>() }
    LaunchedEffect(orderedDevices) {
        val visibleIds = orderedDevices.map { it.id }.toSet()
        bubbleBounds.keys.retainAll(visibleIds)
    }
    var draggingId by remember { mutableStateOf<String?>(null) }
    val jiggleSignals = remember { mutableStateMapOf<String, Int>() }

    fun triggerJiggle(id: String) {
        jiggleSignals[id] = (jiggleSignals[id] ?: 0) + 1
    }

    fun toggleSelectMode() {
        val next = !selecting
        onSelectingChange(next)
        if (!next) onSelectedIdsChange(emptySet())
    }

    fun onOrbTap(d: Device) {
        if (!d.reachable && !d.wakeable) return
        triggerJiggle(d.id)
        if (selecting) {
            if (d.id in selectedIds) {
                onSelectedIdsChange(selectedIds - d.id)
            } else if (selectedIds.size >= MAX_DEVICES) {
                app.toast(t("send.many.max", "count" to MAX_DEVICES), ToastTone.Warning)
            } else {
                onSelectedIdsChange(selectedIds + d.id)
            }
        } else {
            onPick(d.id)
        }
    }

    fun swapOrder(dragId: String, targetId: String) {
        val current = orderedDevices.map { it.id }.toMutableList()
        val from = current.indexOf(dragId)
        val to = current.indexOf(targetId)
        if (from < 0 || to < 0 || from == to) return
        current.removeAt(from)
        current.add(to, dragId)
        app.prefs.bubbleOrder = current
        triggerJiggle(targetId)
        NhakoHaptic.MagnetSnap.perform(view)
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(c.canvas)
            .testTag("radar"),
    ) {
        val isCover = maxHeight < 420.dp
        val isCompact = maxWidth < 600.dp
        val metrics = adaptiveMetrics(orderedDevices.size, isCover, isCompact)

        // Quiet atmospheric liquid-light backdrop (no wireframe rings, no neon glow).
        Canvas(Modifier.fillMaxSize()) {
            val t = clock * 0.28f
            val dim = maxOf(size.width, size.height)
            val lobes = if (isDark) {
                listOf(
                    Triple(Offset(size.width * (0.26f + 0.14f * sin(t)), size.height * (0.32f + 0.10f * cos(t * 0.8f))), dim * 0.64f, Color(0xFF1E6EEB).copy(alpha = 0.14f)),
                    Triple(Offset(size.width * (0.76f + 0.13f * sin(-t * 0.75f + 2.1f)), size.height * (0.56f + 0.12f * cos(t * 1.05f + 1.7f))), dim * 0.58f, Color(0xFF4860C4).copy(alpha = 0.11f)),
                    Triple(Offset(size.width * (0.46f + 0.15f * sin(t * 0.55f + 4.2f)), size.height * (0.70f + 0.09f * cos(-t * 0.85f + 3.4f))), dim * 0.50f, Color(0xFF2A98D2).copy(alpha = 0.08f)),
                )
            } else {
                listOf(
                    Triple(Offset(size.width * (0.28f + 0.14f * sin(t)), size.height * (0.34f + 0.10f * cos(t * 0.8f))), dim * 0.62f, Color(0xFF0A84FF).copy(alpha = 0.085f)),
                    Triple(Offset(size.width * (0.74f + 0.13f * sin(-t * 0.7f + 2.1f)), size.height * (0.58f + 0.12f * cos(t * 1.1f + 1.7f))), dim * 0.58f, Color(0xFF7891FF).copy(alpha = 0.075f)),
                    Triple(Offset(size.width * (0.48f + 0.15f * sin(t * 0.6f + 4.2f)), size.height * (0.68f + 0.09f * cos(-t * 0.9f + 3.4f))), dim * 0.52f, Color(0xFF5AC8FA).copy(alpha = 0.065f)),
                )
            }
            for ((center, radius, color) in lobes) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        }

        if (orderedDevices.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.splash_bolt),
                    contentDescription = null,
                    modifier = Modifier.size(if (isCover) 44.dp else 56.dp).alpha(0.92f),
                )
            }
        } else {
            val topPad = if (isCover) 74.dp else 108.dp
            val bottomPad = if (isCover) 132.dp else 184.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = topPad, bottom = bottomPad, start = NhakoSpace.s5, end = NhakoSpace.s5),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Clean Apple-style top stage bar: subtle selection count + system-blue Select action
                Row(
                    Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(horizontal = NhakoSpace.s1, vertical = NhakoSpace.s1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                        if (selecting && selectedIds.isNotEmpty()) {
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(c.accent.copy(alpha = 0.15f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                BasicText(
                                    t("stage.selectedCount", "n" to selectedIds.size),
                                    style = NhakoType.caption.style(c.accentText).copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                    if (sendableCount >= 2) {
                        Box(
                            Modifier
                                .testTag("stage-select-toggle")
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = ::toggleSelectMode)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            BasicText(
                                if (selecting) t("stage.done") else t("stage.select"),
                                style = NhakoType.callout.style(c.accentText).copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (isCover) NhakoSpace.s2 else NhakoSpace.s4))

                FlowRow(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(metrics.hGap, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(metrics.vGap),
                ) {
                    orderedDevices.forEachIndexed { idx, d ->
                        androidx.compose.runtime.key(d.id) {
                            LiquidGlassDeviceBubble(
                                device = d,
                                index = idx,
                                metrics = metrics,
                                isDark = isDark,
                                clockProvider = { clock },
                                reduced = reduced || still,
                                selecting = selecting,
                                selected = selecting && d.id in selectedIds,
                                isDragging = draggingId == d.id,
                                jiggleSignal = jiggleSignals[d.id] ?: 0,
                                bubbleBounds = bubbleBounds,
                                onTap = { onOrbTap(d) },
                                onOpenSheet = { app.sheet = Sheet.DeviceSheet(d.id) },
                                onDragStart = {
                                    draggingId = d.id
                                    triggerJiggle(d.id)
                                    NhakoHaptic.DragStart.perform(view)
                                },
                                onSwapWith = { targetId -> swapOrder(d.id, targetId) },
                                onDragEnd = {
                                    draggingId = null
                                    triggerJiggle(d.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassDeviceBubble(
    device: Device,
    index: Int,
    metrics: BubbleMetrics,
    isDark: Boolean,
    clockProvider: () -> Float,
    reduced: Boolean,
    selecting: Boolean,
    selected: Boolean,
    isDragging: Boolean,
    jiggleSignal: Int,
    bubbleBounds: MutableMap<String, Rect>,
    onTap: () -> Unit,
    onOpenSheet: () -> Unit,
    onDragStart: () -> Unit,
    onSwapWith: (String) -> Unit,
    onDragEnd: () -> Unit,
) {
    val c = Nhako.colors
    val usable = device.reachable || device.wakeable
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnOpenSheet by rememberUpdatedState(onOpenSheet)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnSwapWith by rememberUpdatedState(onSwapWith)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val status = if (!usable) t("home.orb.offline") else if (!device.reachable) t("home.orb.asleep") else t("devices.ready")
    val routeText = when {
        !usable -> t("home.orb.offline")
        !device.reachable -> t("home.orb.asleep")
        device.route == Route.Nearby -> t("transfer.route.nearby")
        else -> t("stage.circle")
    }
    val iconName = when (device.kind) {
        DeviceKind.Phone -> "device-mobile"
        DeviceKind.Tablet -> "device-tablet"
        DeviceKind.Desktop -> "desktop-tower"
        DeviceKind.Laptop -> "laptop"
    }
    val dotColor = when {
        device.reachable && device.route == Route.Nearby -> c.success
        device.reachable -> c.accent
        device.wakeable -> c.warning
        else -> c.textDisabled
    }

    // Tactile elastic droplet squash-and-stretch jiggle on tap / grab / swap
    val jiggleX = remember { Animatable(1f) }
    val jiggleY = remember { Animatable(1f) }
    LaunchedEffect(jiggleSignal) {
        if (jiggleSignal <= 0 || reduced) return@LaunchedEffect
        launch {
            jiggleX.snapTo(1.09f)
            jiggleX.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium))
        }
        launch {
            jiggleY.snapTo(0.92f)
            jiggleY.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium))
        }
    }

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var totalDragDist by remember { mutableFloatStateOf(0f) }
    var lastSwapMs by remember { mutableIntStateOf(0) }

    val glassFill = when {
        selected -> c.accent.copy(alpha = if (isDark) 0.22f else 0.14f)
        isDark -> Color.White.copy(alpha = 0.075f)
        else -> Color.White.copy(alpha = 0.84f)
    }
    val rimBrush = if (selected) {
        Brush.linearGradient(listOf(c.accent, c.accent))
    } else if (isDark) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f)))
    } else {
        Brush.linearGradient(listOf(Color.White, Color.Black.copy(alpha = 0.09f)))
    }
    val topSheen = Brush.radialGradient(
        colors = listOf(Color.White.copy(alpha = if (isDark) 0.16f else 0.72f), Color.Transparent),
    )

    Column(
        Modifier
            .width(metrics.itemWidth)
            .zIndex(if (isDragging) 20f else 0f)
            .onGloballyPositioned { coords ->
                if (!isDragging) {
                    bubbleBounds[device.id] = coords.boundsInRoot()
                }
            }
            .graphicsLayer {
                translationX = dragOffsetX
                translationY = dragOffsetY
                val dragScale = if (isDragging) 1.07f else 1f
                // Read clock inside graphicsLayer so Compose skips recomposition on every tick.
                val breatheX: Float
                val breatheY: Float
                if (reduced || !usable || isDragging) {
                    breatheX = 1f
                    breatheY = 1f
                } else {
                    val phase = clockProvider() * (0.85f + (index % 4) * 0.14f) + index * 1.35f
                    breatheX = 1f + 0.012f * sin(phase)
                    breatheY = 1f - 0.011f * sin(phase)
                }
                scaleX = breatheX * jiggleX.value * dragScale
                scaleY = breatheY * jiggleY.value * dragScale
            }
            .alpha(if (usable) 1f else 0.40f)
            .testTag("orb-${device.id}")
            .semantics {
                contentDescription = "${device.name}, $status"
                if (selecting) this.selected = selected
            }
            .pointerInput(device.id, usable, selecting) {
                detectTapGestures(
                    onTap = { if (usable) currentOnTap() },
                )
            }
            .pointerInput(device.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        totalDragDist = 0f
                        currentOnDragStart()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetX += dragAmount.x
                        dragOffsetY += dragAmount.y
                        totalDragDist += hypot(dragAmount.x, dragAmount.y)

                        val myRect = bubbleBounds[device.id] ?: return@detectDragGesturesAfterLongPress
                        val pointerX = myRect.center.x + dragOffsetX
                        val pointerY = myRect.center.y + dragOffsetY
                        val nowMs = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
                        if (abs(nowMs - lastSwapMs) < 190) return@detectDragGesturesAfterLongPress

                        val hitRadius = myRect.width * 0.56f
                        for ((otherId, rect) in bubbleBounds) {
                            if (otherId == device.id) continue
                            if (hypot(pointerX - rect.center.x, pointerY - rect.center.y) < hitRadius) {
                                lastSwapMs = nowMs
                                // Shift drag offset & update cached rects so continuous multi-swaps stay glued under the finger.
                                dragOffsetX -= (rect.center.x - myRect.center.x)
                                dragOffsetY -= (rect.center.y - myRect.center.y)
                                bubbleBounds[device.id] = rect
                                bubbleBounds[otherId] = myRect
                                currentOnSwapWith(otherId)
                                break
                            }
                        }
                    },
                    onDragEnd = {
                        val wasTapHold = totalDragDist < 24f
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        currentOnDragEnd()
                        if (wasTapHold) currentOnOpenSheet()
                    },
                    onDragCancel = {
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        currentOnDragEnd()
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.size(metrics.orb)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isDragging) 18.dp else if (isDark) 10.dp else 6.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.14f),
                    )
                    .clip(CircleShape)
                    .background(glassFill)
                    .background(topSheen)
                    .border(if (selected) 2.dp else 1.dp, rimBrush, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PhIcon(iconName, size = metrics.icon, tint = c.textPrimary)
            }

            // Crisp Apple checkmark badge (only when selected)
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(c.accent)
                        .border(2.dp, c.canvas, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    PhIcon("check", size = 11.dp, tint = c.onAccent, weight = IconWeight.Bold)
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                device.name,
                style = NhakoType.footnote.style(c.textPrimary).copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, letterSpacing = (-0.2).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                BasicText(
                    routeText,
                    style = NhakoType.caption.style(c.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
