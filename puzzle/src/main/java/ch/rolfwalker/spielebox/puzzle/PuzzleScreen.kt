package ch.rolfwalker.spielebox.puzzle

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.LinkLobby
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Was die Puzzle-Ansicht öffnen soll. */
sealed class PuzzleRequest {
    /** Neues Puzzle aus der Auswahl (bereits gespeichert). */
    class New(val start: PuzzleStart) : PuzzleRequest()
    /** Gespeichertes Puzzle fortsetzen. */
    data object Resume : PuzzleRequest()
    /**
     * Tagespuzzle: setzt ein gespeichertes Tagespuzzle desselben Tages fort, sonst wird es neu erzeugt
     * (ein anderer Spielstand wird dabei ersetzt; vorher [PuzzleReplaceDialog] zeigen, wenn
     * `PuzzleSaves.load(store) != null && !PuzzleSaves.isDaily(store, dayKey)`).
     */
    class Daily(val dayKey: String) : PuzzleRequest()
    /** Wettlauf: dieses Gerät ist Gastgeber mit dem gewählten Puzzle ([online]: übers Internet mit Code). */
    class RaceHost(val start: PuzzleStart, val online: Boolean = false) : PuzzleRequest()
    /** Wettlauf: dieses Gerät tritt einem Spiel in der Nähe bei, [online] einem Spiel mit Code. */
    class RaceGuest(val online: Boolean = false) : PuzzleRequest()
}

/** Gespeichertes Puzzle laden. `null`, wenn kein oder ein beschädigter Stand vorliegt. Im Hintergrund aufrufen. */
fun loadSavedPuzzle(store: Store): PuzzleStart? {
    val save = PuzzleSaves.load(store) ?: return null
    val file = store.puzzleImageFile
    val bmp = PuzzleImages.decodeFile(file) ?: return null
    val prepared = PuzzleRenderer.prepare(bmp) ?: return null
    val jpeg = runCatching { file.readBytes() }.getOrNull() ?: return null
    if (save.layout.count <= 0 || save.layout.hEdges.size != (save.layout.rows - 1) * save.layout.cols ||
        save.layout.vEdges.size != save.layout.rows * (save.layout.cols - 1)) return null
    val s = PuzzleSession(prepared.width, prepared.height, jpeg, save.requestedPieces, save.motifTitle, restore = save)
    return PuzzleStart(s, prepared)
}

/** Tagespuzzle starten oder fortsetzen (wie iOS `startDailyPuzzle`). Im Hintergrund aufrufen. */
fun startDailyPuzzle(context: Context, store: Store, dayKey: String): PuzzleStart? {
    if (PuzzleSaves.isDaily(store, dayKey)) loadSavedPuzzle(store)?.let { return it }
    val start = PuzzleDaily.create(context, dayKey) ?: return null
    store.started(start.session.category)
    PuzzleSaves.save(store, start.session.makeSave(), start.session.jpeg)
    return start
}

/**
 * Vollbild-Puzzle: neues, fortgesetztes, tägliches Puzzle oder Wettlauf zu zweit.
 * `onLoadFailed` wird aufgerufen, wenn der Spielstand nicht geladen werden kann (dann [PuzzleLoadFailedDialog] zeigen).
 */
@Composable
fun PuzzleScreen(request: PuzzleRequest, onClose: () -> Unit, onLoadFailed: () -> Unit = onClose) {
    when (request) {
        is PuzzleRequest.RaceHost -> PuzzleRaceScreen(request.start, request.online, onClose)
        is PuzzleRequest.RaceGuest -> PuzzleRaceScreen(null, request.online, onClose)
        else -> {
            val store = LocalStore.current
            val context = LocalContext.current
            var start by remember(request) { mutableStateOf((request as? PuzzleRequest.New)?.start) }
            LaunchedEffect(request) {
                if (start != null) return@LaunchedEffect
                val s = withContext(Dispatchers.Default) {
                    when (request) {
                        is PuzzleRequest.Daily -> startDailyPuzzle(context, store, request.dayKey)
                        else -> loadSavedPuzzle(store)
                    }
                }
                if (s == null) onLoadFailed() else start = s
            }
            val s = start
            if (s == null) {
                LoadingScreen("Puzzle wird geladen …", onClose)
            } else {
                PuzzleHost(s, onClose)
            }
        }
    }
}

