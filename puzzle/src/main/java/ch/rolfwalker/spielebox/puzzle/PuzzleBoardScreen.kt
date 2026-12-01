package ch.rolfwalker.spielebox.puzzle

import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.LocalDark
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.ScoreEntry
import ch.rolfwalker.spielebox.core.SoundFX
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.bounceClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Zugeschnittene Teile als Compose-Bilder. */
internal class PuzzleArt(val board: ImageBitmap, val pieces: List<ImageBitmap>, val cellW: Float, val cellH: Float, val pad: Float)

internal fun renderArt(start: PuzzleStart): PuzzleArt {
    val p = PuzzleRenderer.render(start.bitmap, start.session.layout)
    return PuzzleArt(start.bitmap.asImageBitmap(), p.images.map { it.asImageBitmap() }, p.cellW, p.cellH, p.pad)
}

/** Zustand der Bedienung (Ziehen, Zoom, Ablage). */
private class BoardUi {
    var dragPiece by mutableStateOf<Int?>(null)
    var dragFinger by mutableStateOf(Offset.Zero)
    var dragOffset = Offset.Zero
    var dragStart = Offset.Zero
    var dragFromTray = false
    var zoom by mutableFloatStateOf(1f)
    var zoomBase = 1f
    var pan by mutableStateOf(Offset.Zero)
    var panBase = Offset.Zero
    var trayScroll by mutableFloatStateOf(0f)
    var filter by mutableStateOf(TrayFilter.ALLE)
    var frame: PuzzleFrame? = null
    var lastTapTime = 0L
    var lastTapPos = Offset.Zero
    var flingJob: Job? = null
    var zoomJob: Job? = null
}

private const val MAX_ZOOM = 6f

/**
 * Spielfläche eines Puzzles: Tisch mit Brett, freie Ablage, Ablage unten (Hochformat) oder seitlich (Querformat),
 * eigene Kopfzeile mit Menü, Pause, Sieg. Speichert laufend (ausser im Wettlauf).
 */
