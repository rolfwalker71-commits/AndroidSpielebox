package ch.rolfwalker.spielebox.solitaire

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import ch.rolfwalker.spielebox.core.Theme
import kotlin.math.roundToInt

/** Rot der Karten (wie iOS 0.82/0.11/0.16). */
internal val CardRed = Color(0.82f, 0.11f, 0.16f)
internal val CardBlack = Color(0.10f, 0.10f, 0.10f)

/** Farbsymbol als Text, mit Textdarstellung (U+FE0E), damit Android kein Emoji zeichnet. */
internal fun suitGlyph(suit: Int): String = Cards.suitSymbols[suit] + "︎"

/** Setzt die Mitte des Elements auf (x, y) innerhalb des Elternelements (wie `.position` in SwiftUI). */
internal fun Modifier.centerAt(x: Dp, y: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        p.place((x.toPx() - p.width / 2f).roundToInt(), (y.toPx() - p.height / 2f).roundToInt())
    }
}

/** Umriss mittig auf der Kante (wie `.stroke` in SwiftUI: halb innen, halb aussen). */
internal fun Modifier.edgeStroke(width: Dp, color: Color, corner: Dp): Modifier = drawWithContent {
    drawContent()
    val r = corner.toPx()
    drawRoundRect(color, cornerRadius = CornerRadius(r, r), style = Stroke(width.toPx()))
}

/** Text ohne Schriftzwischenraum, damit er genau um seine Mitte sitzt. */
@Composable
internal fun Glyph(text: String, size: Dp, color: Color, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) {
    val sp: TextUnit = with(LocalDensity.current) { size.toSp() }
    Text(
        text, modifier = modifier, color = color,
        style = TextStyle(
            fontSize = sp, fontWeight = weight, lineHeight = sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        ),
        maxLines = 1, softWrap = false,
    )
}

// Aufstellung der Symbole: (x, y) in 0…1 innerhalb der Symbolfläche.
private val pipLayouts: Map<Int, List<Pair<Float, Float>>> = run {
    val l = 0f; val c = 0.5f; val r = 1f
    mapOf(
        1 to listOf(c to 0.5f),
        2 to listOf(c to 0f, c to 1f),
        3 to listOf(c to 0f, c to 0.5f, c to 1f),
        4 to listOf(l to 0f, r to 0f, l to 1f, r to 1f),
        5 to listOf(l to 0f, r to 0f, c to 0.5f, l to 1f, r to 1f),
        6 to listOf(l to 0f, r to 0f, l to 0.5f, r to 0.5f, l to 1f, r to 1f),
        7 to listOf(l to 0f, r to 0f, c to 0.25f, l to 0.5f, r to 0.5f, l to 1f, r to 1f),
        8 to listOf(l to 0f, r to 0f, c to 0.25f, l to 0.5f, r to 0.5f, c to 0.75f, l to 1f, r to 1f),
        9 to listOf(l to 0f, r to 0f, l to 1f / 3, r to 1f / 3, c to 0.5f, l to 2f / 3, r to 2f / 3, l to 1f, r to 1f),
        10 to listOf(l to 0f, r to 0f, c to 1f / 6, l to 1f / 3, r to 1f / 3, l to 2f / 3, r to 2f / 3, c to 5f / 6, l to 1f, r to 1f),
    )
}

/** Spielkarte mit Vorder- und Rückseite; dreht sich beim Auf- und Zudecken um die senkrechte Achse. */
@Composable
fun PlayingCard(id: Int, faceUp: Boolean, width: Dp, glow: Boolean = false, modifier: Modifier = Modifier) {
    val height = width * 1.42f
    val corner = width * 0.11f
    val shape = RoundedCornerShape(corner)
    val angle by animateFloatAsState(if (faceUp) 0f else 180f, tween(380, easing = FastOutSlowInEasing), label = "flip")
    val sun = Theme.sun
    val density = LocalDensity.current.density
    Box(
        modifier
            .size(width, height)
            .semantics { contentDescription = if (faceUp) Cards.name(id) else "Verdeckte Karte" }
            .graphicsLayer {
                rotationY = angle
                cameraDistance = 6f * density * width.value / 10f + 8f * density
            }
            .shadow(if (glow) 7.dp else 2.dp, shape, clip = false,
                ambientColor = if (glow) sun else Color.Black, spotColor = if (glow) sun else Color.Black)
            .edgeStroke(if (glow) 3.5.dp else 0.8.dp, if (glow) sun else Color.Black.copy(alpha = 0.28f), corner),
    ) {
        if (angle < 90f) CardFace(id, width, height, corner)
        else Box(Modifier.graphicsLayer { scaleX = -1f }) { CardBack(width, height, corner) }
    }
}

