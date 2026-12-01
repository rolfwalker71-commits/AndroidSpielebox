package ch.rolfwalker.spielebox.schiffe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import ch.rolfwalker.spielebox.core.animationTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pseudozufall aus Zahlen (0…1), für gleichbleibende Partikel. */
private fun rnd(i: Int, salt: Double = 0.0): Double {
    val v = sin(i * 12.9898 + salt * 78.233) * 43758.5453
    return v - floor(v)
}

// iOS-Systemfarben
private val iosOrange = Color(1f, 0.584f, 0f)
private val iosYellow = Color(1f, 0.8f, 0f)
private val iosRed = Color(1f, 0.231f, 0.188f)

private fun white(w: Float) = Color(w, w, w)

// MARK: - Meer

/** Bewegtes Meer: Farbverlauf, wandernde Wellenlinien und glitzernde Lichtpunkte. */
@Composable
fun OceanBackground(modifier: Modifier = Modifier) {
    val t = animationTime()
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(listOf(Color(0.36f, 0.74f, 0.93f), Color(0.09f, 0.40f, 0.74f)), start = Offset.Zero, end = Offset(w * 0.35f, h)))
        val step = 6 * density
        for (i in 0 until 9) {
            val p = Path()
            val y0 = h * (i + 0.5f) / 9
            p.moveTo(0f, y0)
            var x = 0f
            while (x <= w) {
                val y = y0 + (sin((x / w) * 4 * PI + t * 0.9 + i * 1.3) * h * 0.012).toFloat()
                p.lineTo(x, y)
                x += step
            }
            drawPath(p, Color.White.copy(alpha = 0.16f), style = Stroke(1.4f * density))
        }
        for (k in 0 until 26) {
            val tw = max(0.0, sin(t * 1.4 + k * 2.3))
            if (tw <= 0.05) continue
            val x = (rnd(k, 1.0) * w).toFloat()
            val y = (rnd(k, 2.0) * h).toFloat()
            val r = (1.2f + 2.2f * tw.toFloat()) * density
            drawOval(Color.White.copy(alpha = (0.55 * tw).toFloat()), topLeft = Offset(x - r, y - r / 2), size = Size(r * 2, r))
        }
    }
}

// MARK: - Schiffe

private fun hullPath(w: Float, h: Float, sub: Boolean): Path {
    val p = Path()
    if (sub) {
        p.addOval(Rect(w * 0.03f, h * 0.2f, w * 0.97f, h * 0.8f))
        return p
    }
    val t = h * 0.14f
    val b = h - t
    val stern = w * 0.03f + h * 0.12f
    val bowStart = w * 0.74f
    p.moveTo(stern, t)
    p.lineTo(bowStart, t)
    p.quadraticTo(w * 0.93f, t, w * 0.985f, h / 2)
    p.quadraticTo(w * 0.93f, b, bowStart, b)
    p.lineTo(stern, b)
    p.quadraticTo(w * 0.03f - h * 0.1f, h / 2, stern, t)
    p.close()
    return p
}

/**
 * Ein Schiff von oben gezeichnet, waagrecht mit Bug rechts, oben links bei (0, 0), Grösse `length*u × u`.
 * Wie `ShipArt` in iOS. [u] = Feldgrösse in px.
 */