@Composable
internal fun PuzzleBoardScreen(
    start: PuzzleStart,
    live: PuzzleLive?,
    onAgain: () -> Unit,
    onClose: () -> Unit,
) {
    val session = start.session
    val store = LocalStore.current
    val density = LocalDensity.current.density
    val dark = LocalDark.current
    val table = PuzzleSettings.table
    val tableColor = table.color(dark)
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()
    val ui = remember(session) { BoardUi() }

    var art by remember(session) { mutableStateOf<PuzzleArt?>(null) }
    LaunchedEffect(session) { art = withContext(Dispatchers.Default) { renderArt(start) } }

    var paused by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var showScores by remember { mutableStateOf(false) }
    var showWin by remember(session) { mutableStateOf(false) }
    var rank by remember(session) { mutableStateOf<Int?>(null) }
    var recorded by remember(session) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var failureDismissed by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun persist() {
        if (live != null || session.completed || art == null) return
        PuzzleSaves.save(store, session.makeSave())
    }

    fun close() {
        persist()
        live?.leave()
        onClose()
    }

    BackHandler(enabled = !showWin) { close() }

    // Zeit
    LaunchedEffect(session) {
        while (true) {
            delay(1000)
            val active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (active && !paused && art != null && !session.completed && (live == null || live.canPlay)) session.elapsed += 1
        }
    }
    DisposableEffect(session) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) persist() }
        lifecycle.addObserver(obs)
        session.onChange = { persist() }
        session.onPlaced = { i -> live?.sendPlaced(i, session.placed.size) }
        onDispose {
            lifecycle.removeObserver(obs)
            persist()
            session.onChange = null
            session.onPlaced = null
        }
    }

    fun finished() {
        if (recorded) return
        recorded = true
        Haptics.success()
        live?.sendFinished(session.elapsed, session.score)
        val entry = ScoreEntry(score = session.score, time = session.elapsed, mistakes = session.mistakes, hints = session.hints,
            motif = session.motifTitle, opponent = live?.opponentName)
        rank = store.addScore(entry, session.category)
        store.finished(session.category, session.elapsed, countsForBest = session.hints == 0,
            dailyKey = session.dailyKey?.let { PuzzleDaily.storeKey(it) })
        if (live == null) PuzzleSaves.clear(store)
        showWin = true
    }
    LaunchedEffect(session.completed) { if (session.completed) finished() }
    val opponentFinished = live?.opponentFinished ?: false
    LaunchedEffect(opponentFinished) { if (opponentFinished && !session.completed) showWin = true }

    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = tableColor)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(session, tableColor, onBack = { close() }, menuOpen = menuOpen, onMenu = { menuOpen = it }) {
                PuzzleMenu(
                    live = live, session = session,
                    onPause = { paused = true; menuOpen = false },
                    onRules = { showRules = true; menuOpen = false },
                    onScores = { showScores = true; menuOpen = false },
                    onReturnLoose = { session.returnAllLoose(); menuOpen = false },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val a = art
                if (a == null) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = tableColor)
                        Spacer(Modifier.height(12.dp))
                        Text("Teile werden zugeschnitten …", color = Theme.secondary)
                    }
                } else {
                    val blur = if (paused && Build.VERSION.SDK_INT >= 31) Modifier.blur(24.dp) else Modifier
                    Box(blur.fillMaxSize()) {
                        Table(
                            session = session, art = a, ui = ui, live = live, tableColor = tableColor, showPreview = showPreview,
                            decay = decay, interactive = { !paused && !session.completed && !showWin && (live == null || live.canPlay) },
                            scope = scope,
                            onZoom = { f, z -> setZoom(ui, f, z, scope) },
                            onPreview = { showPreview = !showPreview },
                        )
                    }
                    if (paused) {
                        Box(
                            Modifier.fillMaxSize().background(Theme.paper.copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.35f else 0.92f))
                                .clickable(enabled = true, onClick = {}),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Icon(Icons.Rounded.PauseCircle, null, tint = tableColor, modifier = Modifier.size(64.dp))
                                Text("Pausiert", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                                Button(onClick = { paused = false }, colors = ButtonDefaults.buttonColors(containerColor = tableColor),
                                    modifier = Modifier.height(50.dp)) { Text("Weiter", fontSize = 17.sp) }
                            }
                        }
                    }
                }
                val phase = live?.phase
                if (phase is PuzzleLive.Phase.Countdown) {
                    Column(
                        Modifier.fillMaxSize().background(Theme.paper.copy(alpha = 0.92f)).clickable(enabled = true, onClick = {}),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${phase.n}", fontSize = 120.sp, fontWeight = FontWeight.Black, color = tableColor)
                        Text("Gleich geht es los", color = Theme.secondary)
                    }
                }
            }
        }
        if (showWin) {
            val title = when {
                live == null -> "Puzzle gelöst!"
                live.opponentFinished && !session.completed -> "${live.opponentName} war schneller"
                else -> "Du hast gewonnen!"
            }
            val lines = buildList {
                if (live != null && !session.completed) {
                    add("${live.opponentName} hat das Puzzle in ${Format.time(live.opponentTime ?: 0.0)} gelöst.")
                    add("Du hattest ${session.placed.size} von ${session.count} Teilen.")
                } else {
                    add("Punkte: ${Format.number(session.score)}")
                    add("Zeit: ${Format.time(session.elapsed)}")
                    add(if (session.hints > 0) "Tipps: ${session.hints}" else "Ohne Tipps gelöst")
                    rank?.let { add(if (it == 1) "Neuer Highscore" else "Platz $it in der Bestenliste") }
                    live?.opponentTime?.let { add("${live.opponentName}: ${Format.time(it)}") }
                }
            }
            PuzzleWinView(
                title = title, lines = lines, tint = tableColor,
                newTitle = if (live == null && session.dailyKey == null) "Nochmal" else null,
                onNew = { showWin = false; onAgain() },
                onClose = { live?.leave(); onClose() },
            )
        }
    }

    val failed = live?.phase as? PuzzleLive.Phase.Failed
    if (failed != null && !session.completed && !showWin && !failureDismissed) {
        AlertDialog(
            onDismissRequest = { failureDismissed = true },
            title = { Text("Verbindung") },
            text = { Text(failed.message) },
            confirmButton = { TextButton(onClick = { failureDismissed = true }) { Text("Weiterspielen") } },
            dismissButton = { TextButton(onClick = { close() }) { Text("Beenden", color = Theme.wrong) } },
        )
    }
    if (showRules) RulesSheet(RulesKind.PUZZLE) { showRules = false }
    if (showScores) PuzzleScoresDialog(onDismiss = { showScores = false }, initialCount = session.requestedPieces.takeIf { it in PUZZLE_COUNTS } ?: 24)
}

