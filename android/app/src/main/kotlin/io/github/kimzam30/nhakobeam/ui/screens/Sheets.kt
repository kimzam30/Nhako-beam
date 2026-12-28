// Every bottom sheet: choose a device, show a code, enter a code, scan, paired, transfer files,
// remove a trusted device. The Compose twin of desktop/src/components/Sheets.svelte.
package io.github.kimzam30.nhakobeam.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kimzam30.nhakobeam.design.NhakoHaptic
import io.github.kimzam30.nhakobeam.design.NhakoMotion
import io.github.kimzam30.nhakobeam.design.NhakoRadius
import io.github.kimzam30.nhakobeam.design.NhakoSound
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.engine.EngineException
import io.github.kimzam30.nhakobeam.model.Device
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.state.Sheet
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.components.Bolt
import io.github.kimzam30.nhakobeam.ui.components.ButtonSize
import io.github.kimzam30.nhakobeam.ui.components.ButtonVariant
import io.github.kimzam30.nhakobeam.ui.components.CodeDisplay
import io.github.kimzam30.nhakobeam.ui.components.CodeInput
import io.github.kimzam30.nhakobeam.ui.components.CodeInputState
import io.github.kimzam30.nhakobeam.ui.components.DeviceOrb
import io.github.kimzam30.nhakobeam.ui.components.FILES_PAGE
import io.github.kimzam30.nhakobeam.ui.components.FileStack
import io.github.kimzam30.nhakobeam.ui.components.MoreFiles
import io.github.kimzam30.nhakobeam.ui.components.NButton
import io.github.kimzam30.nhakobeam.ui.components.NSegmented
import io.github.kimzam30.nhakobeam.ui.components.SegmentOption
import io.github.kimzam30.nhakobeam.ui.components.loopFloat
import io.github.kimzam30.nhakobeam.ui.components.NSheet
import io.github.kimzam30.nhakobeam.ui.components.NTextArea
import io.github.kimzam30.nhakobeam.ui.components.NToggle
import io.github.kimzam30.nhakobeam.ui.components.QrScanner
import io.github.kimzam30.nhakobeam.ui.components.RouteBadge
import io.github.kimzam30.nhakobeam.ui.components.Spinner
import io.github.kimzam30.nhakobeam.ui.components.kindIcon
import io.github.kimzam30.nhakobeam.ui.components.pressScale
import io.github.kimzam30.nhakobeam.ui.components.sparks
import io.github.kimzam30.nhakobeam.ui.formatBytes
import io.github.kimzam30.nhakobeam.ui.isLink
import io.github.kimzam30.nhakobeam.ui.middleTruncate
import io.github.kimzam30.nhakobeam.ui.percent
import io.github.kimzam30.nhakobeam.ui.summarizeFiles
import io.github.kimzam30.nhakobeam.ui.textPreview
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style
import io.github.kimzam30.nhakobeam.ui.withTap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hosts whichever sheet is open. The last one stays on screen while it slides away, so closing is
 * animated too.
 */