fun DrawScope.drawShipArt(type: Int, u: Float, sunk: Boolean = false) {
    val d = density
    val w = Fleet.specs[type].length * u
    val h = u
    val sub = type == 3
    val hull = hullPath(w, h, sub)
    translate(1.5f * d, 2.5f * d) { drawPath(hull, Color.Black.copy(alpha = 0.28f)) }

    val (light, dark) = when (type) {
        3 -> Color(0.34f, 0.46f, 0.43f) to Color(0.17f, 0.26f, 0.24f)
        4 -> Color(0.93f, 0.66f, 0.40f) to Color(0.70f, 0.42f, 0.22f)
        else -> Color(0.74f, 0.79f, 0.86f) to Color(0.45f, 0.52f, 0.62f)
    }
    drawPath(hull, Brush.linearGradient(listOf(light, dark), start = Offset.Zero, end = Offset(0f, h)))
    drawPath(hull, Color.Black.copy(alpha = 0.5f), style = Stroke(1.2f * d))

    if (!sub) {
        scale(0.9f, 0.58f, pivot = Offset(w / 2, h / 2)) {
            drawPath(hull, Color(0.55f, 0.42f, 0.30f).copy(alpha = if (type == 4) 0f else 0.85f))
            drawPath(hull, Color.Black.copy(alpha = 0.25f), style = Stroke(0.8f * d))
        }
    }

    fun turret(at: Float, r: Float) {
        val c = Offset(at * u, h / 2)
        val bw = max(1.5f * d, u * 0.07f)
        drawLine(white(0.15f), Offset(c.x, c.y - r * 0.35f), Offset(c.x + u * 0.5f, c.y - r * 0.35f), strokeWidth = bw, cap = StrokeCap.Round)
        drawLine(white(0.15f), Offset(c.x, c.y + r * 0.35f), Offset(c.x + u * 0.5f, c.y + r * 0.35f), strokeWidth = bw, cap = StrokeCap.Round)
        drawCircle(white(0.30f), radius = r, center = c)
        drawCircle(Color.Black.copy(alpha = 0.5f), radius = r, center = c, style = Stroke(0.8f * d))
    }
    fun bridge(at: Float, wc: Float, hf: Float, color: Color = white(0.93f)) {
        val r = Rect(at * u - wc * u / 2, h * (1 - hf) / 2, at * u + wc * u / 2, h * (1 - hf) / 2 + h * hf)
        val cr = CornerRadius(u * 0.12f)
        drawRoundRect(color, topLeft = r.topLeft, size = r.size, cornerRadius = cr)
        drawRoundRect(Color.Black.copy(alpha = 0.45f), topLeft = r.topLeft, size = r.size, cornerRadius = cr, style = Stroke(0.9f * d))
        drawRoundRect(
            Color(0.2f, 0.35f, 0.5f), topLeft = Offset(r.right - u * 0.22f, r.top + r.height * 0.2f),
            size = Size(u * 0.12f, r.height * 0.6f), cornerRadius = CornerRadius(1 * d),
        )
    }
    fun funnel(at: Float) {
        val r = u * 0.17f
        drawCircle(Color(0.75f, 0.2f, 0.2f), radius = r, center = Offset(at * u, h / 2))
        drawCircle(Color.Black.copy(alpha = 0.5f), radius = r, center = Offset(at * u, h / 2), style = Stroke(0.8f * d))
    }

    when (type) {
        0 -> { turret(1.1f, u * 0.2f); bridge(2.4f, 0.9f, 0.42f); funnel(3.1f); turret(3.8f, u * 0.2f) }
        1 -> { turret(0.95f, u * 0.19f); bridge(2.0f, 0.8f, 0.4f); turret(3.0f, u * 0.17f) }
        2 -> { bridge(0.95f, 0.7f, 0.42f); turret(2.0f, u * 0.18f) }
        3 -> {
            bridge(1.35f, 0.55f, 0.44f, Color(0.30f, 0.40f, 0.38f))
            drawLine(Color.Black.copy(alpha = 0.25f), Offset(u * 0.35f, h / 2), Offset(w - u * 0.45f, h / 2), strokeWidth = 1 * d)
        }
        else -> { bridge(0.85f, 0.6f, 0.46f, white(0.95f)); turret(1.5f, u * 0.12f) }
    }

    if (!sunk) {
        // Gischt am Bug
        val foam = Path().apply {
            moveTo(w * 0.9f, h * 0.1f)
            quadraticTo(w * 0.99f, h * 0.1f, w, h / 2)
            quadraticTo(w * 0.99f, h * 0.9f, w * 0.9f, h * 0.9f)
        }
        drawPath(foam, Color.White.copy(alpha = 0.55f), style = Stroke(1.6f * d, cap = StrokeCap.Round))
    } else {
        drawPath(hull, Color(0.12f, 0.04f, 0.04f).copy(alpha = 0.62f))
        val crack = Path().apply {
            moveTo(w * 0.3f, h * 0.2f); lineTo(w * 0.42f, h * 0.55f); lineTo(w * 0.36f, h * 0.85f)
            moveTo(w * 0.65f, h * 0.15f); lineTo(w * 0.58f, h * 0.5f); lineTo(w * 0.7f, h * 0.8f)
        }
        drawPath(crack, Color(1f, 0.4f, 0.2f).copy(alpha = 0.8f), style = Stroke(1.4f * d))
    }
}

/** Schiff an seinem Platz im Raster zeichnen (senkrechte Schiffe gedreht). */
fun DrawScope.drawPlacedShip(s: PlacedShip, cell: Float, sunk: Boolean = false) {
    val r = s.cell / Fleet.SIZE
    val c = s.cell % Fleet.SIZE
    val len = s.length * cell
    val w = if (s.horizontal) len else cell
    val h = if (s.horizontal) cell else len
    val center = Offset(c * cell + w / 2, r * cell + h / 2)
    translate(center.x, center.y) {
        rotate(if (s.horizontal) 0f else 90f, pivot = Offset.Zero) {
            translate(-len / 2, -cell / 2) { drawShipArt(s.type, cell, sunk) }
        }
    }
}

