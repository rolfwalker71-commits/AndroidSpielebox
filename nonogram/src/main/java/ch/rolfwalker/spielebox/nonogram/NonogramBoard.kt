package ch.rolfwalker.spielebox.nonogram

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import ch.rolfwalker.spielebox.core.Theme
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Lage des Gitters in Pixeln (für Zeichnen und Berührung). */
private class BoardGeometry(val cell: Float, val clueW: Float, val clueH: Float, val ox: Float, val oy: Float)

/**
 * Spielfeld mit Hinweiszahlen. Zeichnet mit Canvas wie iOS; Wischen setzt einen Strich ([onDrag] je Feld,
 * [onEnd] am Ende). [rev] erzwingt das Neuzeichnen nach Änderungen am veränderlichen Spielstand.
 */
@Composable
internal fun NonogramBoard(
    game: NonogramGame,
    rev: Int,
    showWrong: Boolean,
    enabled: Boolean,
    onDrag: (Int) -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val n = game.n
    val completed = game.completed
    // Beim Lösen färbt sich das Bild als Welle von links oben ein (3 s).
    val reveal = remember(game) { Animatable(if (completed) 3f else 0f) }
    LaunchedEffect(game, completed) {
        if (completed && reveal.value == 0f) reveal.animateTo(3f, tween(3000, easing = LinearEasing))
    }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current

    val tint = Theme.nonogram
    val cellColor = Theme.cell
    val ink = Theme.ink
    val wrongColor = Theme.wrong
    val lineColor = Theme.line
    val strongColor = Theme.strongLine
    val mint = Theme.mint

    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val maxRowClues = game.puzzle.rowClues.maxOf { it.size }
        val maxColClues = game.puzzle.colClues.maxOf { it.size }
        // Zellgrösse so wählen, dass Hinweise und Feld in die verfügbare Fläche passen.
        val cellW = w / (n + maxRowClues * 0.62f)
        val cellH = h / (n + maxColClues * 0.72f)
        val cell = min(cellW, cellH)
        val clueW = maxRowClues * cell * 0.62f
        val clueH = maxColClues * cell * 0.72f
        val totalW = clueW + cell * n
        val totalH = clueH + cell * n
        val geo = BoardGeometry(cell, clueW, clueH, (w - totalW) / 2, (h - totalH) / 2)
        val geoState = rememberUpdatedState(geo)
        val dragState = rememberUpdatedState(onDrag)
        val endState = rememberUpdatedState(onEnd)
        val enabledState = rememberUpdatedState(enabled)

        val fontPx = min(cell * 0.56f, with(density) { 22.dp.toPx() })
        val style = TextStyle(fontSize = with(density) { fontPx.toSp() }, fontWeight = FontWeight.SemiBold)
        val satisfiedRows = remember(game, rev) { BooleanArray(n) { game.rowSatisfied(it) } }
        val satisfiedCols = remember(game, rev) { BooleanArray(n) { game.colSatisfied(it) } }

        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = "Nonogramm $n mal $n" }
                .pointerInput(game) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!enabledState.value) return@awaitEachGesture
                        fun hit(p: Offset) {
                            val gm = geoState.value
                            val c = floor((p.x - gm.ox - gm.clueW) / gm.cell).toInt()
                            val r = floor((p.y - gm.oy - gm.clueH) / gm.cell).toInt()
                            if (c in 0 until n && r in 0 until n) dragState.value(r * n + c)
                        }
                        hit(down.position)
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); break }
                            hit(ch.position)
                            ch.consume()
                        }
                        endState.value()
                    }
                },
        ) {
            if (rev < 0) return@Canvas   // `rev` gehört zu den Schlüsseln dieses Zeichenblocks
            val gx = geo.ox + clueW
            val gy = geo.oy + clueH
            val done = game.completed
            val age = reveal.value.toDouble()
            val side = cell * n

            // Hinweisbänder links und oben
            val band = tint.copy(alpha = 0.08f)
            drawRoundRect(band, Offset(geo.ox, gy), Size(clueW - 2f, side), CornerRadius(cell * 0.2f))
            drawRoundRect(band, Offset(gx, geo.oy), Size(side, clueH - 2f), CornerRadius(cell * 0.2f))

            // Feldhintergrund und Zellen
            drawRect(cellColor, Offset(gx, gy), Size(side, side))
            val crossWidth = max(1.5f * density.density, cell * 0.07f)
            for (r in 0 until n) {
                for (c in 0 until n) {
                    val x = gx + c * cell
                    val y = gy + r * cell
                    val i = r * n + c
                    val state = game.cells[i]
                    if (state == NonogramGame.FILLED) {
                        val wrong = showWrong && game.isWrong(i)
                        var rv = if (done) 1.0 else 0.0
                        if (done) rv = min(1.0, max(0.0, (age - (r + c) * 0.045) / 0.4))
                        val pop = if (done) (sin(rv * PI) * cell * 0.1).toFloat() else 0f
                        val inset = cell * 0.06f - pop
                        val base = if (wrong) wrongColor else tint
                        val col = if (done && !wrong && rv > 0.5) revealColor(r, c, n) else base
                        val rx = x + inset
                        val ry = y + inset
                        val rs = cell - 2 * inset
                        drawRoundRect(
                            Brush.verticalGradient(listOf(col.copy(alpha = col.alpha * 0.85f), col), startY = ry, endY = ry + rs),
                            Offset(rx, ry), Size(rs, rs), CornerRadius(cell * 0.14f),
                        )
                        drawRoundRect(
                            Color.White.copy(alpha = 0.28f),
                            Offset(rx + cell * 0.08f, ry + cell * 0.07f), Size(rs - cell * 0.16f, rs * 0.28f),
                            CornerRadius(cell * 0.08f),
                        )
                    } else if (state == NonogramGame.EMPTY && !done) {
                        val wrong = showWrong && game.isWrong(i)
                        val m = cell * 0.30f
                        val col = if (wrong) wrongColor else ink.copy(alpha = 0.45f)
                        drawLine(col, Offset(x + m, y + m), Offset(x + cell - m, y + cell - m), crossWidth, StrokeCap.Round)
                        drawLine(col, Offset(x + cell - m, y + m), Offset(x + m, y + cell - m), crossWidth, StrokeCap.Round)
                    }
                }
            }

            // Linien (alle 5 Felder kräftiger)
            for (k in 0..n) {
                val strong = k % 5 == 0
                val p = k * cell
                val color = if (strong) strongColor else lineColor
                val lw = (if (strong) 1.8f else 0.6f) * density.density
                drawLine(color, Offset(gx, gy + p), Offset(gx + side, gy + p), lw)
                drawLine(color, Offset(gx + p, gy), Offset(gx + p, gy + side), lw)
            }

            // Hinweise: erfüllte Linien werden blass
            for (r in 0 until n) {
                val clues = game.puzzle.rowClues[r]
                val color = if (satisfiedRows[r]) mint.copy(alpha = 0.75f) else ink
                clues.asReversed().forEachIndexed { k, v ->
                    val layout = measurer.measure(v.toString(), style)
                    val cx = gx - cell * 0.12f - k * cell * 0.62f - cell * 0.2f
                    val cy = gy + (r + 0.5f) * cell
                    drawText(layout, color, Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f))
                }
            }
            for (c in 0 until n) {
                val clues = game.puzzle.colClues[c]
                val color = if (satisfiedCols[c]) mint.copy(alpha = 0.75f) else ink
                clues.asReversed().forEachIndexed { k, v ->
                    val layout = measurer.measure(v.toString(), style)
                    val cx = gx + (c + 0.5f) * cell
                    val cy = gy - cell * 0.12f - k * cell * 0.72f - cell * 0.25f
                    drawText(layout, color, Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f))
                }
            }
        }
    }
}

/** Beim Lösen erscheint das Bild bunt. */
private fun revealColor(r: Int, c: Int, n: Int): Color {
    val h = (c.toDouble() / n * 0.75 + r.toDouble() / n * 0.25) % 1.0
    return Color.hsv((h * 360).toFloat(), 0.65f, 0.98f)
}
