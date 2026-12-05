package ch.rolfwalker.spielebox.viergewinnt

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.int
import ch.rolfwalker.spielebox.core.parseWire
import ch.rolfwalker.spielebox.core.str
import ch.rolfwalker.spielebox.core.wireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

/** Nachrichten zwischen zwei Geräten (Format siehe docs/ONLINE.md). */
sealed class Connect4Message {
    data class Move(val col: Int) : Connect4Message()
    data object Rematch : Connect4Message()
    data object Leave : Connect4Message()

    fun encode(): JsonObject = when (this) {
        is Move -> wireMessage("move") { put("col", col) }
        Rematch -> wireMessage("rematch")
        Leave -> wireMessage("leave")
    }

    companion object {
        /** null bei unbekannten oder ungültigen Nachrichten. */
        fun decode(text: String): Connect4Message? {
            val o = parseWire(text) ?: return null
            return when (o.str("m")) {
                "move" -> o.int("col")?.takeIf { it in 0 until 7 }?.let { Move(it) }
                "rematch" -> Rematch
                "leave" -> Leave
                else -> null
            }
        }
    }
}

/**
 * Ein Spiel «Vier gewinnt»: gegen das Gerät, zu zweit an einem Gerät oder über zwei Geräte.
 * [scope] führt die Denkpause des Geräts aus (in der Ansicht `rememberCoroutineScope()`).
 */
class Connect4Model(val mode: Mode, private val scope: CoroutineScope) {
    sealed class Mode {
        data class Ai(val level: Connect4Level) : Mode()
        data object Local : Mode()
        class Link(val link: PeerLink) : Mode()
    }

    data class Disc(val id: Int, val cell: Int, val player: Int)

    var board by mutableStateOf(Connect4Board(1))
        private set
    var discs by mutableStateOf<List<Disc>>(emptyList())
        private set
    var thinking by mutableStateOf(false)
        private set
    /** Rot, Gelb, Unentschieden. */
    var wins by mutableStateOf(listOf(0, 0, 0))
        private set
    var iWantRematch by mutableStateOf(false)
        private set
    var opponentWantsRematch by mutableStateOf(false)
        private set
    var opponentLeft by mutableStateOf(false)
        private set
    var round by mutableIntStateOf(0)
        private set
    private var startedAt = System.currentTimeMillis()
    private var aiJob: Job? = null
    private var left = false

    init {
        if (mode is Mode.Link) {
            mode.link.onData = { text -> Connect4Message.decode(text)?.let { receive(it) } }
            mode.link.onLost = { opponentLeft = true }
        }
    }

    /** Welcher Spieler bin ich (1 = Rot, 2 = Gelb)? 0 = beide an einem Gerät. */
    val me: Int
        get() = when (mode) {
            is Mode.Ai -> 1
            Mode.Local -> 0
            is Mode.Link -> if (mode.link.role == PeerLink.Role.HOST) 1 else 2
        }

    val canTap: Boolean
        get() {
            if (board.isOver || thinking || opponentLeft) return false
            return me == 0 || board.turn == me
        }

    fun tap(col: Int) {
        if (!canTap || !board.canPlay(col)) return
        drop(col, mine = true)
    }

    private fun drop(col: Int, mine: Boolean) {
        val who = board.turn
        val row = board.dropRow(col) ?: return
        if (!board.canPlay(col)) return
        val b = board.copy()
        b.play(col)
        board = b
        discs = discs + Disc(discs.size, row * 7 + col, who)
        if (mine && mode is Mode.Link) mode.link.send(Connect4Message.Move(col).encode())
        if (b.isOver) { recordResult(); return }
        if (mode is Mode.Ai && b.turn == 2) think(mode.level)
    }

    private fun think(level: Connect4Level) {
        thinking = true
        val snapshot = board.copy()
        aiJob = scope.launch {
            val move = async(Dispatchers.Default) { Connect4AI.bestMove(snapshot, level) }
            delay(450)
            val col = move.await()
            thinking = false
            if (col != null) drop(col, mine = false)
        }
    }

    private fun recordResult() {
        val w = wins.toMutableList()
        when (board.winner) {
            1 -> w[0] += 1
            2 -> w[1] += 1
            else -> w[2] += 1
        }
        wins = w
        if (mode is Mode.Link) mode.link.publish("finished")
    }

    private fun receive(m: Connect4Message) {
        when (m) {
            is Connect4Message.Move -> {
                if (me == 0 || board.turn == me) return
                drop(m.col, mine = false)
            }
            Connect4Message.Rematch -> {
                opponentWantsRematch = true
                if (iWantRematch) newRound()
            }
            Connect4Message.Leave -> opponentLeft = true
        }
    }

    fun rematch() {
        if (mode is Mode.Link) {
            iWantRematch = true
            mode.link.send(Connect4Message.Rematch.encode())
            if (opponentWantsRematch) newRound()
        } else {
            newRound()
        }
    }

    private fun newRound() {
        aiJob?.cancel()
        thinking = false
        round += 1
        if (mode is Mode.Link) mode.link.publish("playing")
        iWantRematch = false
        opponentWantsRematch = false
        startedAt = System.currentTimeMillis()
        // Abwechselnd beginnt Rot oder Gelb.
        val starter = if (round % 2 == 0) 1 else 2
        discs = emptyList()
        board = Connect4Board(starter)
        if (mode is Mode.Ai && starter == 2) think(mode.level)
    }

    fun leave() {
        aiJob?.cancel()
        if (left) return
        left = true
        if (mode is Mode.Link) {
            mode.link.send(Connect4Message.Leave.encode())
            mode.link.stop()
        }
    }

    /** Spieldauer in Sekunden. */
    val duration: Double get() = (System.currentTimeMillis() - startedAt) / 1000.0
}
