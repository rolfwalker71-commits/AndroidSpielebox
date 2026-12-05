package ch.rolfwalker.spielebox.schiffe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.rolfwalker.spielebox.core.DynColor
import ch.rolfwalker.spielebox.core.Haptics
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.SoundEffect
import ch.rolfwalker.spielebox.core.SoundFX
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.array
import ch.rolfwalker.spielebox.core.bool
import ch.rolfwalker.spielebox.core.int
import ch.rolfwalker.spielebox.core.intList
import ch.rolfwalker.spielebox.core.parseWire
import ch.rolfwalker.spielebox.core.str
import ch.rolfwalker.spielebox.core.wireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.util.concurrent.atomic.AtomicLong

/** Nachrichten zwischen zwei Geräten (Format siehe docs/ONLINE.md). */
sealed class BattleMessage {
    data class Ready(val extraTurn: Boolean) : BattleMessage()
    data class Shot(val cell: Int) : BattleMessage()
    data class Result(val cell: Int, val outcome: ShotOutcome, val lost: Boolean) : BattleMessage()
    data class FleetShips(val ships: List<PlacedShip>) : BattleMessage()
    data object Rematch : BattleMessage()
    data object Leave : BattleMessage()

    fun encode(): JsonObject = when (this) {
        is Ready -> wireMessage("ready") { put("extraTurn", extraTurn) }
        is Shot -> wireMessage("shot") { put("cell", cell) }
        is Result -> wireMessage("result") {
            put("cell", cell)
            put(
                "outcome",
                when (outcome) {
                    ShotOutcome.Miss -> "miss"
                    ShotOutcome.Hit -> "hit"
                    is ShotOutcome.Sunk -> "sunk"
                },
            )
            put("lost", lost)
            if (outcome is ShotOutcome.Sunk) {
                put("type", outcome.type)
                putJsonArray("cells") { for (c in outcome.cells) add(c) }
            }
        }
        is FleetShips -> wireMessage("fleet") {
            putJsonArray("ships") {
                for (s in ships) addJsonObject { put("type", s.type); put("cell", s.cell); put("horizontal", s.horizontal) }
            }
        }
        Rematch -> wireMessage("rematch")
        Leave -> wireMessage("leave")
    }

    companion object {
        /** null bei unbekannten oder ungültigen Nachrichten. */
        fun decode(text: String): BattleMessage? {
            val o = parseWire(text) ?: return null
            return when (o.str("m")) {
                "ready" -> o.bool("extraTurn")?.let { Ready(it) }
                "shot" -> cell(o)?.let { Shot(it) }
                "result" -> result(o)
                "fleet" -> fleet(o)
                "rematch" -> Rematch
                "leave" -> Leave
                else -> null
            }
        }

        private fun cell(o: JsonObject): Int? = o.int("cell")?.takeIf { it in 0 until 100 }

        private fun result(o: JsonObject): Result? {
            val cell = cell(o) ?: return null
            val lost = o.bool("lost") ?: return null
            val outcome = when (o.str("outcome")) {
                "miss" -> ShotOutcome.Miss
                "hit" -> ShotOutcome.Hit
                "sunk" -> {
                    val type = o.int("type")?.takeIf { it in Fleet.specs.indices } ?: return null
                    val cells = o.intList("cells")?.takeIf { list -> list.all { it in 0 until 100 } } ?: return null
                    ShotOutcome.Sunk(type, cells)
                }
                else -> return null
            }
            return Result(cell, outcome, lost)
        }

        private fun fleet(o: JsonObject): FleetShips? {
            val ships = o.array("ships")?.map { e ->
                val s = e as? JsonObject ?: return null
                val ship = PlacedShip(
                    s.int("type")?.takeIf { it in Fleet.specs.indices } ?: return null,
                    cell(s) ?: return null,
                    s.bool("horizontal") ?: return null,
                )
                ship.takeIf { it.fits } ?: return null
            } ?: return null
            return FleetShips(ships)
        }
    }
}

