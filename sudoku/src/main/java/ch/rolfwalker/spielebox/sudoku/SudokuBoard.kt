package ch.rolfwalker.spielebox.sudoku

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.Theme
import kotlinx.coroutines.delay

/** Zellen einer Einheit: Zeilen 0…8, Spalten 9…17, Blöcke 18…26. */
private fun unitCells(u: Int): IntArray = SudokuEngine.units[u]

/** Einheiten, deren Felder alle richtig ausgefüllt sind. */
private fun completedUnits(game: SudokuGame): Set<Int> =
    (0 until 27).filter { u -> unitCells(u).all { game.values[it] == game.solution[it] } }.toSet()

/** Spielfeld 9×9 mit Linien, Auswahl, Notizen und (beim Killer-Sudoku) Käfigen. Quadratisch in [modifier]. */
@Composable
fun SudokuBoard(
    game: SudokuGame,
    selected: Int?,
    showErrors: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    var doneUnits by remember { mutableStateOf(completedUnits(game)) }
    var flashCells by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val flash = remember { Animatable(0f) }

    // Neu vervollständigte Zeile, Spalte oder Block kurz aufleuchten lassen.
    val valuesKey = game.values.toList()
    LaunchedEffect(valuesKey) {
        val now = completedUnits(game)
        val added = now - doneUnits
        doneUnits = now
        if (added.isEmpty() || game.completed) return@LaunchedEffect
        flashCells = added.flatMap { unitCells(it).toList() }.toSet()
        Haptics.success()
        flash.animateTo(1f, tween(150))
        delay(450)
        flash.animateTo(0f, tween(700))
        flashCells = emptySet()
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        val cell = side / 9
        val conflicts = game.conflicts
        val shape = RoundedCornerShape(10.dp)
        val strong = Theme.strongLine
        val line = Theme.line
        Box(
            Modifier
                .size(side)
                .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                .clip(shape)
                .background(Theme.cell),
        ) {
            Column {
                for (r in 0 until 9) {
                    Row {
                        for (c in 0 until 9) {
                            val i = r * 9 + c
                            Cell(
                                game, i, cell, selected, showErrors, conflict = i in conflicts,
                                flashAlpha = if (i in flashCells) flash.value else 0f,
                                onTap = { onSelect(i) },
                            )
                        }
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val step = size.width / 9
                for (k in 0..9) {
                    val p = k * step
                    val isStrong = k % 3 == 0
                    val color = if (isStrong) strong else line
                    val w = (if (isStrong) 2.2f else 0.7f) * density
                    drawLine(color, Offset(0f, p), Offset(size.width, p), w)
                    drawLine(color, Offset(p, 0f), Offset(p, size.height), w)
                }
            }
            game.cages?.let { KillerOverlay(it, Theme.ink.copy(alpha = 0.75f)) }
        }
        Box(Modifier.size(side).border(2.2.dp, strong, shape))
    }
}

@Composable
private fun Cell(
    game: SudokuGame,
    i: Int,
    size: Dp,
    selected: Int?,
    showErrors: Boolean,
    conflict: Boolean,
    flashAlpha: Float,
    onTap: () -> Unit,
) {
    val value = game.values[i]
    val given = game.isGiven(i)
    val bad = value != 0 && !given && (conflict || (showErrors && game.isWrong(i)))
    val sudoku = Theme.sudoku
    val base = when {
        selected == null -> Theme.cell
        i == selected -> sudoku.copy(alpha = 0.38f)
        game.values[selected] != 0 && value == game.values[selected] -> sudoku.copy(alpha = 0.24f)
        i in SudokuEngine.peers(selected) -> sudoku.copy(alpha = 0.10f)
        else -> Theme.cell
    }
    val bg by animateColorAsState(base, tween(150), label = "cellBg")
    val ring by animateFloatAsState(if (selected == i) 1f else 0f, tween(150), label = "ring")
    val density = LocalDensity.current
    fun dpToSp(d: Dp): TextUnit = with(density) { d.toSp() }

    // Neue Zahl springt auf (wie .transition(.scale(0.3).combined(with: .opacity))).
    val pop = remember { Animatable(1f) }
    var lastValue by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != lastValue) {
            lastValue = value
            if (value != 0) {
                pop.snapTo(0.3f)
                pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
            }
        }
    }

    val killer = game.isKiller
    Box(
        Modifier
            .size(size)
            .background(bg)
            .background(Theme.mint.copy(alpha = 0.55f * flashAlpha))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .semantics {
                role = Role.Button
                contentDescription = "Zeile ${i / 9 + 1}, Spalte ${i % 9 + 1}, ${if (value == 0) "leer" else "Zahl $value"}"
            },
        contentAlignment = Alignment.Center,
    ) {
        if (ring > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(1.5.dp)
                    .graphicsLayer { alpha = ring }
                    .border(2.5.dp, sudoku, RoundedCornerShape(size * 0.12f)),
            )
        }
        if (value != 0) {
            Text(
                "$value",
                fontSize = dpToSp(size * (if (killer) 0.55f else 0.62f)),
                fontWeight = if (given) FontWeight.SemiBold else FontWeight.Normal,
                color = if (bad) Theme.wrong else if (given) Theme.given else Theme.entered,
                style = TextStyle(lineHeight = dpToSp(size * 0.7f)),
                modifier = Modifier.graphicsLayer {
                    scaleX = pop.value; scaleY = pop.value
                    alpha = ((pop.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
                    if (killer) {
                        translationX = (size * 0.06f).toPx()
                        translationY = (size * 0.09f).toPx()
                    }
                },
            )
        } else if (game.notes[i] != 0) {
            NotesGrid(
                game.notes[i], size,
                Modifier.graphicsLayer {
                    val s = if (killer) 0.8f else 1f
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(1f, 1f)
                },
            )
        }
    }
}

@Composable
private fun NotesGrid(mask: Int, size: Dp, modifier: Modifier) {
    val density = LocalDensity.current
    val font = with(density) { (size * 0.24f).toSp() }
    val ink = Theme.ink.copy(alpha = 0.7f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        for (r in 0 until 3) {
            Row {
                for (c in 0 until 3) {
                    val d = r * 3 + c + 1
                    Box(Modifier.size(size / 3.3f), contentAlignment = Alignment.Center) {
                        if (mask and (1 shl d) != 0) {
                            Text("$d", fontSize = font, fontWeight = FontWeight.Medium, color = ink,
                                style = TextStyle(lineHeight = font))
                        }
                    }
                }
            }
        }
    }
}

/** Gestrichelte Käfigränder und Summen über dem Spielfeld (Killer-Sudoku). */
@Composable
private fun KillerOverlay(cages: List<KillerCage>, tint: Color) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val cell = size.width / 9
        val inset = cell * 0.08f
        val d = density
        val dash = PathEffect.dashPathEffect(floatArrayOf(2.5f * d, 2.5f * d))
        val style = TextStyle(fontSize = (cell * 0.25f).toSp(), fontWeight = FontWeight.Bold, color = tint)
        for (cage in cages) {
            val set = cage.cells.toSet()
            val path = Path()
            for (i in cage.cells) {
                val r = (i / 9).toFloat()
                val c = (i % 9).toFloat()
                val left = i % 9 > 0 && (i - 1) in set
                val right = i % 9 < 8 && (i + 1) in set
                val up = i >= 9 && (i - 9) in set
                val down = i < 72 && (i + 9) in set
                val x0 = c * cell + inset
                val x1 = (c + 1) * cell - inset
                val y0 = r * cell + inset
                val y1 = (r + 1) * cell - inset
                if (!up) {
                    path.moveTo(if (left) c * cell else x0, y0)
                    path.lineTo(if (right) (c + 1) * cell else x1, y0)
                }
                if (!down) {
                    path.moveTo(if (left) c * cell else x0, y1)
                    path.lineTo(if (right) (c + 1) * cell else x1, y1)
                }
                if (!left) {
                    path.moveTo(x0, if (up) r * cell else y0)
                    path.lineTo(x0, if (down) (r + 1) * cell else y1)
                }
                if (!right) {
                    path.moveTo(x1, if (up) r * cell else y0)
                    path.lineTo(x1, if (down) (r + 1) * cell else y1)
                }
            }
            drawPath(path, tint, style = Stroke(width = 1.1f * d, cap = StrokeCap.Round, pathEffect = dash))
            val a = cage.anchor
            val layout = measurer.measure("${cage.sum}", style)
            drawText(layout, topLeft = Offset((a % 9) * cell + inset + 1.5f * d, (a / 9) * cell + inset + 1f * d))
        }
    }
}