@Composable
fun SheetHost(app: AppState) {
    var shown by remember { mutableStateOf<Sheet?>(null) }
    val current = app.sheet
    if (current != null) shown = current
    val sheet = shown ?: return
    val visible = current != null

    fun close() {
        if (app.code != null && (app.sheet == Sheet.ShowCode || app.sheet == Sheet.Scan || app.sheet == Sheet.EnterCode)) {
            app.engine.cancelCode()
        }
        app.sheet = null
    }
    BackHandler(enabled = visible) { close() }

    when (sheet) {
        Sheet.Send -> NSheet(visible, t("send.choose.title"), ::close) { SendContent(app) }
        Sheet.Devices -> NSheet(visible, t("home.devices"), ::close) { DevicesContent(app) }
        Sheet.ShowCode, Sheet.Scan, Sheet.EnterCode -> PairCodeSheet(app, sheet, visible, ::close)
        is Sheet.Paired -> PairedSheet(app, sheet, visible)
        is Sheet.TransferDetails -> NSheet(visible, t("transfer.files"), ::close) { DetailsContent(app, sheet.id) }
        is Sheet.ConfirmRemove -> {
            val d = app.device(sheet.deviceId)
            NSheet(visible, t("settings.trusted.remove"), ::close, footer = {
                Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                    NButton(t("common.cancel"), ::close, Modifier.weight(1f), variant = ButtonVariant.Secondary, full = true)
                    NButton(t("settings.trusted.remove"), {
                        app.revokeDevice(sheet.deviceId)
                        app.sheet = null
                    }, Modifier.weight(1f), variant = ButtonVariant.Danger, full = true)
                }
            }) {
                BasicText(t("settings.trusted.remove.confirm", "device" to (d?.name ?: "this device")), style = NhakoType.body.style(Nhako.colors.textSecondary))
            }
        }
        is Sheet.HistoryItem -> {
            val e = app.historyEntry(sheet.id)
            if (e == null) {
                LaunchedEffect(Unit) { app.sheet = null }
                return
            }
            val canOpen = e.direction == io.github.kimzam30.nhakobeam.model.TransferDirection.Receive && e.status == io.github.kimzam30.nhakobeam.model.TransferStatus.Done
            NSheet(visible, summarizeFiles(e.files), ::close, footer = if (!canOpen) null else ({
                Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                    NButton(t("transfer.done.share"), { app.openPast(e, share = true) }, Modifier.weight(1f), variant = ButtonVariant.Secondary, full = true, icon = "share-network")
                    NButton(t("transfer.done.open"), { app.openPast(e) }, Modifier.weight(1f), full = true, icon = "arrow-square-out")
                }
            })) { HistoryDetails(e) }
        }
        is Sheet.ConfirmOpen -> NSheet(visible, t("open.risky.title", "file" to middleTruncate(sheet.fileName, 28)), ::close, footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                NButton(t("common.cancel"), ::close, Modifier.weight(1f), variant = ButtonVariant.Secondary, full = true)
                NButton(t("open.risky.confirm"), {
                    if (sheet.past) {
                        val entry = app.historyEntry(sheet.id)
                        if (entry != null) app.openPast(entry, confirmed = true)
                        else app.openReceivedById(sheet.id, share = false, confirmed = true)
                    } else {
                        val tr = app.transfers.find { it.id == sheet.id }
                        if (tr != null) app.openReceived(tr, confirmed = true)
                        else app.openReceivedById(sheet.id, share = false, confirmed = true)
                    }
                    app.sheet = null
                }, Modifier.weight(1f), variant = ButtonVariant.Danger, full = true)
            }
        }) { RiskyOpen(sheet) }
        is Sheet.Compose -> ComposeSheet(app, sheet, visible, ::close)
        is Sheet.DeviceSheet -> {
            val d = app.device(sheet.deviceId)
            if (d == null) {
                LaunchedEffect(Unit) { app.sheet = null }
                return
            }
            NSheet(visible, d.name, ::close) { DeviceContent(app, d) }
        }
        is Sheet.TrustWait -> {
            val name = app.deviceName(sheet.deviceId)
            NSheet(visible, t("trust.wait.title", "device" to name), { app.cancelTrust(sheet.deviceId) }, footer = {
                NButton(t("common.cancel"), { app.cancelTrust(sheet.deviceId) }, variant = ButtonVariant.Secondary, full = true)
            }) {
                TrustPair(app, sheet.deviceId, live = sheet.check != null, waiting = true)
                if (sheet.check != null) CheckChip(sheet, t("trust.wait.body", "device" to name), sheet.check)
                else BasicText(t("trust.wait.reaching", "device" to name), Modifier.fillMaxWidth(), style = NhakoType.body.style(Nhako.colors.textSecondary).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
            }
        }
        is Sheet.TrustAsk -> {
            val name = app.deviceName(sheet.deviceId)
            // A reinstalled device: replace its old entry (the default) or keep both.
            var replaceOld by remember(sheet.deviceId) { mutableStateOf(true) }
            val replace = sheet.replaces != null && replaceOld
            NSheet(visible, t("trust.ask.title", "device" to name), { app.answerTrust(sheet.deviceId, false) }, footer = {
                Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                    NButton(t("trust.ask.no"), { app.answerTrust(sheet.deviceId, false) }, Modifier.weight(1f), variant = ButtonVariant.Secondary, full = true)
                    NButton(t("trust.ask.yes"), { app.answerTrust(sheet.deviceId, true, replace) }, Modifier.weight(1f), full = true, icon = "handshake")
                }
            }) {
                TrustPair(app, sheet.deviceId, live = true, waiting = false)
                BasicText(t("trust.ask.body", "device" to name), style = NhakoType.body.style(Nhako.colors.textSecondary))
                CheckChip(sheet, t("trust.ask.check"), sheet.check)
                sheet.replaces?.let { old -> TwinChoice(app.deviceName(old), replaceOld) { replaceOld = it } }
            }
        }
        is Sheet.TextSheet -> {
            val live = app.transfers.find { it.id == sheet.id }
            val past = app.historyEntry(sheet.id)
            val text = live?.text ?: past?.text
            if (text == null) {
                LaunchedEffect(Unit) { app.sheet = null }
                return
            }
            val sent = (live?.direction ?: past?.direction) == io.github.kimzam30.nhakobeam.model.TransferDirection.Send
            val device = live?.let { app.deviceName(it.deviceId) } ?: past?.deviceName.orEmpty()
            val link = isLink(text)
            val key = if (sent) (if (link) "text.link.to" else "text.to") else if (link) "text.link.from" else "text.from"
            NSheet(visible, t(key, "device" to device), ::close, footer = {
                Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                    NButton(t("text.copy"), { app.copyText(text) }, Modifier.weight(1f), variant = if (link) ButtonVariant.Secondary else ButtonVariant.Primary, full = true, icon = "copy")
                    if (link) NButton(t("text.open"), { app.openLink(text) }, Modifier.weight(1f), full = true, icon = "arrow-square-out")
                }
            }) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    BasicText(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md)).background(Nhako.colors.surfaceSunken).padding(NhakoSpace.s4), style = NhakoType.body.style(Nhako.colors.textPrimary))
                }
            }
        }
        Sheet.Link -> {
            val share = app.linkShare
            if (share == null) {
                LaunchedEffect(Unit) { app.sheet = null }
                return
            }
            NSheet(visible, t("link.title"), ::close, footer = {
                NButton(t("link.stop"), { app.stopLink() }, variant = ButtonVariant.Secondary, full = true, icon = "x-circle")
            }) { LinkContent(app, share) }
        }
        Sheet.ConfirmClearHistory -> NSheet(visible, t("history.clear"), ::close, footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                NButton(t("common.cancel"), ::close, Modifier.weight(1f), variant = ButtonVariant.Secondary, full = true)
                NButton(t("history.clear"), { app.clearHistory() }, Modifier.weight(1f), variant = ButtonVariant.Danger, full = true)
            }
        }) {
            BasicText(t("history.clear.confirm"), style = NhakoType.body.style(Nhako.colors.textSecondary))
        }
    }
}

