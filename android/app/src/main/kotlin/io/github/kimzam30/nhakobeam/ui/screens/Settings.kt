package io.github.kimzam30.nhakobeam.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.painterResource
import io.github.kimzam30.nhakobeam.R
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kimzam30.nhakobeam.design.NhakoHaptic
import io.github.kimzam30.nhakobeam.design.NhakoMotion
import io.github.kimzam30.nhakobeam.design.NhakoRadius
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.model.CheckResult
import io.github.kimzam30.nhakobeam.model.Connection
import io.github.kimzam30.nhakobeam.model.ServerCheck
import io.github.kimzam30.nhakobeam.model.WhoCanSend
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.state.HomeStage
import io.github.kimzam30.nhakobeam.state.RoomPerson
import io.github.kimzam30.nhakobeam.state.MotionPref
import io.github.kimzam30.nhakobeam.state.Prefs
import io.github.kimzam30.nhakobeam.state.Screen
import io.github.kimzam30.nhakobeam.state.SoundPref
import io.github.kimzam30.nhakobeam.state.Sheet
import io.github.kimzam30.nhakobeam.state.ThemePref
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.OwnForm
import io.github.kimzam30.nhakobeam.ui.components.ButtonSize
import io.github.kimzam30.nhakobeam.ui.components.ButtonVariant
import io.github.kimzam30.nhakobeam.ui.components.DeviceOrb
import io.github.kimzam30.nhakobeam.ui.components.NButton
import io.github.kimzam30.nhakobeam.ui.components.NIconButton
import io.github.kimzam30.nhakobeam.ui.components.NSegmented
import io.github.kimzam30.nhakobeam.ui.components.NTextField
import io.github.kimzam30.nhakobeam.ui.components.NToggle
import io.github.kimzam30.nhakobeam.ui.components.SectionTitle
import io.github.kimzam30.nhakobeam.ui.components.SegmentOption
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.kimzam30.nhakobeam.ui.hostOf
import io.github.kimzam30.nhakobeam.ui.readOwnForm
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style
import io.github.kimzam30.nhakobeam.ui.withTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Process-wide cache of small downsampled room thumbnails decoded off the UI thread. */
private val roomThumbCache = java.util.concurrent.ConcurrentHashMap<String, androidx.compose.ui.graphics.ImageBitmap>()

private enum class SettingsTab(val label: String, val shortLabel: String, val icon: String) {
    General("General", "General", "gear-six"),
    Devices("My Circle", "Circle", "devices"),
    Appearance("Appearance", "Theme", "sparkle"),
    Advanced("Advanced", "Advanced", "globe-hemisphere-west"),
}

/** Borderless settings group matching approved Tab 1: separated by space and tonal lift, no boxed borders. */
@Composable
private fun SettingsGroup(
    modifier: Modifier = Modifier,
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(horizontal = NhakoSpace.s2, vertical = NhakoSpace.s1),
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth().padding(padding)) {
        content()
    }
}

@Composable
private fun SettingsSep() {
    Spacer(Modifier.height(4.dp))
}

