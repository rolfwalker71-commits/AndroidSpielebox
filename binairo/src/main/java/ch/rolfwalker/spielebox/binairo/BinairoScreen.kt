package ch.rolfwalker.spielebox.binairo

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Binairo-Spiel, bildschirmfüllend mit eigener Kopfzeile. `game` wird direkt verändert und gespeichert
 * ([BinairoSaves]); `onClose` schliesst die Ansicht (Zurück, «Zur Übersicht»).
 */
@Composable
fun BinairoScreen(game: BinairoGame, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf(game) }
    var rev by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var showWin by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(Prefs.bool("showErrors", true)) }
    var haptics by remember { mutableStateOf(Prefs.haptics) }

    fun persist() { if (!current.completed) BinairoSaves.save(store, current) }

    fun afterChange() {
        rev++
        val g = current
        if (g.completed) {
            if (showWin) return
            Haptics.success()
            store.finished(g.category, g.elapsed, countsForBest = g.hints == 0, dailyKey = null)
            BinairoSaves.save(store, null)
            showWin = true
        } else {
            BinairoSaves.save(store, g)
        }
    }

    fun tap(i: Int) {
        val g = current
        if (g.completed) return
        val mistake = g.cycle(i)
        if (mistake && showErrors) Haptics.error() else Haptics.tap()
        if (mistake) g.mistakes += 1
        afterChange()
    }

    fun restart() {
        if (generating) return
        val size = current.size
        generating = true
        scope.launch {
            // Grosse Binairos brauchen etwas Zeit: im Hintergrund erzeugen.
            val g = withContext(Dispatchers.Default) { BinairoGame.new(size) }
            current = g
            store.started(g.category)
            BinairoSaves.save(store, g)
            showWin = false
            generating = false
            rev++
        }
    }

    fun close() { persist(); onClose() }

    // Zeit: läuft nur im Vordergrund, ohne Pause und bis zum Lösen; alle 10 s speichern.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(current) {
        var ticks = 0
        while (true) {
            delay(1000)
            val g = current
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || paused || g.completed) continue
            g.elapsed += 1
            ticks += 1
            rev++
            if (ticks % 10 == 0) BinairoSaves.save(store, g)
        }
    }
    val persistNow by rememberUpdatedState({ persist() })
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) persistNow() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            persistNow()
        }
    }
    BackHandler(enabled = !showWin) { close() }

    // `rev` lesen: Neuzeichnen bei jeder Änderung des (veränderlichen) Spielstands.
    val g = current.also { rev }
    val timeText = Format.time(g.elapsed)
    val mistakesText = "${g.mistakes} Fehler"
    val tint = Theme.binairo

    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = tint)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            GameTopBar(
                title = "Binairo · ${g.size.title}",
                tint = tint,
                onBack = { close() },
                subtitle = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(timeText, fontSize = 12.sp, color = Theme.secondary, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Rounded.HighlightOff, contentDescription = null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(mistakesText, fontSize = 12.sp, color = Theme.secondary, fontWeight = FontWeight.Medium)
                    }
                },
                menu = { closeMenu ->
                    MenuItem("Pause", Icons.Rounded.Pause) { closeMenu(); paused = true }
                    MenuItem("Spielregeln", Icons.AutoMirrored.Rounded.HelpOutline) { closeMenu(); showRules = true }
                    ToggleMenuItem("Fehler sofort anzeigen", showErrors) {
                        showErrors = it; Prefs.setBool("showErrors", it)
                    }
                    ToggleMenuItem("Haptik", haptics) { haptics = it; Prefs.haptics = it }
                },
            )

            BoxWithConstraints(
                Modifier.fillMaxSize()
                    .blur(if (paused) 24.dp else 0.dp)
                    .alpha(if (paused && Build.VERSION.SDK_INT < 31) 0.15f else 1f),
            ) {
                val wide = maxWidth > maxHeight * 1.15f
                val conflicts = remember(g, rev) { g.conflicts }
                val board: @Composable (Dp) -> Unit = { side ->
                    BinairoBoard(g, conflicts, showErrors, side, enabled = !paused && !g.completed) { tap(it) }
                }
                val controls: @Composable (Modifier) -> Unit = { m ->
                    Controls(
                        g, m,
                        onUndo = { g.undo(); persist(); rev++ },
                        onHint = { g.hint(); Haptics.tap(); afterChange() },
                        onRules = { showRules = true },
                    )
                }

                if (wide) {
                    // Querformat / Tablet quer: Feld links so gross wie möglich, Bedienung rechts.
                    val controlsWidth = min(360.dp, maxWidth * 0.42f)
                    val side = min(maxHeight - 24.dp, maxWidth - controlsWidth - 28.dp - 32.dp)
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        board(side)
                        controls(Modifier.width(controlsWidth))
                    }
                } else {
                    // Hochformat: Feld oben (höchstens 720 dp), Bedienung darunter.
                    val controlsHeight = 150.dp
                    val side = min(min(maxWidth - 32.dp, 720.dp), maxHeight - controlsHeight - 18.dp - 16.dp)
                    Column(
                        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        board(side)
                        controls(Modifier.widthIn(max = 720.dp).fillMaxWidth())
                    }
                }
            }
        }

        if (paused) PauseOverlay(tint) { paused = false }
        if (showRules) RulesSheet(kind = RulesKind.BINAIRO) { showRules = false }

        AnimatedVisibility(
            visible = showWin,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            WinOverlay(
                title = "Geschafft!",
                icon = Icons.Rounded.Verified,
                lines = listOf(
                    "Zeit: ${Format.time(g.elapsed)}",
                    "Fehler: ${g.mistakes}",
                    if (g.hints > 0) "Tipps: ${g.hints}" else "Ohne Tipps gelöst",
                ),
                tint = tint,
                newTitle = "Neues Spiel",
                onNew = { restart() },
                onClose = { showWin = false; onClose() },
            )
        }
        if (generating) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f))
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = tint) }
        }
    }
}