@Composable
private fun SendContent(app: AppState) {
    val c = Nhako.colors
    val (trusted, nearby) = io.github.kimzam30.nhakobeam.state.sendGroups(app.devices)
    val text = app.stagedText
    if (text != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileStack(emptyList(), 40.dp, text = text)
            Spacer(Modifier.width(NhakoSpace.s4))
            BasicText(textPreview(text), style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else if (app.staged.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileStack(app.staged, 40.dp)
            Spacer(Modifier.width(NhakoSpace.s4))
            BasicText("${app.stagedSummary} · ${formatBytes(app.staged.sumOf { it.size })}", style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // The same previews the other device will see.
        io.github.kimzam30.nhakobeam.ui.components.Previews(app.staged, size = 52.dp, list = false)
    }
    // Send to several: tick devices (or long-press one), then one button sends to all. With none
    // ticked a tap sends right away.
    var picked by remember { mutableStateOf(listOf<String>()) }
    val liveIds = remember(trusted, nearby) { (trusted + nearby).map { it.id }.toSet() }
    val activePicked = picked.filter { it in liveIds }
    fun pick(id: String) {
        picked = when {
            id in activePicked -> activePicked - id
            activePicked.size < io.github.kimzam30.nhakobeam.state.MAX_DEVICES -> activePicked + id
            else -> activePicked.also { app.toast(t("send.many.max", "count" to io.github.kimzam30.nhakobeam.state.MAX_DEVICES)) }
        }
    }
    var i = 0
    for ((label, list) in listOf(t("send.choose.trusted") to trusted, t("send.choose.nearby") to nearby)) {
        if (list.isEmpty()) continue
        BasicText(label, style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight(600)))
        Column {
            for (d in list) androidx.compose.runtime.key(d.id) {
                DeviceRow(app, d, i++, picked = d.id in activePicked, picking = activePicked.isNotEmpty(), onPick = { pick(d.id) })
            }
        }
    }
    val label = when (activePicked.size) {
        0 -> t("send.many.none")
        1 -> t("send.many.one", "device" to app.deviceName(activePicked[0]))
        else -> t("send.many.go", "count" to activePicked.size)
    }
    NButton(label, { app.sendToMany(activePicked) }, enabled = activePicked.isNotEmpty(), full = true)
    NButton(t("send.choose.useCode"), { app.sheet = Sheet.ShowCode }, variant = ButtonVariant.Plain, icon = "qr-code", full = true)
    // For a device without the app: a web page on the same Wi-Fi (Share via link).
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md))
            .clickable(enabled = app.onLan, role = Role.Button, onClick = withTap { app.shareLink() })
            .alpha(if (app.onLan) 1f else 0.5f).padding(vertical = NhakoSpace.s2)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) { PhIcon("link-simple", size = 22.dp, tint = c.accentText) }
        Spacer(Modifier.width(NhakoSpace.s3))
        Column(Modifier.weight(1f)) {
            BasicText(t("send.choose.link"), style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)))
            BasicText(t(if (app.onLan) "send.choose.link.hint" else "send.choose.link.offLan"), style = NhakoType.footnote.style(c.textSecondary))
        }
        PhIcon("caret-right", size = 16.dp, tint = c.textTertiary, weight = IconWeight.Bold)
    }
}

/** The link being shared: its QR and address, what's shared and for how long, who opened it. */
@Composable
private fun LinkContent(app: AppState, share: io.github.kimzam30.nhakobeam.model.LinkShare) {
    val c = Nhako.colors
    val matrix = remember(share.url) { io.github.kimzam30.nhakobeam.ui.components.qrMatrix(share.url) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(share.id) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val left = share.expiresAt - now
    BasicText(t("link.how"), style = NhakoType.footnote.style(c.textSecondary))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.clip(RoundedCornerShape(22.dp)).background(androidx.compose.ui.graphics.Color.White).padding(14.dp)
                .semantics { contentDescription = t("link.qr") },
        ) { io.github.kimzam30.nhakobeam.ui.components.QrDots(matrix, c.accent) }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md)).background(c.surfaceSunken).padding(start = NhakoSpace.s3, end = NhakoSpace.s2, top = NhakoSpace.s2, bottom = NhakoSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(share.url, Modifier.weight(1f), style = NhakoType.footnote.style(c.textPrimary).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
        Spacer(Modifier.width(NhakoSpace.s2))
        NButton(t("link.copy"), { app.copyText(share.url) }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, icon = "copy")
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FileStack(share.files, 32.dp, text = if (share.files.isEmpty()) share.text else null)
        Spacer(Modifier.width(NhakoSpace.s3))
        val what = if (share.files.isEmpty()) textPreview(share.text.orEmpty()) else "${summarizeFiles(share.files)} · ${formatBytes(share.totalBytes)}"
        BasicText(what, Modifier.weight(1f), style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        PhIcon("timer", size = 16.dp, tint = c.textSecondary, weight = IconWeight.Bold)
        Spacer(Modifier.width(NhakoSpace.s1))
        BasicText(
            if (left <= 0) t("link.endsAfter") else t("link.endsIn", "time" to io.github.kimzam30.nhakobeam.ui.components.formatRemaining(left)),
            style = NhakoType.footnote.style(c.textSecondary),
        )
    }
    BasicText(t("link.visitors"), style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight(600)))
    if (share.visitors.isEmpty()) BasicText(t("link.visitors.none"), style = NhakoType.footnote.style(c.textSecondary))
    for ((i, v) in share.visitors.withIndex()) VisitorRow(app, v, i)
    Row(verticalAlignment = Alignment.Top) {
        PhIcon("lock-simple", Modifier.padding(top = 2.dp), size = 16.dp, tint = c.textSecondary, weight = IconWeight.Bold)
        Spacer(Modifier.width(NhakoSpace.s2))
        BasicText(t("link.plain"), style = NhakoType.footnote.style(c.textSecondary))
    }
}

/** What a browser at a shared link is doing (desktop: `visitorStatus` in Sheets.svelte). */
internal fun visitorStatus(v: io.github.kimzam30.nhakobeam.model.LinkVisitor): String = when {
    v.state == io.github.kimzam30.nhakobeam.model.VisitorState.Asking -> t("link.visitor.asking")
    v.state == io.github.kimzam30.nhakobeam.model.VisitorState.Denied -> t("link.visitor.denied")
    v.activeTotal > 0 -> t("link.visitor.downloading", "percent" to "${percent(v.activeBytes, v.activeTotal)}%")
    v.downloads > 1 -> t("link.visitor.doneMany", "n" to v.downloads)
    v.downloads == 1 -> t("link.visitor.done")
    else -> t("link.visitor.waiting")
}