@Composable
fun SettingsScreen(app: AppState, prefs: Prefs, scroll: androidx.compose.foundation.ScrollState = rememberScrollState()) {
    val c = Nhako.colors
    BackHandler { app.navigate(Screen.Home) }
    val trusted = app.devices.filter { it.trusted }.sortedBy { it.name }
    val nearbyUntrusted = app.devices.filter { io.github.kimzam30.nhakobeam.state.canTrust(it) }.sortedBy { it.name }
    val pagerState = rememberPagerState(pageCount = { SettingsTab.entries.size })
    val scope = rememberCoroutineScope()

    val railBg = if (Nhako.dark) c.canvas else c.surface
    Column(
        Modifier.fillMaxSize().background(c.canvas).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.ime),
    ) {
        Row(
            Modifier.fillMaxWidth().background(railBg).padding(horizontal = NhakoSpace.s4).padding(top = NhakoSpace.s3, bottom = NhakoSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NIconButton("caret-left", t("settings.back"), { app.navigate(Screen.Home) }, size = 24.dp, weight = IconWeight.Bold)
            BasicText(t("settings.title"), style = NhakoType.title1.style(c.textPrimary))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 700.dp

            @Composable
            fun PagerContent(modifier: Modifier) {
                HorizontalPager(
                    state = pagerState,
                    modifier = modifier,
                    beyondViewportPageCount = 0,
                ) { pageIdx ->
                    val tab = SettingsTab.entries[pageIdx]
                    val pageScroll = if (pageIdx == 0) scroll else rememberScrollState()
                    Column(
                        Modifier.fillMaxSize().verticalScroll(pageScroll).windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = NhakoSpace.s5).padding(top = NhakoSpace.s3, bottom = NhakoSpace.s9),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s6)) {
                        when (tab) {
                        SettingsTab.General -> {
                        // Personalized Beam Mascot Identity Header (real mascot, no blue tile)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(NhakoRadius.lg))
                                .background(c.surface)
                                .padding(horizontal = NhakoSpace.s4, vertical = NhakoSpace.s3),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.beam_mascot),
                                contentDescription = "Beam",
                                modifier = Modifier.height(42.dp).width(34.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                BasicText(
                                    app.selfName.ifBlank { t("home.orb.you") },
                                    style = NhakoType.headline.style(c.textPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(
                                    when {
                                        app.alwaysReady -> "My Circle · Always-on listener active"
                                        app.wakeReady -> "My Circle · Ready via FCM Wake"
                                        else -> "My Circle · Open app to receive"
                                    },
                                    style = NhakoType.footnote.style(c.textSecondary),
                                )
                            }
                        }
            Section(0, t("settings.section.device")) {
                SettingsGroup {
                    Column {
                        NameField(app)
                        SettingsSep()
                        Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(t("settings.device.save"), style = NhakoType.body.style(c.textPrimary))
                            Spacer(Modifier.weight(1f))
                            PhIcon("folder-open", size = 18.dp, tint = c.textSecondary)
                            Spacer(Modifier.width(NhakoSpace.s2))
                            BasicText("Download/Nhako Beam", style = NhakoType.callout.style(c.textSecondary))
                        }
                    }
                }
            }

            Section(1, t("settings.section.receiving")) {
                Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4)) {
                    SettingsGroup { AlwaysReadySetting(app) }
                    SettingsGroup(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = NhakoSpace.s2, vertical = NhakoSpace.s2)) {
                        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s5)) {
                            WhoCanSendSetting(app)
                            Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                                BasicText(t("settings.receive.autoLimit"), style = NhakoType.body.style(c.textPrimary))
                                NSegmented(
                                    listOf(
                                        SegmentOption(0L, t("settings.receive.autoLimit.unlimited")),
                                        SegmentOption(50L * 1024L * 1024L, "50 MB"),
                                        SegmentOption(250L * 1024L * 1024L, "250 MB"),
                                        SegmentOption(1024L * 1024L * 1024L, "1 GB"),
                                    ),
                                    app.autoAcceptMaxBytes,
                                    { bytes -> scope.launch { app.setAutoAcceptMaxBytes(bytes) } },
                                )
                                BasicText("Larger files still ask before saving.", style = NhakoType.footnote.style(c.textSecondary))
                            }
                        }
                    }
                }
            }
            }

            SettingsTab.Devices -> {
            Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = NhakoSpace.s2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(t("settings.trusted.title"), style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight.SemiBold))
                    if (trusted.isNotEmpty()) {
                        NButton(t("settings.circle.sync"), { app.syncCircle() }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, icon = "arrows-clockwise")
                    }
                }
                SettingsGroup {
                    Column {
                        if (trusted.isEmpty()) {
                            BasicText(t("settings.trusted.empty"), Modifier.padding(vertical = NhakoSpace.s4), style = NhakoType.callout.style(c.textSecondary))
                        }
                        trusted.forEachIndexed { i, d ->
                            if (i > 0) SettingsSep()
                            Row(Modifier.fillMaxWidth().padding(top = NhakoSpace.s3), verticalAlignment = Alignment.CenterVertically) {
                                DeviceOrb(d, 40.dp, showName = false)
                                Spacer(Modifier.width(NhakoSpace.s3))
                                Column(Modifier.weight(1f)) {
                                    BasicText(d.name, style = NhakoType.headline.style(c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BasicText(d.fingerprint, style = NhakoType.footnote.style(c.textSecondary))
                                }
                                NIconButton("trash", "${t("settings.trusted.remove")} ${d.name}", { app.sheet = Sheet.ConfirmRemove(d.id) }, tint = c.danger)
                            }
                            NToggle(d.autoAccept, t("settings.trusted.autoAccept"), { app.engine.setAutoAccept(d.id, it) })
                        }
                    }
                }
                // Devices here right now that aren't yours yet: trusting one asks the other to agree.
                if (nearbyUntrusted.isNotEmpty()) {
                    Spacer(Modifier.height(NhakoSpace.s3))
                    SectionTitle(t("settings.trusted.nearby"))
                    SettingsGroup {
                        Column {
                            nearbyUntrusted.forEachIndexed { i, d ->
                                if (i > 0) SettingsSep()
                                Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s3), verticalAlignment = Alignment.CenterVertically) {
                                    DeviceOrb(d, 40.dp, showName = false)
                                    Spacer(Modifier.width(NhakoSpace.s3))
                                    Column(Modifier.weight(1f)) {
                                        BasicText(d.name, style = NhakoType.headline.style(c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        BasicText(d.fingerprint, style = NhakoType.footnote.style(c.textSecondary))
                                    }
                                    NButton(t("send.choose.trust"), { app.askTrust(d.id) }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, icon = "handshake")
                                }
                            }
                        }
                    }
                }
            }
            }

            SettingsTab.Appearance -> {
            Section(0, t("settings.section.appearance")) {
                SettingsGroup(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = NhakoSpace.s2, vertical = NhakoSpace.s2)) {
                    Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4)) {
                        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                            BasicText(t("settings.stage.title"), style = NhakoType.body.style(c.textPrimary))
                            NSegmented(
                                listOf(
                                    SegmentOption(HomeStage.Simple, t("settings.stage.simple"), "lightning"),
                                    SegmentOption(HomeStage.Room, t("settings.stage.room"), "moon"),
                                ),
                                prefs.homeStage, { prefs.homeStage = it },
                            )
                        }
                        if (prefs.homeStage == HomeStage.Room) {
                            val ctx = LocalContext.current
                            Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                                BasicText(t("settings.room.title"), style = NhakoType.body.style(c.textPrimary))
                                val rows = RoomPerson.entries.chunked(3)
                                Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                                    rows.forEach { rowRooms ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                                            rowRooms.forEach { rp ->
                                                val selected = prefs.roomPerson == rp
                                                val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                                                    initialValue = roomThumbCache[rp.key],
                                                    key1 = rp.key,
                                                ) {
                                                    if (value != null) return@produceState
                                                    value = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 6 }
                                                            ctx.assets.open("room-themes/${rp.key}-land.webp").use {
                                                                android.graphics.BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                                                            }
                                                        }.getOrNull()?.also { roomThumbCache[rp.key] = it }
                                                    }
                                                }
                                                Box(
                                                    Modifier
                                                        .weight(1f)
                                                        .height(74.dp)
                                                        .clip(RoundedCornerShape(NhakoRadius.md))
                                                        .background(c.surfaceRaised)
                                                        .then(
                                                            if (selected) Modifier.border(2.5.dp, androidx.compose.ui.graphics.Color(0xFFFFD447), RoundedCornerShape(NhakoRadius.md))
                                                            else Modifier
                                                        )
                                                        .clickable(onClick = withTap { prefs.roomPerson = rp }),
                                                ) {
                                                    bmp?.let { img ->
                                                        Image(
                                                            bitmap = img,
                                                            contentDescription = rp.label,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    }
                                                    Box(
                                                        Modifier
                                                            .align(Alignment.BottomCenter)
                                                            .fillMaxWidth()
                                                            .background(androidx.compose.ui.graphics.Color(0xC8080A10))
                                                            .padding(horizontal = 4.dp, vertical = 3.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        BasicText(
                                                            rp.label,
                                                            style = NhakoType.caption.style(androidx.compose.ui.graphics.Color.White).copy(fontWeight = FontWeight.Bold),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                            BasicText(t("settings.appearance.theme"), style = NhakoType.body.style(c.textPrimary))
                            NSegmented(
                                listOf(
                                    SegmentOption(ThemePref.System, t("settings.appearance.theme.system"), "circle-half"),
                                    SegmentOption(ThemePref.Light, t("settings.appearance.theme.light"), "sun"),
                                    SegmentOption(ThemePref.Dark, t("settings.appearance.theme.dark"), "moon"),
                                ),
                                prefs.theme, { prefs.theme = it },
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                            BasicText(t("settings.appearance.sounds"), style = NhakoType.body.style(c.textPrimary))
                            NSegmented(
                                listOf(
                                    SegmentOption(SoundPref.Loud, t("settings.appearance.sounds.loud"), "speaker-high"),
                                    SegmentOption(SoundPref.Soft, t("settings.appearance.sounds.soft"), "speaker-low"),
                                    SegmentOption(SoundPref.Off, t("settings.appearance.sounds.off"), "speaker-slash"),
                                ),
                                prefs.sounds, { prefs.sounds = it },
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                            BasicText(t("settings.appearance.motion"), style = NhakoType.body.style(c.textPrimary))
                            NSegmented(
                                listOf(
                                    SegmentOption(MotionPref.System, t("settings.appearance.motion.system")),
                                    SegmentOption(MotionPref.Full, t("settings.appearance.motion.full")),
                                    SegmentOption(MotionPref.Reduced, t("settings.appearance.motion.reduced")),
                                ),
                                prefs.motion, { prefs.motion = it },
                            )
                        }
                    }
                }
            }
            }

            SettingsTab.Advanced -> {
            Section(0, t("settings.section.connection")) {
                Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4)) {
                    SettingsGroup {
                        // Flips at once; goes back if the engine couldn't restart (transfers running).
                        var lan by remember(app.lanDiscovery) { mutableStateOf(app.lanDiscovery) }
                        NToggle(lan, t("settings.network.lan"), { on ->
                            lan = on
                            scope.launch { if (!app.setLanDiscovery(on)) lan = !on }
                        }, hint = "Find devices on the same Wi-Fi")
                    }
                    SettingsGroup(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = NhakoSpace.s2, vertical = NhakoSpace.s2)) { ConnectionSettings(app) }
                }
            }
            Section(1, t("settings.about.title")) {
                SettingsGroup {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4)) {
                            BasicText(t("settings.about.version", "version" to app.version.ifBlank { io.github.kimzam30.nhakobeam.BuildConfig.VERSION_NAME }), style = NhakoType.body.style(c.textPrimary))
                        }
                        app.update?.let { u ->
                            SettingsSep()
                            val style = NhakoType.body.style(c.accentText).copy(fontWeight = androidx.compose.ui.text.font.FontWeight(600))
                            when (val us = app.updateState) {
                                is io.github.kimzam30.nhakobeam.state.AppState.UpdateState.Downloading -> {
                                    val pct = if (us.totalBytes > 0L) ((us.doneBytes * 100L) / us.totalBytes).coerceIn(0L, 100L).toInt() else 0
                                    Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4), verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(t("update.downloading", "version" to u.version, "pct" to pct), Modifier.weight(1f), style = style)
                                        BasicText("$pct%", style = NhakoType.body.style(c.textSecondary))
                                    }
                                }
                                is io.github.kimzam30.nhakobeam.state.AppState.UpdateState.Ready -> {
                                    Row(
                                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = withTap { app.installUpdate() }).padding(vertical = NhakoSpace.s4),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(t("update.ready", "version" to u.version), Modifier.weight(1f), style = style)
                                        BasicText(t("update.install"), style = style)
                                        Spacer(Modifier.width(NhakoSpace.s1))
                                        PhIcon("caret-right", size = 16.dp, tint = c.accentText, weight = io.github.kimzam30.nhakobeam.ui.theme.IconWeight.Bold)
                                    }
                                }
                                is io.github.kimzam30.nhakobeam.state.AppState.UpdateState.Failed -> {
                                    Row(
                                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = withTap { app.startUpdate() }).padding(vertical = NhakoSpace.s4),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(t("update.failed"), Modifier.weight(1f), style = style)
                                        BasicText(t("update.retry"), style = style)
                                        Spacer(Modifier.width(NhakoSpace.s1))
                                        PhIcon("arrow-clockwise", size = 16.dp, tint = c.accentText, weight = io.github.kimzam30.nhakobeam.ui.theme.IconWeight.Bold)
                                    }
                                }
                                io.github.kimzam30.nhakobeam.state.AppState.UpdateState.Idle -> {
                                    Row(
                                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = withTap { app.startUpdate() }).padding(vertical = NhakoSpace.s4),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(t("update.available", "version" to u.version), Modifier.weight(1f), style = style)
                                        BasicText(t("update.download"), style = style)
                                        Spacer(Modifier.width(NhakoSpace.s1))
                                        PhIcon(if (u.assetUrl != null) "download-simple" else "arrow-square-out", size = 16.dp, tint = c.accentText, weight = io.github.kimzam30.nhakobeam.ui.theme.IconWeight.Bold)
                                    }
                                }
                            }
                        }
                        app.updateCheck?.let { on ->
                            SettingsSep()
                            val checking = app.updateCheckStatus == io.github.kimzam30.nhakobeam.state.AppState.UpdateCheckStatus.Checking
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = !checking, role = androidx.compose.ui.semantics.Role.Button, onClick = withTap { app.checkUpdateNow() }).padding(vertical = NhakoSpace.s4),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicText(t("settings.about.checkNow"), Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary))
                                when (app.updateCheckStatus) {
                                    io.github.kimzam30.nhakobeam.state.AppState.UpdateCheckStatus.Checking ->
                                        BasicText(t("settings.about.checking"), style = NhakoType.body.style(c.textSecondary))
                                    io.github.kimzam30.nhakobeam.state.AppState.UpdateCheckStatus.UpToDate ->
                                        BasicText(t("settings.about.upToDate"), style = NhakoType.body.style(c.textSecondary))
                                    io.github.kimzam30.nhakobeam.state.AppState.UpdateCheckStatus.Error ->
                                        BasicText(t("settings.about.checkFailed"), style = NhakoType.body.style(c.danger))
                                    io.github.kimzam30.nhakobeam.state.AppState.UpdateCheckStatus.Idle ->
                                        PhIcon("arrow-clockwise", size = 16.dp, tint = c.textSecondary)
                                }
                            }
                            SettingsSep()
                            NToggle(on, t("settings.about.updates"), { v ->
                                app.updateCheck = v
                                scope.launch { if (!app.setUpdateCheck(v)) app.updateCheck = !v }
                            }, hint = t("settings.about.updates.hint"))
                        }
                        app.fingerprint?.let {
                            SettingsSep()
                            Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4)) {
                                BasicText(t("settings.about.fingerprint"), Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary))
                                BasicText(it, style = NhakoType.body.style(c.textSecondary))
                            }
                        }
                        SettingsSep()
                        Column(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s1)) {
                            Row {
                                BasicText(t("settings.about.wake"), Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary))
                                BasicText(t(if (app.wakeReady) "settings.about.wake.on" else "settings.about.wake.off"), style = NhakoType.body.style(if (app.wakeReady) c.success else c.textSecondary))
                            }
                            BasicText(t(if (app.wakeReady) "settings.about.wake.on.hint" else "settings.about.wake.off.hint"), style = NhakoType.footnote.style(c.textSecondary))
                        }
                        SettingsSep()
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = withTap { app.navigate(Screen.Licenses) }).padding(vertical = NhakoSpace.s4),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(t("settings.about.licenses"), Modifier.weight(1f), style = NhakoType.body.style(c.textPrimary))
                            PhIcon("caret-right", size = 16.dp, tint = c.textTertiary)
                        }
                        SettingsSep()
                        DiagnosticsRow(app)
                    }
                }
            }
            }
            }
                    }
                }
            }
            }

            if (isWide) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .width(260.dp)
                            .fillMaxHeight()
                            .background(railBg)
                            .padding(horizontal = NhakoSpace.s4, vertical = NhakoSpace.s3),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SettingsTab.entries.forEachIndexed { idx, tab ->
                            val active = pagerState.currentPage == idx
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (active) c.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .selectable(selected = active, role = androidx.compose.ui.semantics.Role.Tab, onClick = withTap { scope.launch { pagerState.scrollToPage(idx) } })
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PhIcon(tab.icon, size = 20.dp, tint = if (active) c.accentText else c.textSecondary, weight = if (active) IconWeight.Fill else IconWeight.Duotone)
                                BasicText(
                                    tab.label,
                                    style = NhakoType.body.style(if (active) c.accentText else c.textSecondary).copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.separator))
                    PagerContent(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // Phone: 4 equal-width zero-scroll icon+label columns + HorizontalPager swipe below
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(railBg)
                            .padding(horizontal = NhakoSpace.s2, vertical = NhakoSpace.s1),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SettingsTab.entries.forEachIndexed { idx, tab ->
                            val active = pagerState.currentPage == idx
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (active) c.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .selectable(selected = active, role = androidx.compose.ui.semantics.Role.Tab, onClick = withTap { scope.launch { pagerState.scrollToPage(idx) } })
                                    .padding(vertical = 7.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                PhIcon(tab.icon, size = 18.dp, tint = if (active) c.accentText else c.textSecondary, weight = if (active) IconWeight.Fill else IconWeight.Duotone)
                                BasicText(
                                    tab.shortLabel,
                                    style = NhakoType.caption.style(if (active) c.accentText else c.textSecondary).copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    PagerContent(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** Settings > About > Copy diagnostics. The copy icon turns into a check once it's on the clipboard. */
@Composable
private fun DiagnosticsRow(app: AppState) {
    val c = Nhako.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = withTap {
            scope.launch {
                val ok = app.copyDiagnostics { text ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Nhako Beam diagnostics", text))
                }
                if (ok) {
                    copied = true
                    delay(1600)
                    copied = false
                }
            }
        }).padding(vertical = NhakoSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s4),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s1)) {
            BasicText(t("settings.about.diagnostics"), style = NhakoType.body.style(c.textPrimary))
            BasicText(t("settings.about.diagnostics.hint"), style = NhakoType.footnote.style(c.textSecondary))
        }
        val reduced = Nhako.reducedMotion
        AnimatedContent(
            copied,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(NhakoMotion.Duration.fast)) togetherWith fadeOut(tween(NhakoMotion.Duration.fast))
                } else {
                    (fadeIn(tween(NhakoMotion.Duration.fast)) + scaleIn(NhakoMotion.snappy.spec(), initialScale = 0.6f)) togetherWith
                        (fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.6f))
                }
            },
            label = "diagnostics icon",
        ) { done ->
            PhIcon(if (done) "check" else "copy", size = 18.dp, tint = if (done) c.success else c.textTertiary)
        }
    }
}