@Composable
private fun CardFace(id: Int, width: Dp, height: Dp, corner: Dp) {
    val ink = if (Cards.isRed(id)) CardRed else CardBlack
    val rank = Cards.rank(id)
    val suit = suitGlyph(Cards.suit(id))
    val areaX = width * 0.37f; val areaW = width * 0.26f
    val areaY = height * 0.24f; val areaH = height * 0.52f
    Box(
        Modifier.size(width, height).clip(RoundedCornerShape(corner))
            .background(Brush.verticalGradient(listOf(Color.White, Color(0.95f, 0.95f, 0.95f)))),
    ) {
        Box(Modifier.fillMaxSize().padding(width * 0.035f).border(1.dp, ink.copy(alpha = 0.12f), RoundedCornerShape(corner * 0.7f)))
        CornerIndex(id, suit, ink, width, Modifier.centerAt(width * 0.16f, width * 0.26f))
        CornerIndex(id, suit, ink, width, Modifier.centerAt(width - width * 0.16f, height - width * 0.26f).rotate(180f))
        when {
            rank > 10 -> {
                // Bildkarten: Rahmen mit Krone, Stern oder Schild
                val frame = RoundedCornerShape(width * 0.07f)
                Box(
                    Modifier.centerAt(width / 2, height / 2).size(width * 0.56f, height * 0.52f)
                        .background(ink.copy(alpha = 0.07f), frame).border(1.2.dp, ink.copy(alpha = 0.35f), frame),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(width * 0.04f)) {
                        when (rank) {
                            13 -> Crown(ink, Modifier.size(width * 0.34f, width * 0.28f))
                            12 -> Icon(Icons.Filled.Stars, null, tint = ink, modifier = Modifier.size(width * 0.32f))
                            else -> Icon(Icons.Filled.Shield, null, tint = ink, modifier = Modifier.size(width * 0.32f))
                        }
                        Glyph(suit, width * 0.26f, ink)
                    }
                }
            }
            rank == 1 -> Glyph(suit, width * 0.62f, ink, modifier = Modifier.centerAt(width / 2, height / 2))
            else -> {
                val pips = pipLayouts[rank] ?: emptyList()
                val size = width * (if (rank > 8) 0.17f else 0.2f)
                for ((px, py) in pips) {
                    Glyph(suit, size, ink, modifier = Modifier.centerAt(areaX + areaW * px, areaY + areaH * py).rotate(if (py > 0.5f) 180f else 0f))
                }
            }
        }
    }
}

@Composable
private fun CornerIndex(id: Int, suit: String, ink: Color, width: Dp, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Glyph(Cards.rankText(id), width * 0.28f, ink, FontWeight.ExtraBold)
        Glyph(suit, width * 0.24f, ink, FontWeight.Bold)
    }
}

/** Krone für den König (SF Symbol `crown.fill` gibt es bei Material nicht). */
@Composable
private fun Crown(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.05f, h * 0.28f)
            lineTo(w * 0.30f, h * 0.55f)
            lineTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.70f, h * 0.55f)
            lineTo(w * 0.95f, h * 0.28f)
            lineTo(w * 0.86f, h * 0.80f)
            lineTo(w * 0.14f, h * 0.80f)
            close()
        }
        drawPath(p, color)
        drawRect(color, topLeft = Offset(w * 0.14f, h * 0.86f), size = androidx.compose.ui.geometry.Size(w * 0.72f, h * 0.12f))
        drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.05f, h * 0.22f))
        drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.50f, h * 0.08f))
        drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.95f, h * 0.22f))
    }
}

@Composable
private fun CardBack(width: Dp, height: Dp, corner: Dp) {
    val sky = Theme.sky
    val puzzle = Theme.puzzle
    Box(
        Modifier.size(width, height).clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(sky, puzzle))),
        contentAlignment = Alignment.Center,
    ) {
        // Rautenmuster
        Canvas(Modifier.fillMaxSize().padding(width * 0.07f).clip(RoundedCornerShape(corner * 0.8f))) {
            val step = size.width / 5
            val c = Color.White.copy(alpha = 0.16f)
            val sw = 1.dp.toPx()
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(c, Offset(x, 0f), Offset(x + size.height, size.height), sw)
                drawLine(c, Offset(x + size.height, 0f), Offset(x, size.height), sw)
                x += step
            }
        }
        Box(Modifier.fillMaxSize().padding(width * 0.07f).border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(width * 0.07f)))
        Icon(Icons.Filled.AutoAwesome, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(width * 0.40f))
    }
}