@Composable
private fun LoadingScreen(text: String, onClose: () -> Unit) {
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = Theme.puzzle)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Theme.puzzle)
            Spacer(Modifier.height(12.dp))
            Text(text, color = Theme.secondary)
        }
    }
}

/** Hält das laufende Puzzle; «Nochmal» ersetzt die Sitzung durch eine neue (gleiches Bild, gleiche Teilezahl). */
@Composable
private fun PuzzleHost(initial: PuzzleStart, onClose: () -> Unit) {
    val store = LocalStore.current
    var current by remember(initial) { mutableStateOf(initial) }
    var building by remember { mutableStateOf(false) }
    androidx.compose.runtime.key(current) {
        PuzzleBoardScreen(current, live = null, onAgain = { building = true }, onClose = onClose)
    }
    if (building) {
        LaunchedEffect(Unit) {
            val old = current
            val s = withContext(Dispatchers.Default) {
                val session = PuzzleSession(old.bitmap.width, old.bitmap.height, old.session.jpeg, old.session.requestedPieces, old.session.motifTitle)
                PuzzleStart(session, old.bitmap)
            }
            PuzzleSaves.save(store, s.session.makeSave(), s.session.jpeg)
            current = s
            building = false
        }
    }
}

/** Wettlauf zu zweit über [PeerLink] (lokales WLAN oder Internet): Lobby, Bildübertragung, Countdown, Spiel. */
@Composable
private fun PuzzleRaceScreen(hostStart: PuzzleStart?, online: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val link = remember {
        val role = if (hostStart != null) PeerLink.Role.HOST else PeerLink.Role.GUEST
        PeerLink(role, "puzzle", online = online)
    }
    val live = remember { PuzzleLive(link, hostStart?.session, scope) }
    DisposableEffect(Unit) { onDispose { live.stop() } }
    val cancel = { live.leave(); onClose() }
    LinkLobby(
        link = link,
        title = if (hostStart != null) "Puzzle zu zweit" else "Puzzle beitreten",
        icon = Icons.Rounded.Extension,
        tint = Theme.puzzle,
        onCancel = cancel,
    ) {
        LaunchedEffect(Unit) { live.connected() }
        RaceContent(live, hostStart, cancel, onClose)
    }
}

@Composable
private fun RaceContent(live: PuzzleLive, hostStart: PuzzleStart?, cancel: () -> Unit, onClose: () -> Unit) {
    var start by remember { mutableStateOf(hostStart) }
    val guestSession = live.session
    LaunchedEffect(guestSession) {
        if (start == null && guestSession != null) {
            val jpeg = live.guestJpeg ?: return@LaunchedEffect
            val bmp = withContext(Dispatchers.Default) { PuzzleImages.decodeBytes(jpeg)?.let { PuzzleRenderer.prepare(it) } }
            if (bmp != null) start = PuzzleStart(guestSession, bmp)
        }
    }
    val phase = live.phase
    val s = start
    val ready = phase is PuzzleLive.Phase.Countdown || phase == PuzzleLive.Phase.Playing || phase == PuzzleLive.Phase.Ended ||
        (phase is PuzzleLive.Phase.Failed && live.board != null)
    if (s != null && ready) {
        PuzzleBoardScreen(s, live, onAgain = {}, onClose = onClose)
    } else {
        BackHandler { cancel() }
        Box(Modifier.fillMaxSize()) {
            Backdrop(tint = Theme.puzzle)
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            ) {
                val (title, detail) = when (phase) {
                    is PuzzleLive.Phase.Failed -> phase.message to ""
                    else -> "Bild wird übertragen …" to "Gleich bekommen beide dasselbe Puzzle."
                }
                if (phase !is PuzzleLive.Phase.Failed) CircularProgressIndicator(color = Theme.puzzle)
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink, textAlign = TextAlign.Center)
                if (detail.isNotEmpty()) Text(detail, fontSize = 15.sp, color = Theme.secondary, textAlign = TextAlign.Center)
                OutlinedButton(onClick = cancel) { Text("Abbrechen") }
            }
        }
    }
}