/**
 * Settings > Receiving > Always ready to receive (platform/ReceiverService.kt), and under it, while
 * Android still limits the app in the background, a way to allow it. Checked again each time the
 * screen comes back (from Android's prompt).
 */
@Composable
private fun AlwaysReadySetting(app: AppState) {
    val c = Nhako.colors
    var allowed by remember { mutableStateOf(app.platform.backgroundAllowed()) }
    LifecycleResumeEffect(Unit) {
        allowed = app.platform.backgroundAllowed()
        onPauseOrDispose {}
    }
    Column {
        NToggle(app.alwaysReady, t("settings.receive.always"), { app.changeAlwaysReady(it) }, hint = "Keep a background listener running (optional).")
        AnimatedVisibility(app.alwaysReady && !allowed, enter = expandVertically(NhakoMotion.smooth.spec()) + fadeIn(), exit = shrinkVertically(tween(NhakoMotion.Duration.fast)) + fadeOut()) {
            Column {
                SettingsSep()
                Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s4), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s1)) {
                        BasicText(t("settings.receive.battery"), style = NhakoType.body.style(c.textPrimary))
                        BasicText(t("settings.receive.battery.hint"), style = NhakoType.footnote.style(c.textSecondary))
                    }
                    Spacer(Modifier.width(NhakoSpace.s3))
                    NButton(t("settings.receive.battery.allow"), { app.platform.allowBackground() }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, icon = "battery-charging")
                }
            }
        }
    }
}

