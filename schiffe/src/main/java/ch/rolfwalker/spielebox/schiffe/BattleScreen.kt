package ch.rolfwalker.spielebox.schiffe

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.LinkLobby
import ch.rolfwalker.spielebox.core.LocalDark
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.SoundEffect
import ch.rolfwalker.spielebox.core.SoundFX
import ch.rolfwalker.spielebox.core.Theme
import kotlin.math.PI
import kotlin.math.sin

private val gridBorder = Color(0.05f, 0.25f, 0.5f)

/** «Schiffe versenken» über zwei Geräte: zuerst das Wartezimmer, dann das Spiel. */
@Composable
fun BattleLinkScreen(link: PeerLink, onClose: () -> Unit) {
    // Einmal anlegen: Ein neues Objekt würde bei jeder Neuzeichnung ein neues Spiel beginnen.
    val mode = remember(link) { BattleModel.Mode.Link(link) }
    LinkLobby(link = link, title = "Schiffe versenken", icon = GameKind.SCHIFFE.icon, tint = Theme.schiffe, onCancel = { link.stop(); onClose() }) {
        BattleScreen(mode = mode, onClose = onClose)
    }
}

/** Ein Spiel «Schiffe versenken», bildschirmfüllend mit eigener Leiste. */
@Composable
fun BattleScreen(mode: BattleModel.Mode, onClose: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val model = remember(mode) { BattleModel(mode, scope) }
    var showRules by remember { mutableStateOf(false) }
    var sounds by remember { mutableStateOf(Prefs.sounds) }
    var again by remember { mutableStateOf(Prefs.bool("battleAgain", true)) }
    val shake = remember { Animatable(0f) }

    val close = { model.leave(); onClose() }
    BackHandler { close() }
    DisposableEffect(model) { onDispose { model.leave() } }

    LaunchedEffect(model.shake) {
        if (model.shake > 0) shake.animateTo(model.shake.toFloat(), tween(500, easing = LinearEasing))
        else shake.snapTo(0f)
    }

    val phase = model.phase
    LaunchedEffect(phase) {
        if (phase !is BattleModel.Phase.Over) return@LaunchedEffect
        if (phase.won) Haptics.success() else Haptics.error()
        val k = (model.mode as? BattleModel.Mode.Ai)?.let { "schiffe-${it.level.raw}" } ?: return@LaunchedEffect
        store.started(k)
        if (phase.won) store.finished(k, model.duration, countsForBest = true, dailyKey = null)
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = Theme.schiffe)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            GameTopBar("Schiffe versenken", Theme.schiffe, onBack = close) { dismiss ->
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
                if (model.mode is BattleModel.Mode.Ai) {
                    DropdownMenuItem(
                        text = { Text("Nach Treffer nochmals schiessen") },
                        trailingIcon = { Switch(checked = again, onCheckedChange = null) },
                        onClick = { again = !again; Prefs.setBool("battleAgain", again) },
                    )
                }
            }
            when (phase) {
                BattleModel.Phase.Placing, BattleModel.Phase.Waiting -> SetupPhase(model)
                else -> Battle(model, shake.value, close)
            }
        }
        if (phase is BattleModel.Phase.Over && phase.won) Confetti()
    }
    if (showRules) RulesSheet(kind = RulesKind.SCHIFFE, onDismiss = { showRules = false })
}

// MARK: Kopf

@Composable
private fun Header(model: BattleModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ScoreChip("Du", model.wins[0], active = model.phase == BattleModel.Phase.MyTurn, Modifier.weight(1f))
        ScoreChip(model.opponentName, model.wins[1], active = model.phase == BattleModel.Phase.TheirTurn, Modifier.weight(1f))
    }
}

