package ch.rolfwalker.spielebox.sudoku

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import ch.rolfwalker.spielebox.core.bounceClick
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sudoku- oder Killer-Sudoku-Spiel als ganzer Bildschirm (eigene Kopfzeile mit Zurück, Titel und Menü),
 * 1:1 nach `SudokuScreen` der iOS-App. Speichert selbst (Timer, Pause der App, Verlassen).
 */
@Composable
fun SudokuScreen(game: SudokuGame, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var state by remember { mutableStateOf(game.copyGame()) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var notesMode by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var showWin by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var ticks by remember { mutableIntStateOf(0) }

    var showErrors by remember { mutableStateOf(Prefs.bool("showErrors", true)) }
    var cleanNotes by remember { mutableStateOf(Prefs.bool("cleanNotes", true)) }
    var haptics by remember { mutableStateOf(Prefs.haptics) }

    val focus = remember { FocusRequester() }

    fun update(block: (SudokuGame) -> Unit) {
        val g = state.copyGame()
        block(g)
        state = g
    }

    fun persist() {
        if (state.completed) return
        SudokuSaves.save(store, state)
    }

    fun afterChange() {
        if (state.completed) {
            Haptics.success()
            store.finished(state.category, state.elapsed, countsForBest = state.hints == 0,
                dailyKey = state.dailyKey?.let { SudokuGame.dailyStoreKey(it) })
            SudokuSaves.clear(store, state)
            showWin = true
        } else {
            SudokuSaves.save(store, state)
        }
    }

    fun enter(digit: Int) {
        val i = selected ?: return
        var mistake = false
        update { mistake = it.enter(digit, i, notesMode, cleanNotes) }
        if (mistake && showErrors) Haptics.error() else Haptics.tap()
        afterChange()
    }

    fun erase() {
        val i = selected ?: return
        update { it.erase(i) }
        afterChange()
    }

    fun hint() {
        var hit: Int? = null
        update { hit = it.hint(selected) }
        hit?.let { selected = it }
        Haptics.tap()
        afterChange()
    }

    fun move(delta: Int) {
        val cur = selected ?: 40
        val col = cur % 9
        if ((delta == -1 && col == 0) || (delta == 1 && col == 8)) return
        val next = cur + delta
        if (next in 0 until 81) selected = next
    }

    fun close() {
        persist()
        onClose()
    }

    fun restartSameDifficulty() {
        val d = state.difficulty
        val killer = state.isKiller
        showWin = false
        fun begin(g: SudokuGame) {
            state = g
            selected = null
            store.started(g.category)
            SudokuSaves.save(store, g)
        }
        if (killer) {
            // Killer-Sudoku braucht etwas Zeit: im Hintergrund erzeugen.
            generating = true
            scope.launch {
                val g = SudokuGame.newKillerAsync(d)
                generating = false
                begin(g)
            }
        } else {
            begin(SudokuGame.new(d))
        }
    }

    // Zeit läuft nur, wenn die App im Vordergrund ist (wie scenePhase == .active).
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val active = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!active || paused || currentState.completed || generating) continue
            update { it.elapsed += 1 }
            ticks += 1
            if (ticks % 10 == 0) SudokuSaves.save(store, state)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) persist()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            persist()
        }
    }

    BackHandler(enabled = !showWin) { close() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val tint = if (state.isKiller) Theme.killer else Theme.sudoku

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || paused || showWin) return@onKeyEvent false
                val digit = digitFor(e.key)
                when {
                    digit != null -> { enter(digit); true }
                    e.key == Key.Backspace || e.key == Key.Delete -> { erase(); true }
                    e.key == Key.DirectionUp -> { move(-9); true }
                    e.key == Key.DirectionDown -> { move(9); true }
                    e.key == Key.DirectionLeft -> { move(-1); true }
                    e.key == Key.DirectionRight -> { move(1); true }
                    else -> false
                }
            },
    ) {
        Backdrop(tint = tint)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(
                game = state,
                onBack = { close() },
                onPause = { paused = true },
                onRules = { showRules = true },
                showErrors = showErrors, onShowErrors = { showErrors = it; Prefs.setBool("showErrors", it) },
                cleanNotes = cleanNotes, onCleanNotes = { cleanNotes = it; Prefs.setBool("cleanNotes", it) },
                haptics = haptics, onHaptics = { haptics = it; Prefs.haptics = it },
            )
            Box(Modifier.fillMaxSize()) {
                val blur by animateFloatAsState(if (paused) 24f else 0f, label = "blur")
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .blur(blur.dp)
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    val wide = maxWidth > maxHeight * 1.15f
                    val board: @Composable (Modifier) -> Unit = { m ->
                        SudokuBoard(state, selected, showErrors, modifier = m) { i ->
                            selected = i
                            Haptics.tap()
                        }
                    }
                    val controls: @Composable (Modifier) -> Unit = { m ->
                        Controls(
                            game = state, selected = selected, notesMode = notesMode, modifier = m,
                            onUndo = { update { it.undo() }; persist() },
                            onErase = { erase() },
                            onNotes = { notesMode = !notesMode },
                            onHint = { hint() },
                            onDigit = { enter(it) },
                        )
                    }
                    if (wide) {
                        // Querformat / Tablet: Brett links, Bedienung rechts.
                        val controlsWidth = min(420.dp, maxWidth * 0.42f)
                        val side = min(maxHeight, maxWidth - controlsWidth - 28.dp).coerceAtLeast(0.dp)
                        Row(
                            Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            board(Modifier.size(side))
                            controls(Modifier.width(controlsWidth))
                        }
                    } else {
                        // Hochformat: Brett oben, Bedienung darunter, Breite auf 720 dp begrenzt.
                        val controlsHeight = 58.dp + 14.dp + 58.dp
                        val side = min(min(maxWidth, 720.dp), maxHeight - controlsHeight - 18.dp).coerceAtLeast(0.dp)
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            board(Modifier.size(side))
                            controls(Modifier.widthIn(max = 720.dp).fillMaxWidth())
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (paused) {
                    // Eingaben auf dem verschwommenen Spielfeld abfangen.
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                        ) {},
                    )
                    PauseOverlay(Modifier.align(Alignment.Center)) { paused = false }
                }
            }
        }

        if (generating) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = tint)
            }
        }

        AnimatedVisibility(
            visible = showWin,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            WinView(
                title = "Geschafft!",
                lines = listOf(
                    "Zeit: ${Format.time(state.elapsed)}",
                    "Fehler: ${state.mistakes}",
                    if (state.hints > 0) "Tipps: ${state.hints}" else "Ohne Tipps gelöst",
                ),
                tint = Theme.sudoku,
                newTitle = if (state.dailyKey == null) "Neues Spiel" else null,
                onNew = { restartSameDifficulty() },
                onClose = { showWin = false; onClose() },
            )
        }
    }

    if (showRules) RulesSheet(kind = if (state.isKiller) RulesKind.KILLER else RulesKind.SUDOKU) { showRules = false }
}