/** Settings > Receiving > Who can send to me, with a hint that changes with the choice. */
@Composable
private fun WhoCanSendSetting(app: AppState) {
    val c = Nhako.colors
    val scope = rememberCoroutineScope()
    val reduced = Nhako.reducedMotion
    Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
        BasicText(t("settings.receive.who"), style = NhakoType.body.style(c.textPrimary))
        NSegmented(
            listOf(
                SegmentOption(WhoCanSend.YourDevices, t("settings.receive.who.yours"), "shield-check"),
                SegmentOption(WhoCanSend.EveryoneNearby, t("settings.receive.who.everyone"), "broadcast"),
            ),
            app.whoCanSend, { who -> scope.launch { app.setWhoCanSend(who) } },
        )
        AnimatedContent(
            app.whoCanSend,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(NhakoMotion.Duration.fast)) togetherWith fadeOut(tween(NhakoMotion.Duration.fast))
                } else {
                    (fadeIn(tween(NhakoMotion.Duration.fast)) + slideInVertically(NhakoMotion.snappy.spec()) { -it / 4 }) togetherWith fadeOut(tween(90))
                }
            },
            label = "who can send hint",
        ) { who ->
            BasicText(
                if (who == WhoCanSend.YourDevices) "Only your trusted Circle and code transfers." else "Anyone nearby can send you a request.",
                style = NhakoType.footnote.style(c.textSecondary),
            )
        }
    }
}

