package io.github.kimzam30.nhakobeam.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kimzam30.nhakobeam.ui.theme.Nhako

enum class MascotStatus { Idle, Sending, Receiving, Done }

private data class PixelRun(val x: Float, val y: Float, val w: Float, val h: Float)
private data class PixelLayer(val color: Color, val runs: List<PixelRun>)

private const val GRID_MIN_X = 11f
private const val GRID_MIN_Y = 1f
private const val GRID_W = 37f
private const val GRID_H = 47f

/** Exact measured outer silhouette vertices of the 44x48 Pixel-Bolt (1:1 with desktop SVG). */
private val SilhouettePoints: List<Pair<Float, Float>> = listOf(
    21f to 1f, 45f to 1f, 46f to 4f, 48f to 5f, 48f to 8f,
    44f to 13f, 41f to 18f, 46f to 18f, 48f to 21f, 48f to 24f,
    43f to 30f, 37f to 37f, 29f to 46f, 27f to 48f, 22f to 48f,
    21f to 46f, 21f to 41f, 24f to 31f, 14f to 31f, 11f to 26f,
    11f to 24f, 15f to 15f, 19f to 5f, 20f to 2f,
)

private fun parsePixelRuns(pathData: String): List<PixelRun> {
    val out = ArrayList<PixelRun>(64)
    val re = Regex("""M(\d+)\s+(\d+)h(\d+)v(\d+)""")
    for (m in re.findAll(pathData)) {
        out.add(
            PixelRun(
                x = m.groupValues[1].toFloat(),
                y = m.groupValues[2].toFloat(),
                w = m.groupValues[3].toFloat(),
                h = m.groupValues[4].toFloat(),
            ),
        )
    }
    return out
}

