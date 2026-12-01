package ch.rolfwalker.spielebox.viergewinnt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp

internal val discRed = Color(0.90f, 0.18f, 0.22f)
internal val discYellow = Color(1.0f, 0.80f, 0.10f)

/** Scheibe mit Glanz und Rand, Mittelpunkt [center], Durchmesser [size] (px). Wie `DiscArt` in iOS. */
internal fun DrawScope.drawDisc(player: Int, center: Offset, size: Float, alpha: Float = 1f) {
    val light = if (player == 1) Color(1.0f, 0.60f, 0.58f) else Color(1.0f, 0.95f, 0.60f)
    val base = if (player == 1) Color(0.90f, 0.18f, 0.22f) else Color(1.0f, 0.80f, 0.10f)
    val dark = if (player == 1) Color(0.60f, 0.07f, 0.12f) else Color(0.82f, 0.55f, 0.0f)
    val r = size / 2
    val tl = center - Offset(r, r)
    // Schatten
    drawCircle(Color.Black.copy(alpha = 0.16f * alpha), radius = r + density * 1.2f, center = center + Offset(0f, density * 1.2f))
    drawCircle(
        Brush.radialGradient(listOf(light, base, dark), center = tl + Offset(size * 0.35f, size * 0.3f), radius = size * 0.75f),
        radius = r, center = center, alpha = alpha,
    )
    val sw1 = size * 0.05f
    drawCircle(dark.copy(alpha = 0.55f), radius = r - size * 0.17f, center = center, style = Stroke(sw1), alpha = alpha)
    val sw2 = size * 0.02f
    drawCircle(light.copy(alpha = 0.5f), radius = r - size * 0.2f, center = center - Offset(size * 0.012f, size * 0.012f), style = Stroke(sw2), alpha = alpha)
    val hc = center + Offset(-size * 0.2f, -size * 0.24f)
    rotate(-35f, pivot = hc) {
        val w = size * 0.3f
        val h = size * 0.17f
        drawOval(Color.White.copy(alpha = 0.18f), topLeft = hc - Offset(w / 2 + 1.2f * density, h / 2 + 1.2f * density), size = Size(w + 2.4f * density, h + 2.4f * density), alpha = alpha)
        drawOval(Color.White.copy(alpha = 0.36f), topLeft = hc - Offset(w / 2, h / 2), size = Size(w, h), alpha = alpha)
    }
}

/** Einzelne Scheibe als Composable (Legende, Anzeigen). */
@Composable
fun DiscArt(player: Int, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawDisc(player, center, this.size.minDimension) }
}

/** Nur die 42 Kreise (Hintergrund der Löcher), Ursprung = oben links am Brett. */
internal fun DrawScope.drawHoles(cell: Float, origin: Offset) {
    val d = cell * 0.84f
    val color = Color(0.06f, 0.09f, 0.26f).copy(alpha = 0.78f)
    for (r in 0 until 6) for (c in 0 until 7) {
        drawOval(color, topLeft = origin + Offset(c * cell + (cell - d) / 2, r * cell + (cell - d) / 2), size = Size(d, d))
    }
}

/** Blaues Brett mit 42 runden Löchern (Even-Odd-Füllung) und plastischen Rändern. */
internal fun DrawScope.drawFrame(cell: Float, origin: Offset) {
    val w = cell * 7
    val h = cell * 6
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(RoundRect(origin.x, origin.y, origin.x + w, origin.y + h, CornerRadius(cell * 0.25f)))
        val d = cell * 0.84f
        for (r in 0 until 6) for (c in 0 until 7) {
            val x = origin.x + c * cell + (cell - d) / 2
            val y = origin.y + r * cell + (cell - d) / 2
            addOval(androidx.compose.ui.geometry.Rect(x, y, x + d, y + d))
        }
    }
    drawPath(path, Brush.linearGradient(listOf(Color(0.25f, 0.48f, 0.98f), Color(0.08f, 0.22f, 0.68f)), start = origin, end = origin + Offset(w, h)))
    // Ränder der Löcher: Schatten oben links, Glanz unten rechts
    val d = cell * 0.84f
    for (r in 0 until 6) for (c in 0 until 7) {
        val tl = origin + Offset(c * cell + (cell - d) / 2, r * cell + (cell - d) / 2)
        drawOval(
            Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.White.copy(alpha = 0.35f)), start = tl, end = tl + Offset(d, d)),
            topLeft = tl, size = Size(d, d), style = Stroke(cell * 0.05f),
        )
    }
    // Glanzkante oben am Brett
    val inset = 2 * density
    drawRoundRect(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), start = origin, end = origin + Offset(w, h)),
        topLeft = origin + Offset(inset, inset), size = Size(w - 2 * inset, h - 2 * inset),
        cornerRadius = CornerRadius(cell * 0.25f), style = Stroke(2 * density),
    )
}