/** A settings section rendered immediately with zero per-tab stagger lag. */
@Composable
private fun Section(@Suppress("UNUSED_PARAMETER") order: Int, title: String, content: @Composable () -> Unit) {
    Column {
        SectionTitle(title)
        content()
    }
}

/** Settings > Connection: n0's public servers, or your own (the Docker setup in relay/). */
@Composable
private fun ConnectionSettings(app: AppState) {
    val c = Nhako.colors
    val scope = rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current
    val saved = app.connection
    var own by remember { mutableStateOf(saved is Connection.Own) }
    fun formFrom() = (app.connection as? Connection.Own)?.let { OwnForm(it.relay, it.token.orEmpty(), it.lookup.orEmpty()) } ?: OwnForm()
    var form by remember { mutableStateOf(formFrom()) }
    var touched by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<ServerCheck?>(null) }
    var checkRun by remember { mutableIntStateOf(0) }
    var askAnyway by remember { mutableStateOf(false) }
    val read = readOwnForm(form)
    val isSavedOwn = saved is Connection.Own && read.connection != null &&
        saved.relay == read.connection.relay && (saved.token ?: "") == (read.connection.token ?: "") && (saved.lookup ?: "") == (read.connection.lookup ?: "")

    fun edited(f: OwnForm) {
        form = f
        check = null
        askAnyway = false
    }

    fun allOk(s: ServerCheck) = s.relay is CheckResult.Ok && (s.lookup == null || s.lookup is CheckResult.Ok)

    suspend fun runCheck(): ServerCheck? {
        touched = true
        val conn = read.connection ?: return null
        checking = true
        askAnyway = false
        val result = app.engine.checkServer(conn)
        check = result
        checkRun++
        (if (allOk(result)) NhakoHaptic.Accept else NhakoHaptic.TransferFailed).perform(view)
        checking = false
        return result
    }

    fun commit() {
        val conn = read.connection ?: return
        scope.launch {
            saving = true
            if (app.setConnection(conn)) askAnyway = false
            saving = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4)) {
        BasicText(t("settings.connection.servers"), style = NhakoType.body.style(c.textPrimary))
        NSegmented(
            listOf(SegmentOption(false, t("settings.connection.public"), "globe-hemisphere-west"), SegmentOption(true, t("settings.connection.own"), "hard-drives")),
            own,
            { mode ->
                own = mode
                check = null
                askAnyway = false
                if (!mode && saved is Connection.Own) scope.launch {
                    saving = true
                    if (!app.setConnection(Connection.Public)) own = true
                    saving = false
                }
                if (mode) {
                    form = formFrom()
                    touched = false
                }
            },
        )
        AnimatedContent(own, transitionSpec = { fadeIn(tween(NhakoMotion.Duration.base)) togetherWith fadeOut(tween(NhakoMotion.Duration.fast)) }, label = "hint") { o ->
            BasicText(t(if (o) "settings.connection.own.hint" else "settings.connection.public.hint"), style = NhakoType.footnote.style(c.textSecondary))
        }
        AnimatedVisibility(own, enter = expandVertically(NhakoMotion.smooth.spec()) + fadeIn(), exit = shrinkVertically(tween(NhakoMotion.Duration.fast)) + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                SettingsSep()
                if (isSavedOwn && check == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c.success))
                        Spacer(Modifier.width(NhakoSpace.s3))
                        BasicText(t("settings.connection.using", "host" to hostOf(form.relay)), style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight(600)))
                    }
                }
                Field(t("settings.connection.relay"), (read.relay?.code).takeIf { touched }) {
                    NTextField(form.relay, { edited(form.copy(relay = it)) }, Modifier.fillMaxWidth(), placeholder = t("settings.connection.relay.placeholder"), error = touched && read.relay != null, style = NhakoType.callout.style(c.textPrimary))
                }
                Field(t("settings.connection.token"), (read.token?.code).takeIf { touched }) {
                    NTextField(
                        form.token, { edited(form.copy(token = it)) }, Modifier.fillMaxWidth(), placeholder = t("settings.connection.token.placeholder"), secret = !showToken,
                        error = touched && read.token != null, style = NhakoType.callout.style(c.textPrimary),
                        trailing = { NIconButton(if (showToken) "eye-slash" else "eye", t(if (showToken) "settings.connection.token.hide" else "settings.connection.token.show"), { showToken = !showToken }, size = 20.dp) },
                    )
                }
                Field(t("settings.connection.lookup"), (read.lookup?.code).takeIf { touched }, hint = t("settings.connection.lookup.hint")) {
                    NTextField(form.lookup, { edited(form.copy(lookup = it)) }, Modifier.fillMaxWidth(), placeholder = t("settings.connection.lookup.placeholder"), error = touched && read.lookup != null, style = NhakoType.callout.style(c.textPrimary))
                }
                check?.let { result ->
                    androidx.compose.runtime.key(checkRun) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md)).background(c.surfaceSunken).padding(NhakoSpace.s4), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                            ResultRow(0, t("settings.connection.result.relay"), result.relay, isRelay = true, tokenEmpty = form.token.isBlank())
                            result.lookup?.let { ResultRow(1, t("settings.connection.result.lookup"), it, isRelay = false, tokenEmpty = false) }
                        }
                    }
                    if (result.relay is CheckResult.TokenRejected) {
                        BasicText(t("settings.connection.notSaved.token"), style = NhakoType.footnote.style(c.danger))
                    }
                }
                if (askAnyway) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(NhakoRadius.md)).background(c.warningSubtle).padding(NhakoSpace.s4), verticalArrangement = Arrangement.spacedBy(NhakoSpace.s3)) {
                        BasicText(t("settings.connection.notReached"), style = NhakoType.footnote.style(c.textPrimary))
                        NButton(t("settings.connection.saveAnyway"), { commit() }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, loading = saving)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s3, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                    NButton(t("settings.connection.check"), { scope.launch { runCheck() } }, variant = ButtonVariant.Secondary, icon = "arrows-clockwise", loading = checking && !askAnyway)
                    NButton(t("settings.connection.save"), {
                        scope.launch {
                            val r = runCheck() ?: return@launch
                            if (r.relay is CheckResult.TokenRejected || r.relay is CheckResult.Invalid || r.lookup is CheckResult.Invalid) return@launch
                            if (allOk(r)) commit() else askAnyway = true
                        }
                    }, icon = "check", enabled = !isSavedOwn && !checking, loading = saving)
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, problem: String?, hint: String? = null, content: @Composable () -> Unit) {
    val c = Nhako.colors
    Column(verticalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
        BasicText(label, style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight(600)))
        content()
        AnimatedVisibility(problem != null, enter = expandVertically(NhakoMotion.snappy.spec()) + fadeIn(), exit = shrinkVertically(tween(NhakoMotion.Duration.fast)) + fadeOut()) {
            BasicText(problem?.let { t("server.problem.$it") }.orEmpty(), style = NhakoType.footnote.style(c.danger))
        }
        if (hint != null && problem == null) BasicText(hint, style = NhakoType.footnote.style(c.textSecondary))
    }
}

