package ch.rolfwalker.spielebox

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ch.rolfwalker.spielebox.binairo.BinairoGame
import ch.rolfwalker.spielebox.binairo.BinairoSaves
import ch.rolfwalker.spielebox.binairo.BinairoScreen
import ch.rolfwalker.spielebox.binairo.BinairoSize
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.IconBadge
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.WidthClass
import ch.rolfwalker.spielebox.core.animationTime
import ch.rolfwalker.spielebox.core.bounceClick
import ch.rolfwalker.spielebox.core.widthClass
import ch.rolfwalker.spielebox.nonogram.NonogramGame
import ch.rolfwalker.spielebox.nonogram.NonogramSaves
import ch.rolfwalker.spielebox.nonogram.NonogramScreen
import ch.rolfwalker.spielebox.nonogram.NonogramSize
import ch.rolfwalker.spielebox.puzzle.PuzzleLoadFailedDialog
import ch.rolfwalker.spielebox.puzzle.PuzzleReplaceDialog
import ch.rolfwalker.spielebox.puzzle.PuzzleRequest
import ch.rolfwalker.spielebox.puzzle.PuzzleSaves
import ch.rolfwalker.spielebox.puzzle.PuzzleScreen
import ch.rolfwalker.spielebox.puzzle.PuzzleSetupSheet
import ch.rolfwalker.spielebox.schiffe.BattleLevel
import ch.rolfwalker.spielebox.schiffe.BattleLinkScreen
import ch.rolfwalker.spielebox.schiffe.BattleModel
import ch.rolfwalker.spielebox.schiffe.BattleScreen
import ch.rolfwalker.spielebox.solitaire.SolitaireGame
import ch.rolfwalker.spielebox.solitaire.SolitaireSaves
import ch.rolfwalker.spielebox.solitaire.SolitaireScreen
import ch.rolfwalker.spielebox.sudoku.KillerEngine
import ch.rolfwalker.spielebox.sudoku.SudokuDifficulty
import ch.rolfwalker.spielebox.sudoku.SudokuGame
import ch.rolfwalker.spielebox.sudoku.SudokuSaves
import ch.rolfwalker.spielebox.sudoku.SudokuScreen
import ch.rolfwalker.spielebox.viergewinnt.Connect4Level
import ch.rolfwalker.spielebox.viergewinnt.Connect4LinkScreen
import ch.rolfwalker.spielebox.viergewinnt.Connect4Model
import ch.rolfwalker.spielebox.viergewinnt.Connect4Screen
import ch.rolfwalker.spielebox.update.UpdateCard
import ch.rolfwalker.spielebox.update.UpdateFooter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin

/** Ziele, die als Vollbild über der Startseite geöffnet werden. */
sealed class Route {
    class Sudoku(val game: SudokuGame) : Route()
    class Nonogram(val game: NonogramGame) : Route()
    class Binairo(val game: BinairoGame) : Route()
    class Solitaire(val game: SolitaireGame) : Route()
    class Vier(val mode: Connect4Model.Mode) : Route()
    class VierLink(val link: PeerLink) : Route()
    class Schiffe(val mode: BattleModel.Mode) : Route()
    class SchiffeLink(val link: PeerLink) : Route()
    class Puzzle(val request: PuzzleRequest) : Route()
}

/** Farbe eines Spiels (hell/dunkel) wie `Theme.sudoku` usw. */
private val GameKind.tint: Color
    @Composable get() = RulesKind.of(this).tint

