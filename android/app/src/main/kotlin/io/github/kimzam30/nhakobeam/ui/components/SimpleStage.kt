package io.github.kimzam30.nhakobeam.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kimzam30.nhakobeam.R
import io.github.kimzam30.nhakobeam.design.NhakoHaptic
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.model.Device
import io.github.kimzam30.nhakobeam.model.DeviceKind
import io.github.kimzam30.nhakobeam.model.FileItem
import io.github.kimzam30.nhakobeam.state.ActivityItem
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.state.MAX_DEVICES
import io.github.kimzam30.nhakobeam.state.Screen
import io.github.kimzam30.nhakobeam.state.Sheet
import io.github.kimzam30.nhakobeam.state.ToastTone
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.formatBytes
import io.github.kimzam30.nhakobeam.ui.isLink
import io.github.kimzam30.nhakobeam.ui.textPreview
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style

private val BeamBlueTop = Color(0xFF429BFF)
private val BeamBlueBot = Color(0xFF1A6FE0)
private val NearbyTop = Color(0xFF22C997)
private val NearbyBot = Color(0xFF059669)
private val BeamGold = Color(0xFFFFD447)

/**
 * Approved Tab 1 Compact UI: two-zone Blip-grade layout.
 * Upper zone: "Send directly" + "Select" pill + horizontal 56dp device rail + "Use code" + ghost slots.
 * Lower zone: "Transfers" feed with inline multi-send pill, swipeable Temporary Staging tray + Lightbox,
 * active transfers, or bare floating Beam mascot empty state.
 */
