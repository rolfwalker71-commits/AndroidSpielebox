package ch.rolfwalker.spielebox.solitaire

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.LocalDark
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.bounceClick
import ch.rolfwalker.spielebox.core.isLandscape
import ch.rolfwalker.spielebox.core.nextDoubleClosed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val FeltTop = Color(0.07f, 0.42f, 0.27f)
private val FeltBottom = Color(0.04f, 0.28f, 0.20f)

/** Federkurve wie `.spring(response: 0.32, dampingFraction: 0.82)`. */
private val moveSpring = spring<Offset>(dampingRatio = 0.82f, stiffness = 385f)

private class DragInfo(val pile: SolitairePile, val count: Int, val ids: List<Int>) {
    /** Verschiebung in dp. */
    var translation by mutableStateOf(Offset.Zero)
}

/** Zustand des Bildschirms; die Gesten lesen immer den aktuellen Stand von hier. */
private class SolitaireState(initial: SolitaireGame, val store: Store, val scope: CoroutineScope) {
    var game by mutableStateOf(initial)
    /** Zählt bei jeder Änderung am Spiel hoch (das Spiel selbst ist veränderlich). */
    var tick by mutableIntStateOf(0)
    var seconds by mutableDoubleStateOf(initial.elapsed)
    var drag by mutableStateOf<DragInfo?>(null)
    var hint by mutableStateOf<SolitaireHint?>(null)
    var paused by mutableStateOf(false)
    var showWin by mutableStateOf(false)
    var showRules by mutableStateOf(false)
    var confirmNew by mutableStateOf(false)
    var celebrating by mutableStateOf(false)
    var autoJob: Job? = null
    var ticks = 0

    var layout: SolitaireLayout? = null
    var places: List<SolitaireLayout.Place> = emptyList()
    /** Angezeigte Lage jeder Karte (dp), federt zum Ziel. */
    val anims = List(52) { Animatable(Offset.Zero, Offset.VectorConverter) }
    var animKey by mutableStateOf<Pair<Float, Float>?>(null)

    fun changed() { tick += 1; seconds = game.elapsed }

    fun persist() { if (!game.completed) SolitaireSaves.save(store, game) }

    fun drawTapped() {
        hint = null
        game.drawFromStock()
        changed()
        Haptics.tap()
        persist()
    }

    fun cardTapped(id: Int) {
        if (paused || drag != null) return
        val p = places.getOrNull(id) ?: return
        hint = null
        when (val pile = p.pile) {
            SolitairePile.Stock -> drawTapped()
            SolitairePile.Waste -> if (game.waste.lastOrNull() == id) tryMove(SolitairePile.Waste, 1)
            is SolitairePile.Foundation -> {
                if (game.foundations[pile.suit].lastOrNull() != id) return
                // Zurück auf einen Stapel, falls gewünscht
                for (t in 0 until 7) {
                    if (game.canMove(pile, 1, SolitairePile.Tableau(t))) { perform(pile, 1, SolitairePile.Tableau(t)); return }
                }
            }
            is SolitairePile.Tableau -> {
                if (!p.faceUp) return
                tryMove(pile, game.tableau[pile.index].size - p.index)
            }
        }
    }

    private fun tryMove(from: SolitairePile, count: Int) {
        val to = game.smartDestination(from, count)
        if (to != null) perform(from, count, to) else Haptics.error()
    }

    fun perform(from: SolitairePile, count: Int, to: SolitairePile) {
        drag = null
        game.move(from, count, to)
        changed()
        Haptics.tap()
        afterMove()
    }

    fun dragStart(id: Int) {
        if (paused || drag != null) return
        val p = places.getOrNull(id) ?: return
        hint = null
        val pile = p.pile
        drag = when {
            pile is SolitairePile.Tableau && p.faceUp -> {
                val col = game.tableau[pile.index]
                val count = col.size - p.index
                DragInfo(pile, count, col.subList(col.size - count, col.size).toList())
            }
            pile == SolitairePile.Waste && game.waste.lastOrNull() == id -> DragInfo(pile, 1, listOf(id))
            pile is SolitairePile.Foundation && game.foundations[pile.suit].lastOrNull() == id -> DragInfo(pile, 1, listOf(id))
            else -> null
        }
    }