/** Einzelnes Schiff als Composable (Ablage, Anzeige der gegnerischen Flotte). [cell] = Feldgrösse. */
@Composable
fun ShipArt(type: Int, cell: Dp, sunk: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier.size(cell * Fleet.specs[type].length, cell)) { drawShipArt(type, size.height, sunk) }
}

/** Zeichnet Schiffe an ihre Plätze im Raster; neue Schiffe erscheinen mit einer Federbewegung. */
@Composable
fun ShipsLayer(
    ships: List<PlacedShip>,
    cell: Dp,
    sunk: (PlacedShip) -> Boolean = { false },
    alpha: (PlacedShip) -> Float = { 1f },
) {
    Box {
        for (s in ships) {
            key(s.type, s.cell, s.horizontal) {
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f)) }
                val r = s.cell / Fleet.SIZE
                val c = s.cell % Fleet.SIZE
                val w = if (s.horizontal) cell * s.length else cell
                val h = if (s.horizontal) cell else cell * s.length
                val isSunk = sunk(s)
                val a = alpha(s)
                Canvas(
                    Modifier.offset(cell * c, cell * r).size(w, h).graphicsLayer {
                        val k = 1.4f - 0.4f * appear.value
                        scaleX = k; scaleY = k
                        this.alpha = (appear.value * a).coerceIn(0f, 1f)
                    },
                ) {
                    val u = if (s.horizontal) size.height else size.width
                    drawPlacedShip(s.copy(cell = 0), u, isSunk)
                }
            }
        }
    }
}

// MARK: - Feuer und Rauch

/** Brennende Felder: flackernde Flammen und aufsteigender Rauch. */
@Composable
fun FlamesLayer(cells: List<Int>, cell: Float, modifier: Modifier) {
    if (cells.isEmpty()) return
    val t = animationTime()
    Canvas(modifier) {
        for (c in cells) {
            val cx = (c % Fleet.SIZE + 0.5f) * cell
            val cy = (c / Fleet.SIZE + 0.5f) * cell
            val ph = c * 1.7
            drawCircle(
                Brush.radialGradient(listOf(iosOrange.copy(alpha = 0.5f), Color.Transparent), center = Offset(cx, cy), radius = cell * 0.55f),
                radius = cell * 0.5f, center = Offset(cx, cy),
            )
            for (s in 0 until 2) {
                val age = ((t * 0.55 + ph + s * 0.5) % 1.0)
                val rad = cell * (0.12f + 0.16f * age.toFloat())
                val p = Offset(cx + (sin(age * 6 + ph) * cell * 0.1).toFloat(), cy - cell * 0.1f - age.toFloat() * cell * 0.85f)
                drawCircle(white(0.25f).copy(alpha = (0.38 * (1 - age)).toFloat()), radius = rad, center = p)
            }
            for (k in 0 until 3) {
                val f = 0.6 + 0.4 * sin(t * 9 + ph + k * 2.1)
                val fw = cell * (0.30f - 0.06f * k)
                val fh = cell * (0.5f * f.toFloat() + 0.2f)
                val dx = (k - 1) * cell * 0.15f + (sin(t * 5 + ph + k) * cell * 0.03).toFloat()
                val color = when (k) {
                    1 -> iosYellow.copy(alpha = 0.95f)
                    0 -> iosOrange.copy(alpha = 0.9f)
                    else -> Color(1f, 0.45f, 0.1f).copy(alpha = 0.9f)
                }
                drawOval(color, topLeft = Offset(cx + dx - fw / 2, cy + cell * 0.28f - fh), size = Size(fw, fh))
            }
        }
    }
}

/** Effekte im Raster (Zielen, Spritzer, Explosion, Untergang). */
@Composable
fun EffectsLayer(effects: List<BattleEffect>, cell: Float, modifier: Modifier) {
    if (effects.isEmpty()) return
    animationTime()     // jede Bildwiederholung neu zeichnen
    val now = System.nanoTime()
    Canvas(modifier) {
        for (e in effects) {
            val age = (now - e.start) / 1e9
            val c = Offset((e.cell % Fleet.SIZE + 0.5f) * cell, (e.cell / Fleet.SIZE + 0.5f) * cell)
            when (e.kind) {
                BattleEffect.Kind.LOCK -> lock(c, age, cell)
                BattleEffect.Kind.SPLASH -> splash(c, age, e.cell, cell)
                BattleEffect.Kind.HIT -> explosion(c, age, e.cell, 1f, cell)
                BattleEffect.Kind.SUNK -> explosion(c, age, e.cell, 1.6f, cell)
            }
        }
    }
}