@Composable
private fun Controls(
    g: BinairoGame,
    modifier: Modifier,
    onUndo: () -> Unit,
    onHint: () -> Unit,
    onRules: () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolButton(Icons.AutoMirrored.Rounded.Undo, "Rückgängig", Theme.sky, Modifier.weight(1f),
                enabled = g.undoStack.isNotEmpty() && !g.completed, onClick = onUndo)
            ToolButton(Icons.Rounded.Lightbulb, "Tipp", Theme.mint, Modifier.weight(1f), onClick = onHint)
            ToolButton(Icons.AutoMirrored.Rounded.Help, "Regeln", Theme.sun, Modifier.weight(1f), onClick = onRules)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(0, Theme.sky, g.cells.count { it == 0 })
            Spacer(Modifier.width(18.dp))
            Legend(1, Theme.sun, g.cells.count { it == 1 })
            Spacer(Modifier.weight(1f))
            Text("Noch ${g.emptyCount} Felder", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.secondary)
        }
        Text("Tippen: 0 → 1 → leer", fontSize = 13.sp, color = Theme.secondary)
    }
}

@Composable
private fun Legend(v: Int, color: Color, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(color),
            contentAlignment = Alignment.Center,
        ) { Text("$v", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White) }
        Spacer(Modifier.width(6.dp))
        Text("$count", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
    }
}

// Spielfeld

@Composable
private fun BinairoBoard(
    game: BinairoGame,
    conflicts: Set<Int>,
    showErrors: Boolean,
    side: Dp,
    enabled: Boolean,
    onTap: (Int) -> Unit,
) {
    val n = game.n
    val gap = if (n > 8) 3.dp else 4.dp
    val cell = (side - gap * (n - 1)) / n
    Column(
        Modifier.size(side).semantics { contentDescription = "Binairo $n mal $n" },
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (r in 0 until n) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0 until n) {
                    val i = r * n + c
                    Tile(
                        index = i, n = n, v = game.cells[i], given = game.isGiven(i),
                        bad = i in conflicts || (showErrors && game.isWrong(i)),
                        size = cell, enabled = enabled, onTap = onTap,
                    )
                }
            }
        }
    }
}

@Composable
private fun Tile(index: Int, n: Int, v: Int, given: Boolean, bad: Boolean, size: Dp, enabled: Boolean, onTap: (Int) -> Unit) {
    val sky = Theme.sky
    val sun = Theme.sun
    val cellColor = Theme.cell
    val lineColor = Theme.line
    val wrongColor = Theme.wrong
    val ink = Theme.ink
    val color = if (v == 0) sky else sun
    val density = LocalDensity.current

    val badScale by animateFloatAsState(if (bad) 1.04f else 1f, spring(dampingRatio = 0.5f, stiffness = 400f), label = "bad")
    // Zeichen erscheint federnd (wie `.transition(.scale(0.2))`).
    val pop = remember { Animatable(1f) }
    var lastV by remember { mutableIntStateOf(v) }
    LaunchedEffect(v) {
        if (v != lastV) {
            lastV = v
            if (v != -1) {
                pop.snapTo(0.2f)
                pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
            }
        }
    }
    val label = "Zeile ${index / n + 1}, Spalte ${index % n + 1}, ${if (v == -1) "leer" else "$v"}"

    Box(
        Modifier.size(size)
            .scale(badScale)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled) { onTap(index) }
            .semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.width
            val radius = CornerRadius(s * 0.22f)
            if (v == -1) {
                drawRoundRect(cellColor, cornerRadius = radius)
            } else {
                // weicher Schatten
                drawRoundRect(color.copy(alpha = 0.22f), topLeft = Offset(0f, 1.5f * density.density), size = Size(s, s), cornerRadius = radius)
                drawRoundRect(
                    Brush.verticalGradient(listOf(color.copy(alpha = if (given) 1f else 0.78f), color.copy(alpha = if (given) 0.82f else 0.55f))),
                    cornerRadius = radius,
                )
                val ins = s * 0.06f
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.Transparent), startY = ins, endY = s / 2),
                    topLeft = Offset(ins, ins), size = Size(s - 2 * ins, s - 2 * ins), cornerRadius = CornerRadius(s * 0.22f - ins),
                )
            }
            if (given) {
                val w = 1.2f * density.density
                val o = 1f * density.density + w / 2
                drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(o, o), size = Size(s - 2 * o, s - 2 * o),
                    cornerRadius = CornerRadius(s * 0.22f - o), style = Stroke(w))
            }
            val bw = (if (bad) 3f else 1f) * density.density
            drawRoundRect(
                if (bad) wrongColor else if (v == -1) lineColor else color,
                topLeft = Offset(bw / 2, bw / 2), size = Size(s - bw, s - bw), cornerRadius = CornerRadius(s * 0.22f - bw / 2),
                style = Stroke(bw),
            )
        }
        if (v != -1) {
            val fontSize = with(density) { (size * 0.58f).toSp() }
            Text(
                "$v",
                modifier = Modifier.scale(pop.value).alpha(pop.value.coerceIn(0f, 1f)),
                style = TextStyle(
                    fontSize = fontSize,
                    fontWeight = FontWeight.Black,
                    color = if (given) Color.White else ink,
                    shadow = if (given) Shadow(Color.Black.copy(alpha = 0.18f), Offset(0f, 1f * density.density), 2f * density.density) else null,
                ),
            )
        }
    }
}