    fun dragBy(deltaDp: Offset) {
        val d = drag ?: return
        d.translation += deltaDp
        // Feder-Lage mitführen, damit die Karten nach dem Loslassen von hier aus weiterfliegen.
        for (i in d.ids) {
            val r = places[i].rect
            val target = Offset(r.x, r.y) + d.translation
            scope.launch { anims[i].snapTo(target) }
        }
    }

    fun dragEnd() {
        val d = drag ?: return
        val L = layout ?: run { drag = null; return }
        val first = d.ids.firstOrNull() ?: run { drag = null; return }
        val moved = places[first].rect.offsetBy(d.translation.x, d.translation.y)
        var best: Pair<SolitairePile, Float>? = null
        val targets = (0 until 4).map { SolitairePile.Foundation(it) } + (0 until 7).map { SolitairePile.Tableau(it) }
        for (t in targets) {
            if (!game.canMove(d.pile, d.count, t)) continue
            var area = L.slot(t)
            if (t is SolitairePile.Tableau) {
                game.tableau[t.index].lastOrNull()?.let { area = places[it].rect }   // auf die oberste Karte des Stapels
            }
            val a = moved.intersectionArea(area)
            if (a > moved.width * moved.height * 0.2f && a > (best?.second ?: 0f)) best = t to a
        }
        val b = best
        if (b != null) perform(d.pile, d.count, b.first) else { drag = null; changed() }
    }

    fun undo() {
        game.undo()
        hint = null
        changed()
        Haptics.tap()
        persist()
    }

    fun showHint() {
        val h = game.hint()
        if (h == null) { Haptics.error(); return }
        game.hints += 1
        hint = h
        Haptics.tap()
    }

    fun autoComplete() {
        autoJob?.cancel()
        autoJob = scope.launch {
            while (isActive) {
                val step = game.autoStep() ?: break
                game.move(step.first, 1, step.second)
                changed()
                Haptics.tap()
                delay(90)
            }
            afterMove()
        }
    }

    private fun afterMove() {
        if (game.completed) {
            Haptics.success()
            store.finished(game.category, game.elapsed, countsForBest = true, dailyKey = null)
            SolitaireSaves.save(store, null)
            celebrating = true
            scope.launch {
                delay(1800)
                showWin = true
            }
        } else {
            persist()
        }
    }

    fun startNew() {
        showWin = false
        celebrating = false
        autoJob?.cancel()
        val d = game.drawCount
        game = SolitaireGame.new(d)
        hint = null
        drag = null
        changed()
        store.started(game.category)
        SolitaireSaves.save(store, game)
    }

    fun tickSecond() {
        game.elapsed += 1
        seconds = game.elapsed
        ticks += 1
        if (ticks % 10 == 0) SolitaireSaves.save(store, game)
    }
}

/** Klondike-Solitaire im Vollbild, mit eigener Titelleiste. */
@Composable
fun SolitaireScreen(game: SolitaireGame, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val state = remember(game) { SolitaireState(game, store, scope) }

    // Wie `.preferredColorScheme(.dark)` in iOS: der Filztisch ist immer dunkel.
    val scheme = darkColorScheme(
        primary = Theme.Dyn.solitaire.resolve(true),
        background = Theme.Dyn.paper.resolve(true),
        surface = Theme.Dyn.cell.resolve(true),
        onSurface = Theme.Dyn.ink.resolve(true),
        onBackground = Theme.Dyn.ink.resolve(true),
    )
    CompositionLocalProvider(LocalDark provides true) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
            SolitaireContent(state, onClose)
        }
    }
}