@Composable
private fun VisitorRow(app: AppState, v: io.github.kimzam30.nhakobeam.model.LinkVisitor, order: Int) {
    val c = Nhako.colors
    val asking = v.state == io.github.kimzam30.nhakobeam.model.VisitorState.Asking
    val enter = remember(v.id) { Animatable(0f) }
    LaunchedEffect(v.id) {
        delay((order.coerceAtMost(5) * NhakoMotion.staggerStepMs).toLong())
        enter.animateTo(1f, NhakoMotion.bouncy.spec())
    }
    val tint by androidx.compose.animation.animateColorAsState(if (asking) c.accentSubtle else androidx.compose.ui.graphics.Color.Transparent, label = "visitor")
    Column(
        Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - enter.value) * 10.dp.toPx(); alpha = enter.value.coerceIn(0f, 1f) }
            .clip(RoundedCornerShape(NhakoRadius.md)).background(tint)
            .alpha(if (v.state == io.github.kimzam30.nhakobeam.model.VisitorState.Denied) 0.55f else 1f).padding(NhakoSpace.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val phone = Regex("Android|iPhone|iPad").containsMatchIn(v.label)
            Box(Modifier.size(40.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) { PhIcon(if (phone) "device-mobile" else "laptop", size = 22.dp, tint = c.accentText) }
            Spacer(Modifier.width(NhakoSpace.s3))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                BasicText(v.label, style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText("${v.address} · ${visitorStatus(v)}", style = NhakoType.footnote.style(c.textSecondary))
            }
            if (v.state == io.github.kimzam30.nhakobeam.model.VisitorState.Allowed && v.downloads > 0 && v.activeTotal == 0L) {
                PhIcon("check-circle", size = 22.dp, tint = c.success, weight = IconWeight.Fill)
            }
        }
        if (v.activeTotal > 0) {
            val p by animateFloatAsState((v.activeBytes.toFloat() / v.activeTotal).coerceIn(0f, 1f), tween(250), label = "visitorBar")
            Box(Modifier.padding(start = 52.dp, top = NhakoSpace.s1).fillMaxWidth().height(4.dp).clip(CircleShape).background(c.fill)) {
                Box(Modifier.fillMaxWidth(p).height(4.dp).background(c.accent))
            }
        }
        if (asking) {
            Row(Modifier.fillMaxWidth().padding(top = NhakoSpace.s2), horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s2, Alignment.End)) {
                NButton(t("link.visitor.deny"), { app.answerVisitor(v.id, false) }, variant = ButtonVariant.Plain, size = ButtonSize.Sm)
                NButton(t("link.visitor.allow"), { app.answerVisitor(v.id, true) }, size = ButtonSize.Sm, icon = "check")
            }
        }
    }
}

@Composable
private fun DeviceRow(app: AppState, d: Device, order: Int, picked: Boolean = false, picking: Boolean = false, onPick: () -> Unit = {}) {
    val c = Nhako.colors
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((order.coerceAtMost(5) * NhakoMotion.staggerStepMs).toLong())
        enter.animateTo(1f, NhakoMotion.smooth.spec())
    }
    val pickBg by androidx.compose.animation.animateColorAsState(if (picked) c.accentSubtle else Color.Transparent, tween(NhakoMotion.Duration.fast), label = "pickRow")
    Row(
        Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - enter.value) * 8.dp.toPx(); alpha = enter.value.coerceIn(0f, 1f) }
            .clip(RoundedCornerShape(NhakoRadius.md)).background(pickBg)
            .combinedClickable(
                enabled = d.reachable || d.wakeable, role = Role.Button,
                onLongClick = onPick, onLongClickLabel = t("send.many.pick", "device" to d.name),
                onClick = withTap { if (picking) onPick() else app.sendTo(d.id) },
            )
            .alpha(if (d.reachable || d.wakeable) 1f else 0.5f).padding(vertical = NhakoSpace.s2).padding(start = NhakoSpace.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceOrb(d, 40.dp, showName = false)
        Spacer(Modifier.width(NhakoSpace.s3))
        val state: @Composable () -> Unit = {
            d.route?.let { RouteBadge(it) } ?: BasicText(
                t(if (d.wakeable) "home.orb.asleep" else "home.orb.offline"),
                style = NhakoType.footnote.style(if (d.wakeable) c.textSecondary else c.textTertiary),
            )
        }
        // With the system font large, the badge goes under the name so the name has the width.
        if (io.github.kimzam30.nhakobeam.ui.components.largeText()) {
            Column(Modifier.weight(1f)) {
                BasicText(d.name, style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 2, overflow = TextOverflow.Ellipsis)
                state()
            }
        } else {
            BasicText(d.name, Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            state()
        }
        if (io.github.kimzam30.nhakobeam.state.canTrust(d)) {
            Spacer(Modifier.width(NhakoSpace.s2))
            NButton(t("send.choose.trust"), { app.askTrust(d.id) }, variant = ButtonVariant.Plain, size = ButtonSize.Sm, icon = "handshake")
        }
        PickDot(picked, enabled = d.reachable || d.wakeable, label = t(if (picked) "send.many.unpick" else "send.many.pick", "device" to d.name), onPick = onPick)
    }
}