private fun setZoom(ui: BoardUi, f: PuzzleFrame, z: Float, scope: kotlinx.coroutines.CoroutineScope) {
    val target = z.coerceIn(1f, MAX_ZOOM)
    val targetPan = if (target == 1f) Offset.Zero else f.settledPan(target, ui.pan)
    val fromZoom = ui.zoom
    val fromPan = ui.pan
    ui.zoomJob?.cancel()
    ui.zoomBase = target
    ui.panBase = targetPan
    ui.zoomJob = scope.launch {
        // Feder wie iOS `.spring(response: 0.35, dampingFraction: 0.85)`
        AnimationState(0f).animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 322f)) {
            val t = value
            ui.zoom = fromZoom + (target - fromZoom) * t
            ui.pan = Offset(fromPan.x + (targetPan.x - fromPan.x) * t, fromPan.y + (targetPan.y - fromPan.y) * t)
        }
        ui.zoom = target
        ui.pan = targetPan
    }
}

@Composable
private fun TopBar(
    session: PuzzleSession, tableColor: Color, onBack: () -> Unit, menuOpen: Boolean, onMenu: (Boolean) -> Unit,
    menu: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", tint = Theme.puzzle)
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${if (session.dailyKey == null) "Puzzle" else "Tagespuzzle"} · ${session.count} Teile",
                fontSize = 17.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(Icons.Rounded.Schedule, null, tint = tableColor, modifier = Modifier.size(12.dp))
                Text(Format.time(session.elapsed), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tableColor)
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            IconButton(onClick = { onMenu(true) }) { Icon(Icons.Rounded.MoreHoriz, "Menü", tint = Theme.puzzle) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu(false) }) { menu() }
        }
    }
}

@Composable
private fun PuzzleMenu(
    live: PuzzleLive?, session: PuzzleSession,
    onPause: () -> Unit, onRules: () -> Unit, onScores: () -> Unit, onReturnLoose: () -> Unit,
) {
    if (live == null) DropdownMenuItem(text = { Text("Pause") }, leadingIcon = { Icon(Icons.Rounded.Pause, null) }, onClick = onPause)
    DropdownMenuItem(text = { Text("Spielregeln") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null) }, onClick = onRules)
    DropdownMenuItem(text = { Text("Bestenliste") }, leadingIcon = { Icon(Icons.Rounded.EmojiEvents, null) }, onClick = onScores)
    DropdownMenuItem(
        text = { Text("Lose Teile in die Ablage") }, leadingIcon = { Icon(Icons.Rounded.MoveToInbox, null) },
        enabled = session.looseOrder.isNotEmpty(), onClick = onReturnLoose,
    )
    HorizontalDivider()
    MenuSection("Hilfen")
    MenuToggle("Blasses Hintergrundbild", PuzzleSettings.showImage) { PuzzleSettings.showImage = it }
    MenuToggle("Hinweis beim Einrasten", PuzzleSettings.snapHint) { PuzzleSettings.snapHint = it }
    HorizontalDivider()
    MenuSection("Aussehen")
    Text("Tischfarbe", fontSize = 14.sp, color = Theme.ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    TableColorRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), size = 26)
    MenuToggle("Schatten", PuzzleSettings.shadows) { PuzzleSettings.shadows = it }
    MenuToggle("Töne", PuzzleSettings.sounds) { PuzzleSettings.sounds = it }
    MenuToggle("Haptik", PuzzleSettings.haptics) { PuzzleSettings.haptics = it }
}

@Composable
private fun MenuSection(title: String) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Theme.secondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

@Composable
private fun MenuToggle(title: String, on: Boolean, set: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(title) },
        trailingIcon = { if (on) Icon(Icons.Rounded.Check, null, tint = Theme.puzzle) },
        onClick = { set(!on) },
    )
}

/** Auswahl der Tischfarbe als Farbkreise. */
@Composable
internal fun TableColorRow(modifier: Modifier = Modifier, size: Int = 30) {
    val current = PuzzleSettings.table
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        for (t in PuzzleTable.entries) {
            val c = t.color
            val sel = t == current
            Box(
                Modifier.size((size + 6).dp)
                    .border(if (sel) 2.dp else 0.dp, if (sel) c else Color.Transparent, CircleShape)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(c)
                    .border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                    .bounceClick { PuzzleSettings.table = t },
            )
        }
    }
}

// MARK: Tisch

