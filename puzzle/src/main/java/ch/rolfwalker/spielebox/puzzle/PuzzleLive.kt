package ch.rolfwalker.spielebox.puzzle

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.double
import ch.rolfwalker.spielebox.core.int
import ch.rolfwalker.spielebox.core.intList
import ch.rolfwalker.spielebox.core.obj
import ch.rolfwalker.spielebox.core.parseWire
import ch.rolfwalker.spielebox.core.str
import ch.rolfwalker.spielebox.core.wireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

/** Nachrichten zwischen den zwei Geräten (Format siehe docs/ONLINE.md, über [PeerLink]). */
sealed class LiveMessage {
    data class Setup(val layout: PuzzleLayout, val pieces: Int, val motif: String) : LiveMessage()

    /** Stück [i] von [n] des Bildes: Base64 der JPEG-Datei, höchstens [CHUNK] Zeichen. */
    data class Image(val i: Int, val n: Int, val data: String) : LiveMessage()

    data object Ready : LiveMessage()
    data object Go : LiveMessage()
    data class Placed(val index: Int, val count: Int) : LiveMessage()

    /** Gezogenes Teil, Lage relativ zum Brett (0…1); [piece] null = losgelassen. */
    data class Drag(val piece: Int?, val x: Double, val y: Double) : LiveMessage()

    data class Finished(val time: Double, val score: Int) : LiveMessage()
    data object Leave : LiveMessage()

    fun encode(): JsonObject = when (this) {
        is Setup -> wireMessage("setup") {
            putJsonObject("layout") {
                put("rows", layout.rows)
                put("cols", layout.cols)
                // Als Zeichenkette: UInt64 passt nicht verlustfrei in JSON-Zahlen.
                put("seed", layout.seed.toString())
                putJsonArray("hEdges") { for (e in layout.hEdges) add(e) }
                putJsonArray("vEdges") { for (e in layout.vEdges) add(e) }
            }
            put("pieces", pieces)
            put("motif", motif)
        }
        is Image -> wireMessage("image") { put("i", i); put("n", n); put("data", data) }
        Ready -> wireMessage("ready")
        Go -> wireMessage("go")
        is Placed -> wireMessage("placed") { put("index", index); put("count", count) }
        is Drag -> wireMessage("drag") { put("piece", piece); put("x", x); put("y", y) }
        is Finished -> wireMessage("finished") { put("time", time); put("score", score) }
        Leave -> wireMessage("leave")
    }

    companion object {
        const val CHUNK = 60_000
        private const val MAX_CHUNKS = 1000

        /** Bild in Stücke für die Übertragung teilen. */
        fun images(jpeg: ByteArray): List<Image> {
            val parts = Base64.getEncoder().encodeToString(jpeg).chunked(CHUNK)
            return parts.mapIndexed { i, p -> Image(i, parts.size, p) }
        }

        /** null bei unbekannten oder ungültigen Nachrichten. */
        fun decode(text: String): LiveMessage? {
            val o = parseWire(text) ?: return null
            return when (o.str("m")) {
                "setup" -> setup(o)
                "image" -> {
                    val i = o.int("i") ?: return null
                    val n = o.int("n") ?: return null
                    val data = o.str("data") ?: return null
                    if (n in 1..MAX_CHUNKS && i in 0 until n) Image(i, n, data) else null
                }
                "ready" -> Ready
                "go" -> Go
                "placed" -> {
                    val index = o.int("index") ?: return null
                    Placed(index, o.int("count") ?: return null)
                }
                "drag" -> {
                    val piece = o.int("piece")
                    if (piece == null) Drag(null, o.double("x") ?: 0.0, o.double("y") ?: 0.0)
                    else Drag(piece, o.double("x") ?: return null, o.double("y") ?: return null)
                }
                "finished" -> {
                    val time = o.double("time") ?: return null
                    Finished(time, o.int("score") ?: return null)
                }
                "leave" -> Leave
                else -> null
            }
        }

        private fun setup(o: JsonObject): Setup? {
            val l = o.obj("layout") ?: return null
            val rows = l.int("rows")?.takeIf { it in 1..100 } ?: return null
            val cols = l.int("cols")?.takeIf { it in 1..100 } ?: return null
            val seed = l.str("seed")?.toULongOrNull() ?: return null
            val h = l.intList("hEdges")?.takeIf { it.size == (rows - 1) * cols } ?: return null
            val v = l.intList("vEdges")?.takeIf { it.size == rows * (cols - 1) } ?: return null
            val pieces = o.int("pieces") ?: return null
            return Setup(PuzzleLayout(rows, cols, seed, h, v), pieces, o.str("motif").orEmpty())
        }
    }
}