/** The tick for picking a device to send to with others: a ring, filled when picked. 48 dp to touch. */
@Composable
private fun PickDot(on: Boolean, enabled: Boolean, label: String, onPick: () -> Unit) {
    val c = Nhako.colors
    val reduced = Nhako.reducedMotion
    val fill by androidx.compose.animation.animateColorAsState(if (on) c.accent else Color.Transparent, tween(NhakoMotion.Duration.fast), label = "pickFill")
    val scale by androidx.compose.animation.core.animateFloatAsState(if (on && !reduced) 1.08f else 1f, NhakoMotion.bouncy.spec(), label = "pickScale")
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .toggleable(on, enabled = enabled, role = Role.Checkbox, onValueChange = { onPick() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(fill)
                .border(2.dp, if (on) Color.Transparent else c.textTertiary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (on) PhIcon("check", size = 13.dp, tint = c.onAccent, weight = IconWeight.Bold)
        }
    }
}

/** Type or paste text, then pick a device (or send it straight to the one it was opened for). */
@Composable
private fun ComposeSheet(app: AppState, sheet: Sheet.Compose, visible: Boolean, close: () -> Unit) {
    val c = Nhako.colors
    var draft by remember(sheet) { mutableStateOf(sheet.text ?: app.stagedText.orEmpty()) }
    val over = (draft.toByteArray().size - io.github.kimzam30.nhakobeam.model.TEXT_MAX).coerceAtLeast(0)
    val to = sheet.deviceId?.let { app.device(it) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(sheet) { runCatching { focus.requestFocus() } }
    fun done() {
        if (draft.isBlank() || over > 0) return
        if (to != null) app.sendTextTo(to.id, draft) else if (app.stageText(draft)) app.sheet = Sheet.Send
    }
    NSheet(visible, to?.let { t("compose.sendTo", "device" to it.name) } ?: t("compose.title"), close, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
            NButton(t("compose.paste"), {
                val clip = app.platform.readClipboard()
                if (clip.isEmpty()) app.toast(t("send.clipboard.empty"), io.github.kimzam30.nhakobeam.state.ToastTone.Warning)
                else draft = if (draft.isBlank()) clip else draft.trimEnd('\n') + "\n" + clip
            }, variant = ButtonVariant.Secondary, icon = "clipboard-text")
            NButton(to?.let { t("compose.sendTo", "device" to it.name) } ?: t("compose.next"), ::done, Modifier.weight(1f), full = true, enabled = draft.isNotBlank() && over == 0, icon = "paper-plane-tilt", iconWeight = IconWeight.Fill)
        }
    }) {
        NTextArea(draft, { draft = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = t("compose.placeholder"), error = over > 0)
        if (over > 0) Row(verticalAlignment = Alignment.Top) {
            PhIcon("warning-circle", size = 16.dp, tint = c.danger, weight = IconWeight.Bold)
            Spacer(Modifier.width(NhakoSpace.s2))
            BasicText(t("compose.tooLong", "over" to formatBytes(over.toLong())), style = NhakoType.footnote.style(c.danger))
        }
    }
}

/** A device's own sheet: what it is, send something, and trust it when it's nearby and not yours. */
@Composable
private fun DeviceContent(app: AppState, d: Device) {
    val c = Nhako.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        DeviceOrb(d, 64.dp, showName = false)
        Spacer(Modifier.width(NhakoSpace.s4))
        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
            BasicText(t(if (d.trusted) "device.yours" else "device.notYours"), style = NhakoType.footnote.style(c.textSecondary))
            Row(verticalAlignment = Alignment.CenterVertically) {
                d.route?.let { RouteBadge(it) }
                Spacer(Modifier.width(NhakoSpace.s3))
                PhIcon("fingerprint-simple", size = 16.dp, tint = c.textSecondary)
                Spacer(Modifier.width(NhakoSpace.s1))
                BasicText(d.fingerprint, style = NhakoType.footnote.style(c.textSecondary).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            }
        }
    }
    val can = d.reachable || d.wakeable
    listOf(Triple("files", "files", t("device.send.files")), Triple("folder", "folder-simple", t("device.send.folder")), Triple("text", "text-aa", t("device.send.text"))).forEachIndexed { i, (kind, icon, label) ->
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            delay((i * NhakoMotion.staggerStepMs).toLong())
            enter.animateTo(1f, NhakoMotion.smooth.spec())
        }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - enter.value) * 8.dp.toPx(); alpha = enter.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(NhakoRadius.md)).clickable(enabled = can, role = Role.Button, onClick = withTap {
                    when (kind) {
                        "text" -> app.sheet = Sheet.Compose(deviceId = d.id)
                        "folder" -> {
                            app.sheet = null
                            app.pickTarget = d.id
                            app.platform.pickFolder()
                        }
                        else -> {
                            app.sheet = null
                            if (app.hasStaged) app.sendTo(d.id) else {
                                app.pickTarget = d.id
                                app.platform.pickFiles()
                            }
                        }
                    }
                }).alpha(if (can) 1f else 0.5f).padding(vertical = NhakoSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) { PhIcon(icon, size = 22.dp, tint = c.accentText) }
            Spacer(Modifier.width(NhakoSpace.s3))
            BasicText(label, Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)))
            PhIcon("caret-right", size = 16.dp, tint = c.textTertiary, weight = IconWeight.Bold)
        }
    }
    if (io.github.kimzam30.nhakobeam.state.canTrust(d)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md)).background(c.surfaceSunken).padding(NhakoSpace.s4),
            verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3),
        ) {
            BasicText(t("device.trust.hint"), style = NhakoType.footnote.style(c.textSecondary))
            NButton(t("device.trust"), { app.askTrust(d.id) }, full = true, icon = "handshake")
        }
    }
}

/** You and the other device, with a line between that charges while the ask is out. */
@Composable
private fun TrustPair(app: AppState, deviceId: String, live: Boolean, waiting: Boolean) {
    val c = Nhako.colors
    val reduced = Nhako.reducedMotion
    val p by loopFloat(live && !reduced, 0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = NhakoMotion.Easing.standard)), "charge")
    Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        DeviceOrb(null, 64.dp, self = true, selfName = app.selfName, showName = false)
        Box(
            Modifier.padding(horizontal = NhakoSpace.s2).size(72.dp, 2.dp).clip(CircleShape).background(c.beamTrack).drawWithContent {
                if (!live) return@drawWithContent
                if (reduced) drawRect(io.github.kimzam30.nhakobeam.design.NhakoBrand.yellow, alpha = 0.5f)
                else {
                    val w = size.width * 0.4f
                    drawRect(io.github.kimzam30.nhakobeam.design.NhakoBrand.yellow, Offset(-w + (size.width + w) * p, 0f), Size(w, size.height))
                }
            },
        )
        app.device(deviceId)?.let { DeviceOrb(it, 64.dp, showName = false, waiting = waiting) }
    }
}