/** Teil mit Mittelpunkt `center` zeichnen; `scale` = Bildschirmpixel pro Bildpixel. */
private fun DrawScope.drawPiece(
    img: ImageBitmap, art: PuzzleArt, center: Offset, scale: Float, alpha: Float = 1f,
    colorFilter: ColorFilter? = null, extra: Float = 1f,
) {
    val s = scale * extra
    val left = center.x - (art.cellW / 2 + art.pad) * s
    val top = center.y - (art.cellH / 2 + art.pad) * s
    withTransform({
        translate(left, top)
        scale(s, s, Offset.Zero)
    }) { drawImage(img, alpha = alpha, colorFilter = colorFilter) }
}

private val shadowFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn)

@Composable
private fun Table(
    session: PuzzleSession,
    art: PuzzleArt,
    ui: BoardUi,
    live: PuzzleLive?,
    tableColor: Color,
    showPreview: Boolean,
    decay: DecayAnimationSpec<Float>,
    interactive: () -> Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    onZoom: (PuzzleFrame, Float) -> Unit,
    onPreview: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val f = remember(session, wPx, hPx, density, live != null) { PuzzleFrame.compute(session, wPx, hPx, density, live != null) }
        ui.frame = f
        val cellColor = Theme.cell
        val sunColor = Theme.sun
        val inkColor = Theme.ink
        val imageOpacity = if (showPreview) 1f else if (PuzzleSettings.showImage) 0.16f else 0f
        val shadows = PuzzleSettings.shadows
        val snapHint = PuzzleSettings.snapHint
        val shown = visibleTray(session, ui.filter)

        fun toDp(px: Float) = (px / density).dp

        Box(
            Modifier.fillMaxSize().pointerInput(session) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fr = ui.frame ?: return@awaitEachGesture
                    ui.flingJob?.cancel()
                    if (!interactive() || ui.dragPiece != null) return@awaitEachGesture
                    val p = down.position
                    if (fr.isControl(p)) return@awaitEachGesture
                    if (fr.grid.rect.contains(p)) {
                        trayGesture(down, fr, ui, session, live, scope, decay)
                        return@awaitEachGesture
                    }
                    if (!fr.clip.contains(p)) return@awaitEachGesture
                    val g = fr.zoomed(ui.zoom, ui.pan)
                    val half = Size(g.cellOnScreen.width / 2, g.cellOnScreen.height / 2)
                    val hit = session.looseOrder.asReversed().firstOrNull { i ->
                        val c = session.looseCenter(i, g) ?: return@firstOrNull false
                        abs(p.x - c.x) <= half.width && abs(p.y - c.y) <= half.height
                    }
                    if (hit != null) {
                        val c = session.looseCenter(hit, g)!!
                        down.consume()
                        pieceDrag(down.id, hit, p, c - p, false, ui, session, live)
                    } else {
                        tableGesture(down, fr, ui, onZoom)
                    }
                }
            },
        ) {
            // Tisch mit Brett, eingerasteten und losen Teilen
            Canvas(Modifier.fillMaxSize()) {
                val g = f.zoomed(ui.zoom, ui.pan)
                val dragging = ui.dragPiece
                clipRect(f.clip.left, f.clip.top, f.clip.right, f.clip.bottom) {
                    val r = g.rect
                    val corner = CornerRadius(8.dp.toPx())
                    drawRoundRect(cellColor, r.topLeft, r.size, corner)
                    drawRoundRect(tableColor.copy(alpha = 0.16f), r.topLeft, r.size, corner)
                    if (imageOpacity > 0f) {
                        val path = Path().apply { addRoundRect(RoundRect(r, corner)) }
                        clipPath(path) {
                            withTransform({
                                translate(r.left, r.top)
                                scale(r.width / art.board.width, r.height / art.board.height, Offset.Zero)
                            }) { drawImage(art.board, alpha = imageOpacity) }
                        }
                    }
                    drawRoundRect(tableColor.copy(alpha = 0.85f), r.topLeft, r.size, corner, style = Stroke(3.dp.toPx()))
                    for (i in session.placed) drawPiece(art.pieces[i], art, g.slotCenter(i), g.scale)
                    val shadowDy = 2.dp.toPx()
                    for (i in session.looseOrder) {
                        if (i == dragging) continue
                        val c = session.looseCenter(i, g) ?: continue
                        if (shadows) drawPiece(art.pieces[i], art, c + Offset(0f, shadowDy), g.scale, alpha = 0.3f, colorFilter = shadowFilter)
                        drawPiece(art.pieces[i], art, c, g.scale)
                    }
                }
            }

            // Fortschritt und Hilfen
            ProgressRow(
                session, f, tableColor, sunColor, inkColor,
                Modifier.offset { IntOffset(f.rowRect.left.toInt(), f.rowRect.top.toInt()) }
                    .size(toDp(f.rowRect.width), toDp(f.rowRect.height)),
                onZoomOut = { onZoom(f, ui.zoom / 1.5f) },
                onZoomIn = { onZoom(f, ui.zoom * 1.5f) },
                showPreview = showPreview, onPreview = onPreview,
                onHint = { session.hint(); Haptics.tap() },
            )

            // Ablage
            TrayPanel(session, art, ui, f, shown, tableColor, scope)

            if (live != null && f.opponentRect != null) {
                val r = f.opponentRect
                OpponentPanel(
                    live, art, session,
                    Modifier.offset { IntOffset(r.left.toInt(), r.top.toInt()) }.size(toDp(r.width), toDp(r.height)),
                )
            }

            // Gezogenes Teil (und Hinweis beim Einrasten)
            Canvas(Modifier.fillMaxSize()) {
                val d = ui.dragPiece ?: return@Canvas
                val g = f.zoomed(ui.zoom, ui.pan)
                val center = ui.dragFinger + ui.dragOffset
                if (snapHint) {
                    val slot = g.slotCenter(d)
                    if (hypot(center.x - slot.x, center.y - slot.y) <= g.tolerance) {
                        clipRect(f.clip.left, f.clip.top, f.clip.right, f.clip.bottom) {
                            drawPiece(art.pieces[d], art, slot, g.scale, alpha = 0.45f)
                        }
                    }
                }
                drawPiece(art.pieces[d], art, center + Offset(0f, 4.dp.toPx()), g.scale, alpha = 0.4f, colorFilter = shadowFilter, extra = 1.04f)
                drawPiece(art.pieces[d], art, center, g.scale, extra = 1.04f)
            }
        }
    }
}