@Composable
private fun SolitaireContent(state: SolitaireState, onClose: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val active = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    // Uhr
    LaunchedEffect(active, state.paused, state.game) {
        while (active && !state.paused && !state.game.completed) {
            delay(1000)
            if (!state.game.completed) state.tickSecond()
        }
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE || e == Lifecycle.Event.ON_STOP) state.persist() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            state.autoJob?.cancel()
            state.persist()
        }
    }
    BackHandler { state.persist(); onClose() }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(FeltTop, FeltBottom)))) {
        Felt()
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val compactHeight = isLandscape && maxHeight < 500.dp
            Column(Modifier.fillMaxSize()) {
                TopBar(state, compact = compactHeight, onClose = { state.persist(); onClose() })
                if (compactHeight) {
                    // Handy quer: Knöpfe seitlich, damit der Tisch die ganze Höhe bekommt.
                    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).fillMaxSize()) { TableArea(state) }
                        Column(Modifier.width(118.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                            BarButtons(state, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { TableArea(state) }
                        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BarButtons(state, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        AnimatedVisibility(state.celebrating, enter = fadeIn(), exit = fadeOut()) { Confetti() }
        if (state.paused) PauseOverlay { state.paused = false }
    }

    if (state.showRules) RulesSheet(RulesKind.SOLITAIRE) { state.showRules = false }
    if (state.confirmNew) {
        AlertDialog(
            onDismissRequest = { state.confirmNew = false },
            title = { Text("Neues Spiel starten?") },
            text = { Text("Das laufende Spiel geht verloren.") },
            confirmButton = {
                TextButton(onClick = { state.confirmNew = false; state.startNew() }) {
                    Text("Neues Spiel", color = Theme.Dyn.wrong.resolve(true))
                }
            },
            dismissButton = { TextButton(onClick = { state.confirmNew = false }) { Text("Abbrechen") } },
        )
    }
    if (state.showWin) {
        val g = state.game
        SolitaireWinView(
            title = "Alle Karten sortiert!",
            icon = { Glyph(suitGlyph(0), 60.dp, Color.White) },
            lines = listOf("Zeit: ${Format.time(g.elapsed)}", "Züge: ${g.moves}"),
            tint = Theme.solitaire,
            newTitle = "Neues Spiel",
            onNew = { state.startNew() },
            onClose = { state.showWin = false; onClose() },
        )
    }
}

/** Filz: feine Struktur und dunkler Rand. */
@Composable
private fun Felt() {
    Canvas(Modifier.fillMaxSize()) {
        val rng = SeededRandom(99uL)
        val d = density
        for (i in 0 until 420) {
            val x = rng.nextDoubleClosed(0.0, size.width.toDouble()).toFloat()
            val y = rng.nextDoubleClosed(0.0, size.height.toDouble()).toFloat()
            drawCircle(Color.White.copy(alpha = 0.05f), radius = 0.8f * d, center = Offset(x + 0.8f * d, y + 0.8f * d))
        }
        val r = 620f * d
        drawRect(Brush.radialGradient(
            0f to Color.Transparent, (160f / 620f) to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f),
            center = Offset(size.width / 2, size.height / 2), radius = r,
        ))
    }
}

@Composable
private fun TopBar(state: SolitaireState, compact: Boolean, onClose: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var haptics by remember { mutableStateOf(Prefs.haptics) }
    val g = state.game
    Row(Modifier.fillMaxWidth().height(if (compact) 44.dp else 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBackIosNew, "Zurück", tint = Color.White) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Solitaire · ${if (g.drawCount == 1) "1 Karte" else "3 Karten"}", color = Color.White,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val secondary = Color.White.copy(alpha = 0.6f)
            val tick = state.tick   // Züge neu lesen
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Schedule, null, tint = secondary, modifier = Modifier.size(12.dp))
                    Text(Format.time(state.seconds), color = secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SwapHoriz, null, tint = secondary, modifier = Modifier.size(12.dp))
                    Text(if (tick >= 0) "${g.moves} Züge" else "", color = secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Box(Modifier.size(26.dp).border(1.6.dp, Color.White, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MoreHoriz, "Menü", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Pause") }, leadingIcon = { Icon(Icons.Filled.Pause, null) },
                    onClick = { menu = false; state.paused = true })
                DropdownMenuItem(text = { Text("Spielregeln") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, null) },
                    onClick = { menu = false; state.showRules = true })
                DropdownMenuItem(text = { Text("Neues Spiel") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                    onClick = { menu = false; state.confirmNew = true })
                DropdownMenuItem(text = { Text("Haptik") }, leadingIcon = { Icon(Icons.Filled.Vibration, null) },
                    trailingIcon = { Switch(checked = haptics, onCheckedChange = { haptics = it; Prefs.haptics = it }) },
                    onClick = { haptics = !haptics; Prefs.haptics = haptics })
            }
        }
    }
}

@Composable
private fun BarButtons(state: SolitaireState, modifier: Modifier) {
    val canUndo = state.tick >= 0 && state.game.undoStack.isNotEmpty()
    BarButton(Icons.AutoMirrored.Filled.Undo, "Zurück", !canUndo, modifier) { state.undo() }
    BarButton(Icons.Filled.Lightbulb, "Tipp", false, modifier) { state.showHint() }
    BarButton(Icons.Filled.Refresh, "Neu", false, modifier) { state.confirmNew = true }
}

@Composable
private fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, disabled: Boolean, modifier: Modifier, action: () -> Unit) {
    Row(
        modifier.heightIn(min = 44.dp)
            .graphicsLayer { alpha = if (disabled) 0.4f else 1f }
            .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .bounceClick(enabled = !disabled, onClick = action),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PauseOverlay(onResume: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.15f else 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Filled.PauseCircle, null, tint = Color.White, modifier = Modifier.size(64.dp))
            Text("Pausiert", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Button(onClick = onResume, colors = ButtonDefaults.buttonColors(containerColor = Theme.sun, contentColor = Color.Black)) {
                Text("Weiter", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// MARK: Tisch

@Composable
private fun TableArea(state: SolitaireState) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val L = remember(w, h) { SolitaireLayout(w, h) }
        val tick = state.tick
        val game = state.game
        val places = remember(L, tick, game) { L.places(game) }
        state.layout = L
        state.places = places
        val drag = state.drag

        // Karten zur Ziel-Lage federn lassen (beim Drehen/Grössenwechsel sofort dort).
        LaunchedEffect(L, tick, game, drag) {
            val key = w to h
            val snap = state.animKey != key
            for (id in 0 until 52) {
                if (drag?.ids?.contains(id) == true) continue
                val r = places[id].rect
                val target = Offset(r.x, r.y)
                val a = state.anims[id]
                if (snap) a.snapTo(target)
                else if (a.targetValue != target || a.value != target) state.scope.launch { a.animateTo(target, moveSpring) }
            }
            state.animKey = key
        }

        Box(
            Modifier.fillMaxSize().then(
                if (state.paused && Build.VERSION.SDK_INT >= 31) Modifier.blur(24.dp) else Modifier,
            ),
        ) {
            TableContent(state, L, places, drag)
        }
    }
}

@Composable
private fun TableContent(state: SolitaireState, L: SolitaireLayout, places: List<SolitaireLayout.Place>, drag: DragInfo?) {
    val game = state.game
    val density = LocalDensity.current.density
    val cardW = L.cardW.dp
    val hint = state.hint
    val hintIDs: Set<Int> = hint?.let { h ->
        if (h.from == SolitairePile.Stock) game.stock.lastOrNull()?.let { listOf(it) } else game.cards(h.from, h.count)
    }.orEmpty().toSet()

    // Plätze
    Slot(L, SolitairePile.Stock, onClick = { if (!state.paused) state.drawTapped() }) {
        Icon(Icons.Filled.Sync, null, tint = Color.White.copy(alpha = if (game.waste.isEmpty()) 0.2f else 0.7f),
            modifier = Modifier.size(cardW * 0.4f))
    }
    Slot(L, SolitairePile.Waste) {}
    for (s in 0 until 4) {
        Slot(L, SolitairePile.Foundation(s)) { Glyph(suitGlyph(s), cardW * 0.55f, Color.White.copy(alpha = 0.25f)) }
    }
    for (t in 0 until 7) {
        Slot(L, SolitairePile.Tableau(t)) { Glyph("K", cardW * 0.4f, Color.White.copy(alpha = 0.18f), FontWeight.Black) }
    }

    // Karten
    for (id in 0 until 52) {
        androidx.compose.runtime.key(id) {
            val p = places[id]
            val dragIndex = drag?.ids?.indexOf(id) ?: -1
            val dragged = dragIndex >= 0
            val anim = state.anims[id]
            val pos = when {
                dragged -> Offset(p.rect.x, p.rect.y) + drag!!.translation
                state.animKey != (L.width to L.height) -> Offset(p.rect.x, p.rect.y)   // noch nicht eingerastet
                else -> anim.value
            }
            val z = p.z + (if (dragged) 1000f + dragIndex else 0f) + (if (!dragged && anim.isRunning) 500f else 0f)
            PlayingCard(
                id = id, faceUp = p.faceUp, width = cardW, glow = id in hintIDs,
                modifier = Modifier
                    .zIndex(z)
                    .offset { IntOffset((pos.x * density).roundToInt(), (pos.y * density).roundToInt()) }
                    .graphicsLayer { val s = if (dragged) 1.04f else 1f; scaleX = s; scaleY = s }
                    .pointerInput(id, state, density) { detectTapGestures(onTap = { state.cardTapped(id) }) }
                    .pointerInput(id, state, density) {
                        detectDragGestures(
                            onDragStart = { state.dragStart(id) },
                            onDragEnd = { state.dragEnd() },
                            onDragCancel = { state.dragEnd() },
                            onDrag = { change, amount ->
                                if (state.drag != null) {
                                    change.consume()
                                    state.dragBy(Offset(amount.x / density, amount.y / density))
                                }
                            },
                        )
                    },
            )
        }
    }

    // Ziel des Tipps
    if (hint != null) {
        val to = hint.to ?: (if (game.stock.isEmpty()) SolitairePile.Stock else null)
        if (to != null) {
            val target = (to as? SolitairePile.Tableau)?.let { t -> game.tableau[t.index].lastOrNull()?.let { places[it].rect } } ?: L.slot(to)
            Box(
                Modifier.zIndex(1500f)
                    .offset(target.x.dp, target.y.dp)
                    .size(target.width.dp, target.height.dp)
                    .edgeStroke(3.5.dp, Theme.sun, cardW * 0.11f),
            )
        }
    }

    if (game.canAutoComplete) {
        Box(Modifier.zIndex(2000f).fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier.padding(bottom = 12.dp)
                    .bounceClick { state.autoComplete() }
                    .background(Theme.sun, RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.AutoFixHigh, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                Text("Automatisch fertigstellen", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Leerer Platz: gestrichelter Rahmen mit Hinweis-Symbol. */
@Composable
private fun Slot(L: SolitaireLayout, pile: SolitairePile, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val r = L.slot(pile)
    val corner = L.cardW * 0.11f
    Box(
        Modifier.offset(r.x.dp, r.y.dp).size(r.width.dp, r.height.dp)
            .then(if (onClick != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cr = CornerRadius(corner * density)
            drawRoundRect(Color.Black.copy(alpha = 0.12f), cornerRadius = cr)
            val sw = 1.5f * density
            drawRoundRect(
                Color.White.copy(alpha = 0.28f), topLeft = Offset(sw / 2, sw / 2),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw), cornerRadius = cr,
                style = Stroke(width = sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * density, 4 * density))),
            )
        }
        content()
    }
}
