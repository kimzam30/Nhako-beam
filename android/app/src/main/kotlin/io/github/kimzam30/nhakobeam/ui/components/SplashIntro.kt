// Lightweight animated pixel-bolt launch intro: matches res/drawable/splash_bolt.xml seamlessly
// with zero main-thread 3D model loading. The Compose twin of desktop/src/components/SplashIntro.svelte.
package io.github.kimzam30.nhakobeam.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kimzam30.nhakobeam.R
import io.github.kimzam30.nhakobeam.design.NhakoBrand
import io.github.kimzam30.nhakobeam.design.NhakoMotion
import io.github.kimzam30.nhakobeam.design.NhakoSound
import io.github.kimzam30.nhakobeam.ui.LocalSound
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOLD_MS = 640L
private const val FADE_MS = 220

@Composable
fun SplashIntro(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val reduced = Nhako.reducedMotion
    val done by rememberUpdatedState(onDone)
    val cover = remember { Animatable(1f) }
    val pop = remember { Animatable(if (reduced) 1f else 0.82f) }
    val play = LocalSound.current

    LaunchedEffect(reduced) {
        if (reduced) {
            play(NhakoSound.Intro)
            cover.animateTo(0f, tween(180, easing = NhakoMotion.Easing.exit))
        } else {
            launch {
                pop.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                )
            }
            delay(260)
            play(NhakoSound.Intro)
            delay(HOLD_MS - 260)
            cover.animateTo(0f, tween(FADE_MS, easing = NhakoMotion.Easing.exit))
        }
        done()
    }

    Box(
        modifier
            .fillMaxSize()
            .clearAndSetSemantics {}
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .graphicsLayer { alpha = cover.value }
            .background(NhakoBrand.blue),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
        ) {
            Image(
                painter = painterResource(R.drawable.splash_bolt),
                contentDescription = "Beam",
                modifier = Modifier.size(164.dp),
            )
            BasicText(
                text = "Beam",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                ),
            )
            BasicText(
                text = "by Nhako",
                style = TextStyle(
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}
