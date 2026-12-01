package ch.rolfwalker.spielebox.puzzle

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Base64

/** Nachrichten zwischen den zwei Geräten (JSON über [PeerLink]). */
@Serializable
sealed class LiveMessage {
    @Serializable @SerialName("setup")
    data class Setup(val layout: PuzzleLayout, val pieces: Int, val motif: String) : LiveMessage()

    /** Bild als Base64-JPEG (iOS überträgt es als Datei über MultipeerConnectivity). */
    @Serializable @SerialName("image")
    data class Image(val jpeg: String) : LiveMessage()

    @Serializable @SerialName("ready")
    data object Ready : LiveMessage()

    @Serializable @SerialName("go")
    data object Go : LiveMessage()

    @Serializable @SerialName("placed")
    data class Placed(val index: Int, val count: Int) : LiveMessage()

    @Serializable @SerialName("drag")
    data class Drag(val piece: Int?, val x: Double, val y: Double) : LiveMessage()

    @Serializable @SerialName("finished")
    data class Finished(val time: Double, val score: Int) : LiveMessage()

    @Serializable @SerialName("leave")
    data object Leave : LiveMessage()

    companion object {
        fun decode(text: String): LiveMessage? = runCatching { Store.json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/**
 * Wettlauf für zwei Geräte: gleiches Puzzle, jeder sieht live, was der andere macht.
 * Läuft über [PeerLink] (lokales WLAN, ohne Internet). Lobby und Verbindungsaufbau macht `LinkLobby`.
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
        link.send(m, LiveMessage.serializer())
    }

    fun sendPlaced(index: Int, progress: Int) = send(LiveMessage.Placed(index, progress))

    fun sendDrag(piece: Int?, x: Double, y: Double, now: Long = System.currentTimeMillis()) {
        if (!connected || phase != Phase.Playing) return
        // höchstens etwa 15 Aktualisierungen pro Sekunde; das Loslassen immer senden
        if (piece != null && now - lastDrag < 65) return
        lastDrag = now
        send(LiveMessage.Drag(piece, x, y))
    }

    fun sendFinished(time: Double, score: Int) = send(LiveMessage.Finished(time, score))

    // Ablauf

    /** Verbindung steht (von der Lobby aufgerufen). Der Gastgeber schickt Puzzle und Bild. */
    fun connected() {
        if (connected) return
        connected = true
        if (role == Role.HOST) {
            val s = hostSession ?: return
            phase = Phase.Transferring
            send(LiveMessage.Setup(s.layout, s.requestedPieces, s.motifTitle))
            send(LiveMessage.Image(Base64.getEncoder().encodeToString(s.jpeg)))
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
            is LiveMessage.Image -> {
                pendingImage = runCatching { Base64.getDecoder().decode(m.jpeg) }.getOrNull()
                guestTryBuild()
            }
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