/** Startseite mit Tagesrätseln, angefangenen Spielen und allen Spielen; darüber die Spiele als Vollbild. */
@Composable
fun HomeScreen(deepLink: DeepLink?, onDeepLinkHandled: () -> Unit) {
    val store = LocalStore.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val stack = remember { mutableStateListOf<Route>() }
    var showStats by remember { mutableStateOf(false) }
    var showPuzzleSetup by remember { mutableStateOf(false) }
    var showPuzzleOnlineSetup by remember { mutableStateOf(false) }
    var rulesKind by remember { mutableStateOf<RulesKind?>(null) }
    var replaceAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingPuzzleReplace by remember { mutableStateOf(false) }
    var pendingDailyPuzzle by remember { mutableStateOf(false) }
    var puzzleLoadFailed by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var remindersOn by remember { mutableStateOf(Reminders.enabled) }
    var remindersDenied by remember { mutableStateOf(false) }
    var appeared by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    fun push(r: Route) { stack.add(r) }
    fun close(r: Route) { stack.remove(r) }

    val dayKey = Format.dayKey()

    // MARK: Start

    fun <T> generate(make: suspend () -> T, then: (T) -> Unit) {
        generating = true
        scope.launch {
            val result = make()
            generating = false
            then(result)
        }
    }

    fun startSudoku(d: SudokuDifficulty, force: Boolean) {
        if (SudokuSaves.sudoku(store) != null && !force) { replaceAction = { startSudoku(d, true) }; return }
        val g = SudokuGame.new(d)
        store.started(g.category)
        SudokuSaves.save(store, g)
        push(Route.Sudoku(g))
    }

    fun startNonogram(s: NonogramSize, force: Boolean) {
        if (NonogramSaves.load(store) != null && !force) { replaceAction = { startNonogram(s, true) }; return }
        val g = NonogramGame.new(s)
        store.started(g.category)
        NonogramSaves.save(store, g)
        push(Route.Nonogram(g))
    }

    fun startKiller(d: SudokuDifficulty) {
        val begin = {
            generate({ SudokuGame.newKillerAsync(d) }) { g ->
                store.started(g.category)
                SudokuSaves.save(store, g)
                push(Route.Sudoku(g))
            }
        }
        if (SudokuSaves.killer(store) != null) replaceAction = begin else begin()
    }

    fun startBinairo(size: BinairoSize) {
        val begin = {
            generate({ withContext(Dispatchers.Default) { BinairoGame.new(size) } }) { g ->
                store.started(g.category)
                BinairoSaves.save(store, g)
                push(Route.Binairo(g))
            }
        }
        if (BinairoSaves.load(store) != null) replaceAction = begin else begin()
    }

    fun startSolitaire(drawCount: Int) {
        val begin = {
            val g = SolitaireGame.new(drawCount)
            store.started(g.category)
            SolitaireSaves.save(store, g)
            push(Route.Solitaire(g))
        }
        if (SolitaireSaves.load(store) != null) replaceAction = begin else begin()
    }

    fun resumePuzzle() {
        if (PuzzleSaves.isCorrupt(store)) puzzleLoadFailed = true else push(Route.Puzzle(PuzzleRequest.Resume))
    }

    fun startDailyPuzzle(force: Boolean) {
        val save = PuzzleSaves.load(store)
        if (save != null && save.dailyKey != dayKey && !force) { pendingDailyPuzzle = true; return }
        push(Route.Puzzle(PuzzleRequest.Daily(dayKey)))
    }

    fun newPuzzle() {
        if (PuzzleSaves.load(store) != null) pendingPuzzleReplace = true else showPuzzleSetup = true
    }

    fun openDailySudoku() {
        // Ein angefangenes Tagesrätsel von heute geht weiter, sonst beginnt es neu.
        val saved = SudokuSaves.sudoku(store)
        push(Route.Sudoku(if (saved != null && saved.dailyKey == dayKey && !saved.completed) saved else SudokuGame.daily(dayKey)))
    }

    fun openDailyNonogram() {
        val saved = NonogramSaves.load(store)
        push(Route.Nonogram(if (saved != null && saved.dailyKey == dayKey && !saved.completed) saved else NonogramGame.new(NonogramSize.S10, dayKey)))
    }

    fun openDaily(kind: GameKind) {
        when (kind) {
            GameKind.SUDOKU -> openDailySudoku()
            GameKind.NONOGRAM -> openDailyNonogram()
            GameKind.PUZZLE -> startDailyPuzzle(false)
            else -> Unit
        }
    }

    /** Angefangenes Spiel öffnen. `false`, wenn keines gespeichert ist. */
    fun resume(kind: GameKind): Boolean {
        when (kind) {
            GameKind.SUDOKU -> SudokuSaves.sudoku(store)?.let { push(Route.Sudoku(it)); return true }
            GameKind.KILLER -> SudokuSaves.killer(store)?.let { push(Route.Sudoku(it)); return true }
            GameKind.BINAIRO -> BinairoSaves.load(store)?.let { push(Route.Binairo(it)); return true }
            GameKind.NONOGRAM -> NonogramSaves.load(store)?.let { push(Route.Nonogram(it)); return true }
            GameKind.SOLITAIRE -> SolitaireSaves.load(store)?.let { push(Route.Solitaire(it)); return true }
            GameKind.PUZZLE -> if (PuzzleSaves.load(store) != null || PuzzleSaves.isCorrupt(store)) { resumePuzzle(); return true }
            GameKind.VIER, GameKind.SCHIFFE -> Unit
        }
        return false
    }

    /** Neues Spiel in der üblichen Voreinstellung starten. */
    fun startNew(kind: GameKind) {
        when (kind) {
            GameKind.SUDOKU -> startSudoku(SudokuDifficulty.MITTEL, false)
            GameKind.KILLER -> startKiller(KillerEngine.levels[0])
            GameKind.BINAIRO -> startBinairo(BinairoSize.S6)
            GameKind.NONOGRAM -> startNonogram(NonogramSize.S10, false)
            GameKind.SOLITAIRE -> startSolitaire(1)
            GameKind.PUZZLE -> showPuzzleSetup = true
            GameKind.VIER -> push(Route.Vier(Connect4Model.Mode.Ai(Connect4Level.MITTEL)))
            GameKind.SCHIFFE -> push(Route.Schiffe(BattleModel.Mode.Ai(BattleLevel.MITTEL)))
        }
    }

    // MARK: Erinnerung

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && Reminders.enable(context, store.makeSnapshot())) remindersOn = true
        else { remindersOn = false; remindersDenied = true }
    }

    fun toggleReminders() {
        if (remindersOn) {
            Reminders.disable(context)
            remindersOn = false
        } else if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Reminders.enable(context, store.makeSnapshot())) {
            remindersOn = true
        } else {
            remindersOn = false
            remindersDenied = true
        }
    }

    // MARK: Verknüpfungen (Widgets)

    // `spielebox://daily/<spiel>`, `spielebox://resume/<spiel>` und `spielebox://new/<spiel>`.
    LaunchedEffect(deepLink) {
        val link = deepLink ?: return@LaunchedEffect
        val uri = Uri.parse(link.url)
        val action = uri.host
        val kind = uri.lastPathSegment?.let { GameKind.from(it) }
        if (uri.scheme != "spielebox" || action == null || kind == null) { onDeepLinkHandled(); return@LaunchedEffect }
        val somethingOpen = stack.isNotEmpty() || showPuzzleSetup || showPuzzleOnlineSetup || showStats || rulesKind != null
        stack.clear()
        showPuzzleSetup = false; showPuzzleOnlineSetup = false; showStats = false; rulesKind = null
        replaceAction = null; pendingDailyPuzzle = false; pendingPuzzleReplace = false
        delay(if (somethingOpen) 350 else 60)
        when (action) {
            "daily" -> openDaily(kind)
            "resume" -> resume(kind)
            "new" -> if (!resume(kind)) startNew(kind)
        }
        onDeepLinkHandled()
    }

    // MARK: Ansicht

    Box(Modifier.fillMaxSize()) {
        BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
        val top = stack.lastOrNull()
        if (top == null) {
            HomeContent(
                scroll = scroll,
                appeared = appeared,
                onAppeared = { appeared = true },
                dayKey = dayKey,
                remindersOn = remindersOn,
                actions = HomeActions(
                    toggleReminders = ::toggleReminders,
                    showStats = { showStats = true },
                    showRules = { rulesKind = it },
                    openDaily = ::openDaily,
                    resume = { resume(it) },
                    startSudoku = { startSudoku(it, false) },
                    startKiller = ::startKiller,
                    startBinairo = ::startBinairo,
                    startNonogram = { startNonogram(it, false) },
                    startSolitaire = ::startSolitaire,
                    newPuzzle = ::newPuzzle,
                    joinPuzzle = { push(Route.Puzzle(PuzzleRequest.RaceGuest())) },
                    // Der Wettlauf speichert nichts, ein laufendes Puzzle bleibt erhalten: keine Rückfrage nötig.
                    hostPuzzleOnline = { showPuzzleOnlineSetup = true },
                    joinPuzzleOnline = { push(Route.Puzzle(PuzzleRequest.RaceGuest(online = true))) },
                    push = ::push,
                ),
            )
        } else {
            key(top) {
                Box(Modifier.fillMaxSize().background(Theme.paper)) {
                    RouteView(top, onClose = { close(top) }, onPuzzleLoadFailed = { close(top); puzzleLoadFailed = true })
                }
            }
        }

        if (generating) GeneratingOverlay()
    }

    // MARK: Blätter und Rückfragen

    if (showStats) StatsSheet(onDismiss = { showStats = false })
    rulesKind?.let { k -> RulesSheet(k, onDismiss = { rulesKind = null }) }
    if (showPuzzleSetup) {
        PuzzleSetupSheet(
            onStart = { req -> showPuzzleSetup = false; push(Route.Puzzle(req)) },
            onDismiss = { showPuzzleSetup = false },
        )
    }
    if (showPuzzleOnlineSetup) {
        PuzzleSetupSheet(
            onStart = { req -> showPuzzleOnlineSetup = false; push(Route.Puzzle(req)) },
            onDismiss = { showPuzzleOnlineSetup = false },
            onlineOnly = true,
        )
    }
    replaceAction?.let { action ->
        AlertDialog(
            onDismissRequest = { replaceAction = null },
            title = { Text("Laufendes Spiel ersetzen?") },
            text = { Text("Der gespeicherte Spielstand geht verloren.") },
            confirmButton = { TextButton(onClick = { replaceAction = null; action() }) { Text("Neues Spiel", color = Theme.wrong) } },
            dismissButton = { TextButton(onClick = { replaceAction = null }) { Text("Abbrechen") } },
        )
    }
    if (pendingPuzzleReplace) {
        PuzzleReplaceDialog(daily = false, onConfirm = { pendingPuzzleReplace = false; showPuzzleSetup = true }, onCancel = { pendingPuzzleReplace = false })
    }
    if (pendingDailyPuzzle) {
        PuzzleReplaceDialog(daily = true, onConfirm = { pendingDailyPuzzle = false; startDailyPuzzle(true) }, onCancel = { pendingDailyPuzzle = false })
    }
    if (puzzleLoadFailed) {
        PuzzleLoadFailedDialog(
            onDiscard = { puzzleLoadFailed = false; PuzzleSaves.clear(store) },
            onKeep = { puzzleLoadFailed = false },
        )
    }
    if (remindersDenied) {
        AlertDialog(
            onDismissRequest = { remindersDenied = false },
            title = { Text("Mitteilungen sind ausgeschaltet") },
            text = { Text("Erlaube Mitteilungen für Spielebox in den Einstellungen, dann erinnert dich die App abends an das Tagesrätsel.") },
            confirmButton = {
                TextButton(onClick = {
                    remindersDenied = false
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                }) { Text("Einstellungen") }
            },
            dismissButton = { TextButton(onClick = { remindersDenied = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun RouteView(r: Route, onClose: () -> Unit, onPuzzleLoadFailed: () -> Unit) {
    when (r) {
        is Route.Sudoku -> SudokuScreen(r.game, onClose)
        is Route.Nonogram -> NonogramScreen(r.game, onClose)
        is Route.Binairo -> BinairoScreen(r.game, onClose)
        is Route.Solitaire -> SolitaireScreen(r.game, onClose)
        is Route.Vier -> Connect4Screen(r.mode, onClose)
        is Route.VierLink -> Connect4LinkScreen(r.link, onClose)
        is Route.Schiffe -> BattleScreen(r.mode, onClose)
        is Route.SchiffeLink -> BattleLinkScreen(r.link, onClose)
        is Route.Puzzle -> PuzzleScreen(r.request, onClose = onClose, onLoadFailed = onPuzzleLoadFailed)
    }
}

@Composable
private fun GeneratingOverlay() {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Theme.cell.copy(alpha = 0.96f)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Theme.puzzle)
            Spacer(Modifier.height(12.dp))
            Text("Rätsel wird erstellt …", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
        }
    }
}

/** Was die Startseite auslösen kann. */
private class HomeActions(
    val toggleReminders: () -> Unit,
    val showStats: () -> Unit,
    val showRules: (RulesKind) -> Unit,
    val openDaily: (GameKind) -> Unit,
    val resume: (GameKind) -> Unit,
    val startSudoku: (SudokuDifficulty) -> Unit,
    val startKiller: (SudokuDifficulty) -> Unit,
    val startBinairo: (BinairoSize) -> Unit,
    val startNonogram: (NonogramSize) -> Unit,
    val startSolitaire: (Int) -> Unit,
    val newPuzzle: () -> Unit,
    val joinPuzzle: () -> Unit,
    val hostPuzzleOnline: () -> Unit,
    val joinPuzzleOnline: () -> Unit,
    val push: (Route) -> Unit,
)

// MARK: - Startseite

@Composable
private fun HomeContent(
    scroll: androidx.compose.foundation.ScrollState,
    appeared: Boolean,
    onAppeared: () -> Unit,
    dayKey: String,
    remindersOn: Boolean,
    actions: HomeActions,
) {
    val store = LocalStore.current
    val version = store.version
    val entries = remember(version) { store.resumeEntries() }
    val wasAppeared = remember { appeared }
    LaunchedEffect(Unit) { onAppeared() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoCol = widthClass != WidthClass.COMPACT
        // Grosse Karten wie auf dem iPad nur, wenn auch genug Höhe da ist (nicht Handy quer).
        val regular = twoCol && maxHeight >= 500.dp
        val ui = HomeUi(regular, twoCol, appeared, wasAppeared, entries, actions)
        Backdrop(tint = Theme.puzzle)
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = if (regular) 1180.dp else 720.dp).fillMaxWidth()
                    .padding(horizontal = if (regular) 40.dp else 18.dp, vertical = if (regular) 20.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (regular) 30.dp else 22.dp),
            ) {
                ui.Header(Modifier.stagger(ui, 0), remindersOn)
                UpdateCard()
                ui.DailySection(Modifier.stagger(ui, 1), dayKey)
                if (entries.isNotEmpty()) ui.ResumeSection(Modifier.stagger(ui, 2))
                ui.Cards()
                UpdateFooter()
            }
        }
    }
}