private fun digitFor(key: Key): Int? = when (key) {
    Key.One, Key.NumPad1 -> 1
    Key.Two, Key.NumPad2 -> 2
    Key.Three, Key.NumPad3 -> 3
    Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5
    Key.Six, Key.NumPad6 -> 6
    Key.Seven, Key.NumPad7 -> 7
    Key.Eight, Key.NumPad8 -> 8
    Key.Nine, Key.NumPad9 -> 9
    else -> null
}

// Kopfzeile

@Composable
private fun TopBar(
    game: SudokuGame,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onRules: () -> Unit,
    showErrors: Boolean, onShowErrors: (Boolean) -> Unit,
    cleanNotes: Boolean, onCleanNotes: (Boolean) -> Unit,
    haptics: Boolean, onHaptics: (Boolean) -> Unit,
) {
    val accent = if (game.isKiller) Theme.killer else Theme.sudoku
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, contentDescription = "Zurück", tint = accent)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when {
                game.isKiller -> "Killer-Sudoku · ${game.difficulty.title}"
                game.dailyKey == null -> "Sudoku · ${game.difficulty.title}"
                else -> "Tagesrätsel · ${game.difficulty.title}"
            }
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
                    Text(Format.time(game.elapsed), fontSize = 12.sp, color = Theme.secondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.HighlightOff, contentDescription = null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
                    Text("${game.mistakes} Fehler", fontSize = 12.sp, color = Theme.secondary)
                }
            }
        }
        Box {
            var open by remember { mutableStateOf(false) }
            IconButton(onClick = { open = true }) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "Menü", tint = accent)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("Pause") },
                    leadingIcon = { Icon(Icons.Rounded.Pause, null) },
                    onClick = { open = false; onPause() },
                )
                DropdownMenuItem(
                    text = { Text("Spielregeln") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null) },
                    onClick = { open = false; onRules() },
                )
                ToggleItem("Fehler sofort anzeigen", showErrors, onShowErrors)
                ToggleItem("Notizen automatisch bereinigen", cleanNotes, onCleanNotes)
                ToggleItem("Haptik", haptics, onHaptics)
            }
        }
    }
}