@Composable
private fun ScoreChip(name: String, wins: Int, active: Boolean, modifier: Modifier) {
    val scale by animateFloatAsState(if (active) 1.03f else 1f, spring(dampingRatio = 0.6f, stiffness = 250f), label = "chip")
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.scale(scale)
            .background(Theme.cell.copy(alpha = 0.92f), shape)
            .border(BorderStroke(if (active) 3.dp else 1.5.dp, Theme.schiffe.copy(alpha = if (active) 1f else 0.25f)), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        AnimatedContent(wins, transitionSpec = {
            (fadeIn(tween(250)) + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut(tween(200)) + scaleOut(targetScale = 1.4f))
        }, label = "siege") { v ->
            Text("$v", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
        }
    }
}

// MARK: Aufstellen

@Composable
private fun SetupPhase(model: BattleModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bw = maxWidth
        val bh = maxHeight
        val wide = bw > bh * 1.15f && model.phase == BattleModel.Phase.Placing
        if (wide) {
            // Querformat: Raster links, Ablage und Knöpfe rechts.
            val gridSide = minOf(bh - 32.dp, bw * 0.55f, 560.dp).coerceAtLeast(160.dp)
            Row(
                Modifier.fillMaxSize().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            ) {
                PlacementGrid(model, gridSide)
                Column(
                    Modifier.widthIn(max = 460.dp).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Header(model)
                    PlacementTexts(model)
                    PlacementControls(model)
                }
            }
        } else {
            val gridSide = minOf(bw - 32.dp, 520.dp).coerceAtLeast(160.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Header(model)
                    if (model.phase == BattleModel.Phase.Placing) {
                        PlacementTexts(model)
                        PlacementGrid(model, gridSide)
                        PlacementControls(model)
                    } else {
                        CircularProgressIndicator(color = Theme.schiffe)
                        Text("Warte auf ${model.opponentName} …", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
                        SeaGrid(minOf(320.dp, bw - 32.dp), labels = false, cells = { ownCells(model, it, showIncoming = false, Color.Transparent) }) { cell, cellPx ->
                            OwnOverlay(model, cell, cellPx, showIncoming = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacementTexts(model: BattleModel) {
    Text("Verteile deine Flotte", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Theme.ink)
    val t = model.selectedType
    Text(
        if (t != null) "Tippe ein Feld, um «${Fleet.specs[t].name}» (${Fleet.specs[t].length} Felder) zu setzen."
        else "Tippe ein gesetztes Schiff an, um es zu verschieben.",
        fontSize = 15.sp, color = Theme.secondary, textAlign = TextAlign.Center,
    )
}

@Composable
private fun PlacementGrid(model: BattleModel, side: Dp) {
    SeaGrid(side, onTap = { cell ->
        if (!model.place(cell)) { Haptics.error(); SoundFX.play(SoundEffect.ERROR) } else { Haptics.tap(); SoundFX.play(SoundEffect.TAP) }
    }, cells = { ownCells(model, it, showIncoming = false, Color.Transparent) }) { cell, cellPx ->
        OwnOverlay(model, cell, cellPx, showIncoming = false)
    }
}

@Composable
private fun PlacementControls(model: BattleModel) {
    Tray(model)
    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionButton(if (model.horizontal) "Waagrecht" else "Senkrecht", Icons.Rounded.RotateRight, Modifier.weight(1f)) { model.horizontal = !model.horizontal }
        ActionButton("Zufällig", Icons.Rounded.Casino, Modifier.weight(1f)) { model.randomFleet(); SoundFX.play(SoundEffect.TAP) }
        ActionButton("Löschen", Icons.Rounded.Delete, Modifier.weight(1f)) { model.clearFleet() }
    }
    Button(
        onClick = { Haptics.success(); SoundFX.play(SoundEffect.TURN); model.ready() },
        enabled = model.side.isComplete,
        colors = ButtonDefaults.buttonColors(containerColor = Theme.schiffe, contentColor = Color.White),
        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().heightIn(min = 50.dp),
    ) {
        Icon(Icons.Rounded.PlayArrow, null)
        Spacer(Modifier.width(8.dp))
        Text("Los geht's", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Tray(model: BattleModel) {
    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in Fleet.specs.indices) {
            val placed = model.side.ships.any { it.type == t }
            val selected = model.selectedType == t
            val shape = RoundedCornerShape(10.dp)
            Column(
                Modifier.weight(1f)
                    .clip(shape)
                    .background(if (selected) Theme.schiffe.copy(alpha = 0.25f) else Theme.cell.copy(alpha = 0.9f), shape)
                    .border(if (selected) 2.5.dp else 1.dp, if (selected) Theme.schiffe else Theme.line, shape)
                    .clickable { model.select(t) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ShipArt(t, 13.dp, modifier = Modifier.graphicsLayer { alpha = if (placed) 0.45f else 1f })
                    if (placed) Icon(Icons.Rounded.CheckCircle, null, tint = Theme.mint, modifier = Modifier.size(16.dp))
                }
                Text(Fleet.specs[t].name, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ActionButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, action: () -> Unit) {
    Button(
        onClick = action,
        modifier = modifier.heightIn(min = 40.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Theme.schiffe.copy(alpha = 0.15f), contentColor = Theme.schiffe),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// MARK: Kampf

@Composable
private fun Battle(model: BattleModel, shake: Float, close: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, bottom = 8.dp), contentAlignment = Alignment.TopCenter) {
        val bw = maxWidth
        val bh = maxHeight
        val wide = bw > bh * 1.15f
        if (wide) {
            val contentW = min(bw, 900.dp)
            val rightW = min(320.dp, contentW * 0.4f)
            val leftW = contentW - rightW - 18.dp
            val roomy = bh >= 600.dp
            Row(Modifier.width(contentW).fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.width(leftW), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (roomy) { Header(model); StatusBox(model) }
                    val side = minOf(leftW, bh - (if (roomy) 190.dp else 64.dp), 560.dp).coerceAtLeast(140.dp)
                    TargetBlock(model, side)
                }
                Column(
                    Modifier.width(rightW).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!roomy) { Header(model); StatusBox(model) }
                    val ownSide = if (roomy) min(rightW, 300.dp) else max(120.dp, min(min(rightW, 300.dp), bh - 250.dp))
                    OwnBlock(model, ownSide, shake)
                    SideInfo(model, close)
                }
            }
        } else {
            Column(Modifier.widthIn(max = 900.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Header(model)
                StatusBox(model)
                TargetBlock(model, minOf(bw, bh * 0.5f - 44.dp, 560.dp).coerceAtLeast(160.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    OwnBlock(model, min(bw * 0.42f, bh * 0.26f).coerceAtLeast(100.dp), shake)
                    SideInfo(model, close)
                }
            }
        }
    }
}

@Composable
private fun TargetBlock(model: BattleModel, side: Dp) {
    val sun = Theme.sun
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Feld von ${model.opponentName}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Theme.schiffe)
        Box(contentAlignment = Alignment.Center) {
            SeaGrid(side, onTap = { cell ->
                if (model.phase == BattleModel.Phase.MyTurn) {
                    Haptics.tap()
                    model.fire(cell)
                }
            }, cells = { targetCells(model, it, sun) }) { cell, cellPx -> TargetOverlay(model, cell, cellPx) }
            BannerSlot(model.banner, 30.sp)
        }
        EnemyStatus(model)
    }
}

@Composable
private fun OwnBlock(model: BattleModel, side: Dp, shake: Float) {
    val shakePx = with(LocalDensity.current) { 7.dp.toPx() }
    val sun = Theme.sun
    Column(Modifier.width(side), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Deine Flotte (${model.side.remaining} von 5)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Theme.ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer { translationX = shakePx * sin(shake * PI.toFloat() * 6) }) {
                SeaGrid(side, labels = false, cells = { ownCells(model, it, showIncoming = true, sun) }) { cell, cellPx ->
                    OwnOverlay(model, cell, cellPx, showIncoming = true)
                }
            }
            BannerSlot(model.incomingBanner, 17.sp)
        }
    }
}

@Composable
private fun StatusBox(model: BattleModel) {
    val text = statusText(model)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .background(Theme.cell.copy(alpha = 0.92f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(text, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) }, label = "status") { s ->
            Text(s, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, textAlign = TextAlign.Center)
        }
    }
}

private fun statusText(model: BattleModel): String {
    if (model.opponentLeft) return "Der Mitspieler hat das Spiel verlassen."
    val turn = when (model.phase) {
        BattleModel.Phase.MyTurn -> "Du bist dran. "
        BattleModel.Phase.TheirTurn -> "${model.opponentName} ist dran. "
        else -> ""
    }
    return turn + model.message
}

@Composable
private fun SideInfo(model: BattleModel, close: () -> Unit) {
    Column(Modifier.widthIn(max = 240.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (model.phase is BattleModel.Phase.Over && !model.opponentLeft) {
            Button(
                onClick = { model.rematch() },
                enabled = !model.iWantRematch,
                colors = ButtonDefaults.buttonColors(containerColor = Theme.schiffe, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(rematchTitle(model), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
        OutlinedButton(onClick = close, border = BorderStroke(1.dp, Theme.schiffe.copy(alpha = 0.5f))) {
            Text("Beenden", color = Theme.schiffe)
        }
    }
}

private fun rematchTitle(model: BattleModel): String {
    if (model.mode is BattleModel.Mode.Link) {
        if (model.iWantRematch) return "Warte auf Mitspieler …"
        return if (model.opponentWantsRematch) "Mitspieler will nochmals – los!" else "Nochmal spielen"
    }
    return "Nochmal spielen"
}

@Composable
private fun EnemyStatus(model: BattleModel) {
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (t in Fleet.specs.indices) {
            val sunk = model.sunkEnemy.containsKey(t)
            Box(
                Modifier.graphicsLayer { alpha = if (sunk) 0.55f else 1f }
                    .semantics { contentDescription = Fleet.specs[t].name + if (sunk) " versenkt" else "" },
                contentAlignment = Alignment.Center,
            ) {
                ShipArt(t, 9.dp, sunk = sunk)
                if (sunk) Icon(Icons.Rounded.Close, null, tint = Theme.wrong, modifier = Modifier.size(11.dp))
            }
        }
    }
}

// MARK: Einblendung

@Composable
private fun BannerSlot(banner: Banner?, fontSize: TextUnit) {
    AnimatedContent(
        banner,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.6f, stiffness = 320f), initialScale = 0.4f) + fadeIn(tween(150))) togetherWith
                (scaleOut(tween(250), targetScale = 0.4f) + fadeOut(tween(250)))
        },
        contentKey = { it?.id },
        label = "banner",
    ) { b ->
        if (b != null) BannerView(b, fontSize)
    }
}

@Composable
private fun BannerView(banner: Banner, fontSize: TextUnit) {
    val color = banner.color.resolve(LocalDark.current)
    val pad = with(LocalDensity.current) { fontSize.toDp() }
    Text(
        banner.text,
        fontSize = fontSize, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, softWrap = false,
        modifier = Modifier.rotate(-4f)
            .shadow(8.dp, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .background(color, RoundedCornerShape(50))
            .border(3.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = pad * 0.7f, vertical = pad * 0.33f),
    )
}

// MARK: Raster

/**
 * Quadratisches 10 × 10-Raster mit Beschriftung (A–J, 1–10), Seitenlänge [side].
 * [cells] zeichnet die Feldinhalte (Ursprung = oben links im Raster, Argument = Feldgrösse in px),
 * [overlay] legt Schiffe, Feuer und Effekte darüber.
 */
@Composable
fun SeaGrid(
    side: Dp,
    labels: Boolean = true,
    onTap: ((Int) -> Unit)? = null,
    cells: DrawScope.(Float) -> Unit = {},
    overlay: @Composable (cell: Dp, cellPx: Float) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current
    val label = if (labels) max(14.dp, side * 0.055f) else 0.dp
    val size = (side - label) / Fleet.SIZE
    val cellPx = with(density) { size.toPx() }
    val labelSize = with(density) { (size * 0.4f).toSp() }
    val shape = RoundedCornerShape(4.dp)
    Column(Modifier.size(side)) {
        if (labels) {
            Row {
                Spacer(Modifier.width(label))
                for (c in 0 until Fleet.SIZE) {
                    Box(Modifier.size(size, label), contentAlignment = Alignment.Center) {
                        Text("ABCDEFGHIJ"[c].toString(), fontSize = labelSize, fontWeight = FontWeight.Bold, color = Theme.secondary)
                    }
                }
            }
        }
        Row {
            if (labels) {
                Column {
                    for (r in 0 until Fleet.SIZE) {
                        Box(Modifier.size(label, size), contentAlignment = Alignment.Center) {
                            Text("${r + 1}", fontSize = labelSize, fontWeight = FontWeight.Bold, color = Theme.secondary, maxLines = 1)
                        }
                    }
                }
            }
            Box(
                Modifier.size(size * Fleet.SIZE)
                    .clip(shape)
                    .border(2.5.dp, gridBorder, shape)
                    .then(
                        if (onTap != null) Modifier.pointerInput(onTap, cellPx) {
                            detectTapGestures { p ->
                                val c = (p.x / cellPx).toInt().coerceIn(0, Fleet.SIZE - 1)
                                val r = (p.y / cellPx).toInt().coerceIn(0, Fleet.SIZE - 1)
                                onTap(r * Fleet.SIZE + c)
                            }
                        } else Modifier,
                    ),
            ) {
                OceanBackground(Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    val lineColor = Color.White.copy(alpha = 0.38f)
                    val sw = 0.7f * density.density
                    for (i in 1 until Fleet.SIZE) {
                        drawLine(lineColor, Offset(i * cellPx, 0f), Offset(i * cellPx, this.size.height), sw)
                        drawLine(lineColor, Offset(0f, i * cellPx), Offset(this.size.width, i * cellPx), sw)
                    }
                    cells(cellPx)
                }
                overlay(size, cellPx)
            }
        }
    }
}

// MARK: Felder

private fun DrawScope.ownCells(model: BattleModel, size: Float, showIncoming: Boolean, mark: Color) {
    if (!showIncoming) return
    val incoming = model.side.incoming
    for (i in 0 until 100) {
        if (incoming[i] == 1) {
            drawCircle(Color.White.copy(alpha = 0.65f), radius = size * 0.11f, center = center(i, size))
        }
    }
    model.lastIncoming?.let { markCell(it, size, mark) }
}

private fun DrawScope.targetCells(model: BattleModel, size: Float, mark: Color) {
    val shots = model.shots
    for (i in 0 until 100) {
        if (shots[i] == 1) {
            val c = center(i, size)
            drawCircle(Color.White.copy(alpha = 0.7f), radius = size * 0.25f, center = c, style = Stroke(1.5f * density))
            drawCircle(Color.White.copy(alpha = 0.7f), radius = size * 0.08f, center = c)
        }
    }
    model.lastShot?.let { markCell(it, size, mark) }
}

private fun center(i: Int, size: Float) = Offset((i % Fleet.SIZE + 0.5f) * size, (i / Fleet.SIZE + 0.5f) * size)

private fun DrawScope.markCell(i: Int, size: Float, mark: Color) {
    val sw = 2.5f * density
    drawRoundRect(
        mark, topLeft = Offset((i % Fleet.SIZE) * size + sw / 2, (i / Fleet.SIZE) * size + sw / 2),
        size = Size(size - sw, size - sw), cornerRadius = CornerRadius(3 * density), style = Stroke(sw),
    )
}

@Composable
private fun OwnOverlay(model: BattleModel, cell: Dp, cellPx: Float, showIncoming: Boolean) {
    val side = model.side
    Box(Modifier.size(cell * Fleet.SIZE)) {
        ShipsLayer(side.ships, cell, sunk = { showIncoming && side.isSunk(it) })
        if (showIncoming) FlamesLayer((0 until 100).filter { side.incoming[it] == 2 }, cellPx, Modifier.fillMaxSize())
        EffectsLayer(model.effects.filter { it.own }, cellPx, Modifier.fillMaxSize())
    }
}

@Composable
private fun TargetOverlay(model: BattleModel, cell: Dp, cellPx: Float) {
    val sunkShips = model.sunkEnemy.map { (type, cells) ->
        val sorted = cells.sorted()
        PlacedShip(type, sorted.firstOrNull() ?: 0, sorted.size < 2 || sorted[1] - sorted[0] == 1)
    }
    val hidden = model.revealed.filter { !model.sunkEnemy.containsKey(it.type) }
    Box(Modifier.size(cell * Fleet.SIZE)) {
        ShipsLayer(hidden, cell, alpha = { 0.7f })
        ShipsLayer(sunkShips, cell, sunk = { true })
        FlamesLayer((0 until 100).filter { model.shots[it] == 2 }, cellPx, Modifier.fillMaxSize())
        EffectsLayer(model.effects.filter { !it.own }, cellPx, Modifier.fillMaxSize())
    }
}