/** Elemente der Startseite erscheinen nacheinander von unten. */
@Composable
private fun Modifier.stagger(ui: HomeUi, index: Int): Modifier {
    val anim = remember { Animatable(if (ui.wasAppeared) 1f else 0f) }
    LaunchedEffect(ui.appeared) {
        if (ui.appeared && anim.value < 1f) {
            delay(index * 60L)
            anim.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 130f))
        }
    }
    val lift = with(LocalDensity.current) { 26.dp.toPx() }
    return this.graphicsLayer {
        val p = anim.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * lift
        val s = 0.96f + 0.04f * p
        scaleX = s; scaleY = s
        transformOrigin = TransformOrigin(0.5f, 0f)
    }
}

private class HomeUi(
    val regular: Boolean,
    val twoCol: Boolean,
    val appeared: Boolean,
    val wasAppeared: Boolean,
    val entries: List<ResumeEntry>,
    val actions: HomeActions,
) {
    // MARK: Kopf

    @Composable
    fun Header(modifier: Modifier, remindersOn: Boolean) {
        Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Spielebox", maxLines = 1, softWrap = false,
                    style = TextStyle(
                        brush = Brush.horizontalGradient(listOf(Theme.sudoku, Theme.puzzle, Theme.pink)),
                        fontSize = if (regular) 48.sp else 36.sp, fontWeight = FontWeight.ExtraBold,
                    ),
                )
                Text(
                    "Heute, ${Format.day()}", color = Theme.secondary,
                    fontSize = if (regular) 20.sp else 15.sp, fontWeight = FontWeight.Medium,
                )
            }
            val badge = if (regular) 56.dp else 40.dp
            val reminderLabel = if (remindersOn) "Tagesrätsel-Erinnerung ausschalten" else "Tagesrätsel-Erinnerung einschalten"
            IconBadge(
                if (remindersOn) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff,
                if (remindersOn) Theme.pink else Theme.sky, badge,
                Modifier.bounceClick(onClick = actions.toggleReminders)
                    .semantics { contentDescription = reminderLabel; role = Role.Button },
            )
            Spacer(Modifier.width(10.dp))
            IconBadge(
                Icons.Rounded.BarChart, Theme.sun, badge,
                Modifier.bounceClick(onClick = actions.showStats).semantics { contentDescription = "Statistik"; role = Role.Button },
            )
        }
    }

    @Composable
    private fun Logo() {
        val colors = listOf(Theme.sudoku, Theme.nonogram, Theme.sun, Theme.mint, Theme.puzzle, Theme.pink, Theme.sky, Theme.sun, Theme.sudoku)
        val t = animationTime()
        val shape = RoundedCornerShape(14.dp)
        Column(
            Modifier.rotate(-6f).shadow(5.dp, shape, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
                .background(Theme.cell, shape).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (r in 0 until 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (c in 0 until 3) {
                        val k = r * 3 + c
                        Box(
                            Modifier.size(12.dp).scale(1f + 0.16f * sin(t * 2.2 + k * 0.75).toFloat())
                                .background(colors[k], RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }
        }
    }

    // MARK: Tagesrätsel

    @Composable
    fun DailySection(modifier: Modifier, dayKey: String) {
        val store = LocalStore.current
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (regular) 18.dp else 10.dp)) {
            DailyCard("Sudoku", "Mittel", GameKind.SUDOKU.icon, Theme.sudoku, Theme.sky, store.daily["sudoku-$dayKey"]) { actions.openDaily(GameKind.SUDOKU) }
            DailyCard("Nonogramm", "10 × 10", GameKind.NONOGRAM.icon, Theme.nonogram, Theme.sun, store.daily["nonogram-$dayKey"]) { actions.openDaily(GameKind.NONOGRAM) }
            DailyCard("Puzzle", "48 Teile", GameKind.PUZZLE.icon, Theme.puzzle, Theme.pink, store.daily["puzzle-$dayKey"]) { actions.openDaily(GameKind.PUZZLE) }
        }
    }

    @Composable
    private fun RowScope.DailyCard(
        title: String, subtitle: String, icon: ImageVector, color: Color, second: Color, time: Double?, onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(22.dp)
        Box(
            Modifier.weight(1f).height(if (regular) 190.dp else 112.dp)
                .bounceClick(onClick = onClick)
                .semantics { contentDescription = "Tages${title.lowercase()}, $subtitle"; role = Role.Button }
                .clip(shape).background(Brush.linearGradient(listOf(color, second))),
        ) {
            Icon(
                icon, null, tint = Color.White.copy(alpha = 0.22f),
                modifier = Modifier.align(Alignment.BottomEnd).offset(12.dp, 14.dp).size(if (regular) 124.dp else 72.dp).rotate(-10f),
            )
            Column(Modifier.fillMaxSize().padding(if (regular) 20.dp else 12.dp)) {
                Text(
                    "HEUTE", color = Color.White.copy(alpha = 0.8f),
                    fontSize = if (regular) 13.sp else 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                )
                Text(
                    title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = if (regular) 28.sp else 16.sp, fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.weight(1f))
                if (time != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, null, tint = Color.White, modifier = Modifier.size(if (regular) 20.dp else 15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(Format.time(time), color = Color.White, fontSize = if (regular) 17.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                } else {
                    Text(
                        subtitle, color = Color.White.copy(alpha = 0.9f), maxLines = 1,
                        fontSize = if (regular) 17.sp else 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    // MARK: Fortsetzen

    @Composable
    fun ResumeSection(modifier: Modifier) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayCircle, null, tint = Theme.mint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Weiterspielen", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Theme.ink)
            }
            val columns = if (twoCol) 2 else 1
            for (row in entries.chunked(columns)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (e in row) ResumeRow(e, Modifier.weight(1f).fillMaxHeight())
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    private fun ResumeRow(e: ResumeEntry, modifier: Modifier) {
        val kind = e.gameKind ?: return
        val color = kind.tint
        val shape = RoundedCornerShape(20.dp)
        Row(
            modifier.bounceClick { actions.resume(kind) }
                .background(Theme.cell.copy(alpha = 0.92f), shape).border(1.5.dp, color.copy(alpha = 0.4f), shape).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(kind.icon, color, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Format.time(e.elapsed)} · ${e.detail}", fontSize = 15.sp, color = Theme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            PlayCircleIcon(color, 30.dp)
        }
    }

    @Composable
    private fun PlayCircleIcon(color: Color, size: Dp) {
        Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
        }
    }

    // MARK: Spielfamilien

    @Composable
    fun Cards() {
        val cards: List<@Composable (Modifier) -> Unit> = listOf(
            { SudokuCard(it) }, { KillerCard(it) }, { BinairoCard(it) }, { NonogramCard(it) },
            { SolitaireCard(it) }, { PuzzleCard(it) }, { VierCard(it) }, { SchiffeCard(it) },
        )
        if (twoCol) {
            Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                for (pair in cards.withIndex().chunked(2)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        for ((i, card) in pair) card(Modifier.weight(1f).fillMaxHeight().stagger(this@HomeUi, 3 + i))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                cards.forEachIndexed { i, card -> card(Modifier.fillMaxWidth().stagger(this@HomeUi, 3 + i)) }
            }
        }
    }

    @Composable
    private fun SudokuCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.SUDOKU, "Sudoku", "Vier Stufen, immer eindeutig lösbar", GameKind.SUDOKU, resumable = true) {
            val colors = listOf(Theme.mint, Theme.sky, Theme.sun, Theme.nonogram)
            PillGrid(SudokuDifficulty.entries.mapIndexed { i, d ->
                val best = store.stats.bestTime["sudoku-${d.raw}"]
                PillSpec(d.title, best?.let { "Bestzeit ${Format.time(it)}" } ?: "Noch nicht gelöst", colors[i]) { actions.startSudoku(d) }
            }, columns = 2)
        }
    }

    @Composable
    private fun NonogramCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.NONOGRAM, "Nonogramm", "Bilder aus Zahlen, ohne Raten", GameKind.NONOGRAM, resumable = true) {
            val colors = listOf(Theme.sun, Theme.nonogram, Theme.pink)
            PillGrid(NonogramSize.entries.mapIndexed { i, s ->
                val best = store.stats.bestTime["nonogram-${s.raw}"]
                PillSpec(s.title, best?.let { "Beste ${Format.time(it)}" } ?: s.shortHint, colors[i]) { actions.startNonogram(s) }
            }, columns = 3)
        }
    }

    @Composable
    private fun KillerCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.KILLER, "Killer-Sudoku", "Sudoku mit Summen-Käfigen", GameKind.KILLER, resumable = true) {
            val colors = listOf(Theme.mint, Theme.sky, Theme.nonogram)
            PillGrid(KillerEngine.levels.mapIndexed { i, d ->
                val best = store.stats.bestTime["killer-${d.raw}"]
                PillSpec(d.title, best?.let { "Beste ${Format.time(it)}" } ?: "Offen", colors[i]) { actions.startKiller(d) }
            }, columns = 3)
        }
    }

    @Composable
    private fun BinairoCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.BINAIRO, "Binairo", "Nullen und Einsen, ohne Raten", GameKind.BINAIRO, resumable = true) {
            val colors = listOf(Theme.mint, Theme.sky, Theme.sun, Theme.pink)
            PillGrid(BinairoSize.entries.mapIndexed { i, sz ->
                val best = store.stats.bestTime["binairo-${sz.raw}"]
                PillSpec(sz.title, best?.let { "Beste ${Format.time(it)}" } ?: sz.level, colors[i]) { actions.startBinairo(sz) }
            }, columns = 2)
        }
    }

    @Composable
    private fun SolitaireCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.SOLITAIRE, "Solitaire", "Klondike mit Zug zurück und Tipp", GameKind.SOLITAIRE, resumable = true) {
            PillGrid(listOf(1, 3).map { n ->
                val best = store.stats.bestTime["solitaire-$n"]
                PillSpec(
                    if (n == 1) "1 Karte" else "3 Karten",
                    best?.let { "Beste ${Format.time(it)}" } ?: if (n == 1) "Leichter" else "Schwerer",
                    if (n == 1) Theme.mint else Theme.sun,
                ) { actions.startSolitaire(n) }
            }, columns = 2)
        }
    }

    @Composable
    private fun VierCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.VIER_GEWINNT, "Vier gewinnt", "Gegen das Gerät oder zu zweit", GameKind.VIER) {
            val colors = listOf(Theme.mint, Theme.sky, Theme.nonogram)
            PillGrid(Connect4Level.entries.mapIndexed { i, l ->
                val won = store.stats.won["vier-${l.raw}"] ?: 0
                PillSpec(l.title, if (won > 0) "${Format.number(won)} gewonnen" else "Gegen Gerät", colors[i]) {
                    actions.push(Route.Vier(Connect4Model.Mode.Ai(l)))
                }
            }, columns = 3)
            PillGrid(listOf(
                PillSpec("Ein Gerät", "Abwechselnd", Theme.sun) { actions.push(Route.Vier(Connect4Model.Mode.Local)) },
                PillSpec("Eröffnen", "Zwei Geräte", Theme.vier) { actions.push(Route.VierLink(PeerLink(PeerLink.Role.HOST, "vier"))) },
                PillSpec("Beitreten", "Zwei Geräte", Theme.puzzle) { actions.push(Route.VierLink(PeerLink(PeerLink.Role.GUEST, "vier"))) },
            ), columns = 3)
            OnlinePills(
                Theme.vier,
                host = { actions.push(Route.VierLink(PeerLink.online(PeerLink.Role.HOST, "vier"))) },
                join = { actions.push(Route.VierLink(PeerLink.online(PeerLink.Role.GUEST, "vier"))) },
            )
        }
    }

    @Composable
    private fun SchiffeCard(modifier: Modifier) {
        val store = LocalStore.current
        Family(modifier, RulesKind.SCHIFFE, "Schiffe versenken", "Gegen das Gerät oder zu zweit", GameKind.SCHIFFE) {
            val colors = listOf(Theme.mint, Theme.sky, Theme.nonogram)
            PillGrid(BattleLevel.entries.mapIndexed { i, l ->
                val won = store.stats.won["schiffe-${l.raw}"] ?: 0
                PillSpec(l.title, if (won > 0) "${Format.number(won)} gewonnen" else "Gegen Gerät", colors[i]) {
                    actions.push(Route.Schiffe(BattleModel.Mode.Ai(l)))
                }
            }, columns = 3)
            PillGrid(listOf(
                PillSpec("Eröffnen", "Zwei Geräte", Theme.schiffe) { actions.push(Route.SchiffeLink(PeerLink(PeerLink.Role.HOST, "schiffe"))) },
                PillSpec("Beitreten", "Zwei Geräte", Theme.puzzle) { actions.push(Route.SchiffeLink(PeerLink(PeerLink.Role.GUEST, "schiffe"))) },
            ), columns = 2)
            OnlinePills(
                Theme.schiffe,
                host = { actions.push(Route.SchiffeLink(PeerLink.online(PeerLink.Role.HOST, "schiffe"))) },
                join = { actions.push(Route.SchiffeLink(PeerLink.online(PeerLink.Role.GUEST, "schiffe"))) },
            )
        }
    }

    @Composable
    private fun PuzzleCard(modifier: Modifier) {
        Family(modifier, RulesKind.PUZZLE, "Puzzle", "12 bis 400 Teile, echte Fotos oder eigene", GameKind.PUZZLE, resumable = true) {
            PillGrid(listOf(
                PillSpec("Neues Puzzle", "Teile frei ablegen", Theme.puzzle) { actions.newPuzzle() },
                PillSpec("Beitreten", "Wettlauf mit Freund", Theme.sky) { actions.joinPuzzle() },
            ), columns = 2)
            OnlinePills(Theme.puzzle, host = { actions.hostPuzzleOnline() }, join = { actions.joinPuzzleOnline() })
        }
    }

    /** Spiel übers Internet mit Code, auch mit iPhones. */
    @Composable
    private fun OnlinePills(color: Color, host: () -> Unit, join: () -> Unit) {
        PillGrid(listOf(
            PillSpec("Online eröffnen", "Mit Code übers Internet", color, host),
            PillSpec("Online beitreten", "Mit Code übers Internet", Theme.sky, join),
        ), columns = 2)
    }

    @Composable
    private fun Family(
        modifier: Modifier, rules: RulesKind, title: String, subtitle: String, kind: GameKind,
        resumable: Boolean = false, content: @Composable () -> Unit,
    ) {
        val color = kind.tint
        val shape = RoundedCornerShape(26.dp)
        Column(
            modifier.background(Theme.cell.copy(alpha = 0.9f), shape).border(2.dp, color.copy(alpha = 0.4f), shape)
                .padding(if (regular) 24.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(kind.icon, color, if (regular) 60.dp else 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = if (regular) 28.sp else 20.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink)
                    Text(subtitle, fontSize = if (regular) 15.sp else 13.sp, color = Theme.secondary)
                }
                Icon(
                    Icons.AutoMirrored.Rounded.Help, "Spielregeln $title", tint = color.copy(alpha = 0.75f),
                    modifier = Modifier.size(if (regular) 34.dp else 30.dp).bounceClick { actions.showRules(rules) },
                )
            }
            if (resumable) {
                entries.firstOrNull { it.kind == kind.raw }?.let { e -> ResumeBanner(e, color) { actions.resume(kind) } }
            }
            content()
        }
    }

    /** Hinweis in der Spielkarte: Hier geht es mit dem angefangenen Spiel weiter. */
    @Composable
    private fun ResumeBanner(e: ResumeEntry, color: Color, onClick: () -> Unit) {
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier.fillMaxWidth().bounceClick(onClick = onClick)
                .background(color.copy(alpha = 0.18f), shape).border(2.dp, color, shape)
                .padding(horizontal = if (regular) 16.dp else 12.dp, vertical = if (regular) 12.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayCircleIcon(color, 30.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Fortsetzen", color = color, fontSize = if (regular) 20.sp else 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${e.title} · ${Format.time(e.elapsed)} · ${e.detail}", color = Theme.ink.copy(alpha = 0.72f),
                    fontSize = if (regular) 15.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    private class PillSpec(val title: String, val detail: String, val color: Color, val action: () -> Unit)

    @Composable
    private fun PillGrid(pills: List<PillSpec>, columns: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in pills.chunked(columns)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (p in row) Pill(p, Modifier.weight(1f).fillMaxHeight())
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun Pill(p: PillSpec, modifier: Modifier) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier.heightIn(min = if (regular) 74.dp else 52.dp)
                .bounceClick(onClick = p.action)
                .background(p.color.copy(alpha = 0.15f), shape).border(1.5.dp, p.color.copy(alpha = 0.45f), shape)
                .padding(horizontal = if (regular) 16.dp else 12.dp, vertical = if (regular) 14.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(
                p.title, color = p.color, fontSize = if (regular) 20.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = if (regular) 20.sp else 17.sp),
            )
            Text(p.detail, color = Theme.ink.copy(alpha = 0.72f), fontSize = if (regular) 15.sp else 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = if (regular) 19.sp else 15.sp)
        }
    }
}
