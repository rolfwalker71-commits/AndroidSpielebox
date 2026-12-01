package ch.rolfwalker.spielebox.nonogram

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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.animationTime
import ch.rolfwalker.spielebox.core.bounceClick
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Eigene Kopfzeile wie die iOS-Toolbar: Zurück, Titel mit Untertitel, Menü. */
@Composable
internal fun GameTopBar(
    title: String,
    tint: Color,
    onBack: () -> Unit,
    subtitle: @Composable () -> Unit,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Zurück", tint = tint)
        }
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            subtitle()
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            IconButton(onClick = { open = true }) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "Menü", tint = tint)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                menu { open = false }
            }
        }
    }
}

/** Menüeintrag mit Haken, wie ein `Toggle` im iOS-Menü. */
@Composable
internal fun ToggleMenuItem(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(title) },
        leadingIcon = {
            if (checked) Icon(Icons.Rounded.Check, contentDescription = null) else Spacer(Modifier.size(24.dp))
        },
        onClick = { onChange(!checked) },
    )
}

@Composable
internal fun MenuItem(title: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(title) }, leadingIcon = { Icon(icon, contentDescription = null) }, onClick = onClick)
}

/** Werkzeugknopf: Symbol über Titel, farbig getönt, 58 dp hoch. */
@Composable
internal fun ToolButton(
    icon: ImageVector,
    title: String,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .bounceClick(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .height(58.dp)
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.5.dp, color.copy(alpha = 0.5f), shape)
            .semantics { contentDescription = title },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** «Pausiert» mit Weiter-Knopf über dem verschwommenen Spielfeld. */
@Composable
internal fun PauseOverlay(tint: Color, onResume: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = tint, modifier = Modifier.size(72.dp))
            Text("Pausiert", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
            Button(onClick = onResume, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White)) {
                Text("Weiter", fontSize = 17.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
        }
    }
}

/** Siegesanzeige wie `WinView` in iOS (dort als Blatt, hier bildschirmfüllend). */
@Composable
internal fun WinOverlay(
    title: String,
    icon: ImageVector,
    lines: List<String>,
    tint: Color,
    newTitle: String?,
    onNew: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 120f)) }
    val pink = Theme.pink
    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Backdrop(tint = tint)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.height(200.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SunRays(tint, Modifier.size(300.dp).alpha(pop.value.coerceIn(0f, 1f)))
                Box(
                    Modifier.size(112.dp)
                        .scale(0.2f + 0.8f * pop.value)
                        .rotate(-25f * (1f - pop.value))
                        .shadow(14.dp, CircleShape, ambientColor = tint, spotColor = tint)
                        .background(Brush.linearGradient(listOf(tint, pink)), CircleShape)
                        .border(4.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(60.dp))
                }
                Sparkles(Modifier.size(260.dp).alpha(pop.value.coerceIn(0f, 1f)))
            }
            Text(title, fontSize = 32.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (l in lines) Text(l, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.secondary)
            }
            Column(
                Modifier.padding(top = 6.dp).widthIn(min = 220.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (newTitle != null) {
                    Button(
                        onClick = onNew,
                        modifier = Modifier.heightIn(min = 50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White),
                    ) { Text(newTitle, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 12.dp)) }
                }
                Button(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tint.copy(alpha = 0.16f), contentColor = tint),
                ) { Text("Zur Übersicht", fontSize = 17.sp, modifier = Modifier.padding(horizontal = 12.dp)) }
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
            val p = Path().apply {
                moveTo(c.x, c.y)
                val steps = 8
                for (s in 0..steps) {
                    val a = a0 + PI / 14 * s / steps
                    lineTo(c.x + (cos(a) * r).toFloat(), c.y + (sin(a) * r).toFloat())
                }
                close()
            }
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
        for (k in 0 until 8) {
            val a = t * 0.6 + k / 8.0 * 2 * PI
            val rad = size.width * (0.36 + 0.06 * sin(t * 2 + k))
            val px = c.x + (cos(a) * rad).toFloat()
            val py = c.y + (sin(a) * rad).toFloat()
            val s = ((5 + 5 * max(0.0, sin(t * 3 + k * 1.7))) * density).toFloat()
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