@Composable
private fun ResultRow(order: Int, label: String, r: CheckResult, isRelay: Boolean, tokenEmpty: Boolean) {
    val c = Nhako.colors
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        delay(order * 60L)
        pop.animateTo(1f, NhakoMotion.bouncy.spec())
    }
    val (icon, tint) = when (r) {
        is CheckResult.Ok -> "check-circle" to c.success
        is CheckResult.Unreachable -> "warning-circle" to c.warning
        else -> "x-circle" to c.danger
    }
    val text = when (r) {
        is CheckResult.Ok -> t("settings.connection.result.ok", "ms" to r.ms)
        CheckResult.TokenRejected -> t(if (isRelay && tokenEmpty) "settings.connection.result.tokenNeeded" else "settings.connection.result.tokenRejected")
        is CheckResult.Unreachable -> t("settings.connection.result.unreachable")
        is CheckResult.Invalid -> t("settings.connection.result.invalid")
    }
    val why = when (r) {
        is CheckResult.Unreachable -> r.reason.replaceFirstChar { it.uppercase() }
        is CheckResult.Invalid -> r.reason.removePrefix("token: ").let { code -> runCatching { t("server.problem.$code") }.getOrDefault(code) }
        else -> null
    }
    Row(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, verticalAlignment = Alignment.Top) {
        PhIcon(icon, size = 18.dp, tint = tint, weight = IconWeight.Fill)
        Spacer(Modifier.width(NhakoSpace.s3))
        Column {
            Row {
                BasicText(label, style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight(600)))
                Spacer(Modifier.width(NhakoSpace.s3))
                BasicText(text, style = NhakoType.callout.style(c.textSecondary))
            }
            if (why != null) BasicText(why, style = NhakoType.footnote.style(c.textSecondary))
        }
    }
}

