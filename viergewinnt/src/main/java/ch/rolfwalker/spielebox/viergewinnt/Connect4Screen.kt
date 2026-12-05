package ch.rolfwalker.spielebox.viergewinnt

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.LinkLobby
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.SoundEffect
import ch.rolfwalker.spielebox.core.SoundFX
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.animationTime
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.sin

private val easeIn = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** «Vier gewinnt» über zwei Geräte: zuerst das Wartezimmer, dann das Spiel. */
@Composable
fun Connect4LinkScreen(link: PeerLink, onClose: () -> Unit) {
    // Einmal anlegen: Ein neues Objekt würde bei jeder Neuzeichnung ein neues Spiel beginnen.
    val mode = remember(link) { Connect4Model.Mode.Link(link) }
    LinkLobby(link = link, title = "Vier gewinnt", icon = GameKind.VIER.icon, tint = Theme.vier, onCancel = { link.stop(); onClose() }) {
        Connect4Screen(mode = mode, onClose = onClose)
    }
}

/** Ein Spiel «Vier gewinnt», bildschirmfüllend mit eigener Leiste. */
@Composable
fun Connect4Screen(mode: Connect4Model.Mode, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val model = remember(mode) { Connect4Model(mode, scope) }
    var showRules by remember { mutableStateOf(false) }
    var sounds by remember { mutableStateOf(Prefs.sounds) }
    var recorded by remember { mutableStateOf(false) }
    var celebrate by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }

    val close = { model.leave(); onClose() }
    BackHandler { close() }
    DisposableEffect(model) { onDispose { model.leave() } }

    val over = model.board.isOver
    LaunchedEffect(over, model.round) {
        if (!over) { recorded = false; celebrate = false; return@LaunchedEffect }
        if (recorded) return@LaunchedEffect
        recorded = true
        val b = model.board
        val statsKey = (model.mode as? Connect4Model.Mode.Ai)?.let { "vier-${it.level.raw}" }
        if (statsKey != null) store.started(statsKey)
        val iWon = when (model.mode) {
            is Connect4Model.Mode.Ai -> b.winner == 1
            Connect4Model.Mode.Local -> b.winner != 0
            is Connect4Model.Mode.Link -> b.winner == model.me
        }
        if (statsKey != null && b.winner == 1) store.finished(statsKey, model.duration, countsForBest = true, dailyKey = null)
        delay(900)     // nach dem Landen der letzten Scheibe
        if (b.winner == 0) {
            SoundFX.play(SoundEffect.DRAW)
        } else if (iWon) {
            SoundFX.play(SoundEffect.WIN)
            Haptics.success()
            celebrate = true
        } else {
            SoundFX.play(SoundEffect.LOSE)
            Haptics.error()
            shake.animateTo(shake.value + 1f, tween(500, easing = LinearEasing))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = Theme.vier)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            GameTopBar("Vier gewinnt", Theme.vier, onBack = close) { dismiss ->
                DropdownMenuItem(
                    text = { Text("Spielregeln") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null) },
                    onClick = { dismiss(); showRules = true },
                )
                DropdownMenuItem(
                    text = { Text("Ton") },
                    trailingIcon = { Switch(checked = sounds, onCheckedChange = null) },
                    onClick = { sounds = !sounds; Prefs.sounds = sounds },
                )
            }
            BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                val wide = maxWidth > maxHeight * 1.15f
                val boardMaxH = (maxHeight - 250.dp).coerceAtLeast(160.dp)
                val bigCell = if (maxWidth > 600.dp) 110.dp else 92.dp
                if (wide) {
                    // Querformat: Brett links so gross wie möglich, Anzeigen rechts.
                    val sideW = min(340.dp, maxWidth * 0.38f)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)) {
                        Board(model, shake.value, Modifier.weight(1f, fill = false).fillMaxSize(), maxCell = 120.dp)
                        Column(Modifier.width(sideW).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Scoreboard(model)
                            StatusLine(model)
                            Spacer(Modifier.weight(1f))
                            Bottom(model, close)
                        }
                    }
                } else {
                    Column(Modifier.widthIn(max = 640.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Scoreboard(model)
                        StatusLine(model)
                        Board(model, shake.value, Modifier.fillMaxWidth().heightIn(max = boardMaxH), maxCell = bigCell)
                        Spacer(Modifier.weight(1f))
                        Bottom(model, close)
                    }
                }
            }
        }
        if (celebrate) Confetti()
    }
    if (showRules) RulesSheet(kind = RulesKind.VIER_GEWINNT, onDismiss = { showRules = false })
}

