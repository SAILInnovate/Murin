package app.waymark.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Exact 108 x 108 paths matching ic_launcher_background.xml and ic_launcher_foreground.xml,
 * so the launcher icon, system splash screen, entry animation, and in-app brand badges are identical.
 */
object MurinLogoPaths {
    val bgContours = listOf(
        "M-6,28 C18,22 38,32 60,24 C80,17 96,22 114,16",
        "M-6,38 C20,32 40,42 62,34 C82,27 98,32 114,26",
        "M-6,78 C18,84 42,74 66,81 C86,87 98,81 114,87",
        "M-6,88 C20,94 44,84 68,91 C88,97 100,91 114,97",
    )
    val rings = listOf(
        "M54,23 C71.5,22.5 84.5,36 84,54 C83.5,71.5 70.5,85 53,84.5 C36,84 24,71 24.5,54 C25,36.5 37,23.5 54,23 Z",
        "M54,30 C67.5,29.8 77.5,40.5 77.2,54 C76.9,67.5 66.8,78 53.3,77.6 C40.2,77.2 30.8,67 31.2,54 C31.6,41 41,30.2 54,30 Z",
    )
    const val RIDGE = "M37,65.5 L45.5,47 L54,58.5 L62.5,47 L71,65.5"
    const val STAR = "M54,34.5 Q54.9,38.1 58.5,39 Q54.9,39.9 54,43.5 Q53.1,39.9 49.5,39 Q53.1,38.1 54,34.5 Z"

    val ringColors = listOf(Color(0x5CF3EFE6), Color(0xA8F3EFE6))
    val ringWidths = listOf(1.45f, 1.55f)
}

/** Static Murin app mark inside a rounded tile, matching the launcher icon. */
@Composable
fun MurinBadge(size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val bg = remember { MurinLogoPaths.bgContours.map { PathParser().parsePathString(it).toPath() } }
    val rings = remember { MurinLogoPaths.rings.map { PathParser().parsePathString(it).toPath() } }
    val ridge = remember { PathParser().parsePathString(MurinLogoPaths.RIDGE).toPath() }
    val star = remember { PathParser().parsePathString(MurinLogoPaths.STAR).toPath() }
    val corner = (size.value * 0.28f).dp

    Canvas(modifier.size(size).clip(RoundedCornerShape(corner)).background(MurinPalette.PineDeep)) {
        val k = this.size.width / 108f
        scale(k, k, pivot = Offset.Zero) {
            bg.forEach { drawPath(it, MurinPalette.PineContour, style = Stroke(1.05f)) }
            rings.indices.forEach { i ->
                drawPath(rings[i], MurinLogoPaths.ringColors[i], style = Stroke(MurinLogoPaths.ringWidths[i], cap = StrokeCap.Round))
            }
            drawPath(ridge, MurinPalette.Parchment, style = Stroke(4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(star, MurinPalette.OchreGold)
        }
    }
}

/**
 * Seamless entry animation: starts on the exact Highland Pine ground and artwork geometry of the
 * launcher icon and system splash. Contour rings trace in, the Murin twin-peak 'M' draws across
 * the fells, the brass compass star blooms with a soft beacon ripple, and the wordmark settles in.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val bgLines = remember { MurinLogoPaths.bgContours.map { PathParser().parsePathString(it).toPath() } }
    val rings = remember { MurinLogoPaths.rings.map { PathParser().parsePathString(it).toPath() } }
    val ridge = remember { PathParser().parsePathString(MurinLogoPaths.RIDGE).toPath() }
    val star = remember { PathParser().parsePathString(MurinLogoPaths.STAR).toPath() }

    val ringMeasures = remember { rings.map { r -> PathMeasure().also { it.setPath(r, false) } } }
    val ridgeMeasure = remember { PathMeasure().also { it.setPath(ridge, false) } }

    val ringDraw = remember { List(2) { Animatable(0f) } }
    val ridgeDraw = remember { Animatable(0f) }
    val starScale = remember { Animatable(0f) }
    val beacon = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            rings.indices.forEach { i ->
                launch {
                    delay(80L + i * 170L)
                    ringDraw[i].animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                }
            }
            launch {
                delay(360)
                ridgeDraw.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            }
            launch {
                delay(820)
                starScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMediumLow))
            }
            launch {
                delay(860)
                beacon.animateTo(1f, tween(700, easing = LinearOutSlowInEasing))
            }
            launch {
                delay(920)
                title.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
            }
        }
        delay(420)
        fade.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(MurinPalette.PineDeep)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onFinished() },
    ) {
        // Full-bleed subtle upland contour texture matching the launcher background
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 108f
            val sy = size.height / 108f
            scale(sx, sy, pivot = Offset.Zero) {
                bgLines.forEach { drawPath(it, MurinPalette.PineContour.copy(alpha = 0.7f), style = Stroke(0.65f)) }
            }
        }

        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(236.dp)) {
                val k = size.width / 108f
                scale(k, k, pivot = Offset.Zero) {
                    // Topographic contour rings
                    rings.indices.forEach { i ->
                        val p = ringDraw[i].value
                        if (p > 0f) {
                            val seg = Path()
                            ringMeasures[i].getSegment(0f, ringMeasures[i].length * p, seg, true)
                            drawPath(seg, MurinLogoPaths.ringColors[i], style = Stroke(MurinLogoPaths.ringWidths[i], cap = StrokeCap.Round))
                        }
                    }

                    // Murin twin-peak 'M' ridge
                    val rp = ridgeDraw.value
                    if (rp > 0f) {
                        val seg = Path()
                        ridgeMeasure.getSegment(0f, ridgeMeasure.length * rp, seg, true)
                        drawPath(seg, MurinPalette.Parchment, style = Stroke(4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }

                    // Soft golden beacon ripple around the compass star
                    val b = beacon.value
                    if (b > 0f) {
                        drawCircle(
                            color = MurinPalette.OchreGold.copy(alpha = (1f - b) * 0.65f),
                            radius = 3.5f + b * 22f,
                            center = Offset(54f, 39f),
                            style = Stroke(1.3f),
                        )
                    }

                    // Burnished ochre 4-point compass star
                    val s = starScale.value
                    if (s > 0.01f) {
                        scale(s, s, pivot = Offset(54f, 39f)) {
                            drawPath(star, MurinPalette.OchreGold)
                        }
                    }
                }
            }

            Text(
                text = "MURIN",
                modifier = Modifier
                    .padding(top = 6.dp)
                    .graphicsLayer { alpha = title.value; translationY = (1f - title.value) * 12f },
                color = MurinPalette.Parchment,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 6.sp,
            )

            Box(
                Modifier
                    .padding(top = 10.dp)
                    .width(28.dp)
                    .height(1.5.dp)
                    .graphicsLayer { alpha = title.value * 0.85f; scaleX = title.value }
                    .background(MurinPalette.OchreGold, RoundedCornerShape(1.dp)),
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = "OFFLINE MAPS · GREAT BRITAIN",
                modifier = Modifier.graphicsLayer { alpha = title.value * 0.72f },
                color = MurinPalette.Parchment,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.2.sp,
            )
        }
    }
}