/** Parsed once per process: zero allocations per frame. */
private val PixelBoltLayers: List<PixelLayer> = listOf(
    PixelLayer(
        Color(0xFF7A3010),
        parsePixelRuns("M21 1h24v1h-24zM20 2h1v1h-1zM45 2h1v1h-1zM19 3h1v1h-1zM45 3h1v1h-1zM19 4h1v1h-1zM45 4h2v1h-2zM19 5h1v1h-1zM44 5h1v1h-1zM47 5h1v1h-1zM18 6h1v1h-1zM44 6h1v1h-1zM47 6h1v1h-1zM18 7h1v1h-1zM43 7h1v1h-1zM47 7h1v1h-1zM17 8h1v1h-1zM42 8h1v1h-1zM46 8h1v1h-1zM17 9h1v1h-1zM24 9h2v1h-2zM34 9h2v1h-2zM42 9h1v1h-1zM45 9h1v1h-1zM17 10h1v1h-1zM23 10h1v1h-1zM25 10h2v1h-2zM33 10h1v1h-1zM35 10h2v1h-2zM41 10h1v1h-1zM45 10h1v1h-1zM16 11h1v1h-1zM23 11h4v1h-4zM33 11h4v1h-4zM41 11h1v1h-1zM44 11h1v1h-1zM16 12h1v1h-1zM23 12h4v1h-4zM33 12h4v1h-4zM40 12h1v1h-1zM44 12h1v1h-1zM15 13h1v1h-1zM24 13h2v1h-2zM34 13h2v1h-2zM39 13h1v1h-1zM43 13h1v1h-1zM15 14h1v1h-1zM39 14h1v1h-1zM42 14h1v1h-1zM15 15h1v1h-1zM38 15h1v1h-1zM42 15h1v1h-1zM14 16h1v1h-1zM28 16h1v1h-1zM31 16h1v1h-1zM38 16h1v1h-1zM41 16h1v1h-1zM14 17h1v1h-1zM29 17h2v1h-2zM38 17h1v1h-1zM41 17h1v1h-1zM14 18h1v1h-1zM38 18h7v1h-7zM13 19h1v1h-1zM45 19h1v1h-1zM13 20h1v1h-1zM46 20h1v1h-1zM12 21h1v1h-1zM45 21h3v1h-3zM12 22h1v1h-1zM44 22h1v1h-1zM12 23h1v1h-1zM44 23h1v1h-1zM11 24h1v1h-1zM43 24h1v1h-1zM47 24h1v1h-1zM11 25h1v1h-1zM42 25h1v1h-1zM46 25h1v1h-1zM11 26h1v1h-1zM41 26h1v1h-1zM45 26h1v1h-1zM12 27h1v1h-1zM40 27h1v1h-1zM44 27h1v1h-1zM13 28h11v1h-11zM39 28h1v1h-1zM44 28h1v1h-1zM13 29h1v1h-1zM24 29h1v1h-1zM38 29h1v1h-1zM43 29h1v1h-1zM13 30h1v1h-1zM24 30h1v1h-1zM37 30h1v1h-1zM42 30h1v1h-1zM14 31h11v1h-11zM37 31h1v1h-1zM41 31h1v1h-1zM24 32h1v1h-1zM36 32h1v1h-1zM40 32h1v1h-1zM24 33h1v1h-1zM35 33h1v1h-1zM39 33h1v1h-1zM23 34h1v1h-1zM34 34h1v1h-1zM38 34h1v1h-1zM23 35h1v1h-1zM33 35h1v1h-1zM37 35h1v1h-1zM23 36h1v1h-1zM32 36h1v1h-1zM37 36h1v1h-1zM22 37h1v1h-1zM31 37h1v1h-1zM36 37h1v1h-1zM22 38h1v1h-1zM30 38h1v1h-1zM35 38h1v1h-1zM22 39h1v1h-1zM29 39h1v1h-1zM34 39h1v1h-1zM22 40h1v1h-1zM29 40h1v1h-1zM33 40h1v1h-1zM21 41h1v1h-1zM28 41h1v1h-1zM32 41h1v1h-1zM21 42h1v1h-1zM27 42h1v1h-1zM31 42h1v1h-1zM21 43h1v1h-1zM26 43h1v1h-1zM30 43h1v1h-1zM21 44h1v1h-1zM25 44h1v1h-1zM29 44h1v1h-1zM21 45h1v1h-1zM24 45h1v1h-1zM29 45h1v1h-1zM21 46h1v1h-1zM23 46h1v1h-1zM28 46h1v1h-1zM22 47h1v1h-1zM27 47h1v1h-1z"),
    ),
    PixelLayer(
        Color(0xFFFFF08A),
        parsePixelRuns("M21 2h24v1h-24zM20 3h1v1h-1zM20 4h1v1h-1zM20 5h1v1h-1zM19 6h1v1h-1zM19 7h1v1h-1zM18 8h1v1h-1zM18 9h1v1h-1zM18 10h1v1h-1zM17 11h1v1h-1zM17 12h1v1h-1zM16 13h1v1h-1zM16 14h1v1h-1zM16 15h1v1h-1zM15 16h1v1h-1zM15 17h1v1h-1zM15 18h1v1h-1zM14 19h1v1h-1zM38 19h7v1h-7zM14 20h1v1h-1zM13 21h1v1h-1zM13 22h1v1h-1zM13 23h1v1h-1zM12 24h1v1h-1zM25 29h1v1h-1zM25 30h1v1h-1zM25 31h1v1h-1zM25 32h1v1h-1zM25 33h1v1h-1zM24 34h1v1h-1zM24 35h1v1h-1zM24 36h1v1h-1zM23 37h1v1h-1zM23 38h1v1h-1zM23 39h1v1h-1zM23 40h1v1h-1zM22 41h1v1h-1zM22 42h1v1h-1zM22 43h1v1h-1zM22 44h1v1h-1z"),
    ),
    PixelLayer(
        Color(0xFFFFD93B),
        parsePixelRuns("M21 3h23v1h-23zM21 4h23v1h-23zM21 5h22v1h-22zM20 6h4v1h-4zM26 6h16v1h-16zM20 7h3v1h-3zM26 7h16v1h-16zM19 8h4v1h-4zM25 8h16v1h-16zM19 9h3v1h-3zM26 9h8v1h-8zM36 9h5v1h-5zM19 10h3v1h-3zM27 10h6v1h-6zM37 10h3v1h-3zM18 11h4v1h-4zM27 11h6v1h-6zM37 11h2v1h-2zM18 12h3v1h-3zM27 12h6v1h-6zM37 12h2v1h-2zM17 13h4v1h-4zM23 13h1v1h-1zM26 13h8v1h-8zM36 13h2v1h-2zM17 14h3v1h-3zM24 14h12v1h-12zM17 15h3v1h-3zM22 15h16v1h-16zM16 16h4v1h-4zM22 16h6v1h-6zM29 16h2v1h-2zM32 16h6v1h-6zM16 17h3v1h-3zM22 17h7v1h-7zM31 17h7v1h-7zM16 18h3v1h-3zM21 18h17v1h-17zM15 19h3v1h-3zM21 19h17v1h-17zM15 20h3v1h-3zM20 20h24v1h-24zM14 21h4v1h-4zM20 21h24v1h-24zM14 22h3v1h-3zM20 22h15v1h-15zM37 22h6v1h-6zM14 23h3v1h-3zM19 23h15v1h-15zM36 23h6v1h-6zM13 24h4v1h-4zM19 24h15v1h-15zM36 24h5v1h-5zM13 25h20v1h-20zM35 25h5v1h-5zM24 26h9v1h-9zM35 26h4v1h-4zM25 27h7v1h-7zM34 27h4v1h-4zM25 28h7v1h-7zM34 28h3v1h-3zM26 29h5v1h-5zM33 29h4v1h-4zM26 30h5v1h-5zM33 30h3v1h-3zM26 31h4v1h-4zM32 31h3v1h-3zM26 32h4v1h-4zM32 32h2v1h-2zM26 33h3v1h-3zM31 33h2v1h-2zM25 34h4v1h-4zM31 34h1v1h-1zM25 35h3v1h-3zM30 35h1v1h-1zM25 36h3v1h-3zM24 37h3v1h-3zM24 38h3v1h-3zM24 39h2v1h-2zM24 40h3v1h-3zM23 41h3v1h-3zM23 42h2v1h-2zM23 43h1v1h-1z"),
    ),
    PixelLayer(
        Color(0xFFF2B51F),
        parsePixelRuns("M44 3h1v1h-1zM44 4h1v1h-1zM43 5h1v1h-1zM42 6h2v1h-2zM42 7h1v1h-1zM41 8h1v1h-1zM41 9h1v1h-1zM40 10h1v1h-1zM39 11h2v1h-2zM39 12h1v1h-1zM38 13h1v1h-1zM44 20h2v1h-2zM44 21h1v1h-1zM43 22h1v1h-1zM42 23h2v1h-2zM41 24h2v1h-2zM12 25h1v1h-1zM40 25h2v1h-2zM12 26h12v1h-12zM39 26h2v1h-2zM13 27h12v1h-12zM38 27h2v1h-2zM24 28h1v1h-1zM37 28h2v1h-2zM37 29h1v1h-1zM36 30h1v1h-1zM35 31h2v1h-2zM34 32h2v1h-2zM33 33h2v1h-2zM32 34h2v1h-2zM31 35h2v1h-2zM30 36h2v1h-2zM29 37h2v1h-2zM29 38h1v1h-1zM28 39h1v1h-1zM27 40h2v1h-2zM26 41h2v1h-2zM25 42h2v1h-2zM24 43h2v1h-2zM23 44h2v1h-2zM22 45h2v1h-2zM22 46h1v1h-1z"),
    ),
    PixelLayer(
        Color(0xFFFF8A2A),
        parsePixelRuns("M45 5h2v1h-2zM45 6h2v1h-2zM44 7h2v1h-2zM43 8h2v1h-2zM43 9h2v1h-2zM42 10h2v1h-2zM42 11h2v1h-2zM41 12h2v1h-2zM40 13h2v1h-2zM40 14h2v1h-2zM39 15h2v1h-2zM39 16h2v1h-2zM45 22h3v1h-3zM45 23h2v1h-2zM44 24h2v1h-2zM43 25h2v1h-2zM42 26h2v1h-2zM41 27h3v1h-3zM40 28h3v1h-3zM14 29h10v1h-10zM39 29h3v1h-3zM38 30h3v1h-3zM38 31h2v1h-2zM37 32h2v1h-2zM36 33h2v1h-2zM35 34h2v1h-2zM34 35h3v1h-3zM33 36h3v1h-3zM32 37h3v1h-3zM31 38h3v1h-3zM30 39h3v1h-3zM30 40h2v1h-2zM29 41h2v1h-2zM28 42h2v1h-2zM27 43h2v1h-2zM26 44h3v1h-3zM25 45h3v1h-3zM24 46h3v1h-3zM23 47h4v1h-4z"),
    ),
    PixelLayer(
        Color(0xFFFFF7C2),
        parsePixelRuns("M24 6h2v1h-2zM23 7h3v1h-3zM23 8h2v1h-2zM22 9h2v1h-2zM22 10h1v1h-1zM22 11h1v1h-1zM21 12h2v1h-2zM21 13h2v1h-2zM20 14h1v1h-1zM20 15h2v1h-2zM20 16h2v1h-2zM19 17h3v1h-3zM19 18h2v1h-2zM18 19h3v1h-3zM18 20h2v1h-2zM18 21h2v1h-2zM17 22h3v1h-3zM35 22h2v1h-2zM17 23h2v1h-2zM34 23h2v1h-2zM17 24h2v1h-2zM34 24h2v1h-2zM33 25h2v1h-2zM33 26h2v1h-2zM32 27h2v1h-2zM32 28h2v1h-2zM31 29h2v1h-2zM31 30h2v1h-2zM30 31h2v1h-2zM30 32h2v1h-2zM29 33h2v1h-2zM29 34h2v1h-2zM28 35h2v1h-2zM28 36h2v1h-2zM27 37h2v1h-2zM27 38h2v1h-2zM26 39h2v1h-2z"),
    ),
    PixelLayer(
        Color(0xFFE0661A),
        parsePixelRuns("M46 7h1v1h-1zM45 8h1v1h-1zM44 10h1v1h-1zM43 12h1v1h-1zM42 13h1v1h-1zM41 15h1v1h-1zM39 17h2v1h-2zM47 23h1v1h-1zM46 24h1v1h-1zM45 25h1v1h-1zM44 26h1v1h-1zM43 28h1v1h-1zM42 29h1v1h-1zM14 30h10v1h-10zM41 30h1v1h-1zM40 31h1v1h-1zM39 32h1v1h-1zM38 33h1v1h-1zM37 34h1v1h-1zM36 36h1v1h-1zM35 37h1v1h-1zM34 38h1v1h-1zM33 39h1v1h-1zM32 40h1v1h-1zM31 41h1v1h-1zM30 42h1v1h-1zM29 43h1v1h-1zM28 45h1v1h-1zM27 46h1v1h-1z"),
    ),
    PixelLayer(Color(0xFFFFFFFF), parsePixelRuns("M24 10h1v1h-1zM34 10h1v1h-1z")),
    PixelLayer(Color(0xFFFF9A6B), parsePixelRuns("M21 14h3v1h-3zM36 14h3v1h-3z")),
)