// MARK: Teile

private fun names(model: Connect4Model): Pair<String, String> = when (val m = model.mode) {
    is Connect4Model.Mode.Ai -> "Du" to "Gerät"
    Connect4Model.Mode.Local -> "Rot" to "Gelb"
    is Connect4Model.Mode.Link -> if (m.link.role == PeerLink.Role.HOST) "Du" to m.link.opponentName else m.link.opponentName to "Du"
}

@Composable
private fun Scoreboard(model: Connect4Model) {
    val (n0, n1) = names(model)
    val b = model.board
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip(n0, model.wins[0], discRed, active = !b.isOver && b.turn == 1, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Counter(model.wins[2], 20.sp, FontWeight.Bold)
            Text("unent.", fontSize = 11.sp, color = Theme.secondary)
        }
        Chip(n1, model.wins[1], discYellow, active = !b.isOver && b.turn == 2, Modifier.weight(1f))
    }
}

/** Zahl, die beim Ändern weich wechselt (wie `.contentTransition(.numericText())`). */
@Composable
private fun Counter(value: Int, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight) {
    AnimatedContent(value, transitionSpec = {
        (fadeIn(tween(250)) + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut(tween(200)) + scaleOut(targetScale = 1.4f))
    }, label = "zahl") { v ->
        Text("$v", fontSize = size, fontWeight = weight, color = Theme.ink)
    }
}

@Composable
private fun Chip(name: String, wins: Int, color: Color, active: Boolean, modifier: Modifier) {
    val dotScale by animateFloatAsState(if (active) 1.2f else 1f, spring(dampingRatio = 0.5f, stiffness = 300f), label = "punkt")
    val chipScale by animateFloatAsState(if (active) 1.03f else 1f, spring(dampingRatio = 0.6f, stiffness = 250f), label = "chip")
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.scale(chipScale)
            .background(Theme.cell.copy(alpha = 0.92f), shape)
            .border(BorderStroke(if (active) 3.5.dp else 1.5.dp, if (active) color else color.copy(alpha = 0.25f)), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(22.dp).scale(dotScale).background(color, CircleShape))
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Counter(wins, 22.sp, FontWeight.Black)
    }
}

private fun status(model: Connect4Model): String {
    val b = model.board
    val (n0, n1) = names(model)
    if (model.opponentLeft) return "Der Mitspieler hat das Spiel verlassen."
    if (b.winner != 0) {
        return when (model.mode) {
            is Connect4Model.Mode.Ai -> if (b.winner == 1) "Du hast gewonnen!" else "Das Gerät hat gewonnen."
            Connect4Model.Mode.Local -> if (b.winner == 1) "Rot gewinnt!" else "Gelb gewinnt!"
            is Connect4Model.Mode.Link -> if (b.winner == model.me) "Du hast gewonnen!" else "${if (n0 == "Du") n1 else n0} hat gewonnen."
        }
    }
    if (b.isFull) return "Unentschieden"
    if (model.thinking) return "Das Gerät denkt"
    return when (model.mode) {
        is Connect4Model.Mode.Ai -> "Du bist dran"
        Connect4Model.Mode.Local -> if (b.turn == 1) "Rot ist dran" else "Gelb ist dran"
        is Connect4Model.Mode.Link -> if (b.turn == model.me) "Du bist dran" else "Warte auf ${if (b.turn == 1) n0 else n1} …"
    }
}

