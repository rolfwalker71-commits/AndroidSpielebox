package ch.rolfwalker.spielebox.solitaire

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.animationTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Gewonnen-Blatt, wie `WinView` in iOS (Vollbild, nicht wegwischbar). */
@Composable
internal fun SolitaireWinView(
    title: String,
    icon: @Composable () -> Unit,
    lines: List<String>,
    tint: Color,
    newTitle: String?,
    onNew: () -> Unit,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        val pop = remember { Animatable(0f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 110f)) }
        val pink = Theme.pink
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Backdrop(tint = tint)
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                // Handy quer: Zeichen links, Text und Knöpfe rechts, damit alles ohne Scrollen sichtbar ist.
                val wide = maxWidth > maxHeight && maxHeight < 520.dp
                val badge = @Composable {
                    Box(Modifier.height(200.dp), contentAlignment = Alignment.Center) {
                        SunRays(tint, Modifier.size(300.dp).graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) })
                        Box(
                            Modifier.size(112.dp)
                                .graphicsLayer {
                                    val s = 0.2f + 0.8f * pop.value
                                    scaleX = s; scaleY = s; rotationZ = -25f * (1 - pop.value)
                                }
                                .shadow(14.dp, CircleShape, ambientColor = tint, spotColor = tint)
                                .background(Brush.linearGradient(listOf(tint, pink)), CircleShape)
                                .border(4.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { icon() }
                        Sparkles(tint, Modifier.size(260.dp).graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) })
                    }
                }
                val texts = @Composable {
                    Text(title, fontSize = 32.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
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
                                Text(newTitle, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(onClick = onClose, border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = tint.copy(alpha = 0.15f), contentColor = tint)) {
                            Text("Zur Übersicht", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (wide) {
                    Row(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        badge()
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { texts() }
                    }
                } else {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        badge()
                        texts()
                    }
                }
            }
            Confetti()
        }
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
            val p = Path().apply {
                moveTo(c.x, c.y)
                arcTo(Rect(c, r), Math.toDegrees(a0).toFloat(), 180f / 14, false)
                close()
            }
            drawPath(p, brush)
        }
    }
}

/** Funkelnde Sterne, die um das Siegeszeichen kreisen. */
@Composable
private fun Sparkles(@Suppress("UNUSED_PARAMETER") color: Color, modifier: Modifier) {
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
