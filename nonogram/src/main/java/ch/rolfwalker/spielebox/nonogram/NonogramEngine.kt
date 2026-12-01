package ch.rolfwalker.spielebox.nonogram

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.nextDouble
import ch.rolfwalker.spielebox.core.nextDoubleClosed
import kotlinx.serialization.Serializable

@Serializable
enum class NonogramSize(val raw: Int) {
    S5(5), S10(10), S15(15);

    val title: String get() = "$raw × $raw"

    val shortHint: String
        get() = when (this) {
            S5 -> "Klein"
            S10 -> "Mittel"
            S15 -> "Gross"
        }

    val subtitle: String
        get() = when (this) {
            S5 -> "Klein, ein paar Minuten"
            S10 -> "Mittel"
            S15 -> "Gross, zum Verweilen"
        }
}

@Serializable
data class NonogramPuzzle(
    val size: Int,
    /** Lösung, Zeile für Zeile (`true` = ausgefüllt). */
    val solution: List<Boolean>,
    val rowClues: List<List<Int>>,
    val colClues: List<List<Int>>,
)

/** Erzeugt Nonogramme mit eindeutiger, rein logisch lösbarer Lösung. */
object NonogramEngine {
    /** Zahlenfolgen einer Zeile oder Spalte, `[0]` bei leerer Linie. */
    fun clues(line: List<Boolean>): List<Int> {
        val result = ArrayList<Int>()
        var run = 0
        for (v in line) {
            if (v) run += 1 else if (run > 0) { result.add(run); run = 0 }
        }
        if (run > 0) result.add(run)
        return if (result.isEmpty()) listOf(0) else result
    }

    fun puzzle(solution: List<Boolean>, size: Int): NonogramPuzzle {
        val n = size
        val rows = (0 until n).map { r -> clues((0 until n).map { solution[r * n + it] }) }
        val cols = (0 until n).map { c -> clues((0 until n).map { solution[it * n + c] }) }
        return NonogramPuzzle(n, solution, rows, cols)
    }

    // Linienlöser

    /**
     * Zustand je Feld: 0 unbekannt, 1 ausgefüllt, 2 leer.
     * Gibt die aus der Linie ableitbaren Felder zurück, `null` bei Widerspruch.
     */
    fun solveLine(clues: List<Int>, line: IntArray): IntArray? {
        val n = line.size
        val blocks = if (clues == listOf(0)) emptyList() else clues
        val canFill = BooleanArray(n)
        val canEmpty = BooleanArray(n)
        var found = false
        val current = BooleanArray(n)
        val memo = HashSet<Int>()   // (pos, block)-Paare, von denen aus keine Anordnung möglich ist

        // Restlänge je Block (Summe der folgenden Blöcke plus Abstände).
        val restNeededFor = IntArray(blocks.size) { b ->
            var s = 0
            for (k in b + 1 until blocks.size) s += blocks[k]
            s + maxOf(0, blocks.size - b - 1)
        }

        fun place(pos: Int, block: Int): Boolean {
            val key = pos * 64 + block
            if (key in memo) return false
            var ok = false
            if (block == blocks.size) {
                // Rest muss leer sein.
                if (pos <= n && (pos until n).none { line[it] == 1 }) {
                    for (i in pos until n) current[i] = false
                    for (i in 0 until n) {
                        if (current[i]) canFill[i] = true else canEmpty[i] = true
                    }
                    found = true
                    ok = true
                }
            } else {
                val len = blocks[block]
                val restNeeded = restNeededFor[block]
                var start = pos
                while (start + len + restNeeded <= n) {
                    // Felder vor dem Block müssen leer sein.
                    if (start > pos && line[start - 1] == 1) break
                    var fits = true
                    for (i in start until start + len) if (line[i] == 2) { fits = false; break }
                    if (fits && start + len < n && line[start + len] == 1) fits = false
                    if (fits) {
                        for (i in pos until start) current[i] = false
                        for (i in start until start + len) current[i] = true
                        var next = start + len
                        if (block < blocks.size - 1) {
                            if (next < n) current[next] = false
                            next += 1
                        }
                        if (place(next, block + 1)) ok = true
                    }
                    start += 1
                }
            }
            if (!ok) memo.add(key)
            return ok
        }

        place(0, 0)
        if (!found) return null
        val result = line.copyOf()
        for (i in 0 until n) {
            if (result[i] != 0) continue
            if (canFill[i] && !canEmpty[i]) result[i] = 1
            else if (canEmpty[i] && !canFill[i]) result[i] = 2
        }
        return result
    }

    /** Löst nur mit Zeilen-/Spaltenlogik. `true`, wenn alles bestimmt werden kann. */
    fun isLineSolvable(p: NonogramPuzzle): Boolean {
        val n = p.size
        val grid = IntArray(n * n)
        var changed = true
        while (changed) {
            changed = false
            for (r in 0 until n) {
                val line = IntArray(n) { grid[r * n + it] }
                val res = solveLine(p.rowClues[r], line) ?: return false
                if (!res.contentEquals(line)) { changed = true; for (c in 0 until n) grid[r * n + c] = res[c] }
            }
            for (c in 0 until n) {
                val line = IntArray(n) { grid[it * n + c] }
                val res = solveLine(p.colClues[c], line) ?: return false
                if (!res.contentEquals(line)) { changed = true; for (r in 0 until n) grid[r * n + c] = res[r] }
            }
        }
        return grid.none { it == 0 }
    }

    // Erzeugen

    fun generate(size: NonogramSize, rng: RandomSource): NonogramPuzzle {
        val n = size.raw
        var best: NonogramPuzzle? = null
        repeat(400) {
            val sol = randomPicture(n, rng)
            val p = puzzle(sol, n)
            if (isLineSolvable(p)) return p
            best = p
        }
        // Notfall: Muster, das sicher eindeutig ist.
        return best ?: puzzle((0 until n * n).map { (it / n + it % n) % 2 == 0 }, n)
    }

    /** Zufallsbild mit zusammenhängenden Flächen: Rauschen, dann Mehrheitsglättung (ab 10 × 10). */
    private fun randomPicture(n: Int, rng: RandomSource): List<Boolean> {
        val density = rng.nextDoubleClosed(0.5, 0.62)
        var g = BooleanArray(n * n) { rng.nextDouble(0.0, 1.0) < density }
        repeat(if (n >= 10) 1 else 0) {
            val next = g.copyOf()
            for (r in 0 until n) {
                for (c in 0 until n) {
                    var sum = 0
                    var total = 0
                    for (dr in -1..1) {
                        for (dc in -1..1) {
                            val rr = r + dr
                            val cc = c + dc
                            if (rr < 0 || rr >= n || cc < 0 || cc >= n) continue
                            total += 1
                            if (g[rr * n + cc]) sum += 1
                        }
                    }
                    // Mehrheit, mit leichtem Zufall, damit Kanten nicht zu glatt werden.
                    val ratio = sum.toDouble() / total.toDouble()
                    val flip = rng.nextDouble(0.0, 1.0) < 0.12
                    next[r * n + c] = if (flip) !(ratio > 0.5) else ratio > 0.5
                }
            }
            g = next
        }
        return g.toList()
    }
}