@Composable
private fun StatusLine(model: Connect4Model) {
    val text = status(model)
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(text, transitionSpec = {
            (fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 0.9f)) togetherWith (fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 0.9f))
        }, label = "status") { s ->
            Text(s, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
        }
        if (model.thinking) {
            Spacer(Modifier.width(8.dp))
            ThinkingDots()
        }
    }
}

/** Drei hüpfende Punkte («denkt»). */
@Composable
private fun ThinkingDots() {
    val t = animationTime()
    val ink = Theme.ink.copy(alpha = 0.7f)
    Canvas(Modifier.size(width = 29.dp, height = 14.dp)) {
        val d = 7.dp.toPx()
        for (i in 0 until 3) {
            val dy = (-4 * max(0.0, sin(t * 7 - i * 0.9))).toFloat() * density
            drawCircle(ink, radius = d / 2, center = Offset(d / 2 + i * (d + 4.dp.toPx()), size.height - d / 2 + dy))
        }
    }
}

@Composable
private fun Board(model: Connect4Model, shakeTravel: Float, modifier: Modifier, maxCell: Dp) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val cell = minOf(maxWidth / 7, maxHeight / 7, maxCell)
        val w = cell * 7
        val density = LocalDensity.current
        val cellPx = with(density) { cell.toPx() }
        val shakePx = with(density) { 7.dp.toPx() }
        Box(
            Modifier.size(w, cell * 7)
                .graphicsLayer { translationX = shakePx * sin(shakeTravel * Math.PI.toFloat() * 6) }
                .pointerInput(model) {
                    detectTapGestures { p ->
                        val c = (p.x / cellPx).toInt().coerceIn(0, 6)
                        if (!model.canTap) SoundFX.play(SoundEffect.ERROR)
                        model.tap(c)
                    }
                }
                .semantics { contentDescription = "Spielbrett, 7 Spalten" },
        ) {
            // Vertiefungen hinter den Scheiben
            Canvas(Modifier.size(w, cell * 7)) { drawHoles(cellPx, Offset(0f, cellPx)) }
            // Scheiben (hinter dem Brett)
            for (d in model.discs) {
                key(model.round, d.id) {
                    FallingDisc(cell, cellPx, d)
                }
            }
            // Brett mit Löchern
            Canvas(Modifier.size(w, cell * 7)) { drawFrame(cellPx, Offset(0f, cellPx)) }
            // Anzeige, wer dran ist
            AnimatedVisibility(
                visible = !model.board.isOver,
                enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut(),
                modifier = Modifier.offset(x = w / 2 - cell / 2),
            ) {
                TurnDisc(model.board.turn, cell, model.canTap)
            }
            // Gewinnreihe
            if (model.board.winner != 0) {
                key(model.round) { WinMarks(model.board.winLine, cellPx, Modifier.size(w, cell * 7)) }
            }
        }
    }
}

/** Fallende Scheibe: beschleunigt, landet mit Ton und federt zweimal nach. */
@Composable
private fun FallingDisc(cell: Dp, cellPx: Float, d: Connect4Model.Disc) {
    val row = d.cell / 7
    val col = d.cell % 7
    val y = remember { Animatable(-(row + 1) * cellPx - cellPx * 0.6f) }
    LaunchedEffect(Unit) {
        val fall = 0.15 + 0.045 * (row + 1)
        y.animateTo(0f, tween((fall * 1000).toInt(), easing = easeIn))
        SoundFX.play(SoundEffect.DROP)
        Haptics.tap()
        y.animateTo(-cellPx * 0.16f, tween(90, easing = easeOut))
        y.animateTo(0f, tween(90, easing = easeIn))
        y.animateTo(-cellPx * 0.05f, tween(60, easing = easeOut))
        y.animateTo(0f, tween(60, easing = easeIn))
    }
    Canvas(
        Modifier.offset(x = cell * col, y = cell * (row + 1)).size(cell)
            .graphicsLayer { translationY = y.value },
    ) {
        drawDisc(d.player, center, size.minDimension * 0.84f)
    }
}

