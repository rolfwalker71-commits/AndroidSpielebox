package ch.rolfwalker.spielebox.solitaire

import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.shuffleSwift
import kotlinx.serialization.Serializable

/** Karte als Zahl 0…51: Farbe = id / 13 (0 Pik, 1 Herz, 2 Kreuz, 3 Karo), Wert = id % 13 + 1 (1 = Ass, 13 = König). */
object Cards {
    fun suit(id: Int): Int = id / 13
    fun rank(id: Int): Int = id % 13 + 1
    fun isRed(id: Int): Boolean = suit(id) == 1 || suit(id) == 3
    val suitSymbols = listOf("♠", "♥", "♣", "♦")
    val suitNames = listOf("Pik", "Herz", "Kreuz", "Karo")

    fun rankText(id: Int): String = when (rank(id)) {
        1 -> "A"
        11 -> "B"      // Bube
        12 -> "D"      // Dame
        13 -> "K"
        else -> "${rank(id)}"
    }

    fun name(id: Int): String {
        val r = when (rank(id)) {
            1 -> "Ass"
            11 -> "Bube"
            12 -> "Dame"
            13 -> "König"
            else -> "${rank(id)}"
        }
        return "${suitNames[suit(id)]} $r"
    }
}

/** Ort einer Karte im Spiel. */
sealed interface SolitairePile {
    data object Stock : SolitairePile
    data object Waste : SolitairePile
    /** Je Farbe eine Ablage. */
    data class Foundation(val suit: Int) : SolitairePile
    /** Sieben Stapel. */
    data class Tableau(val index: Int) : SolitairePile
}

/** Vorschlag des Tipps. `to == null` heisst: vom Nachziehstapel aufdecken. */
data class SolitaireHint(val from: SolitairePile, val count: Int, val to: SolitairePile?)

