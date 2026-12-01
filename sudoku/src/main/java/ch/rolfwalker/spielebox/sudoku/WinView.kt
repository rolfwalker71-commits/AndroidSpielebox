package ch.rolfwalker.spielebox.sudoku

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.animationTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Siegesbildschirm (wie `WinView` der iOS-App, dort als nicht wegwischbares Blatt). */
@Composable
internal fun WinView(
    title: String,
    lines: List<String>,
    tint: Color,
    newTitle: String?,
    onNew: () -> Unit,
    onClose: () -> Unit,
    icon: ImageVector = Icons.Rounded.Verified,
) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 110f)) }
    BackHandler { onClose() }
    val pink = Theme.pink
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Backdrop(tint = tint)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.height(200.dp), contentAlignment = Alignment.Center) {
                val p = pop.value
                SunRays(tint, Modifier.size(300.dp).graphicsLayer { alpha = p.coerceIn(0f, 1f) })
                Box(
                    Modifier
                        .size(112.dp)
                        .graphicsLayer {
                            val s = 0.2f + 0.8f * p
                            scaleX = s; scaleY = s
                            rotationZ = -25f * (1f - p)
                        }
                        .shadow(14.dp, CircleShape, ambientColor = tint.copy(alpha = 0.5f), spotColor = tint.copy(alpha = 0.5f))
                        .background(Brush.linearGradient(listOf(tint, pink)), CircleShape)
                        .border(4.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
                }
                Sparkles(Modifier.size(260.dp).graphicsLayer { alpha = p.coerceIn(0f, 1f) })
            }
            Text(title, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, textAlign = TextAlign.Center)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (l in lines) Text(l, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.secondary)
            }
            Column(
                Modifier.padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (newTitle != null) {
                    Button(onClick = onNew, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White)) {
                        Text(newTitle, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                OutlinedButton(
                    onClick = onClose,
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = tint.copy(alpha = 0.15f), contentColor = tint),
                ) {
                    Text("Zur Übersicht", fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
        }
        Confetti()
    }
}

/** Langsam drehende Lichtstrahlen hinter dem Siegeszeichen. */
@Composable
private fun SunRays(color: Color, modifier: Modifier) {
    val t = animationTime()
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.width / 2
        val brush = Brush.radialGradient(
            0f to color.copy(alpha = 0.45f), (30.dp.toPx() / r) to color.copy(alpha = 0.45f), 1f to Color.Transparent,
            center = c, radius = r,
        )
        for (i in 0 until 14) {
            val a0 = t * 0.25 + i / 14.0 * 2 * PI
            val p = Path()
            p.moveTo(c.x, c.y)
            p.arcTo(
                rect = androidx.compose.ui.geometry.Rect(c - Offset(r, r), Size(2 * r, 2 * r)),
                startAngleDegrees = Math.toDegrees(a0).toFloat(),
                sweepAngleDegrees = Math.toDegrees(PI / 14).toFloat(),
                forceMoveTo = false,
            )
            p.close()
            drawPath(p, brush)
        }
    }
}

/** Funkelnde Sterne, die um das Siegeszeichen kreisen. */
@Composable
private fun Sparkles(modifier: Modifier) {
    val t = animationTime()
    val sun = Theme.sun
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val d = density
        for (k in 0 until 8) {
            val a = t * 0.6 + k / 8.0 * 2 * PI
            val rad = size.width * (0.36 + 0.06 * sin(t * 2 + k))
            val px = (c.x + cos(a) * rad).toFloat()
            val py = (c.y + sin(a) * rad).toFloat()
            val s = ((5 + 5 * max(0.0, sin(t * 3 + k * 1.7))) * d).toFloat()
            val star = Path().apply {
                moveTo(px, py - s); lineTo(px + s * 0.25f, py - s * 0.25f)
                lineTo(px + s, py); lineTo(px + s * 0.25f, py + s * 0.25f)
                lineTo(px, py + s); lineTo(px - s * 0.25f, py + s * 0.25f)
                lineTo(px - s, py); lineTo(px - s * 0.25f, py - s * 0.25f)
                close()
            }
            drawPath(star, if (k % 2 == 0) sun else Color.White)
        }
    }
}