private fun visibleTray(session: PuzzleSession, filter: TrayFilter): List<Int> = when (filter) {
    TrayFilter.ALLE -> session.tray
    TrayFilter.RAND -> session.tray.filter { session.layout.isEdge(it) }
    TrayFilter.INNEN -> session.tray.filter { !session.layout.isEdge(it) }
}

private fun lift(pieceH: Float, density: Float): Float = min(90f * density, pieceH * 0.8f + 20f * density)

// MARK: Gesten

private fun beginDrag(ui: BoardUi, piece: Int, finger: Offset, offset: Offset, fromTray: Boolean) {
    ui.dragPiece = piece
    ui.dragOffset = offset
    ui.dragFinger = finger
    ui.dragStart = finger
    ui.dragFromTray = fromTray
    Haptics.tap()
}

private fun updateDrag(ui: BoardUi, finger: Offset, live: PuzzleLive?) {
    val d = ui.dragPiece ?: return
    ui.dragFinger = finger
    val f = ui.frame ?: return
    val g = f.zoomed(ui.zoom, ui.pan)
    val c = finger + ui.dragOffset
    live?.sendDrag(d, ((c.x - g.origin.x) / g.size.width).toDouble(), ((c.y - g.origin.y) / g.size.height).toDouble())
}

private fun endDrag(ui: BoardUi, session: PuzzleSession, live: PuzzleLive?) {
    val d = ui.dragPiece ?: return
    val f = ui.frame
    if (f != null) {
        val g = f.zoomed(ui.zoom, ui.pan)
        val center = ui.dragFinger + ui.dragOffset
        // In die Ablage zurück, wenn das Teil selbst über der Ablage liegt (nicht der Finger, das Teil schwebt darüber),
        // oder wenn ein Teil aus der Ablage kaum bewegt wurde.
        val moved = (ui.dragFinger - ui.dragStart).getDistance()
        val overTray = f.isOverTray(center) || (ui.dragFromTray && moved < f.dp(10f))
        when (session.drop(d, center, g, toTray = overTray)) {
            PuzzleDropResult.PLACED -> {
                Haptics.success()
                if (PuzzleSettings.sounds) SoundFX.snap()
            }
            else -> Haptics.tap()
        }
    }
    ui.dragPiece = null
    live?.sendDrag(null, 0.0, 0.0)
}