/** The value both screens show, read off by a thin line once (like the paired sheet's). */
@Composable
private fun CheckChip(key: Any, label: String, check: String) {
    val c = Nhako.colors
    val reduced = Nhako.reducedMotion
    val scan = remember(key, check) { Animatable(0f) }
    LaunchedEffect(key, check) {
        delay(260)
        scan.animateTo(1f, tween(if (reduced) NhakoMotion.Duration.base else 640, easing = NhakoMotion.Easing.standard))
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(label, style = NhakoType.footnote.style(c.textSecondary).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        Spacer(Modifier.height(NhakoSpace.s2))
        Row(
            Modifier.clip(RoundedCornerShape(NhakoRadius.sm)).background(c.fill)
                .drawWithContent {
                    drawContent()
                    val v = scan.value
                    if (v >= 1f) return@drawWithContent
                    if (reduced) drawRect(c.fill, alpha = 1f - v)
                    else {
                        val x = size.width * v
                        drawRect(c.fill, Offset(x, 0f), Size(size.width - x, size.height))
                        drawRect(c.accent, Offset(x, 0f), Size(2.dp.toPx(), size.height))
                    }
                }
                .padding(horizontal = NhakoSpace.s4, vertical = NhakoSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhIcon("fingerprint-simple", size = 18.dp, tint = c.textPrimary)
            Spacer(Modifier.width(NhakoSpace.s2))
            BasicText(check, style = NhakoType.headline.style(c.textPrimary))
        }
    }
}

/**
 * Unified pairing sheet combining Your code, Scan code, and Enter code in a full-sheet
 * HorizontalPager so users can swipe anywhere on the sheet body to switch modes.
 */
@Composable
private fun PairCodeSheet(app: AppState, sheet: Sheet, visible: Boolean, close: () -> Unit) {
    val c = Nhako.colors
    val view = LocalView.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val targetPage = when (sheet) {
        Sheet.ShowCode -> 0
        Sheet.Scan -> 1
        Sheet.EnterCode -> 2
        else -> 0
    }
    val pagerState = rememberPagerState(initialPage = targetPage, pageCount = { 3 })
    var lastSyncedPage by remember { mutableIntStateOf(targetPage) }
    var scrollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(targetPage) {
        if (targetPage != lastSyncedPage) {
            lastSyncedPage = targetPage
            if (pagerState.currentPage != targetPage) {
                pagerState.animateScrollToPage(targetPage)
            }
        }
    }
    LaunchedEffect(pagerState.currentPage, visible) {
        if (!visible || pagerState.currentPage != 2) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        val settled = pagerState.settledPage
        lastSyncedPage = settled
        val next = when (settled) {
            0 -> Sheet.ShowCode
            1 -> Sheet.Scan
            else -> Sheet.EnterCode
        }
        if (app.sheet == Sheet.ShowCode || app.sheet == Sheet.Scan || app.sheet == Sheet.EnterCode) {
            if (app.sheet != next) app.sheet = next
        }
        if (settled == 0 && app.code == null) app.newCode()
    }

    val state = remember { CodeInputState() }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun redeem() {
        if (checking || !state.complete) return
        checking = true
        error = ""
        scope.launch {
            val r = try {
                app.engine.redeemCode(state.words.toList())
            } catch (e: EngineException) {
                checking = false
                error = e.message ?: t("code.enter.wrong")
                return@launch
            }
            checking = false
            if (r.ok) return@launch
            NhakoHaptic.Decline.perform(view)
            app.sound(NhakoSound.Error)
            when (r.reason) {
                "unknownWord" -> {
                    error = t("code.enter.unknownWord")
                    state.shake(r.index)
                }
                "tokenRejected" -> {
                    error = t("code.enter.tokenRejected")
                    state.shake(null)
                }
                else -> {
                    error = t("code.enter.wrong")
                    state.shake(null)
                }
            }
        }
    }

    val title = when (pagerState.currentPage) {
        0 -> t("code.show.title")
        1 -> t("code.scan.title")
        else -> t("code.enter.title")
    }

    NSheet(
        visible = visible,
        title = title,
        onClose = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            app.engine.cancelCode()
            close()
        },
        footer = null,
    ) {
        NSegmented(
            options = listOf(
                SegmentOption(0, t("code.tab.show"), "qr-code"),
                SegmentOption(1, t("code.tab.scan"), "scan"),
                SegmentOption(2, t("code.tab.enter"), "keyboard"),
            ),
            value = pagerState.currentPage,
            onChange = { idx ->
                scrollJob?.cancel()
                scrollJob = scope.launch { pagerState.animateScrollToPage(idx) }
            },
        )
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(444.dp),
            verticalAlignment = Alignment.Top,
            beyondViewportPageCount = 0,
        ) { page ->
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4),
            ) {
                when (page) {
                    0 -> ShowCodeContent(app)
                    1 -> ScanContent(app, active = visible && pagerState.settledPage == 1)
                    else -> {
                        BasicText(t("code.enter.body"), style = NhakoType.body.style(c.textSecondary))
                        CodeInput(
                            state = state,
                            enabled = !checking,
                            onSubmit = ::redeem,
                            autoFocus = visible && pagerState.settledPage == 2,
                        )
                        if (error.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.Top) {
                                PhIcon("warning-circle", size = 16.dp, tint = c.danger, weight = IconWeight.Bold)
                                Spacer(Modifier.width(NhakoSpace.s2))
                                BasicText(error, style = NhakoType.footnote.style(c.danger))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        NButton(t("code.enter.connect"), ::redeem, full = true, loading = checking, enabled = state.complete)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowCodeContent(app: AppState) {
    LaunchedEffect(Unit) { if (app.code == null) app.newCode() }
    BasicText(t("code.show.body"), style = NhakoType.body.style(Nhako.colors.textSecondary))
    val code = app.code
    if (code != null) CodeDisplay(app, code)
    else Box(Modifier.fillMaxWidth().height(232.dp), contentAlignment = Alignment.Center) { Spinner(Nhako.colors.accent, 28.dp) }
}

@Composable
private fun ScanContent(app: AppState, active: Boolean) {
    var connecting by remember { mutableStateOf(false) }
    var scanReset by remember { mutableIntStateOf(0) }
    BasicText(t("code.scan.body"), style = NhakoType.body.style(Nhako.colors.textSecondary))
    Box(Modifier.fillMaxWidth().height(268.dp), contentAlignment = Alignment.Center) {
        QrScanner(
            active = active,
            resetKey = scanReset,
            onFound = { words ->
                if (connecting) return@QrScanner
                connecting = true
                app.redeemScanned(words) {
                    connecting = false
                    scanReset++
                }
            },
            modifier = Modifier.size(264.dp),
        )
    }
    if (connecting) Row(verticalAlignment = Alignment.CenterVertically) {
        Spinner(Nhako.colors.accent)
        Spacer(Modifier.width(NhakoSpace.s3))
        BasicText(t("transfer.connecting"), style = NhakoType.callout.style(Nhako.colors.textSecondary))
    }
}

/** Two bolts meet and the check value both screens show appears. */
@Composable
private fun PairedSheet(app: AppState, sheet: Sheet.Paired, visible: Boolean) {
    val c = Nhako.colors
    val device = app.device(sheet.deviceId) ?: return
    var trust by remember(sheet) { mutableStateOf(true) }
    val reduced = Nhako.reducedMotion
    LaunchedEffect(sheet) {
        delay(400)
        app.bump(device.id)
    }
    // The check code is read off left to right by a thin line, once.
    val scan = remember(sheet) { Animatable(0f) }
    LaunchedEffect(sheet) {
        delay(260)
        scan.animateTo(1f, tween(if (reduced) NhakoMotion.Duration.base else 640, easing = NhakoMotion.Easing.standard))
    }
    val nearby = sheet.via == io.github.kimzam30.nhakobeam.model.PairVia.Nearby
    fun finish(send: Boolean) {
        // From Nearby, both have already saved each other.
        if (trust && !nearby) app.engine.setTrusted(device.id, true)
        app.sheet = null
        if (send && app.staged.isNotEmpty()) app.sendTo(device.id)
    }
    NSheet(visible, t(if (nearby) "code.matched.nearby" else "code.matched", "device" to device.name), { finish(false) }, footer = {
        if (app.staged.isNotEmpty()) NButton(t("code.matched.send", "summary" to app.stagedSummary), { finish(true) }, size = ButtonSize.Lg, full = true, icon = "paper-plane-tilt", iconWeight = IconWeight.Fill)
        else NButton(t("code.matched.continue"), { finish(false) }, size = ButtonSize.Lg, full = true)
    }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Two bolts, yours and theirs, lean in and hop: they've met.
            io.github.kimzam30.nhakobeam.stage.Mascot3D(io.github.kimzam30.nhakobeam.stage.MascotState.Happy, 150.dp, t("code.matched", "device" to device.name), width = 300.dp, pair = true)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(t("code.matched.verify"), style = NhakoType.footnote.style(c.textSecondary))
            Spacer(Modifier.height(NhakoSpace.s2))
            Row(
                Modifier.clip(RoundedCornerShape(NhakoRadius.sm)).background(c.fill)
                    .drawWithContent {
                        drawContent()
                        // A cover in the chip's own color slides off to the right, led by an accent line.
                        val p = scan.value
                        if (p >= 1f) return@drawWithContent
                        if (reduced) {
                            drawRect(c.fill, alpha = 1f - p)
                        } else {
                            val x = size.width * p
                            drawRect(c.fill, Offset(x, 0f), Size(size.width - x, size.height))
                            drawRect(c.accent, Offset(x, 0f), Size(2.dp.toPx(), size.height))
                        }
                    }
                    .padding(horizontal = NhakoSpace.s4, vertical = NhakoSpace.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhIcon("fingerprint-simple", size = 18.dp, tint = c.textPrimary)
                Spacer(Modifier.width(NhakoSpace.s2))
                BasicText(sheet.check, style = NhakoType.headline.style(c.textPrimary))
            }
        }
        if (nearby) BasicText(t("code.matched.nearby.body"), Modifier.fillMaxWidth(), style = NhakoType.body.style(c.textSecondary).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        else NToggle(trust, t("code.matched.trust"), { trust = it }, hint = t("code.matched.trust.body"))
    }
}

@Composable
private fun DetailsContent(app: AppState, id: String) {
    val c = Nhako.colors
    val tr = app.transfers.find { it.id == id } ?: return
    var shown by remember(id) { mutableIntStateOf(FILES_PAGE) }
    for (f in tr.files.take(shown)) {
        val done = tr.fileBytes[f.id] ?: 0
        val p = percent(done, f.size)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileName(f, Modifier.weight(1f))
            BasicText(if (p == 100) formatBytes(f.size) else "$p%", style = NhakoType.footnote.style(c.textSecondary))
            Spacer(Modifier.width(NhakoSpace.s3))
            if (p == 100) PhIcon("check-circle", size = 18.dp, tint = c.success, weight = IconWeight.Fill)
            else {
                val w by animateFloatAsState(p / 100f, NhakoMotion.smooth.spec(), label = "file")
                Box(Modifier.size(48.dp, 4.dp).clip(CircleShape).background(c.beamTrack)) {
                    Box(Modifier.fillMaxWidth(w).height(4.dp).background(c.accent))
                }
            }
        }
    }
    MoreFiles(tr.files.size, shown) { shown += FILES_PAGE }
    BasicText("${summarizeFiles(tr.files)} · ${formatBytes(tr.totalBytes)}", style = NhakoType.footnote.style(c.textSecondary))
}

/** A file's name, after the folder it's in (lighter) when it came inside a sent folder. */
@Composable
internal fun FileName(f: io.github.kimzam30.nhakobeam.model.FileItem, modifier: Modifier = Modifier) {
    val c = Nhako.colors
    val text = androidx.compose.ui.text.buildAnnotatedString {
        f.folder?.let {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = c.textTertiary))
            append(middleTruncate(it, 24) + "/")
            pop()
        }
        append(middleTruncate(f.name, 34))
    }
    BasicText(text, modifier, style = NhakoType.callout.style(c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Why opening a received program asks first: a warning that pops in, then the reason. */
@Composable
private fun RiskyOpen(sheet: Sheet.ConfirmOpen) {
    val c = Nhako.colors
    val reduced = Nhako.reducedMotion
    val pop = remember(sheet) { Animatable(0f) }
    LaunchedEffect(sheet) {
        delay(80)
        pop.animateTo(1f, (if (reduced) NhakoMotion.smooth else NhakoMotion.bouncy).spec())
    }
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(48.dp).graphicsLayer {
                alpha = pop.value.coerceIn(0f, 1f)
                if (!reduced) {
                    scaleX = 0.4f + 0.6f * pop.value
                    scaleY = 0.4f + 0.6f * pop.value
                }
            }.clip(CircleShape).background(c.warningSubtle),
            contentAlignment = Alignment.Center,
        ) { PhIcon("warning-circle", size = 28.dp, tint = c.warning, weight = IconWeight.Fill) }
        Spacer(Modifier.width(NhakoSpace.s4))
        BasicText(t("open.risky.body", "device" to sheet.deviceName), style = NhakoType.body.style(c.textSecondary))
    }
}

/** Every device: tap one to send to it, tick the ones to keep in your room. */
@Composable
private fun DevicesContent(app: AppState) {
    val c = Nhako.colors
    val view = LocalView.current
    val isRoom = app.prefs.homeStage == io.github.kimzam30.nhakobeam.state.HomeStage.Room
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val width = screen.screenWidthDp.toFloat()
    val height = screen.screenHeightDp.toFloat()
    val data = if (isRoom) io.github.kimzam30.nhakobeam.ui.components.rememberRoomData() else null
    val layout = data?.let { app.roomLayout(it, width, height) }
    val max = data?.let { io.github.kimzam30.nhakobeam.stage.roomMax(it, width, height) } ?: 0
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    if (isRoom && layout != null && max > 0) {
        BasicText(t("devices.note", "max" to max), style = NhakoType.footnote.style(c.textSecondary))
        BasicText(t("devices.picked", "n" to layout.room.size, "max" to minOf(max, app.devices.size)), Modifier.graphicsLayer { translationX = shake.value }, style = NhakoType.footnote.style(c.accentText))
    }
    for (d in io.github.kimzam30.nhakobeam.stage.roomOrder(app.devices)) {
        val usable = d.reachable || d.wakeable
        val inRoom = layout?.room?.any { it.device.id == d.id } == true
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(NhakoRadius.md)).clickable(enabled = usable, role = Role.Button) {
                    app.sheet = null
                    if (app.hasStaged) app.sendTo(d.id) else {
                        app.pickTargets = emptyList()
                        app.pickTarget = d.id
                        app.platform.pickFiles()
                    }
                }.padding(vertical = NhakoSpace.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(NhakoRadius.sm)).background(c.fill), contentAlignment = Alignment.Center) {
                    PhIcon(kindIcon(d.kind), size = 22.dp, tint = if (usable) c.textPrimary else c.textTertiary)
                }
                Spacer(Modifier.width(NhakoSpace.s3))
                Column(Modifier.weight(1f)) {
                    BasicText(d.name, style = NhakoType.body.style(c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(t(if (d.reachable) "devices.ready" else if (d.wakeable) "home.orb.asleep" else "home.orb.offline"), style = NhakoType.footnote.style(c.textSecondary))
                }
            }
            if (isRoom && data != null && max > 0) {
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.size(48.dp).pressScale(interaction, 0.86f).clickable(interaction, null, role = Role.Checkbox) {
                        if (app.toggleRoom(d.id, data, width, height)) NhakoHaptic.ToggleOn.perform(view)
                        else {
                            NhakoHaptic.Decline.perform(view)
                            scope.launch { shake.snapTo(10f); shake.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 900f)) }
                        }
                    }.semantics { contentDescription = t("devices.keep", "device" to d.name); stateDescription = if (inRoom) "on" else "off" },
                    contentAlignment = Alignment.Center,
                ) {
                    val s by animateFloatAsState(if (inRoom) 1f else 0f, NhakoMotion.bouncy.spec(), label = "tick")
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(if (inRoom) c.accent else c.fill), contentAlignment = Alignment.Center) {
                        PhIcon("check", Modifier.graphicsLayer { scaleX = s; scaleY = s; alpha = s.coerceIn(0f, 1f) }, size = 18.dp, tint = c.onAccent, weight = IconWeight.Bold)
                    }
                }
            }
        }
    }
}


