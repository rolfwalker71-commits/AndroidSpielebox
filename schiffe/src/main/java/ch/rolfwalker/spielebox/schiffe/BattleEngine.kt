package ch.rolfwalker.spielebox.schiffe

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.SystemRandom
import ch.rolfwalker.spielebox.core.nextBool
import ch.rolfwalker.spielebox.core.nextDouble
import ch.rolfwalker.spielebox.core.nextInt
import ch.rolfwalker.spielebox.core.randomElement
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

/** Die Flotte: fünf Schiffe auf einem 10 × 10-Feld. */
object Fleet {
    data class Spec(val name: String, val length: Int)

    val specs = listOf(
        Spec("Schlachtschiff", 5), Spec("Kreuzer", 4), Spec("Zerstörer", 3), Spec("U-Boot", 3), Spec("Patrouillenboot", 2),
    )
    const val SIZE = 10
}

/** Stärke des Computergegners (wie `Connect4Level` in iOS, gleiche Rohwerte für die Statistik). */
enum class BattleLevel(val raw: String) {
    LEICHT("leicht"), MITTEL("mittel"), SCHWER("schwer");

    val title: String get() = raw.replaceFirstChar { it.uppercase() }
}

@Serializable
data class PlacedShip(
    val type: Int,
    /** Ankerfeld (links bzw. oben), Index 0…99. */
    val cell: Int,
    val horizontal: Boolean,
) {
    val id: Int get() = type
    val name: String get() = Fleet.specs[type].name
    val length: Int get() = Fleet.specs[type].length
    val cells: List<Int> get() = (0 until length).map { if (horizontal) cell + it else cell + it * Fleet.SIZE }

    /** Liegt komplett auf dem Feld? */
    val fits: Boolean
        get() {
            val r = cell / Fleet.SIZE
            val c = cell % Fleet.SIZE
            if (cell < 0 || cell >= 100) return false
            return if (horizontal) c + length <= Fleet.SIZE else r + length <= Fleet.SIZE
        }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("outcome")
sealed class ShotOutcome {
    @Serializable @SerialName("miss")
    data object Miss : ShotOutcome()

    @Serializable @SerialName("hit")
    data object Hit : ShotOutcome()

    @Serializable @SerialName("sunk")
    data class Sunk(val type: Int, val cells: List<Int>) : ShotOutcome()
}

/** Felder rund um die gegebenen Felder (8 Nachbarn), ohne die Felder selbst. */
fun surroundings(cells: List<Int>): Set<Int> {
    val result = LinkedHashSet<Int>()
    val own = cells.toSet()
    for (c in cells) {
        val r = c / Fleet.SIZE
        val col = c % Fleet.SIZE
        for (dr in -1..1) for (dc in -1..1) {
            val nr = r + dr
            val nc = col + dc
            if (nr !in 0 until Fleet.SIZE || nc !in 0 until Fleet.SIZE) continue
            val n = nr * Fleet.SIZE + nc
            if (n !in own) result.add(n)
        }
    }
    return result
}

/** Eine Seite des Spiels: die eigene Flotte und die Schüsse des Gegners darauf. */
class BattleSide(
    var ships: List<PlacedShip> = emptyList(),
    /** 0 = noch kein Schuss, 1 = Wasser, 2 = Treffer. */
    val incoming: IntArray = IntArray(100),
) {
    fun copy(): BattleSide = BattleSide(ships, incoming.copyOf())

    fun shipIndex(cell: Int): Int? = ships.indexOfFirst { cell in it.cells }.takeIf { it >= 0 }

    /** Schiff passt aufs Feld und berührt kein anderes (auch nicht diagonal). */
    fun canPlace(ship: PlacedShip): Boolean {
        if (!ship.fits) return false
        val mine = ship.cells.toSet()
        for (other in ships) {
            if (other.type == ship.type) continue
            val blocked = other.cells.toSet() + surroundings(other.cells)
            if (mine.any { it in blocked }) return false
        }
        return true
    }

    val isComplete: Boolean get() = ships.size == Fleet.specs.size

    fun isSunk(ship: PlacedShip): Boolean = ship.cells.all { incoming[it] == 2 }
    val allSunk: Boolean get() = isComplete && ships.all { isSunk(it) }
    val remaining: Int get() = ships.count { !isSunk(it) }

    /** Schuss des Gegners. `null`, wenn auf dieses Feld schon geschossen wurde. */
    fun receive(cell: Int): ShotOutcome? {
        if (cell !in 0 until 100 || incoming[cell] != 0) return null
        val i = shipIndex(cell)
        if (i == null) {
            incoming[cell] = 1
            return ShotOutcome.Miss
        }
        incoming[cell] = 2
        val ship = ships[i]
        return if (isSunk(ship)) ShotOutcome.Sunk(ship.type, ship.cells) else ShotOutcome.Hit
    }

    companion object {
        /** Zufällige, erlaubte Flotte. */
        fun random(rng: RandomSource = SystemRandom): List<PlacedShip> {
            while (true) {
                val side = BattleSide()
                var ok = true
                for (type in Fleet.specs.indices) {
                    var placed = false
                    for (attempt in 0 until 500) {
                        val s = PlacedShip(type, rng.nextInt(0, 100), rng.nextBool())
                        if (side.canPlace(s)) { side.ships = side.ships + s; placed = true; break }
                    }
                    if (!placed) { ok = false; break }
                }
                if (ok) return side.ships
            }
        }
    }
}

/** Computergegner: schätzt für jedes Feld, wie viele mögliche Schiffslagen es abdecken. */
class BattleAI(val level: BattleLevel, private val rng: RandomSource = SystemRandom) {
    /** 0 unbekannt, 1 Wasser, 2 Treffer (Schiff noch nicht versenkt), 3 versenkt. */
    val shots = IntArray(100)
    val remaining: MutableList<Int> = Fleet.specs.map { it.length }.toMutableList()

    /** Trefferfolgen und Ergebnis eintragen. */
    fun record(cell: Int, outcome: ShotOutcome) {
        when (outcome) {
            ShotOutcome.Miss -> shots[cell] = 1
            ShotOutcome.Hit -> shots[cell] = 2
            is ShotOutcome.Sunk -> {
                for (c in outcome.cells) shots[c] = 3
                for (n in surroundings(outcome.cells)) if (shots[n] == 0) shots[n] = 1
                val i = remaining.indexOf(Fleet.specs[outcome.type].length)
                if (i >= 0) remaining.removeAt(i)
            }
        }
    }

    fun nextShot(): Int {
        val unknown = (0 until 100).filter { shots[it] == 0 }
        val randomChance = if (level == BattleLevel.LEICHT) 0.6 else if (level == BattleLevel.MITTEL) 0.25 else 0.0
        if (rng.nextDouble(0.0, 1.0) < randomChance) return unknown.randomElement(rng) ?: 0

        val weight = IntArray(100)
        val n = Fleet.SIZE
        for (len in remaining) {
            for (horizontal in listOf(true, false)) {
                for (r in 0 until n) for (c in 0 until n) {
                    if (if (horizontal) c + len > n else r + len > n) continue
                    val cells = (0 until len).map { if (horizontal) r * n + c + it else (r + it) * n + c }
                    if (!cells.all { shots[it] == 0 || shots[it] == 2 }) continue
                    val hits = cells.count { shots[it] == 2 }
                    val w = 1 + 40 * hits
                    for (x in cells) if (shots[x] == 0) weight[x] += w
                }
            }
        }
        val best = unknown.maxOfOrNull { weight[it] } ?: 0
        return unknown.filter { weight[it] == best }.randomElement(rng) ?: unknown.randomElement(rng) ?: 0
    }
}