private suspend fun AwaitPointerEventScope.pieceDrag(
    id: PointerId, piece: Int, finger: Offset, offset: Offset, fromTray: Boolean,
    ui: BoardUi, session: PuzzleSession, live: PuzzleLive?,
) {
    beginDrag(ui, piece, finger, offset, fromTray)
    updateDrag(ui, finger, live)
    try {
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull { it.id == id } ?: break
            if (!ch.pressed) break
            ch.consume()
            updateDrag(ui, ch.position, live)
        }
    } finally {
        endDrag(ui, session, live)
    }
}

private enum class TrayStep { UP, MOVED, TIMEOUT }

/**
 * Ablage: Wischen entlang der Ablage scrollt (erst nach 12 dp), Ziehen zum Brett hin (nach oben bzw. nach links)
 * oder kurzes Halten hebt ein Teil auf.
 */
private suspend fun AwaitPointerEventScope.trayGesture(
    down: PointerInputChange, f: PuzzleFrame, ui: BoardUi, session: PuzzleSession, live: PuzzleLive?,
    scope: kotlinx.coroutines.CoroutineScope, decay: DecayAnimationSpec<Float>,
) {
    val slop = f.dp(12f)
    val holdSlop = f.dp(10f)
    val shown = visibleTray(session, ui.filter)
    val scroll0 = f.grid.clamp(ui.trayScroll, shown.size)
    val hit = f.grid.indexAt(down.position, scroll0, shown.size)?.let { shown[it] }
    var last = down.position
    var maxDist = 0f
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)

    suspend fun AwaitPointerEventScope.waitMove(): TrayStep {
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return TrayStep.UP
            if (!ch.pressed) return TrayStep.UP
            tracker.addPosition(ch.uptimeMillis, ch.position)
            last = ch.position
            val d = (ch.position - down.position).getDistance()
            maxDist = max(maxDist, d)
            if (d > slop) return TrayStep.MOVED
        }
    }

    var step = withTimeoutOrNull(250) { waitMove() } ?: TrayStep.TIMEOUT
    if (step == TrayStep.TIMEOUT) {
        if (hit != null && maxDist <= holdSlop) {
            // Halten: Teil schwebt über dem Finger
            val g = f.zoomed(ui.zoom, ui.pan)
            val pieceH = (session.cell.height + 2 * session.pad) * g.scale
            pieceDrag(down.id, hit, last, Offset(0f, -lift(pieceH, f.density)), true, ui, session, live)
            return
        }
        step = waitMove()
    }
    if (step == TrayStep.UP) return
    val d = last - down.position
    val towardBoard = if (f.side) -d.x > abs(d.y) else -d.y > abs(d.x)
    if (hit != null && towardBoard) {
        val g = f.zoomed(ui.zoom, ui.pan)
        val pieceH = (session.cell.height + 2 * session.pad) * g.scale
        pieceDrag(down.id, hit, last, Offset(0f, -lift(pieceH, f.density)), true, ui, session, live)
        return
    }
    // Scrollen
    var prev = last
    ui.trayScroll = f.grid.clamp(ui.trayScroll - (if (f.side) d.y - (d.y.coerceIn(-slop, slop)) else d.x - d.x.coerceIn(-slop, slop)), shown.size)
    while (true) {
        val ev = awaitPointerEvent()
        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
        if (!ch.pressed) break
        tracker.addPosition(ch.uptimeMillis, ch.position)
        val delta = ch.position - prev
        prev = ch.position
        ch.consume()
        ui.trayScroll = f.grid.clamp(ui.trayScroll - (if (f.side) delta.y else delta.x), shown.size)
    }
    val v = tracker.calculateVelocity()
    val velocity = -(if (f.side) v.y else v.x)
    if (abs(velocity) > 50f) {
        ui.flingJob = scope.launch {
            val n = shown.size
            AnimationState(ui.trayScroll, velocity).animateDecay(decay) {
                val c = f.grid.clamp(value, n)
                ui.trayScroll = c
                if (c != value) cancelAnimation()
            }
        }
    }
}