/** "This looks like X from before": replace the old entry, or keep both. Replace comes first and is picked. */
@Composable
private fun TwinChoice(old: String, replace: Boolean, onPick: (Boolean) -> Unit) {
    val c = Nhako.colors
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
        BasicText(t("trust.ask.replace.title", "device" to old), Modifier.semantics { heading() }, style = NhakoType.headline.style(c.textPrimary))
        for ((on, title, hint) in listOf(
            Triple(true, t("trust.ask.replace.yes", "device" to old), t("trust.ask.replace.yesHint")),
            Triple(false, t("trust.ask.replace.keep"), t("trust.ask.replace.keepHint")),
        )) {
            val picked = replace == on
            val bg by androidx.compose.animation.animateColorAsState(if (picked) c.accentSubtle else c.surfaceSunken, tween(NhakoMotion.Duration.fast), label = "twinBg")
            val edge by androidx.compose.animation.animateColorAsState(if (picked) c.accent else Color.Transparent, tween(NhakoMotion.Duration.fast), label = "twinEdge")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(NhakoRadius.md)).background(bg)
                    .border(1.dp, edge, RoundedCornerShape(NhakoRadius.md))
                    .selectable(picked, role = Role.RadioButton) { onPick(on) }
                    .padding(horizontal = NhakoSpace.s4, vertical = NhakoSpace.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3),
            ) {
                Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (picked) c.accent else c.textTertiary, CircleShape), contentAlignment = Alignment.Center) {
                    if (picked) Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent))
                }
                Column(Modifier.weight(1f)) {
                    BasicText(title, style = NhakoType.body.style(c.textPrimary))
                    BasicText(hint, style = NhakoType.footnote.style(c.textSecondary))
                }
            }
        }
    }
}