private fun DrawScope.lock(c: Offset, t: Double, cell: Float) {
    if (t >= 0.5) return
    val p = min(1.0, t / 0.4).toFloat()
    val r = cell * (1.8f - 1.25f * p)
    val a = 1 - 0.5f * p
    val d = density
    drawCircle(iosRed.copy(alpha = a), radius = r, center = c, style = Stroke(2.5f * d))
    val col = iosRed.copy(alpha = a)
    val sw = 2 * d
    val e = 5 * d
    drawLine(col, Offset(c.x - r - e, c.y), Offset(c.x - r * 0.4f, c.y), sw)
    drawLine(col, Offset(c.x + r * 0.4f, c.y), Offset(c.x + r + e, c.y), sw)
    drawLine(col, Offset(c.x, c.y - r - e), Offset(c.x, c.y - r * 0.4f), sw)
    drawLine(col, Offset(c.x, c.y + r * 0.4f), Offset(c.x, c.y + r + e), sw)
}

private fun DrawScope.splash(c: Offset, t: Double, seed: Int, cell: Float) {
    if (t >= 1.5) return
    for (i in 0 until 3) {
        val a = t - i * 0.16
        if (a <= 0 || a >= 1.0) continue
        val r = cell * (0.15f + 0.95f * a.toFloat())
        drawCircle(Color.White.copy(alpha = (0.75 * (1 - a)).toFloat()), radius = r, center = c, style = Stroke(2.2f * density))
    }
    if (t >= 0.85) return
    val g = cell * 6.0
    for (k in 0 until 9) {
        val ang = k / 9.0 * 2 * PI + rnd(seed, k.toDouble()) * 0.5
        val vx = cos(ang) * cell * 0.9
        val vy = -cell * (1.6 + 0.8 * rnd(seed, k + 9.0))
        val x = c.x + (vx * t).toFloat()
        val y = c.y + (vy * t + 0.5 * g * t * t).toFloat()
        drawCircle(Color.White.copy(alpha = (0.9 * (1 - t / 0.85)).toFloat()), radius = cell * 0.06f, center = Offset(x, y))
    }
}

private fun DrawScope.explosion(c: Offset, t: Double, seed: Int, scale: Float, cell: Float) {
    if (t >= 1.7) return
    val tf = t.toFloat()
    if (t < 0.18) {
        drawCircle(Color.White.copy(alpha = (1 - t / 0.18).toFloat()), radius = cell * (0.4f + tf * 3) * scale, center = c)
    }
    if (t < 0.65) {
        val grow = min(1f, tf / 0.25f)
        val r = cell * (0.2f + 0.7f * grow) * scale
        val mix = tf / 0.65f
        val col = Color(1f, 0.85f - 0.6f * mix, (0.2f - 0.15f * mix).coerceAtLeast(0f))
        drawCircle(
            Brush.radialGradient(listOf(col.copy(alpha = 1 - mix), iosRed.copy(alpha = 0.7f * (1 - mix)), Color.Transparent), center = c, radius = r),
            radius = r, center = c,
        )
    }
    if (t < 0.55) {
        drawCircle(iosOrange.copy(alpha = (0.85 * (1 - t / 0.55)).toFloat()), radius = cell * (0.3f + 1.6f * tf) * scale, center = c, style = Stroke(3 * density))
        if (scale > 1) {
            drawCircle(Color.White.copy(alpha = (0.6 * (1 - t / 0.55)).toFloat()), radius = cell * (0.2f + 2.4f * tf) * scale * 0.8f, center = c, style = Stroke(2 * density))
        }
    }
    val g = cell * 4.0
    if (t < 0.9) {
        for (k in 0 until (14 * scale).toInt()) {
            val ang = rnd(seed, k + 3.0) * 2 * PI
            val sp = cell * (1.4 + 1.8 * rnd(seed, k + 5.0)) * scale
            val x = c.x + (cos(ang) * sp * t).toFloat()
            val y = c.y + (sin(ang) * sp * t + 0.5 * g * t * t).toFloat()
            drawCircle(if (k % 2 == 0) iosYellow else iosOrange, radius = cell * 0.055f * (1 - tf / 0.9f) * scale, center = Offset(x, y))
        }
    }
    for (k in 0 until 3) {
        val a = t - k * 0.12
        if (a <= 0 || a >= 1.5) continue
        val r = cell * (0.2f + 0.45f * a.toFloat()) * scale
        val p = Offset(c.x + ((rnd(seed, k.toDouble()) - 0.5) * cell * 0.5).toFloat(), c.y - a.toFloat() * cell * 0.6f * scale)
        drawCircle(white(0.2f).copy(alpha = (0.45 * (1 - a / 1.5)).toFloat()), radius = r, center = p)
    }
}
