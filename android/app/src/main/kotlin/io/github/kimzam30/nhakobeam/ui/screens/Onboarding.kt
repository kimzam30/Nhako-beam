package io.github.kimzam30.nhakobeam.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.kimzam30.nhakobeam.R
import io.github.kimzam30.nhakobeam.design.NhakoMotion
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.platform.LocalNetwork
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.components.NTextField
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Flat cozy palette matching nhako.com/beam & approved design/drafts/v2.3-onboarding.html
private val NightBg = Color(0xFF111C52)
private val NightDeep = Color(0xFF0B133B)
private val NightBorder = Color(0x337DB8FF)
private val BeamGold = Color(0xFFFFD23F)
private val BeamGoldInk = Color(0xFF121418)
private val BeamCobalt = Color(0xFF1A6FE0)
private val BeamSky = Color(0xFF7DB8FF)
private val BeamCoral = Color(0xFFFF8FA3)
private val BeamMint = Color(0xFF7FD8B0)
private val BeamLav = Color(0xFFB7A6FF)

private val MascotQuips = listOf("Tap me! Zero cloud.", "Straight across!", "No cloud. No limits.", "Zero accounts!", "Fast on Wi-Fi!")
private val ConveyorBlocks = listOf(
    "photos.zip · 4.2 GB" to BeamGold,
    "notes.pdf" to BeamSky,
    "clip_4k.mp4" to BeamCoral,
    "project_v2/" to BeamMint,
    "slides.pptx" to BeamLav,
)

@Composable
fun OnboardingScreen(app: AppState) {
    val c = Nhako.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inspecting = LocalInspectionMode.current
    val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })

    LaunchedEffect(Unit) {
        if (app.selfName.isBlank()) app.selfName = if (isTablet) "My tablet" else "My phone"
    }

    var nearbyGranted by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || inspecting || LocalNetwork.allowed(context))
    }
    var notifyGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 || inspecting ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val ok = LocalNetwork.allowed(context)
        nearbyGranted = ok
        app.localNetworkChanged(ok)
    }
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifyGranted = granted
    }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.finishOnboarding()
    }
    val needsStorage = Build.VERSION.SDK_INT <= 29 && !inspecting &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    fun goTo(page: Int) {
        scope.launch { pagerState.animateScrollToPage(page.coerceIn(0, 2)) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.canvas)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top bar: Back button + stretching gold progress pills + monospace step counter
        Row(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                if (pagerState.currentPage > 0) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .border(1.dp, c.separator, CircleShape)
                            .semantics { contentDescription = t("settings.back") }
                            .clickable(role = Role.Button) { goTo(pagerState.currentPage - 1) },
                        contentAlignment = Alignment.Center,
                    ) {
                        PhIcon("caret-left", size = 18.dp, tint = c.textPrimary, weight = IconWeight.Bold)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { i ->
                    val active = i == pagerState.currentPage
                    val done = i < pagerState.currentPage
                    val w by animateDpAsState(if (active) 30.dp else 7.dp, NhakoMotion.snappy.spec(), label = "pill$i")
                    Box(
                        Modifier
                            .size(w, 7.dp)
                            .clip(CircleShape)
                            .background(when { active -> BeamGold; done -> BeamSky; else -> c.fillPressed })
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { goTo(i) },
                    )
                }
            }

            BasicText(
                "${pagerState.currentPage + 1}/3",
                Modifier.width(36.dp),
                style = NhakoType.footnote.style(c.textTertiary).copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                ),
            )
        }

        // Full-screen swipeable 3-step pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            when (page) {
                0 -> WelcomePage(onNext = { goTo(1) })
                1 -> NamePage(app = app, isTablet = isTablet, onNext = { goTo(2) })
                else -> ReadyPage(
                    app = app,
                    showAndroidPerms = Build.VERSION.SDK_INT >= 33,
                    nearbyGranted = nearbyGranted,
                    notifyGranted = notifyGranted,
                    onAllowNearby = { nearbyLauncher.launch(LocalNetwork.permissions) },
                    onAllowNotify = { notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    onFinish = {
                        if (needsStorage) storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        else app.finishOnboarding()
                    },
                )
            }
        }
    }
}