/**
 * Wettlauf für zwei Geräte: gleiches Puzzle, jeder sieht live, was der andere macht.
 * Läuft über [PeerLink] (lokales WLAN oder übers Internet). Lobby und Verbindungsaufbau macht `LinkLobby`.
 */
class PuzzleLive(
    val link: PeerLink,
    /** Beim Gastgeber das gewählte Puzzle. */
    val hostSession: PuzzleSession?,
    private val scope: CoroutineScope?,
    /** Baut beim Gast das Puzzle aus Einstellungen und Bild (in Tests ersetzbar). */
    private val build: (LiveMessage.Setup, ByteArray) -> PuzzleSession? = ::buildFromImage,
) {
    enum class Role { HOST, GUEST }

    sealed class Phase {
        /** Wartet auf die Verbindung (Lobby). */
        data object Idle : Phase()
        /** Bild wird übertragen. */
        data object Transferring : Phase()
        data class Countdown(val n: Int) : Phase()
        data object Playing : Phase()
        data object Ended : Phase()
        data class Failed(val message: String) : Phase()
    }

    data class OpponentDrag(val piece: Int, val x: Double, val y: Double)

    val role: Role = if (hostSession != null) Role.HOST else Role.GUEST

    var phase by mutableStateOf<Phase>(Phase.Idle); private set
    var opponentPlaced by mutableStateOf<Set<Int>>(emptySet()); private set
    var opponentDrag by mutableStateOf<OpponentDrag?>(null); private set
    var opponentFinished by mutableStateOf(false); private set
    var opponentTime by mutableStateOf<Double?>(null); private set
    var opponentScore by mutableStateOf<Int?>(null); private set
    var connected by mutableStateOf(false); private set
    /** Beim Gast: das aus der Übertragung gebaute Puzzle. */
    var session by mutableStateOf<PuzzleSession?>(null); private set
    /** Beim Gast: das empfangene Bild (für die Teile). */
    var guestJpeg: ByteArray? = null; private set

    val opponentName: String get() = link.opponentName
    val canPlay: Boolean get() = phase == Phase.Playing

    private var pendingSetup: LiveMessage.Setup? = null
    private var pendingImage: ByteArray? = null
    private var chunks: Array<String?>? = null
    private var lastDrag = 0L
    private var countdownJob: Job? = null

    init {
        link.onData = { handleText(it) }
        link.onLost = { lost() }
    }

    /** Puzzle, das gespielt wird (Gastgeber: eigenes, Gast: empfangenes). */
    val board: PuzzleSession? get() = hostSession ?: session

    // Senden

    private fun send(m: LiveMessage) {
        link.send(m.encode(), reliable = m !is LiveMessage.Drag)
    }

    fun sendPlaced(index: Int, progress: Int) = send(LiveMessage.Placed(index, progress))

    fun sendDrag(piece: Int?, x: Double, y: Double, now: Long = System.currentTimeMillis()) {
        if (!connected || phase != Phase.Playing) return
        // höchstens etwa 15 Aktualisierungen pro Sekunde; das Loslassen immer senden
        if (piece != null && now - lastDrag < 65) return
        lastDrag = now
        send(LiveMessage.Drag(piece, x, y))
    }

    fun sendFinished(time: Double, score: Int) {
        send(LiveMessage.Finished(time, score))
        link.publish("finished")
    }

    // Ablauf

    /** Verbindung steht (von der Lobby aufgerufen). Der Gastgeber schickt Puzzle und Bild. */
    fun connected() {
        if (connected) return
        connected = true
        if (role == Role.HOST) {
            val s = hostSession ?: return
            phase = Phase.Transferring
            send(LiveMessage.Setup(s.layout, s.requestedPieces, s.motifTitle))
            for (part in LiveMessage.images(s.jpeg)) send(part)
        } else {
            phase = Phase.Transferring
        }
    }

    fun leave() {
        if (connected) runCatching { send(LiveMessage.Leave) }
        stop()
    }

    fun stop() {
        countdownJob?.cancel()
        link.onData = null
        link.onLost = null
        link.stop()
        connected = false
        if (phase != Phase.Ended) phase = Phase.Idle
    }

    private fun lost() {
        connected = false
        when (phase) {
            Phase.Playing, is Phase.Countdown, Phase.Transferring -> phase = Phase.Failed("Verbindung zu $opponentName verloren.")
            else -> {}
        }
    }

    private fun guestTryBuild() {
        if (role != Role.GUEST || session != null) return
        val setup = pendingSetup ?: return
        val data = pendingImage ?: return
        val s = build(setup, data) ?: run { phase = Phase.Failed("Bild konnte nicht übertragen werden."); return }
        guestJpeg = data
        session = s
        send(LiveMessage.Ready)
    }

    /** Bildstücke sammeln; sind alle da, zusammensetzen und das Puzzle bauen. */
    private fun collect(m: LiveMessage.Image) {
        if (role != Role.GUEST || session != null) return
        val parts = chunks?.takeIf { it.size == m.n } ?: arrayOfNulls<String>(m.n).also { chunks = it }
        parts[m.i] = m.data
        if (parts.any { it == null }) return
        chunks = null
        pendingImage = runCatching { Base64.getDecoder().decode(parts.joinToString("")) }.getOrNull()
        if (pendingImage == null) phase = Phase.Failed("Bild konnte nicht übertragen werden.")
        guestTryBuild()
    }

    private fun startCountdown() {
        phase = Phase.Countdown(3)
        val sc = scope ?: return
        countdownJob?.cancel()
        countdownJob = sc.launch {
            for (n in listOf(2, 1)) {
                delay(1000)
                if (phase !is Phase.Countdown) return@launch
                phase = Phase.Countdown(n)
            }
            delay(1000)
            if (phase !is Phase.Countdown) return@launch
            phase = Phase.Playing
        }
    }

    /** Nur für Tests und ohne Countdown-Scope: Spiel sofort freigeben. */
    internal fun skipCountdown() { if (phase is Phase.Countdown) phase = Phase.Playing }

    fun handleText(text: String) {
        val m = LiveMessage.decode(text) ?: return
        handle(m)
    }

    fun handle(m: LiveMessage) {
        when (m) {
            is LiveMessage.Setup -> {
                connected = true
                pendingSetup = m
                phase = Phase.Transferring
                guestTryBuild()
            }
            is LiveMessage.Image -> collect(m)
            LiveMessage.Ready -> {
                send(LiveMessage.Go)
                startCountdown()
            }
            LiveMessage.Go -> startCountdown()
            is LiveMessage.Placed -> opponentPlaced = opponentPlaced + m.index
            is LiveMessage.Drag -> opponentDrag = m.piece?.let { OpponentDrag(it, m.x, m.y) }
            is LiveMessage.Finished -> {
                opponentFinished = true
                opponentTime = m.time
                opponentScore = m.score
                phase = Phase.Ended
                link.publish("finished")
            }
            LiveMessage.Leave -> {
                connected = false
                if (phase == Phase.Playing) phase = Phase.Failed("$opponentName hat das Spiel verlassen.")
            }
        }
    }

    companion object {
        fun buildFromImage(setup: LiveMessage.Setup, data: ByteArray): PuzzleSession? {
            val (w, h) = PuzzleImages.bytesSize(data) ?: return null
            return PuzzleSession(w, h, data, setup.pieces, setup.motif, layout = setup.layout)
        }
    }
}