/**
 * Tap-to-Rename device row + focused modal dialog (zero inline bolt auto-pop, zero Settings reflow).
 */
@Composable
private fun NameField(app: AppState) {
    val c = Nhako.colors
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(app.selfName) }

    Row(
        Modifier
            .fillMaxWidth()
            .testTag("settings-name")
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = withTap {
                draft = app.selfName
                open = true
            })
            .padding(vertical = NhakoSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(t("settings.device.name"), style = NhakoType.body.style(c.textPrimary))
        Spacer(Modifier.weight(1f))
        BasicText(
            app.selfName.ifBlank { t("home.orb.you") },
            style = NhakoType.callout.style(c.accentText).copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(NhakoSpace.s1))
        PhIcon("caret-right", size = 16.dp, tint = c.textTertiary)
    }

    if (open) {
        val clean = draft.trim()
        val canSave = clean.isNotEmpty() && clean != app.selfName
        val confirm = {
            if (canSave) {
                app.renameSelf(clean)
                open = false
            }
        }
        androidx.compose.ui.window.Dialog(onDismissRequest = { open = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.surfaceRaised)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BasicText("Rename this device", style = NhakoType.headline.style(c.textPrimary))
                NTextField(
                    value = draft,
                    onChange = { draft = it.take(32) },
                    modifier = Modifier.fillMaxWidth().testTag("settings-name-input"),
                    capitalize = true,
                    onDone = confirm,
                    error = clean.isEmpty(),
                    label = t("settings.device.name"),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    NButton(t("send.cancel"), { open = false }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm)
                    NButton(t("settings.device.name.save"), confirm, variant = ButtonVariant.Primary, size = ButtonSize.Sm, enabled = canSave)
                }
            }
        }
    }
}