@Composable
fun SimpleStage(
    app: AppState,
    transfers: List<ActivityItem>,
    selecting: Boolean,
    onSelectingChange: (Boolean) -> Unit,
    selectedIds: Set<String>,
    onSelectedIdsChange: (Set<String>) -> Unit,
    onPick: (String) -> Unit,
    onSendSelected: () -> Unit,
    onAddFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nhako.colors
    val view = LocalView.current
    var previewFile by remember { mutableStateOf<FileItem?>(null) }

    val live = app.radarDevices
    val order = app.prefs.bubbleOrder
    val orderedDevices = remember(live, order) {
        if (order.isEmpty()) live
        else {
            val byId = live.associateBy { it.id }
            val out = ArrayList<Device>(live.size)
            val seen = HashSet<String>(live.size)
            for (id in order) {
                val d = byId[id]
                if (d != null && seen.add(id)) out.add(d)
            }
            for (d in live) if (seen.add(d.id)) out.add(d)
            out
        }
    }

    val sendableCount = orderedDevices.count { it.reachable || it.wakeable }

    LaunchedEffect(orderedDevices) {
        if (selectedIds.isNotEmpty()) {
            val valid = selectedIds.filter { id ->
                val d = app.device(id)
                d != null && (d.reachable || d.wakeable)
            }.toSet()
            if (valid.size != selectedIds.size) onSelectedIdsChange(valid)
        }
        if (selecting && sendableCount < 2) {
            onSelectingChange(false)
            if (selectedIds.isNotEmpty()) onSelectedIdsChange(emptySet())
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        val isDark = Nhako.dark
        val railBg = if (isDark) c.canvas else c.surface
        val hPad = if (isWide) 24.dp else 18.dp
        val circleSize = if (isWide) 64.dp else 58.dp
        val itemWidth = if (isWide) 84.dp else 76.dp
        val railGap = if (isWide) 18.dp else 14.dp
        val totalSlots = ((maxWidth.value - hPad.value * 2) / (itemWidth.value + railGap.value)).toInt().coerceAtLeast(4)
        val ghostCount = (totalSlots - orderedDevices.size - 1).coerceAtLeast(if (isWide) 2 else 1)

        Column(Modifier.fillMaxSize()) {
            // UPPER ZONE: Pure OLED #000000 Device Rail (Blip proportions + locked-width Select button)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(railBg)
                    .padding(top = if (isWide) 10.dp else 6.dp, bottom = if (isWide) 20.dp else 16.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                        .padding(bottom = if (isWide) 14.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        "Send directly",
                        style = NhakoType.callout.style(c.accentText).copy(
                            fontSize = if (isWide) 15.5.sp else 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    if (sendableCount >= 2) {
                        Box(
                            Modifier
                                .width(74.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selecting) c.accent else c.accent.copy(alpha = 0.16f))
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    val next = !selecting
                                    onSelectingChange(next)
                                    if (!next) onSelectedIdsChange(emptySet())
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                if (selecting) "Done" else "Select",
                                style = NhakoType.caption.style(if (selecting) Color.White else c.accentText).copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = hPad),
                    horizontalArrangement = Arrangement.spacedBy(railGap),
                ) {
                    items(orderedDevices, key = { it.id }) { d ->
                        val isSelected = d.id in selectedIds
                        val canSend = d.reachable || d.wakeable
                        RailDeviceItem(
                            device = d,
                            selected = isSelected,
                            canSend = canSend,
                            circleSize = circleSize,
                            itemWidth = itemWidth,
                            onTap = {
                                if (!canSend) return@RailDeviceItem
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                if (selecting) {
                                    if (isSelected) {
                                        onSelectedIdsChange(selectedIds - d.id)
                                    } else if (selectedIds.size >= MAX_DEVICES) {
                                        app.toast(t("send.many.max", "count" to MAX_DEVICES), ToastTone.Warning)
                                    } else {
                                        onSelectedIdsChange(selectedIds + d.id)
                                    }
                                } else {
                                    onPick(d.id)
                                }
                            },
                            onLongPress = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                app.sheet = Sheet.DeviceSheet(d.id)
                            },
                        )
                    }

                    // "Use code" action circle
                    item(key = "use_code") {
                        Column(
                            Modifier
                                .width(itemWidth)
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    app.sheet = Sheet.ShowCode
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(circleSize + 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(circleSize)
                                        .clip(CircleShape)
                                        .background(c.surfaceSunken),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PhIcon("qr-code", size = if (isWide) 26.dp else 24.dp, tint = c.accent, weight = IconWeight.Bold)
                                }
                            }
                            BasicText(
                                "Use code",
                                style = NhakoType.caption.style(c.textPrimary).copy(
                                    fontSize = if (isWide) 13.sp else 12.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Subtle ghost slots filling the rail rhythm cleanly like Blip
                    items(ghostCount, key = { "ghost_$it" }) {
                        Box(
                            Modifier.size(circleSize + 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(circleSize)
                                    .clip(CircleShape)
                                    .background(c.fill.copy(alpha = 0.36f)),
                            )
                        }
                    }
                }
            }

            // Hairline separator blending OLED upper rail and feed seamlessly
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))

            // LOWER ZONE: Deep OLED Obsidian Feed (CLS = 0: multi-send floats as overlay, never shifts feed!)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(c.canvas),
            ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = hPad, end = hPad, top = if (isWide) 22.dp else 16.dp, bottom = 158.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Temporary Staging Tray with Swipeable File Preview Cards
                if (app.hasStaged) {
                    StagingPreviewTray(
                        app = app,
                        onPreview = { previewFile = it },
                        onRemove = { app.removeStaged(it.id) },
                        onClear = { app.clearStaged() },
                        onAdd = onAddFiles,
                    )
                }

                // Active Beams / Transfers Feed
                if (transfers.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            "ACTIVE BEAMS",
                            style = NhakoType.caption.style(c.textTertiary).copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            ),
                        )
                        BasicText(
                            t("history.title"),
                            modifier = Modifier.clickable { app.navigate(Screen.History) },
                            style = NhakoType.caption.style(c.accent).copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (item in transfers) {
                            androidx.compose.runtime.key(item.key) {
                                when (item) {
                                    is ActivityItem.One -> TransferCard(
                                        app = app,
                                        tr = item.transfer,
                                        onDetails = { app.sheet = Sheet.TransferDetails(item.transfer.id) },
                                    )
                                    is ActivityItem.Group -> GroupCard(app, item.id, item.transfers)
                                }
                            }
                        }
                    }
                } else if (!app.hasStaged) {
                    // Empty State: Blip-proportioned "Transfers" title + vertically balanced bare floating Beam Mascot
                    BasicText(
                        "Transfers",
                        style = NhakoType.callout.style(c.textSecondary).copy(
                            fontSize = if (isWide) 15.5.sp else 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Spacer(Modifier.height(if (isWide) 52.dp else 30.dp))
                    val floatY = if (Nhako.reducedMotion) 0f else {
                        val infinite = rememberInfiniteTransition(label = "mascotFloat")
                        infinite.animateFloat(
                            initialValue = 0f,
                            targetValue = -8f,
                            animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
                            label = "mascotY",
                        ).value
                    }
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(if (isWide) 168.dp else 182.dp)
                                .graphicsLayer { translationY = floatY }
                                .background(
                                    androidx.compose.ui.graphics.Brush.radialGradient(
                                        colors = listOf(
                                            Color(0x42FFD447),
                                            Color(0x18FFD447),
                                            Color.Transparent,
                                        ),
                                    ),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.beam_mascot),
                                contentDescription = "Beam",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(if (isWide) 92.dp else 102.dp)
                                    .height(if (isWide) 116.dp else 128.dp),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            "Ready to receive",
                            style = NhakoType.headline.style(c.textPrimary).copy(
                                fontSize = if (isWide) 18.sp else 16.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        BasicText(
                            "Tap a device above or drop files.",
                            style = NhakoType.footnote.style(c.textSecondary).copy(
                                fontSize = if (isWide) 13.5.sp else 12.5.sp,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }

            // Floating Multi-Send Overlay (CLS = 0: zero vertical layout shift on Transfers / Mascot!)
            androidx.compose.animation.AnimatedVisibility(
                visible = selecting && selectedIds.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 14.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surfaceRaised)
                        .padding(start = 18.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        "${selectedIds.size} selected",
                        style = NhakoType.callout.style(c.textPrimary).copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accent)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onSendSelected()
                            }
                            .padding(horizontal = 18.dp, vertical = 7.dp),
                    ) {
                        BasicText(
                            "Send",
                            style = NhakoType.caption.style(Color.White).copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
            }
            }
        }

        // Tap-to-Preview Lightbox Overlay
        val activePreview = previewFile
        if (activePreview != null) {
            StagingLightbox(
                file = activePreview,
                onClose = { previewFile = null },
            )
        }
    }
}

@Composable
private fun RailDeviceItem(
    device: Device,
    selected: Boolean,
    canSend: Boolean,
    circleSize: androidx.compose.ui.unit.Dp,
    itemWidth: androidx.compose.ui.unit.Dp,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val c = Nhako.colors
    val circleBrush = if (device.trusted) {
        Brush.linearGradient(listOf(BeamBlueTop, BeamBlueBot))
    } else {
        Brush.linearGradient(listOf(NearbyTop, NearbyBot))
    }
    val icon = when (device.kind) {
        DeviceKind.Phone -> "device-mobile"
        DeviceKind.Tablet -> "device-tablet"
        DeviceKind.Desktop -> "desktop-tower"
        DeviceKind.Laptop -> "laptop"
    }
    val tagText = if (device.trusted) t("stage.circle") else t("transfer.route.nearby")
    val tagColor = if (device.trusted) c.accent else c.textSecondary
    val isWideCircle = circleSize >= 62.dp

    Column(
        Modifier
            .width(itemWidth)
            .alpha(if (canSend) 1f else 0.45f)
            .testTag("rail-device-${device.id}")
            .semantics(mergeDescendants = true) {
                contentDescription = "${device.name}, $tagText"
                this.selected = selected
            }
            .pointerInput(device.id, canSend, selected) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(circleSize + 6.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(circleSize)
                    .then(
                        if (selected) Modifier.border(2.5.dp, BeamGold, CircleShape).padding(3.dp)
                        else Modifier,
                    )
                    .clip(CircleShape)
                    .background(circleBrush),
                contentAlignment = Alignment.Center,
            ) {
                PhIcon(icon, size = if (isWideCircle) 27.dp else 24.dp, tint = Color.White, weight = IconWeight.Bold)
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(BeamGold)
                        .border(2.dp, c.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    PhIcon("check", size = 12.dp, tint = Color(0xFF151209), weight = IconWeight.Bold)
                }
            }
        }
        BasicText(
            device.name,
            style = NhakoType.caption.style(c.textPrimary).copy(
                fontSize = if (isWideCircle) 13.sp else 12.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            tagText,
            style = NhakoType.caption.style(tagColor).copy(
                fontSize = if (isWideCircle) 11.sp else 10.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StagingPreviewTray(
    app: AppState,
    onPreview: (FileItem) -> Unit,
    onRemove: (FileItem) -> Unit,
    onClear: () -> Unit,
    onAdd: () -> Unit,
) {
    val c = Nhako.colors
    val stagedFiles = app.staged
    val stagedText = app.stagedText
    val totalSize = formatBytes(stagedFiles.sumOf { it.size })
    val countLabel = if (stagedText != null) {
        t(if (isLink(stagedText)) "staged.link" else "staged.text")
    } else {
        "${stagedFiles.size} ${if (stagedFiles.size == 1) "item" else "items"} · $totalSize"
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.splash_bolt),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                BasicText(
                    "Ready to send",
                    style = NhakoType.callout.style(c.textPrimary).copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BeamGold.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    BasicText(
                        countLabel,
                        style = NhakoType.caption.style(BeamGold).copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
            BasicText(
                t("send.clear"),
                modifier = Modifier.clickable { onClear() },
                style = NhakoType.caption.style(c.accent).copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }

        if (stagedText != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surfaceSunken)
                    .padding(12.dp),
            ) {
                BasicText(
                    textPreview(stagedText),
                    style = NhakoType.callout.style(c.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(stagedFiles, key = { it.id }) { file ->
                    StagedFileCard(
                        file = file,
                        onTap = { onPreview(file) },
                        onRemove = { onRemove(file) },
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                if (stagedText != null) "Tap a device above to send" else "Swipe tray · Tap any file to preview",
                style = NhakoType.caption.style(c.textSecondary).copy(fontSize = 11.5.sp),
            )
            if (stagedText == null) {
                BasicText(
                    "+ Add",
                    modifier = Modifier.clickable { onAdd() },
                    style = NhakoType.caption.style(c.accent).copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun StagedFileCard(
    file: FileItem,
    onTap: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = Nhako.colors
    val thumbBitmap = remember(file.thumb) { decodeThumbBitmap(file.thumb) }
    val ext = remember(file.name, file.mime) { fileKindBadge(file) }
    val isVideo = file.mime.startsWith("video/")

    Column(
        Modifier
            .width(112.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(c.surfaceSunken)
            .clickable { onTap() },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .background(Color(0xFF162238)),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbBitmap != null) {
                Image(
                    bitmap = thumbBitmap,
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isVideo) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xBF0A0C12)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PhIcon("play", size = 14.dp, tint = Color.White, weight = IconWeight.Fill)
                    }
                }
            } else {
                PhIcon(fileKindIcon(file), size = 28.dp, tint = c.accent, weight = IconWeight.Duotone)
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 5.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xBF0A0C12))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                BasicText(
                    ext,
                    style = NhakoType.caption.style(Color.White).copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(0xB80A0C12))
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center,
            ) {
                PhIcon("x", size = 11.dp, tint = Color.White, weight = IconWeight.Bold)
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            BasicText(
                file.name,
                style = NhakoType.caption.style(c.textPrimary).copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                formatBytes(file.size),
                style = NhakoType.caption.style(c.textSecondary).copy(fontSize = 10.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StagingLightbox(file: FileItem, onClose: () -> Unit) {
    val c = Nhako.colors
    val thumbBitmap = remember(file.thumb) { decodeThumbBitmap(file.thumb) }
    val ext = remember(file.name, file.mime) { fileKindBadge(file) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xE807090F))
            .clickable { onClose() }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                file.name,
                modifier = Modifier.weight(1f),
                style = NhakoType.headline.style(Color.White).copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x24FFFFFF))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                PhIcon("x", size = 16.dp, tint = Color.White, weight = IconWeight.Bold)
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x0DFFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbBitmap != null) {
                Image(
                    bitmap = thumbBitmap,
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PhIcon(fileKindIcon(file), size = 56.dp, tint = c.accent, weight = IconWeight.Duotone)
                    BasicText(ext, style = NhakoType.title2.style(Color.White))
                }
            }
        }
        BasicText(
            "$ext · ${formatBytes(file.size)}",
            modifier = Modifier.fillMaxWidth(),
            style = NhakoType.footnote.style(Color(0xB8FFFFFF)).copy(textAlign = TextAlign.Center),
        )
    }
}

private fun decodeThumbBitmap(dataUrl: String?): ImageBitmap? {
    if (dataUrl.isNullOrBlank()) return null
    val comma = dataUrl.indexOf(',')
    val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
    return runCatching {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun fileKindBadge(file: FileItem): String {
    val dot = file.name.lastIndexOf('.')
    if (dot in 1 until file.name.length - 1) {
        return file.name.substring(dot + 1).uppercase().take(4)
    }
    return when {
        file.mime.startsWith("image/") -> "IMG"
        file.mime.startsWith("video/") -> "VID"
        file.mime.startsWith("audio/") -> "AUD"
        file.mime == "application/pdf" -> "PDF"
        else -> "FILE"
    }
}

private fun fileKindIcon(file: FileItem): String = when {
    file.mime.startsWith("image/") -> "image"
    file.mime.startsWith("video/") -> "video-camera"
    file.mime.startsWith("audio/") -> "music-note"
    file.mime == "application/pdf" -> "file-pdf"
    file.mime.contains("zip") || file.mime.contains("archive") -> "file-zip"
    else -> "file"
}
