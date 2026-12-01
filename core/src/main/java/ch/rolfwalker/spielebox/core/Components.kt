package ch.rolfwalker.spielebox.core

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Gemeinsamer Speicher, von der App bereitgestellt. */
val LocalStore = staticCompositionLocalOf<Store> { error("Kein Store bereitgestellt") }

/** Laufende Zeit in Sekunden für Animationen (wie `TimelineView(.animation)`). */
@Composable
fun animationTime(): Double {
    var nanos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { nanos = it - start }
    }
    return nanos / 1e9
}

/** Heller, bunter Hintergrund mit weichen, langsam schwebenden Farbflächen. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, tint: Color = Theme.puzzle) {
    val paper = Theme.paper
    val pink = Theme.pink
    val sun = Theme.sun
    val mint = Theme.mint
    val t = animationTime()
    Canvas(modifier.fillMaxSize()) {
        drawRect(paper)
        drawRect(Brush.linearGradient(listOf(tint.copy(alpha = 0.20f), pink.copy(alpha = 0.07f), sun.copy(alpha = 0.12f)),
            start = Offset.Zero, end = Offset(size.width, size.height)))
        val c = Offset(size.width / 2, size.height / 2)
        val d = density
        fun circle(color: Color, diameter: Float, x: Double, y: Double) {
            drawCircle(color, radius = diameter * d / 2, center = c + Offset((x * d).toFloat(), (y * d).toFloat()))
        }
        circle(tint.copy(alpha = 0.13f), 340f, 150 + sin(t * 0.17) * 26, -330 + cos(t * 0.13) * 22)
        circle(sun.copy(alpha = 0.14f), 240f, -170 + cos(t * 0.15) * 24, 300 + sin(t * 0.19) * 26)
        circle(mint.copy(alpha = 0.10f), 180f, 130 + sin(t * 0.21) * 20, 360 + cos(t * 0.16) * 20)
        circle(pink.copy(alpha = 0.07f), 130f, -140 + cos(t * 0.12) * 30, -180 + sin(t * 0.14) * 28)
    }
}

/** Federnder Druckeffekt mit Klick (wie `BounceStyle`). */
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "bounce")
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

/** Konfetti, fällt einmal über den Bildschirm. */
@Composable
fun Confetti(modifier: Modifier = Modifier, count: Int = 110) {
    val colors = Theme.confetti
    val bits = remember {
        val rng = SeededRandom.random()
        List(count) {
            floatArrayOf(
                rng.nextDoubleClosed(0.0, 1.0).toFloat(), -rng.nextDoubleClosed(20.0, 700.0).toFloat(),
                rng.nextDoubleClosed(140.0, 320.0).toFloat(), rng.nextDoubleClosed(1.0, 4.0).toFloat(),
                rng.nextDoubleClosed(0.0, 6.3).toFloat(), rng.nextDoubleClosed(-6.0, 6.0).toFloat(),
                rng.nextDoubleClosed(7.0, 14.0).toFloat(), rng.nextInt(0, colors.size).toFloat(),
            )
        }
    }
    val t = animationTime().toFloat()
    Canvas(modifier.fillMaxSize()) {
        val d = density
        for (b in bits) {
            val y = (b[1] + b[2] * t) * d
            if (y < -20 * d || y > size.height + 20 * d) continue
            val x = b[0] * size.width + sin(t * b[3] + b[4]) * 22 * d
            val s = b[6] * d
            translate(x, y) {
                rotate(Math.toDegrees((t * b[5] + b[4]).toDouble()).toFloat(), pivot = Offset.Zero) {
                    drawRoundRect(colors[b[7].toInt()], topLeft = Offset(-s / 2, -s / 3), size = Size(s, s * 0.66f), cornerRadius = CornerRadius(2 * d))
                }
            }
        }
    }
}

/** Runde farbige Marke mit Symbol. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.72f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
    }
}

/**
 * Grössenklasse für das Layout: Handy hochkant (compact), Handy quer / kleines Tablet (medium),
 * Tablet (expanded). Grenzen wie Material: 600 dp und 840 dp Breite.
 */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

val BoxWithConstraintsScope.widthClass: WidthClass
    get() = when {
        maxWidth < 600.dp -> WidthClass.COMPACT
        maxWidth < 840.dp -> WidthClass.MEDIUM
        else -> WidthClass.EXPANDED
    }

/** Querformat (breiter als hoch). */
val BoxWithConstraintsScope.isLandscape: Boolean get() = maxWidth > maxHeight