/** Tisch: Ziehen verschiebt das gezoomte Brett, zwei Finger zoomen, Doppeltippen zoomt hinein/heraus. */
private suspend fun AwaitPointerEventScope.tableGesture(
    down: PointerInputChange, f: PuzzleFrame, ui: BoardUi, onZoom: (PuzzleFrame, Float) -> Unit,
) {
    val start = down.position
    var pinching = false
    var panning = false
    var startDist = 0f
    var startZoom = ui.zoom
    while (true) {
        val ev = awaitPointerEvent()
        val pressed = ev.changes.filter { it.pressed }
        if (pressed.isEmpty()) break
        if (pressed.size >= 2) {
            val dist = (pressed[0].position - pressed[1].position).getDistance()
            if (!pinching) {
                pinching = true
                ui.zoomJob?.cancel()
                startDist = dist
                startZoom = ui.zoom
            } else if (startDist > 0f) {
                ui.zoom = (startZoom * dist / startDist).coerceIn(1f, MAX_ZOOM)
            }
            ev.changes.forEach { it.consume() }
            continue
        }
        if (pinching) continue
        val ch = pressed.first()
        val d = ch.position - start
        if (!panning && d.getDistance() > f.dp(6f)) panning = true
        if (panning && ui.zoom > 1f) {
            ui.pan = ui.panBase + d
            ch.consume()
        }
    }
    when {
        pinching -> {
            ui.zoomBase = ui.zoom
            if (ui.zoom <= 1f) { ui.pan = Offset.Zero; ui.panBase = Offset.Zero } else { ui.panBase = f.settledPan(ui.zoom, ui.pan); ui.pan = ui.panBase }
        }
        panning -> if (ui.zoom > 1f) { ui.panBase = f.settledPan(ui.zoom, ui.pan); ui.pan = ui.panBase }
        else -> {
            val now = SystemClock.uptimeMillis()
            if (now - ui.lastTapTime < 320 && (start - ui.lastTapPos).getDistance() < f.dp(40f)) {
                ui.lastTapTime = 0
                onZoom(f, if (ui.zoom > 1f) 1f else 2.5f)
            } else {
                ui.lastTapTime = now
                ui.lastTapPos = start
            }
        }
    }
}

// MARK: Leiste