/** Spielstand von Klondike-Solitaire. */
@Serializable
class SolitaireGame(
    val drawCount: Int,
    var stock: MutableList<Int>,
    var waste: MutableList<Int> = mutableListOf(),
    var foundations: MutableList<MutableList<Int>> = MutableList(4) { mutableListOf() },
    var tableau: MutableList<MutableList<Int>> = mutableListOf(),
    /** Anzahl verdeckter Karten unten in jedem Stapel. */
    var down: MutableList<Int> = mutableListOf(),
    var moves: Int = 0,
    var elapsed: Double = 0.0,
    var hints: Int = 0,
    var completed: Boolean = false,
    var undoStack: MutableList<Snapshot> = mutableListOf(),
) {
    @Serializable
    data class Snapshot(
        val stock: List<Int>,
        val waste: List<Int>,
        val foundations: List<List<Int>>,
        val tableau: List<List<Int>>,
        val down: List<Int>,
        val moves: Int,
    )

    val category: String get() = "solitaire-$drawCount"

    companion object {
        /** Neues Spiel aus einem Zufallsgenerator (wie `init(drawCount:rng:)` in iOS). */
        fun deal(drawCount: Int, rng: RandomSource): SolitaireGame {
            val deck = MutableList(52) { it }
            deck.shuffleSwift(rng)
            var pos = 0
            val tableau = mutableListOf<MutableList<Int>>()
            for (k in 0 until 7) {
                tableau.add(deck.subList(pos, pos + k + 1).toMutableList())
                pos += k + 1
            }
            return SolitaireGame(
                drawCount = drawCount,
                stock = deck.subList(pos, deck.size).toMutableList(),
                tableau = tableau,
                down = MutableList(7) { it },
            )
        }

        fun new(drawCount: Int): SolitaireGame = deal(drawCount, SeededRandom(SeededRandom.randomSeed()))
    }

    /** Tiefe Kopie (für das Speichern, damit der Speicher nicht dasselbe Objekt hält). */
    fun deepCopy(): SolitaireGame = SolitaireGame(
        drawCount, stock.toMutableList(), waste.toMutableList(),
        foundations.map { it.toMutableList() }.toMutableList(), tableau.map { it.toMutableList() }.toMutableList(),
        down.toMutableList(), moves, elapsed, hints, completed, undoStack.toMutableList(),
    )

    // MARK: Abfragen

    val foundationCount: Int get() = foundations.sumOf { it.size }

    fun faceUp(pile: Int, index: Int): Boolean = index >= down[pile]

    /** Karten, die beim Anfassen von `pile` mit `count` Karten mitkommen. */
    fun cards(from: SolitairePile, count: Int): List<Int>? = when (from) {
        SolitairePile.Stock -> null
        SolitairePile.Waste -> if (count == 1 && waste.isNotEmpty()) listOf(waste.last()) else null
        is SolitairePile.Foundation -> {
            val f = foundations[from.suit]
            if (count == 1 && f.isNotEmpty()) listOf(f.last()) else null
        }
        is SolitairePile.Tableau -> {
            val p = tableau[from.index]
            if (count >= 1 && count <= p.size - down[from.index]) p.subList(p.size - count, p.size).toList() else null
        }
    }

    fun canMove(from: SolitairePile, count: Int, to: SolitairePile): Boolean {
        val moving = cards(from, count) ?: return false
        val first = moving.firstOrNull() ?: return false
        return when (to) {
            is SolitairePile.Foundation -> {
                if (from is SolitairePile.Foundation) return false
                count == 1 && Cards.suit(first) == to.suit && Cards.rank(first) == foundations[to.suit].size + 1
            }
            is SolitairePile.Tableau -> {
                if (from == to) return false
                val top = tableau[to.index].lastOrNull() ?: return Cards.rank(first) == 13
                Cards.rank(first) == Cards.rank(top) - 1 && Cards.isRed(first) != Cards.isRed(top)
            }
            else -> false
        }
    }

    // MARK: Züge

    private fun snapshot() = Snapshot(
        stock.toList(), waste.toList(), foundations.map { it.toList() }, tableau.map { it.toList() }, down.toList(), moves,
    )

    private fun push() {
        undoStack.add(snapshot())
        if (undoStack.size > 150) undoStack.removeAt(0)
    }

    fun move(from: SolitairePile, count: Int, to: SolitairePile): Boolean {
        if (completed || !canMove(from, count, to)) return false
        val moving = cards(from, count) ?: return false
        push()
        when (from) {
            SolitairePile.Waste -> waste.removeAt(waste.lastIndex)
            is SolitairePile.Foundation -> foundations[from.suit].removeAt(foundations[from.suit].lastIndex)
            is SolitairePile.Tableau -> {
                val t = from.index
                repeat(count) { tableau[t].removeAt(tableau[t].lastIndex) }
                if (tableau[t].isNotEmpty() && down[t] >= tableau[t].size) down[t] = tableau[t].size - 1   // oberste Karte aufdecken
                if (tableau[t].isEmpty()) down[t] = 0
            }
            SolitairePile.Stock -> {}
        }
        when (to) {
            is SolitairePile.Foundation -> foundations[to.suit].addAll(moving)
            is SolitairePile.Tableau -> {
                if (tableau[to.index].isEmpty()) down[to.index] = 0
                tableau[to.index].addAll(moving)
            }
            else -> {}
        }
        moves += 1
        if (foundationCount == 52) completed = true
        return true
    }

    /** Vom Nachziehstapel aufdecken; ist er leer, wandert der Ablagestapel zurück. */
    fun drawFromStock(): Boolean {
        if (completed) return false
        if (stock.isEmpty()) {
            if (waste.isEmpty()) return false
            push()
            stock = waste.asReversed().toMutableList()
            waste = mutableListOf()
        } else {
            push()
            repeat(minOf(drawCount, stock.size)) { waste.add(stock.removeAt(stock.lastIndex)) }
        }
        moves += 1
        return true
    }

    fun undo() {
        if (completed || undoStack.isEmpty()) return
        val s = undoStack.removeAt(undoStack.lastIndex)
        stock = s.stock.toMutableList(); waste = s.waste.toMutableList()
        foundations = s.foundations.map { it.toMutableList() }.toMutableList()
        tableau = s.tableau.map { it.toMutableList() }.toMutableList()
        down = s.down.toMutableList(); moves = s.moves
    }

    // MARK: Hilfen

    /** Wohin soll eine angetippte Karte (mit den Karten darauf) gehen? */
    fun smartDestination(from: SolitairePile, count: Int): SolitairePile? {
        val moving = cards(from, count) ?: return null
        val first = moving.firstOrNull() ?: return null
        val f = SolitairePile.Foundation(Cards.suit(first))
        if (count == 1 && canMove(from, 1, f)) return f
        var empty: SolitairePile? = null
        for (t in 0 until 7) {
            if (!canMove(from, count, SolitairePile.Tableau(t))) continue
            if (tableau[t].isEmpty()) {
                // Einen König, der schon ganz unten liegt, nicht sinnlos verschieben.
                if (from is SolitairePile.Tableau && tableau[from.index].size == count) continue
                if (empty == null) empty = SolitairePile.Tableau(t)
            } else {
                return SolitairePile.Tableau(t)
            }
        }
        return empty
    }

    /** Alle Karten aufgedeckt, Nachziehstapel leer: der Rest geht von selbst auf die Ablagen. */
    val canAutoComplete: Boolean
        get() = !completed && stock.isEmpty() && waste.isEmpty() && down.all { it == 0 }

    /** Ein Schritt zur Ablage (beliebige Karte, die jetzt passt). */
    fun autoStep(): Pair<SolitairePile, SolitairePile>? {
        val sources = mutableListOf<SolitairePile>(SolitairePile.Waste)
        for (t in 0 until 7) sources.add(SolitairePile.Tableau(t))
        for (s in sources) {
            val c = cards(s, 1)?.firstOrNull() ?: continue
            val to = SolitairePile.Foundation(Cards.suit(c))
            if (canMove(s, 1, to)) return s to to
        }
        return null
    }

    fun hint(): SolitaireHint? {
        val sources = mutableListOf<Pair<SolitairePile, Int>>()
        if (waste.isNotEmpty()) sources.add(SolitairePile.Waste to 1)
        for (t in 0 until 7) if (tableau[t].isNotEmpty()) sources.add(SolitairePile.Tableau(t) to 1)
        // 1. Auf die Ablage.
        for ((s, n) in sources) {
            val c = cards(s, n)?.firstOrNull() ?: continue
            val f = SolitairePile.Foundation(Cards.suit(c))
            if (canMove(s, n, f)) return SolitaireHint(s, n, f)
        }
        // 2. Zug, der eine verdeckte Karte freilegt.
        for (t in 0 until 7) {
            if (down[t] <= 0) continue
            val count = tableau[t].size - down[t]
            val d = smartDestination(SolitairePile.Tableau(t), count)
            if (d is SolitairePile.Tableau) return SolitaireHint(SolitairePile.Tableau(t), count, d)
        }
        // 3. Vom Ablagestapel auf einen Stapel.
        if (waste.isNotEmpty()) smartDestination(SolitairePile.Waste, 1)?.let { return SolitaireHint(SolitairePile.Waste, 1, it) }
        // 4. Einen ganzen Stapel ohne verdeckte Karten verschieben, um einen Platz für einen König zu schaffen.
        for (t in 0 until 7) {
            if (tableau[t].isEmpty() || down[t] != 0 || Cards.rank(tableau[t][0]) == 13) continue
            val count = tableau[t].size
            for (u in 0 until 7) {
                if (tableau[u].isNotEmpty() && canMove(SolitairePile.Tableau(t), count, SolitairePile.Tableau(u))) {
                    return SolitaireHint(SolitairePile.Tableau(t), count, SolitairePile.Tableau(u))
                }
            }
        }
        // 5. Aufdecken.
        if (stock.isNotEmpty() || waste.isNotEmpty()) return SolitaireHint(SolitairePile.Stock, 1, null)
        return null
    }
}

/** Speichern und Fortsetzen (Platz «solitaire»), Texte wie iOS `WidgetSync`. */
object SolitaireSaves {
    const val KEY = "solitaire"

    fun title(game: SolitaireGame): String = "Solitaire · ${if (game.drawCount == 1) "1 Karte" else "3 Karten"}"

    fun load(store: Store): SolitaireGame? = store.slot(KEY, SolitaireGame.serializer())?.deepCopy()

    fun save(store: Store, game: SolitaireGame?) {
        store.put(KEY, SolitaireGame.serializer(), game?.deepCopy(), kind = GameKind.SOLITAIRE)
    }

    fun resumeEntry(store: Store): ResumeEntry? {
        val g = load(store) ?: return null
        return ResumeEntry(
            kind = GameKind.SOLITAIRE.raw,
            title = title(g),
            detail = "${g.foundationCount} von 52 Karten abgelegt",
            elapsed = g.elapsed,
        )
    }
}
