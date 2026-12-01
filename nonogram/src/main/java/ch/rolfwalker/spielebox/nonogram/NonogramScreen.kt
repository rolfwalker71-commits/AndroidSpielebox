package ch.rolfwalker.spielebox.nonogram

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Square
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import ch.rolfwalker.spielebox.core.WidthClass
import ch.rolfwalker.spielebox.core.bounceClick
import ch.rolfwalker.spielebox.core.widthClass
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Laufender Strich über mehrere Felder. */
private class Stroke(
    val start: Int,
    var last: Int,
    var axisIsRow: Boolean?,
    val target: Int,
    val clearing: Int?,
    val undoBase: Int,
)

private class StrokeRef { var stroke: Stroke? = null }

/**
 * Nonogramm-Spiel, bildschirmfüllend mit eigener Kopfzeile. `game` wird direkt verändert und gespeichert
 * ([NonogramSaves]); `onClose` schliesst die Ansicht (Zurück, «Zur Übersicht»).
 */
@Composable
fun NonogramScreen(game: NonogramGame, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf(game) }
    var rev by remember { mutableIntStateOf(0) }
    var markMode by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var showWin by remember { mutableStateOf(false) }
    var showWrong by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var autoCross by remember { mutableStateOf(Prefs.bool("autoCross", true)) }
    var haptics by remember { mutableStateOf(Prefs.haptics) }
    val strokeRef = remember { StrokeRef() }
    var wrongJob by remember { mutableStateOf<Job?>(null) }
    var recorded by remember { mutableStateOf(false) }

    fun persist() { if (!current.completed) NonogramSaves.save(store, current) }

    fun afterChange() {
        rev++
        val g = current
        if (g.completed) {
            if (recorded) return
            recorded = true
            Haptics.success()
            store.finished(g.category, g.elapsed, countsForBest = g.hints == 0, dailyKey = g.dailyKey?.let { "nonogram-$it" })
            NonogramSaves.save(store, null)
            scope.launch {
                delay(1800)      // Zeit für das Einfärben des Bildes
                showWin = true
            }
        } else {
            NonogramSaves.save(store, g)
        }
    }

    fun restart() {
        val size = current.size
        showWin = false
        recorded = false
        markMode = false
        val g = NonogramGame.new(size)
        current = g
        store.started(g.category)
        NonogramSaves.save(store, g)
        rev++
    }

    fun close() { persist(); onClose() }

    // Strich über mehrere Felder
    fun dragChanged(cell: Int) {
        val g = current
        val n = g.n
        val s = strokeRef.stroke
        if (s == null) {
            val t = g.strokeTarget(cell, markMode)
            strokeRef.stroke = Stroke(cell, cell, null, t.target, t.clearing, g.undoStack.size)
            // Das erste Feld sofort setzen, damit ein einfacher Tipp wirkt.
            g.apply(listOf(cell), t.target, t.clearing, autoCross)
            Haptics.tap()
            rev++
            return
        }
        val sr = s.start / n
        val sc = s.start % n
        var r = cell / n
        var c = cell % n
        if (s.axisIsRow == null) {
            if (cell == s.start) return
            s.axisIsRow = abs(c - sc) >= abs(r - sr)
        }
        if (s.axisIsRow == true) r = sr else c = sc
        val target = r * n + c
        if (target == s.last) return
        // Alle dazwischenliegenden Felder entlang der Achse.
        val path = if (s.axisIsRow == true) {
            val from = s.last % n
            (if (from <= c) (from..c) else (from downTo c)).map { sr * n + it }
        } else {
            val from = s.last / n
            (if (from <= r) (from..r) else (from downTo r)).map { it * n + sc }
        }
        g.apply(path, s.target, s.clearing, autoCross)
        s.last = target
        rev++
    }

    fun dragEnded() {
        val s = strokeRef.stroke
        val g = current
        if (s != null && g.undoStack.size > s.undoBase + 1) {
            // Alle Änderungen des Strichs zu einer Rückgängig-Einheit zusammenfassen.
            val tail = g.undoStack.subList(s.undoBase, g.undoStack.size)
            val merged = tail.flatten()
            tail.clear()
            g.undoStack.add(merged)
        }
        strokeRef.stroke = null
        afterChange()
    }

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
            if (ticks % 10 == 0) NonogramSaves.save(store, g)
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
    val tint = Theme.nonogram

    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = tint)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            GameTopBar(
                title = if (g.dailyKey == null) "Nonogramm · ${g.size.title}" else "Tagesrätsel · ${g.size.title}",
                tint = tint,
                onBack = { close() },
                subtitle = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(timeText, fontSize = 12.sp, color = Theme.secondary, fontWeight = FontWeight.Medium)
                    }
                },
                menu = { closeMenu ->
                    MenuItem("Pause", Icons.Rounded.Pause) { closeMenu(); paused = true }
                    MenuItem("Spielregeln", Icons.AutoMirrored.Rounded.HelpOutline) { closeMenu(); showRules = true }
                    ToggleMenuItem("Fertige Linien automatisch sperren", autoCross) {
                        autoCross = it; Prefs.setBool("autoCross", it)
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
                val compact = widthClass == WidthClass.COMPACT
                val board: @Composable (Modifier) -> Unit = { m ->
                    NonogramBoard(
                        game = g, rev = rev, showWrong = showWrong, enabled = !paused,
                        onDrag = { dragChanged(it) }, onEnd = { dragEnded() }, modifier = m,
                    )
                }
                val undo: @Composable (Modifier) -> Unit = { m ->
                    ToolButton(Icons.AutoMirrored.Rounded.Undo, "Rückgängig", Theme.sky, m, enabled = g.undoStack.isNotEmpty() && !g.completed) {
                        g.undo(); persist(); rev++
                    }
                }
                val check: @Composable (Modifier) -> Unit = { m ->
                    ToolButton(Icons.Rounded.Search, "Prüfen", Theme.sun, m) {
                        showWrong = true
                        wrongJob?.cancel()
                        wrongJob = scope.launch { delay(2500); showWrong = false }
                        if (g.wrongCount == 0) Haptics.success() else Haptics.error()
                    }
                }
                val hint: @Composable (Modifier) -> Unit = { m ->
                    ToolButton(Icons.Rounded.Lightbulb, "Tipp", Theme.mint, m) {
                        g.hint(); Haptics.tap(); afterChange()
                    }
                }
                val mode: @Composable (Modifier) -> Unit = { m ->
                    ModeToggle(markMode, tint, m) { markMode = !markMode; Haptics.tap() }
                }

                if (wide) {
                    // Querformat / breite Tablets: Feld links so gross wie möglich, Werkzeuge rechts.
                    val boardMax = maxHeight * 1.35f
                    val side = if (compact || maxHeight < 480.dp) 220.dp else 300.dp
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        board(Modifier.weight(1f, fill = false).widthIn(max = boardMax).fillMaxWidth().fillMaxHeight())
                        Column(Modifier.width(side), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            mode(Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                undo(Modifier.weight(1f))
                                check(Modifier.weight(1f))
                                hint(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        board(Modifier.weight(1f).fillMaxWidth().widthIn(max = 900.dp))
                        Row(
                            Modifier.fillMaxWidth().widthIn(max = 720.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            undo(Modifier.weight(1f))
                            mode(Modifier.weight(1f).widthIn(max = 240.dp))
                            check(Modifier.weight(1f))
                            hint(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (paused) PauseOverlay(tint) { paused = false }
        if (showRules) RulesSheet(kind = RulesKind.NONOGRAM) { showRules = false }

        AnimatedVisibility(
            visible = showWin,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            WinOverlay(
                title = "Bild gelöst!",
                icon = Icons.Rounded.Image,
                lines = listOf(
                    "Zeit: ${Format.time(g.elapsed)}",
                    if (g.hints > 0) "Tipps: ${g.hints}" else "Ohne Tipps gelöst",
                ),
                tint = tint,
                newTitle = if (g.dailyKey == null) "Neues Bild" else null,
                onNew = { restart() },
                onClose = { showWin = false; onClose() },
            )
        }
    }
}

/** Umschalter Füllen / Kreuz. */
@Composable
private fun ModeToggle(markMode: Boolean, tint: Color, modifier: Modifier, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .bounceClick(onClick = onToggle)
            .height(58.dp)
            .clip(shape)
            .background(Theme.cell)
            .border(1.5.dp, tint.copy(alpha = 0.5f), shape)
            .semantics { contentDescription = if (markMode) "Modus: Kreuz" else "Modus: Füllen" },
    ) {
        ModeHalf(Icons.Rounded.Square, "Füllen", !markMode, tint, Modifier.weight(1f))
        ModeHalf(Icons.Rounded.Close, "Kreuz", markMode, tint, Modifier.weight(1f))
    }
}

@Composable
private fun ModeHalf(icon: ImageVector, title: String, active: Boolean, tint: Color, modifier: Modifier) {
    val fg = if (active) Color.White else tint
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (active) tint else Color.Transparent),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}