@Composable
private fun ProgressRow(
    session: PuzzleSession, f: PuzzleFrame, tableColor: Color, sun: Color, ink: Color, modifier: Modifier,
    onZoomOut: () -> Unit, onZoomIn: () -> Unit, showPreview: Boolean, onPreview: () -> Unit, onHint: () -> Unit,
) {
    Row(
        modifier.padding(horizontal = if (f.side) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${session.placed.size}/${session.count}", fontSize = 15.sp, fontWeight = FontWeight.Black, color = ink, maxLines = 1)
            Box(Modifier.width(74.dp).height(7.dp).clip(RoundedCornerShape(50)).background(tableColor.copy(alpha = 0.2f))) {
                Box(
                    Modifier.fillMaxHeight().width((74 * session.progress).dp).clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(tableColor, sun))),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        RoundButton(Icons.Rounded.ZoomOut, "Verkleinern", Theme.sky, onClick = onZoomOut)
        RoundButton(Icons.Rounded.ZoomIn, "Vergrössern", Theme.mint, onClick = onZoomIn)
        RoundButton(if (showPreview) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Vorschau", Theme.puzzle, onClick = onPreview)
        RoundButton(Icons.Rounded.Lightbulb, "Tipp", Theme.sun, onClick = onHint)
    }
}

// MARK: Ablage

@Composable
private fun TrayPanel(
    session: PuzzleSession, art: PuzzleArt, ui: BoardUi, f: PuzzleFrame, shown: List<Int>, tableColor: Color,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val density = f.density
    fun toDp(px: Float) = (px / density).dp
    val r = f.trayRect
    val cell = Theme.cell
    LaunchedEffect(ui.filter) { ui.trayScroll = 0f }
    Box(
        Modifier.offset { IntOffset(r.left.toInt(), r.top.toInt()) }.size(toDp(r.width), toDp(r.height))
            .clip(RoundedCornerShape(20.dp))
            .background(cell.copy(alpha = 0.85f))
            .border(2.dp, tableColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().height(40.dp).padding(start = if (f.side) 8.dp else 12.dp, end = if (f.side) 8.dp else 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (flt in TrayFilter.entries) {
                val n = when (flt) {
                    TrayFilter.ALLE -> session.tray.size
                    TrayFilter.RAND -> session.tray.count { session.layout.isEdge(it) }
                    TrayFilter.INNEN -> session.tray.count { !session.layout.isEdge(it) }
                }
                val sel = ui.filter == flt
                Box(
                    Modifier.height(28.dp).clip(RoundedCornerShape(50))
                        .background(if (sel) tableColor else tableColor.copy(alpha = 0.14f))
                        .bounceClick { ui.filter = flt }
                        .padding(horizontal = if (f.side) 9.dp else 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${flt.title} $n", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else tableColor, maxLines = 1)
                }
            }
            Spacer(Modifier.weight(1f))
            fun page(dir: Int) {
                val target = f.grid.clamp(ui.trayScroll + dir * f.grid.pageStep(), shown.size)
                ui.flingJob?.cancel()
                ui.flingJob = scope.launch {
                    AnimationState(ui.trayScroll).animateTo(target, spring(dampingRatio = 0.9f, stiffness = 400f)) { ui.trayScroll = value }
                }
            }
            PageButton(if (f.side) Icons.Rounded.KeyboardArrowUp else Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Ablage zurückblättern", tableColor) { page(-1) }
            PageButton(if (f.side) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Ablage weiterblättern", tableColor) { page(1) }
        }
        if (shown.isEmpty()) {
            Text(
                if (session.tray.isEmpty()) "Ablage leer" else "Keine Teile in diesem Filter",
                color = Theme.secondary, modifier = Modifier.align(Alignment.Center),
            )
        }
    }
    // Raster (gezeichnet, nur sichtbare Teile)
    Canvas(Modifier.fillMaxSize()) {
        val g = f.grid
        val n = shown.size
        val scroll = g.clamp(ui.trayScroll, n)
        val dragging = ui.dragPiece
        clipRect(g.rect.left, g.rect.top, g.rect.right, g.rect.bottom) {
            for (k in g.visibleRange(scroll, n)) {
                val i = shown[k]
                val tl = g.itemTopLeft(k, scroll)
                withTransform({
                    translate(tl.x, tl.y)
                    scale(g.scale, g.scale, Offset.Zero)
                }) { drawImage(art.pieces[i], alpha = if (dragging == i) 0.2f else 1f) }
            }
        }
    }
}

@Composable
private fun PageButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.width(34.dp).height(28.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).bounceClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = color, modifier = Modifier.size(20.dp)) }
}

// MARK: Gegner

/** Kleine Live-Ansicht des gegnerischen Bretts: gesetzte Teile und das Teil, das gerade gezogen wird. */
@Composable
private fun OpponentPanel(live: PuzzleLive, art: PuzzleArt, session: PuzzleSession, modifier: Modifier) {
    val cell = Theme.cell
    val strong = Theme.strongLine
    val puzzle = Theme.puzzle
    val total = session.count
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(12.dp)).background(cell.copy(alpha = 0.6f))
            .border(1.dp, Theme.line, RoundedCornerShape(12.dp)).padding(6.dp),
    ) {
        val density = LocalDensity.current.density
        val boardH = constraints.maxHeight.toFloat()
        val imgW = art.cellW * session.layout.cols
        val imgH = art.cellH * session.layout.rows
        val k = min(constraints.maxWidth * 0.58f / imgW, boardH / imgH)
        val bw = imgW * k
        val bh = imgH * k
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Canvas(Modifier.size((bw / density).dp, (bh / density).dp)) {
                clipRect {
                    drawRect(cell)
                    withTransform({ scale(k, k, Offset.Zero) }) { drawImage(art.board, alpha = 0.10f) }
                    for (i in live.opponentPlaced) {
                        if (i !in art.pieces.indices) continue
                        val r = i / session.layout.cols
                        val c = i % session.layout.cols
                        drawPiece(art.pieces[i], art, Offset((c + 0.5f) * art.cellW * k, (r + 0.5f) * art.cellH * k), k)
                    }
                    live.opponentDrag?.let { d ->
                        if (d.piece in art.pieces.indices) {
                            val c = Offset((d.x * bw).toFloat(), (d.y * bh).toFloat())
                            drawPiece(art.pieces[d.piece], art, c + Offset(0f, 2.dp.toPx()), k, alpha = 0.35f, colorFilter = shadowFilter)
                            drawPiece(art.pieces[d.piece], art, c, k)
                        }
                    }
                }
                drawRect(strong, style = Stroke(1.dp.toPx()))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Person, null, tint = Theme.ink, modifier = Modifier.size(16.dp))
                    Text(live.opponentName, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("${live.opponentPlaced.size} von $total Teilen", fontSize = 15.sp, color = Theme.secondary)
                LinearProgressIndicator(
                    progress = { live.opponentPlaced.size.toFloat() / max(1, total) },
                    color = puzzle, trackColor = puzzle.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth(),
                )
                if (live.opponentDrag != null) Text("zieht ein Teil …", fontSize = 12.sp, color = puzzle)
                else if (!live.connected) Text("Verbindung getrennt", fontSize = 12.sp, color = Theme.wrong)
            }
        }
    }
}