@Composable
private fun ToggleItem(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(title) },
        leadingIcon = {
            if (on) Icon(Icons.Rounded.Check, null) else Spacer(Modifier.size(24.dp))
        },
        onClick = { onChange(!on) },
    )
}

// Bedienung

@Composable
private fun Controls(
    game: SudokuGame,
    selected: Int?,
    notesMode: Boolean,
    modifier: Modifier,
    onUndo: () -> Unit,
    onErase: () -> Unit,
    onNotes: () -> Unit,
    onHint: () -> Unit,
    onDigit: (Int) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolButton(Icons.AutoMirrored.Rounded.Undo, "Rückgängig", Theme.sky, disabled = game.undoStack.isEmpty(), onClick = onUndo)
            ToolButton(Icons.AutoMirrored.Rounded.Backspace, "Löschen", Theme.pink, disabled = selected == null, onClick = onErase)
            ToolButton(Icons.Rounded.Edit, "Notizen", Theme.sun, active = notesMode, onClick = onNotes)
            ToolButton(Icons.Rounded.Lightbulb, "Tipp", Theme.mint, onClick = onHint)
        }
        NumberPad(game, notesMode, onDigit)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ToolButton(
    icon: ImageVector,
    title: String,
    color: Color,
    active: Boolean = false,
    disabled: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val fg = if (active) Color.White else color
    Column(
        Modifier
            .weight(1f)
            .height(58.dp)
            .alpha(if (disabled) 0.4f else 1f)
            .bounceClick(enabled = !disabled, onClick = onClick)
            .background(if (active) color else color.copy(alpha = 0.16f), shape)
            .then(if (active) Modifier else Modifier.border(1.5.dp, color.copy(alpha = 0.5f), shape))
            .semantics { contentDescription = title },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

private val digitColors = listOf(
    Theme.Dyn.sky, Theme.Dyn.mint, Theme.Dyn.sun, Theme.Dyn.nonogram, Theme.Dyn.pink, Theme.Dyn.puzzle,
    Theme.Dyn.sudoku, Theme.Dyn.mint, Theme.Dyn.sky,
)

@Composable
private fun NumberPad(game: SudokuGame, notesMode: Boolean, onDigit: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in 1..9) {
            val left = 9 - game.count(d)
            val color = digitColors[d - 1].color
            val disabled = left <= 0 && !notesMode
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 58.dp)
                    .alpha(if (disabled) 0.3f else 1f)
                    .bounceClick(enabled = !disabled) { onDigit(d) }
                    .background(color.copy(alpha = 0.16f), shape)
                    .border(1.5.dp, color.copy(alpha = 0.5f), shape)
                    .semantics { contentDescription = "Zahl $d" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("$d", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = color, lineHeight = 30.sp)
                Text(if (left > 0) "$left" else "", fontSize = 10.sp, color = Theme.secondary, lineHeight = 12.sp)
            }
        }
    }
}

@Composable
private fun PauseOverlay(modifier: Modifier, onResume: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = Theme.sudoku, modifier = Modifier.size(64.dp))
        Text("Pausiert", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
        Button(
            onClick = onResume,
            colors = ButtonDefaults.buttonColors(containerColor = Theme.sudoku, contentColor = Color.White),
        ) { Text("Weiter", fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
    }
}