private val ids = AtomicLong(0)

/** Kurze Effekte im Raster: Zielen, Wasserspritzer, Explosion, Untergang. */
data class BattleEffect(val cell: Int, val kind: Kind, val own: Boolean) {
    enum class Kind { LOCK, SPLASH, HIT, SUNK }

    val id: Long = ids.incrementAndGet()
    /** Startzeit (System.nanoTime). */
    val start: Long = System.nanoTime()
}

/** Einblendung über einem Feld. */
data class Banner(val text: String, val color: DynColor) {
    val id: Long = ids.incrementAndGet()
}

/**
 * Ein Spiel «Schiffe versenken»: gegen das Gerät oder über zwei Geräte.
 * [scope] führt Verzögerungen und den Zug des Geräts aus (in der Ansicht `rememberCoroutineScope()`).
 * [extraTurn]: nach einem Treffer nochmals schiessen (Einstellung «battleAgain»).
 */
class BattleModel(
    val mode: Mode,
    private val scope: CoroutineScope,
    extraTurn: Boolean = Prefs.bool("battleAgain", true),
    private val sound: (SoundEffect) -> Unit = { SoundFX.play(it) },
) {
    sealed class Mode {
        data class Ai(val level: BattleLevel) : Mode()
        class Link(val link: PeerLink) : Mode()
    }

    sealed class Phase {
        data object Placing : Phase()
        data object Waiting : Phase()
        data object MyTurn : Phase()
        data object TheirTurn : Phase()
        data class Over(val won: Boolean) : Phase()
    }

    var phase by mutableStateOf<Phase>(Phase.Placing)
        private set
    var side by mutableStateOf(BattleSide())
        private set
    var shots by mutableStateOf(IntArray(100))
        private set
    var sunkEnemy by mutableStateOf<Map<Int, List<Int>>>(emptyMap())
        private set
    var revealed by mutableStateOf<List<PlacedShip>>(emptyList())
        private set
    var message by mutableStateOf("")
        private set
    var lastShot by mutableStateOf<Int?>(null)
        private set
    var lastIncoming by mutableStateOf<Int?>(null)
        private set
    var wins by mutableStateOf(listOf(0, 0))
        private set
    var iWantRematch by mutableStateOf(false)
        private set
    var opponentWantsRematch by mutableStateOf(false)
        private set
    var opponentLeft by mutableStateOf(false)
        private set
    var effects by mutableStateOf<List<BattleEffect>>(emptyList())
        private set
    var banner by mutableStateOf<Banner?>(null)
        private set
    var incomingBanner by mutableStateOf<Banner?>(null)
        private set
    /** Zählt bei jedem Treffer auf die eigene Flotte hoch (Schütteln). */
    var shake by mutableIntStateOf(0)
        private set
    var selectedType by mutableStateOf<Int?>(0)
    var horizontal by mutableStateOf(true)
    var extraTurn: Boolean = extraTurn
        private set
    private var startedAt = System.currentTimeMillis()
    /** Denkpause des Geräts in Millisekunden (Tests setzen 0). */
    var aiDelay: Long = 900
    /** Zeit zwischen Tippen und Ergebnis gegen das Gerät (Zielen) in Millisekunden, Tests setzen 0. */
    var shotDelay: Long = 380
    private var round = 0
    private var aiSide = BattleSide()
    private var brain: BattleAI? = null
    private var awaitingResult = false
    private var iAmReady = false
    private var opponentReady = false
    private var aiJob: Job? = null
    private var left = false

    init {
        if (mode is Mode.Link) {
            mode.link.onData = { text -> BattleMessage.decode(text)?.let { receive(it) } }
            mode.link.onLost = { opponentLeft = true }
        }
    }

    val opponentName: String
        get() = when (mode) {
            is Mode.Ai -> "Gerät"
            is Mode.Link -> mode.link.opponentName
        }

    private fun send(m: BattleMessage) {
        if (mode is Mode.Link) mode.link.send(m.encode())
    }

    private fun publish(status: String) {
        if (mode is Mode.Link) mode.link.publish(status)
    }

    // MARK: Flotte aufstellen

    fun place(cell: Int): Boolean {
        val t = selectedType
        if (t != null) {
            var r = cell / Fleet.SIZE
            var c = cell % Fleet.SIZE
            val len = Fleet.specs[t].length
            if (horizontal) c = minOf(c, Fleet.SIZE - len) else r = minOf(r, Fleet.SIZE - len)
            val ship = PlacedShip(t, r * Fleet.SIZE + c, horizontal)
            val s = side.copy()
            s.ships = s.ships.filter { it.type != t }
            if (!s.canPlace(ship)) { side = s; selectNextFree(t); return false }
            s.ships = s.ships + ship
            side = s
            selectedType = null
            selectNextFree(t)
            return true
        }
        // Platziertes Schiff wieder aufnehmen.
        val i = side.shipIndex(cell)
        if (i != null) {
            val s = side.copy()
            val ship = s.ships[i]
            s.ships = s.ships.filterIndexed { k, _ -> k != i }
            side = s
            selectedType = ship.type
            horizontal = ship.horizontal
        }
        return true
    }

    private fun selectNextFree(t: Int) {
        val placed = side.ships.map { it.type }.toSet()
        val order = Fleet.specs.indices.map { (t + it) % Fleet.specs.size }
        selectedType = order.firstOrNull { it !in placed }
    }

    fun select(type: Int) {
        val i = side.ships.indexOfFirst { it.type == type }
        if (i >= 0) {
            horizontal = side.ships[i].horizontal
            val s = side.copy()
            s.ships = s.ships.filterIndexed { k, _ -> k != i }
            side = s
        }
        selectedType = type
    }

    fun randomFleet() {
        side = BattleSide(BattleSide.random())
        selectedType = null
    }

    fun clearFleet() {
        side = BattleSide()
        selectedType = 0
    }

    fun ready() {
        if (!side.isComplete || phase != Phase.Placing) return
        when (mode) {
            is Mode.Ai -> {
                aiSide = BattleSide(BattleSide.random())
                brain = BattleAI(mode.level)
                startedAt = System.currentTimeMillis()
                begin()
            }
            is Mode.Link -> {
                iAmReady = true
                send(BattleMessage.Ready(extraTurn))
                phase = Phase.Waiting
                if (opponentReady) begin()
            }
        }
    }

    private fun begin() {
        val mineFirst = when (mode) {
            is Mode.Ai -> round % 2 == 0
            is Mode.Link -> (mode.link.role == PeerLink.Role.HOST) == (round % 2 == 0)
        }
        phase = if (mineFirst) Phase.MyTurn else Phase.TheirTurn
        message = if (mineFirst) "Du beginnst. Tippe ein Feld des Gegners an." else "$opponentName beginnt."
        if (!mineFirst && mode is Mode.Ai) aiTurn()
    }

    // MARK: Schiessen

    fun fire(cell: Int) {
        if (phase != Phase.MyTurn || awaitingResult || shots[cell] != 0 || opponentLeft) return
        lastShot = cell
        awaitingResult = true
        sound(SoundEffect.FIRE)
        addEffect(cell, BattleEffect.Kind.LOCK, own = false)
        when (mode) {
            is Mode.Ai -> {
                val resolve = {
                    val outcome = aiSide.receive(cell)
                    if (outcome == null) awaitingResult = false
                    else applyMyResult(cell, outcome, lost = aiSide.allSunk)
                }
                if (shotDelay == 0L) resolve() else later(shotDelay, resolve)
            }
            is Mode.Link -> send(BattleMessage.Shot(cell))
        }
    }

    // MARK: Effekte, Ton

    private fun addEffect(cell: Int, kind: BattleEffect.Kind, own: Boolean) {
        val e = BattleEffect(cell, kind, own)
        effects = effects + e
        later(1900) { effects = effects.filter { it.id != e.id } }
    }

    /** Einblendung über dem gegnerischen Feld (eigener Schuss) oder über der eigenen Flotte (Schuss des Gegners). */
    private fun show(text: String, color: DynColor, incoming: Boolean = false) {
        val b = Banner(text, color)
        if (incoming) incomingBanner = b else banner = b
        later(1400) {
            if (incoming) { if (incomingBanner?.id == b.id) incomingBanner = null } else if (banner?.id == b.id) banner = null
        }
    }

    private fun later(millis: Long, action: () -> Unit) {
        scope.launch {
            delay(millis)
            action()
        }
    }

    /** Schuss des Gegners auf meine Flotte: Text, Effekte, Ton. */
    private fun registerIncoming(cell: Int, outcome: ShotOutcome, who: String) {
        lastIncoming = cell
        val coord = name(cell)
        when (outcome) {
            ShotOutcome.Miss -> {
                message = "$who schiesst auf $coord: Wasser."
                addEffect(cell, BattleEffect.Kind.SPLASH, own = true)
                sound(SoundEffect.SPLASH)
                show("Wasser", Theme.Dyn.schiffe, incoming = true)
            }
            ShotOutcome.Hit -> {
                message = "$who schiesst auf $coord: Treffer!"
                addEffect(cell, BattleEffect.Kind.HIT, own = true)
                sound(SoundEffect.HIT)
                Haptics.heavy()
                shake += 1
                show("Getroffen!", Theme.Dyn.nonogram, incoming = true)
            }
            is ShotOutcome.Sunk -> {
                message = "$who schiesst auf $coord: dein ${Fleet.specs[outcome.type].name} ist versenkt!"
                addEffect(cell, BattleEffect.Kind.SUNK, own = true)
                sound(SoundEffect.SUNK)
                Haptics.heavy()
                shake += 1
                show("Gesunken!", Theme.Dyn.wrong, incoming = true)
            }
        }
    }

    private fun applyMyResult(cell: Int, outcome: ShotOutcome, lost: Boolean) {
        awaitingResult = false
        val coord = name(cell)
        val s = shots.copyOf()
        when (outcome) {
            ShotOutcome.Miss -> {
                s[cell] = 1
                shots = s
                message = "$coord: Wasser."
                addEffect(cell, BattleEffect.Kind.SPLASH, own = false)
                sound(SoundEffect.SPLASH)
                show("Wasser", Theme.Dyn.schiffe)
            }
            ShotOutcome.Hit -> {
                s[cell] = 2
                shots = s
                message = "$coord: Treffer!"
                addEffect(cell, BattleEffect.Kind.HIT, own = false)
                sound(SoundEffect.HIT)
                Haptics.heavy()
                show("Treffer!", Theme.Dyn.sun)
            }
            is ShotOutcome.Sunk -> {
                for (c in outcome.cells) s[c] = 2
                for (n in surroundings(outcome.cells)) if (s[n] == 0) s[n] = 1
                shots = s
                sunkEnemy = sunkEnemy + (outcome.type to outcome.cells)
                val shipName = Fleet.specs[outcome.type].name
                message = "$coord: $shipName versenkt!"
                addEffect(cell, BattleEffect.Kind.SUNK, own = false)
                sound(SoundEffect.SUNK)
                Haptics.heavy()
                show("$shipName versenkt!", Theme.Dyn.wrong)
            }
        }
        if (lost) {
            wins = listOf(wins[0] + 1, wins[1])
            phase = Phase.Over(won = true)
            publish("finished")
            message = "Alle Schiffe versenkt – du hast gewonnen!"
            later(1100) { sound(SoundEffect.WIN) }
            return
        }
        if (outcome == ShotOutcome.Miss || !extraTurn) {
            phase = Phase.TheirTurn
            if (mode is Mode.Ai) aiTurn()
        }
    }

    private fun aiTurn() {
        aiJob?.cancel()
        aiJob = scope.launch {
            delay(aiDelay)
            while (isActive && phase == Phase.TheirTurn) {
                val brain = brain ?: return@launch
                val cell = brain.nextShot()
                val s = side.copy()
                val outcome = s.receive(cell) ?: return@launch
                side = s
                brain.record(cell, outcome)
                registerIncoming(cell, outcome, who = "Gerät")
                if (s.allSunk) {
                    wins = listOf(wins[0], wins[1] + 1)
                    phase = Phase.Over(won = false)
                    revealed = aiSide.ships
                    message = "Das Gerät hat alle deine Schiffe versenkt."
                    later(1100) { sound(SoundEffect.LOSE) }
                    return@launch
                }
                if (outcome != ShotOutcome.Miss && extraTurn) {
                    delay(aiDelay)
                    continue
                }
                phase = Phase.MyTurn
                sound(SoundEffect.TURN)
                return@launch
            }
        }
    }

    // MARK: Zwei Geräte

    private fun receive(m: BattleMessage) {
        when (m) {
            is BattleMessage.Ready -> {
                opponentReady = true
                if (mode is Mode.Link && mode.link.role == PeerLink.Role.GUEST) extraTurn = m.extraTurn
                if (iAmReady) begin()
            }
            is BattleMessage.Shot -> {
                val s = side.copy()
                val outcome = s.receive(m.cell) ?: return
                side = s
                val lost = s.allSunk
                send(BattleMessage.Result(m.cell, outcome, lost))
                registerIncoming(m.cell, outcome, who = opponentName)
                if (lost) {
                    wins = listOf(wins[0], wins[1] + 1)
                    phase = Phase.Over(won = false)
                    publish("finished")
                    message = "$opponentName hat alle deine Schiffe versenkt."
                    later(1100) { sound(SoundEffect.LOSE) }
                    send(BattleMessage.FleetShips(s.ships))
                } else if (outcome == ShotOutcome.Miss || !extraTurn) {
                    phase = Phase.MyTurn
                    sound(SoundEffect.TURN)
                }
            }
            is BattleMessage.Result -> applyMyResult(m.cell, m.outcome, m.lost)
            is BattleMessage.FleetShips -> revealed = m.ships
            BattleMessage.Rematch -> {
                opponentWantsRematch = true
                if (iWantRematch) newRound()
            }
            BattleMessage.Leave -> opponentLeft = true
        }
    }

    fun rematch() {
        when (mode) {
            is Mode.Link -> {
                iWantRematch = true
                send(BattleMessage.Rematch)
                if (opponentWantsRematch) newRound()
            }
            is Mode.Ai -> newRound()
        }
    }

    private fun newRound() {
        aiJob?.cancel()
        round += 1
        publish("playing")
        side = BattleSide()
        shots = IntArray(100)
        sunkEnemy = emptyMap()
        revealed = emptyList()
        message = ""
        lastShot = null
        lastIncoming = null
        effects = emptyList()
        banner = null
        incomingBanner = null
        awaitingResult = false
        iAmReady = false
        opponentReady = false
        iWantRematch = false
        opponentWantsRematch = false
        selectedType = 0
        horizontal = true
        phase = Phase.Placing
    }

    fun leave() {
        aiJob?.cancel()
        if (left) return
        left = true
        if (mode is Mode.Link) {
            send(BattleMessage.Leave)
            mode.link.stop()
        }
    }

    /** Spieldauer in Sekunden. */
    val duration: Double get() = (System.currentTimeMillis() - startedAt) / 1000.0

    companion object {
        /** Feldname wie «B7». */
        fun name(cell: Int): String = "${"ABCDEFGHIJ"[cell % Fleet.SIZE]}${cell / Fleet.SIZE + 1}"
    }
}