/** Anzeige oben: Scheibe der Farbe, die dran ist. Hüpft, wenn du ziehen darfst. */
@Composable
private fun TurnDisc(player: Int, cell: Dp, active: Boolean) {
    val t = animationTime()
    val scale by animateFloatAsState(if (active) 1f else 0.8f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "zug")
    val alpha by animateFloatAsState(if (active) 1f else 0.55f, label = "zugAlpha")
    AnimatedContent(player, transitionSpec = {
        (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut())
    }, label = "zugFarbe") { p ->
        Canvas(Modifier.size(cell)) {
            val bob = if (active) (sin(t * 5) * size.width * 0.05).toFloat() else 0f
            drawDisc(p, center + Offset(0f, bob), size.width * 0.62f * scale, alpha)
        }
    }
}

/** Leuchtende Ringe um die vier Gewinner-Scheiben und eine Linie hindurch, nach dem Landen gezeichnet. */
@Composable
private fun WinMarks(cells: List<Int>, cellPx: Float, modifier: Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(600)
        progress.animateTo(1f, tween(550, easing = easeOut))
    }
    val t = animationTime()
    Canvas(modifier) {
        for (i in cells) {
            val k = (1 + 0.07 * sin(t * 6 + i)).toFloat()
            val c = Offset((i % 7 + 0.5f) * cellPx, (i / 7 + 0.5f) * cellPx + cellPx)
            val r = cellPx * 0.45f * k
            drawCircle(Color.White.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(12.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.35f), radius = r, center = c, style = Stroke(7.dp.toPx()))
            drawCircle(Color.White, radius = r, center = c, style = Stroke(4.dp.toPx()))
        }
        if (cells.size >= 2 && progress.value > 0f) {
            val a = Offset((cells.first() % 7 + 0.5f) * cellPx, (cells.first() / 7 + 0.5f) * cellPx + cellPx)
            val bEnd = Offset((cells.last() % 7 + 0.5f) * cellPx, (cells.last() / 7 + 0.5f) * cellPx + cellPx)
            val b = a + (bEnd - a) * progress.value
            drawLine(Color.White.copy(alpha = 0.2f), a, b, strokeWidth = cellPx * 0.32f, cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.4f), a, b, strokeWidth = cellPx * 0.2f, cap = StrokeCap.Round)
            drawLine(Color.White, a, b, strokeWidth = cellPx * 0.07f, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun Bottom(model: Connect4Model, close: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(
            visible = model.board.isOver && !model.opponentLeft,
            enter = scaleIn(spring(dampingRatio = 0.7f)) + fadeIn(), exit = scaleOut() + fadeOut(),
        ) {
            Button(
                onClick = { model.rematch() },
                enabled = !model.iWantRematch,
                colors = ButtonDefaults.buttonColors(containerColor = Theme.vier, contentColor = Color.White),
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().heightIn(min = 50.dp),
            ) {
                Icon(Icons.Rounded.Refresh, null)
                Spacer(Modifier.width(8.dp))
                Text(rematchTitle(model), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        OutlinedButton(onClick = close, border = BorderStroke(1.dp, Theme.vier.copy(alpha = 0.5f))) {
            Text("Beenden", color = Theme.vier)
        }
    }
}

private fun rematchTitle(model: Connect4Model): String {
    if (model.mode is Connect4Model.Mode.Link) {
        if (model.iWantRematch) return "Warte auf Mitspieler …"
        return if (model.opponentWantsRematch) "Mitspieler will nochmals – los!" else "Nochmal spielen"
    }
    return "Nochmal spielen"
}