@Composable
private fun WelcomePage(onNext: () -> Unit) {
    val c = Nhako.colors
    var quipIdx by remember { mutableIntStateOf(0) }
    var hopKey by remember { mutableIntStateOf(0) }

    OnboardingPageShell(
        ctaLabel = t("onboarding.welcome.cta"),
        ctaBg = BeamGold,
        ctaInk = BeamGoldInk,
        hint = "Swipe anywhere to continue",
        onCta = onNext,
    ) {
        NightShowcaseCard(height = 248.dp) {
            NightSkyStickers(planetColor = BeamCoral, showMoon = true)
            Column(
                Modifier.fillMaxSize().padding(bottom = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SpeechBubble(MascotQuips[quipIdx % MascotQuips.size])
                Spacer(Modifier.height(10.dp))
                InteractiveMascot(sizeW = 90.dp, sizeH = 112.dp, hopKey = hopKey) {
                    quipIdx++
                    hopKey++
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                FileConveyorBelt()
            }
        }

        Spacer(Modifier.height(18.dp))

        BasicText(
            buildAnnotatedString {
                append("Beam anything,\n")
                withStyle(SpanStyle(color = BeamSky)) { append("straight across.") }
            },
            style = NhakoType.title1.style(c.textPrimary).copy(
                fontSize = 27.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
        )

        Spacer(Modifier.height(10.dp))

        BasicText(
            "Files travel straight between your own devices. No cloud, no account, no size limit.",
            Modifier.widthIn(max = 330.dp),
            style = NhakoType.callout.style(c.textSecondary).copy(textAlign = TextAlign.Center),
        )

        Spacer(Modifier.height(18.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PromiseCard(Modifier.weight(1f), BeamMint, "lock-simple", "Encrypted")
            PromiseCard(Modifier.weight(1f), BeamGold, "lightning", "Full speed")
            PromiseCard(Modifier.weight(1f), BeamSky, "globe-hemisphere-west", "Anywhere")
        }
    }
}

@Composable
private fun NamePage(app: AppState, isTablet: Boolean, onNext: () -> Unit) {
    val c = Nhako.colors
    var hopKey by remember { mutableIntStateOf(0) }
    val liveName = app.selfName.trim().ifEmpty { "This device" }
    val reduced = Nhako.reducedMotion
    val cardPop = remember { Animatable(1f) }
    LaunchedEffect(hopKey) {
        if (hopKey > 0 && !reduced) {
            cardPop.snapTo(1.06f)
            cardPop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }

    val suggestions = remember(isTablet) {
        if (isTablet) listOf("My tablet", "Work Tab", "Living Room")
        else listOf("My phone", "Work Phone", "Pocket Beam")
    }

    OnboardingPageShell(
        ctaLabel = t("onboarding.name.cta"),
        ctaBg = BeamCobalt,
        ctaInk = Color.White,
        ctaEnabled = app.selfName.isNotBlank(),
        hint = "Swipe left or right anytime",
        onCta = onNext,
    ) {
        NightShowcaseCard(height = 236.dp) {
            NightSkyStickers(planetColor = BeamSky, showMoon = false)
            Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SpeechBubble("Hey $liveName!")
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    InteractiveMascot(sizeW = 68.dp, sizeH = 84.dp, hopKey = hopKey) { hopKey++ }
                    // Live Device Identity Card
                    Row(
                        Modifier
                            .graphicsLayer { scaleX = cardPop.value; scaleY = cardPop.value }
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(1.dp, c.separator, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(44.dp)) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(BeamCobalt),
                                contentAlignment = Alignment.Center,
                            ) {
                                PhIcon(if (isTablet) "device-tablet" else "device-mobile", size = 20.dp, tint = Color.White, weight = IconWeight.Fill)
                            }
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(BeamMint)
                                    .border(2.5.dp, c.surface, CircleShape),
                            )
                        }
                        Column(Modifier.widthIn(max = 136.dp)) {
                            BasicText(
                                liveName,
                                style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(BeamSky.copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                BasicText(
                                    "Ready · Nearby",
                                    style = NhakoType.caption.style(BeamSky).copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        BasicText(
            buildAnnotatedString {
                append("Name ")
                withStyle(SpanStyle(color = BeamGold)) { append("this device") }
            },
            style = NhakoType.title1.style(c.textPrimary).copy(
                fontSize = 27.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
        )

        Spacer(Modifier.height(8.dp))

        BasicText(
            "This is how your other devices spot you on Wi-Fi and in your Circle.",
            Modifier.widthIn(max = 330.dp),
            style = NhakoType.callout.style(c.textSecondary).copy(textAlign = TextAlign.Center),
        )

        Spacer(Modifier.height(16.dp))

        NTextField(
            value = app.selfName,
            onChange = {
                app.selfName = it.take(32)
                hopKey++
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = t("onboarding.name.placeholder"),
            align = TextAlign.Center,
            capitalize = true,
            onDone = { if (app.selfName.isNotBlank()) onNext() },
        )

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { preset ->
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(c.surface)
                        .border(1.dp, c.separator, CircleShape)
                        .clickable {
                            app.selfName = preset
                            hopKey++
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    BasicText(
                        preset,
                        style = NhakoType.footnote.style(c.textSecondary).copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadyPage(
    app: AppState,
    showAndroidPerms: Boolean,
    nearbyGranted: Boolean,
    notifyGranted: Boolean,
    onAllowNearby: () -> Unit,
    onAllowNotify: () -> Unit,
    onFinish: () -> Unit,
) {
    val c = Nhako.colors
    var hopKey by remember { mutableIntStateOf(0) }
    val allGranted = nearbyGranted && notifyGranted
    LaunchedEffect(nearbyGranted, notifyGranted) {
        if (nearbyGranted || notifyGranted) hopKey++
    }
    val bubbleText = when {
        allGranted -> "All green! Ready!"
        nearbyGranted || notifyGranted -> "Nice! One more."
        else -> "Almost ready!"
    }

    OnboardingPageShell(
        ctaLabel = t("onboarding.done.cta"),
        ctaBg = BeamGold,
        ctaInk = BeamGoldInk,
        hint = "Change anything later in Settings",
        onCta = onFinish,
    ) {
        NightShowcaseCard(height = 184.dp) {
            NightSkyStickers(planetColor = BeamLav, showMoon = true)
            Column(
                Modifier.fillMaxSize().padding(bottom = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SpeechBubble(bubbleText)
                Spacer(Modifier.height(8.dp))
                InteractiveMascot(sizeW = 72.dp, sizeH = 90.dp, hopKey = hopKey) { hopKey++ }
            }
            PixelSkyline(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp))
        }

        Spacer(Modifier.height(16.dp))

        BasicText(
            buildAnnotatedString {
                append("Ready ")
                withStyle(SpanStyle(color = BeamGold)) { append("when you are.") }
            },
            style = NhakoType.title1.style(c.textPrimary).copy(
                fontSize = 26.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
        )

        Spacer(Modifier.height(14.dp))

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (showAndroidPerms) {
                SetupCard(
                    squircleColor = BeamSky,
                    icon = "broadcast",
                    title = "Find nearby devices",
                    hint = "Spot your devices on same Wi-Fi, no code",
                    granted = nearbyGranted,
                    onAllow = onAllowNearby,
                )
                SetupCard(
                    squircleColor = BeamCoral,
                    icon = "bell",
                    title = "Transfer alerts",
                    hint = "Live progress and silent wake when closed",
                    granted = notifyGranted,
                    onAllow = onAllowNotify,
                )
            }
            SetupCard(
                squircleColor = BeamMint,
                icon = "folder-open",
                title = "Save location",
                hint = app.saveLocation.ifBlank { "Download/Nhako Beam" },
                granted = true,
                showAction = false,
                onAllow = {},
            )
        }
    }
}

@Composable
private fun OnboardingPageShell(
    ctaLabel: String,
    ctaBg: Color,
    ctaInk: Color,
    hint: String,
    ctaEnabled: Boolean = true,
    onCta: () -> Unit,
    body: @Composable () -> Unit,
) {
    val c = Nhako.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            body()
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CircleShape)
                    .background(if (ctaEnabled) ctaBg else ctaBg.copy(alpha = 0.4f))
                    .clickable(enabled = ctaEnabled, role = Role.Button, onClick = onCta),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    ctaLabel,
                    style = NhakoType.body.style(if (ctaEnabled) ctaInk else ctaInk.copy(alpha = 0.6f)).copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                    ),
                )
            }
            BasicText(hint, style = NhakoType.caption.style(c.textTertiary))
        }
    }
}

@Composable
private fun NightShowcaseCard(height: Dp, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(24.dp))
            .background(NightBg)
            .border(1.dp, NightBorder, RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
private fun SpeechBubble(text: String) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(Color.White)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        BasicText(
            text,
            style = NhakoType.footnote.style(BeamGoldInk).copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InteractiveMascot(sizeW: Dp, sizeH: Dp, hopKey: Int, onClick: () -> Unit) {
    val reduced = Nhako.reducedMotion
    val hop = remember { Animatable(0f) }
    LaunchedEffect(hopKey) {
        if (hopKey > 0 && !reduced) {
            hop.snapTo(1f)
            hop.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    val inf = if (reduced) null else rememberInfiniteTransition(label = "mascot")
    val bobState = inf?.animateFloat(
        initialValue = 0f,
        targetValue = -7f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "bobY",
    )
    val rockState = inf?.animateFloat(
        initialValue = -2.2f,
        targetValue = 2.8f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "rock",
    )

    Box(
        Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText("+", Modifier.align(Alignment.TopStart), style = NhakoType.footnote.style(BeamGold).copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
        BasicText("+", Modifier.align(Alignment.TopEnd).offset(y = 10.dp), style = NhakoType.footnote.style(Color.White).copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
        BasicText("+", Modifier.align(Alignment.BottomStart).offset(y = (-8).dp), style = NhakoType.caption.style(BeamSky).copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))

        Image(
            painter = painterResource(R.drawable.beam_mascot),
            contentDescription = "Beam mascot",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(sizeW, sizeH)
                .graphicsLayer {
                    val bobY = bobState?.value ?: 0f
                    val rockDeg = rockState?.value ?: 0f
                    translationY = (bobY - hop.value * 14f) * density
                    rotationZ = rockDeg - hop.value * 5f
                    scaleX = 1f + hop.value * 0.1f
                    scaleY = 1f - hop.value * 0.04f
                },
        )
    }
}

@Composable
private fun NightSkyStickers(planetColor: Color, showMoon: Boolean) {
    val reduced = Nhako.reducedMotion
    val driftState = if (reduced) null else {
        rememberInfiniteTransition(label = "skyDrift").animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = infiniteRepeatable(tween(3000), RepeatMode.Reverse),
            label = "drift",
        )
    }
    val starPath = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val d = (driftState?.value ?: 0f) * density
        if (showMoon) {
            val mx = 30.dp.toPx()
            val my = 28.dp.toPx() + d
            val r = 10.dp.toPx()
            drawCircle(BeamGold, radius = r, center = Offset(mx, my))
            drawCircle(NightBg, radius = r * 0.84f, center = Offset(mx + r * 0.45f, my - r * 0.25f))
        }
        // Ringed planet top-right
        val px = size.width - 34.dp.toPx()
        val py = 30.dp.toPx() - d
        rotate(-14f, pivot = Offset(px, py)) {
            drawOval(
                color = BeamGold,
                topLeft = Offset(px - 16.dp.toPx(), py - 4.5.dp.toPx()),
                size = Size(32.dp.toPx(), 9.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx()),
            )
        }
        drawCircle(planetColor, radius = 7.5.dp.toPx(), center = Offset(px, py))

        // 4-point pixel stars (reuses single Path to avoid per-frame allocations)
        fun drawStar(cx: Float, cy: Float, r: Float, color: Color) {
            starPath.reset()
            starPath.moveTo(cx, cy - r)
            starPath.lineTo(cx + r * 0.26f, cy - r * 0.26f)
            starPath.lineTo(cx + r, cy)
            starPath.lineTo(cx + r * 0.26f, cy + r * 0.26f)
            starPath.lineTo(cx, cy + r)
            starPath.lineTo(cx - r * 0.26f, cy + r * 0.26f)
            starPath.lineTo(cx - r, cy)
            starPath.lineTo(cx - r * 0.26f, cy - r * 0.26f)
            starPath.close()
            drawPath(starPath, color)
        }
        drawStar(56.dp.toPx(), 72.dp.toPx() + d * 0.6f, 5.5.dp.toPx(), BeamSky)
        drawStar(size.width - 52.dp.toPx(), 78.dp.toPx() - d * 0.6f, 4.5.dp.toPx(), Color.White)
        drawStar(size.width - 30.dp.toPx(), size.height - 64.dp.toPx() + d * 0.5f, 5.dp.toPx(), BeamMint)
    }
}

@Composable
private fun FileConveyorBelt() {
    val reduced = Nhako.reducedMotion
    val shiftState = if (reduced) null else {
        rememberInfiniteTransition(label = "belt").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(11_000, easing = LinearEasing)),
            label = "shift",
        )
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(NightDeep)
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Hairline top border
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
        Row(
            Modifier.offset { IntOffset((-(shiftState?.value ?: 0f) * 540.dp.toPx()).roundToInt(), 0) }.padding(start = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(2) {
                ConveyorBlocks.forEach { (label, bg) ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        BasicText(
                            label,
                            style = NhakoType.caption.style(BeamGoldInk).copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PixelSkyline(modifier: Modifier) {
    val heights = listOf(24.dp, 16.dp, 32.dp, 20.dp, 28.dp, 18.dp, 26.dp)
    Row(
        modifier.padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEachIndexed { i, h ->
            Box(
                Modifier
                    .width(if (i % 2 == 0) 38.dp else 26.dp)
                    .height(h)
                    .background(NightDeep.copy(alpha = 0.85f)),
            ) {
                Box(Modifier.offset(x = 7.dp, y = 6.dp).size(4.dp).background(BeamGold.copy(alpha = 0.7f)))
                if (i % 2 == 0) {
                    Box(Modifier.offset(x = 20.dp, y = 6.dp).size(4.dp).background(BeamGold.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

@Composable
private fun PromiseCard(modifier: Modifier, bg: Color, icon: String, label: String) {
    val c = Nhako.colors
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(1.dp, c.separator, RoundedCornerShape(16.dp))
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(bg),
            contentAlignment = Alignment.Center,
        ) {
            PhIcon(icon, size = 17.dp, tint = BeamGoldInk, weight = IconWeight.Bold)
        }
        BasicText(
            label,
            style = NhakoType.caption.style(c.textPrimary).copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SetupCard(
    squircleColor: Color,
    icon: String,
    title: String,
    hint: String,
    granted: Boolean,
    showAction: Boolean = true,
    onAllow: () -> Unit,
) {
    val c = Nhako.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(1.dp, if (granted) BeamMint.copy(alpha = 0.38f) else c.separator, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(squircleColor),
            contentAlignment = Alignment.Center,
        ) {
            PhIcon(icon, size = 17.dp, tint = BeamGoldInk, weight = IconWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = NhakoType.callout.style(c.textPrimary).copy(fontWeight = FontWeight.Bold))
            BasicText(hint, style = NhakoType.caption.style(c.textSecondary))
        }
        if (showAction) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (granted) BeamMint.copy(alpha = 0.16f) else BeamCobalt)
                    .clickable(enabled = !granted, role = Role.Button, onClick = onAllow)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                BasicText(
                    if (granted) "Allowed" else t("onboarding.perm.allow"),
                    style = NhakoType.footnote.style(if (granted) BeamMint else Color.White).copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}