/**
 * Infinite-DPI crisp Pixel-Bolt mascot with a precisely measured silhouette-hugging glow.
 * Reads animation state strictly inside `graphicsLayer` and `Canvas` (zero recomposition per frame)
 * and pauses automatically under `Nhako.reducedMotion || Nhako.still`.
 */
@Composable
fun PixelBoltMascot(
    size: Dp,
    modifier: Modifier = Modifier,
    glow: Boolean = true,
    status: MascotStatus = MascotStatus.Idle,
    animated: Boolean = true,
    contentDescriptionText: String? = "Beam",
) {
    val active = animated && !Nhako.reducedMotion && !Nhako.still
    val duration = when (status) {
        MascotStatus.Idle -> 2400
        MascotStatus.Sending -> 950
        MascotStatus.Receiving -> 1150
        MascotStatus.Done -> 1400
    }
    val phase = loopFloat(
        on = active,
        from = 0f,
        to = 1f,
        spec = infiniteRepeatable(tween(duration, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "pixelBoltPhase",
    )

    val (outerGlowColor, tightGlowColor) = when (status) {
        MascotStatus.Idle -> Color(0xFFFFD447) to Color(0xFFFFF08A)
        MascotStatus.Sending -> Color(0xFF429BFF) to Color(0xFFA8D8FF)
        MascotStatus.Receiving -> Color(0xFF22C997) to Color(0xFF99F6E4)
        MascotStatus.Done -> Color(0xFF4ADE80) to Color(0xFFBBF7D0)
    }

    val canvasSize = if (glow) size * 1.48f else size
    val silhouettePath = remember { NativePath() }
    val outerPaint = remember { NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply { style = NativePaint.Style.FILL } }
    val tightPaint = remember { NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply { style = NativePaint.Style.FILL } }
    val blurCache = remember { FloatArray(2) { -1f } }

    Box(
        modifier = modifier
            .size(canvasSize)
            .then(
                if (contentDescriptionText != null) {
                    Modifier.semantics {
                        contentDescription = contentDescriptionText
                        role = Role.Image
                    }
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                if (active) {
                    val p = phase.value
                    when (status) {
                        MascotStatus.Idle -> {
                            translationY = -7.dp.toPx() * p
                            val s = 1f + 0.015f * p
                            scaleX = s
                            scaleY = s
                        }
                        MascotStatus.Sending -> {
                            translationY = -9.dp.toPx() * p
                            translationX = 3.dp.toPx() * p
                            rotationZ = 3.5f * p
                            val s = 1f + 0.045f * p
                            scaleX = s
                            scaleY = s
                        }
                        MascotStatus.Receiving -> {
                            translationY = (-4.dp.toPx()) + 7.dp.toPx() * p
                            scaleX = 1.02f - 0.04f * p
                            scaleY = 0.98f + 0.04f * p
                        }
                        MascotStatus.Done -> {
                            translationY = -5.dp.toPx() * p
                            val s = 1f + 0.03f * p
                            scaleX = s
                            scaleY = s
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(canvasSize)) {
            val boltMaxW = size.toPx() * (GRID_W / GRID_H)
            val boltMaxH = size.toPx()
            val cell = minOf(boltMaxW / GRID_W, boltMaxH / GRID_H)
            val drawW = GRID_W * cell
            val drawH = GRID_H * cell
            val originX = (this.size.width - drawW) / 2f
            val originY = (this.size.height - drawH) / 2f

            if (glow) {
                val outerBlur = (cell * 4.8f).coerceAtLeast(2f)
                val tightBlur = (cell * 2.1f).coerceAtLeast(1f)
                if (blurCache[0] != outerBlur) {
                    outerPaint.maskFilter = BlurMaskFilter(outerBlur, BlurMaskFilter.Blur.NORMAL)
                    blurCache[0] = outerBlur
                }
                if (blurCache[1] != tightBlur) {
                    tightPaint.maskFilter = BlurMaskFilter(tightBlur, BlurMaskFilter.Blur.NORMAL)
                    blurCache[1] = tightBlur
                }

                silhouettePath.rewind()
                SilhouettePoints.forEachIndexed { idx, (gx, gy) ->
                    val px = originX + (gx - GRID_MIN_X) * cell
                    val py = originY + (gy - GRID_MIN_Y) * cell
                    if (idx == 0) silhouettePath.moveTo(px, py) else silhouettePath.lineTo(px, py)
                }
                silhouettePath.close()

                val pulse = if (active) 0.85f + 0.15f * phase.value else 0.92f
                outerPaint.color = outerGlowColor.copy(alpha = 0.56f * pulse).toArgb()
                tightPaint.color = tightGlowColor.copy(alpha = 0.34f * pulse).toArgb()

                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawPath(silhouettePath, outerPaint)
                    canvas.nativeCanvas.drawPath(silhouettePath, tightPaint)
                }
            }

            // Crisp pixel-bolt vector geometry (overlapping by 0.4px prevents subpixel hairlines)
            val pad = 0.4f
            for (layer in PixelBoltLayers) {
                val col = layer.color
                for (r in layer.runs) {
                    val left = originX + (r.x - GRID_MIN_X) * cell
                    val top = originY + (r.y - GRID_MIN_Y) * cell
                    drawRect(
                        color = col,
                        topLeft = Offset(left, top),
                        size = Size(r.w * cell + pad, r.h * cell + pad),
                    )
                }
            }
        }
    }
}
