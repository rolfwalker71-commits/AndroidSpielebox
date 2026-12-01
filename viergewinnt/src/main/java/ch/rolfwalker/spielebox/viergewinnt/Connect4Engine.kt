package ch.rolfwalker.spielebox.viergewinnt

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.SystemRandom
import ch.rolfwalker.spielebox.core.nextDouble
import ch.rolfwalker.spielebox.core.randomElement

/** Brett von «Vier gewinnt»: 7 Spalten, 6 Zeilen. Feld 0 = oben links, Zeile für Zeile. Werte 0 (leer), 1, 2. */
class Connect4Board(starter: Int = 1) {
    val cells = IntArray(42)
    var turn: Int = starter
        private set
    var winner: Int = 0
        private set
    var winLine: List<Int> = emptyList()
        private set
    var moves = 0
        private set

    val isFull: Boolean get() = moves == 42
    val isOver: Boolean get() = winner != 0 || isFull

    fun canPlay(col: Int): Boolean = col in 0 until COLS && cells[col] == 0 && !isOver

    /** Zeile, in die eine Scheibe in [col] fällt. */
    fun dropRow(col: Int): Int? {
        if (col !in 0 until COLS) return null
        for (r in ROWS - 1 downTo 0) if (cells[r * COLS + col] == 0) return r
        return null
    }

    /** Wirft eine Scheibe ein. Gibt die Zeile zurück, oder `null` wenn der Zug nicht erlaubt ist. */
    fun play(col: Int): Int? {
        if (isOver) return null
        val r = dropRow(col) ?: return null
        cells[r * COLS + col] = turn
        moves += 1
        val line = line(r * COLS + col, cells)
        if (line != null) {
            winner = turn
            winLine = line
        } else {
            turn = if (turn == 1) 2 else 1
        }
        return r
    }

    fun copy(): Connect4Board {
        val b = Connect4Board(turn)
        cells.copyInto(b.cells)
        b.winner = winner
        b.winLine = winLine
        b.moves = moves
        return b
    }

    override fun equals(other: Any?): Boolean =
        other is Connect4Board && cells.contentEquals(other.cells) && turn == other.turn &&
            winner == other.winner && winLine == other.winLine && moves == other.moves

    override fun hashCode(): Int = cells.contentHashCode() * 31 + turn * 7 + moves

    override fun toString(): String = "Connect4Board(turn=$turn, winner=$winner, moves=$moves)"

    companion object {
        const val COLS = 7
        const val ROWS = 6

        /** Vier in einer Reihe durch das Feld [i]. */
        fun line(i: Int, cells: IntArray): List<Int>? {
            val p = cells[i]
            if (p == 0) return null
            val r0 = i / COLS
            val c0 = i % COLS
            for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
                val line = mutableListOf(i)
                for (sign in intArrayOf(1, -1)) {
                    var r = r0 + dr * sign
                    var c = c0 + dc * sign
                    while (r in 0 until ROWS && c in 0 until COLS && cells[r * COLS + c] == p) {
                        line.add(r * COLS + c)
                        r += dr * sign; c += dc * sign
                    }
                }
                if (line.size >= 4) return line.sorted()
            }
            return null
        }
    }
}

/** Stärke des Computergegners (auch für Schiffe versenken). */
enum class Connect4Level(val raw: String) {
    LEICHT("leicht"), MITTEL("mittel"), SCHWER("schwer");

    val title: String get() = raw.replaceFirstChar { it.uppercase() }
    val depth: Int get() = if (this == LEICHT) 2 else if (this == MITTEL) 4 else 7
    /** Wahrscheinlichkeit für einen zufälligen Zug (macht die KI menschlicher). */
    val randomness: Double get() = if (this == LEICHT) 0.30 else if (this == MITTEL) 0.05 else 0.0
}

/** Computergegner: Negamax mit Alpha-Beta-Suche auf Bitbrettern. */
object Connect4AI {
    private class Pos(var current: ULong = 0uL, var mask: ULong = 0uL, var moves: Int = 0) {
        fun copy() = Pos(current, mask, moves)
        fun canPlay(col: Int): Boolean = mask and top(col) == 0uL

        fun play(col: Int) {
            current = current xor mask
            mask = mask or (mask + bottom(col))
            moves += 1
        }

        fun isWinning(col: Int): Boolean {
            val p = current or ((mask + bottom(col)) and column(col))
            return alignment(p)
        }

        companion object {
            const val H = 7
            fun bottom(col: Int): ULong = 1uL shl (col * H)
            fun top(col: Int): ULong = 1uL shl (5 + col * H)
            fun column(col: Int): ULong = 0b111111uL shl (col * H)

            fun alignment(p: ULong): Boolean {
                var m = p and (p shr H)
                if (m and (m shr (2 * H)) != 0uL) return true
                m = p and (p shr (H - 1))
                if (m and (m shr (2 * (H - 1))) != 0uL) return true
                m = p and (p shr (H + 1))
                if (m and (m shr (2 * (H + 1))) != 0uL) return true
                m = p and (p shr 1)
                return m and (m shr 2) != 0uL
            }
        }
    }

    private val order = intArrayOf(3, 2, 4, 1, 5, 0, 6)

    private val windows: ULongArray = run {
        val result = mutableListOf<ULong>()
        fun bit(r: Int, c: Int): ULong = 1uL shl ((5 - r) + c * 7)
        for (r in 0 until 6) for (c in 0 until 7) {
            for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
                val er = r + 3 * dr
                val ec = c + 3 * dc
                if (er !in 0 until 6 || ec !in 0 until 7) continue
                var w = 0uL
                for (k in 0 until 4) w = w or bit(r + k * dr, c + k * dc)
                result.add(w)
            }
        }
        result.toULongArray()
    }

    private val weight = intArrayOf(0, 1, 4, 20)

    private fun heuristic(p: Pos): Int {
        val mine = p.current
        val theirs = p.current xor p.mask
        var score = 0
        for (w in windows) {
            val a = (mine and w).countOneBits()
            val b = (theirs and w).countOneBits()
            if (b == 0) score += weight[a] else if (a == 0) score -= weight[b]
        }
        // Mitte ist wertvoll.
        score += (mine and Pos.column(3)).countOneBits() * 3 - (theirs and Pos.column(3)).countOneBits() * 3
        return score
    }

    private fun negamax(p: Pos, depth: Int, alpha: Int, beta: Int): Int {
        if (p.moves == 42) return 0
        for (c in order) if (p.canPlay(c) && p.isWinning(c)) return 10_000 - p.moves
        if (depth == 0) return heuristic(p)
        var a = alpha
        for (c in order) {
            if (!p.canPlay(c)) continue
            val q = p.copy()
            q.play(c)
            val s = -negamax(q, depth - 1, -beta, -a)
            if (s >= beta) return s
            if (s > a) a = s
        }
        return a
    }

    private fun pos(b: Connect4Board): Pos {
        val p = Pos()
        var mine = 0uL
        for (i in 0 until 42) {
            if (b.cells[i] == 0) continue
            val r = i / 7
            val c = i % 7
            val bit = 1uL shl ((5 - r) + c * 7)
            p.mask = p.mask or bit
            if (b.cells[i] == b.turn) mine = mine or bit
        }
        p.current = mine
        p.moves = b.moves
        return p
    }

    /** Bestes Feld für den Spieler am Zug. */
    fun bestMove(board: Connect4Board, level: Connect4Level, rng: RandomSource = SystemRandom): Int? {
        val legal = (0 until 7).filter { board.canPlay(it) }
        if (legal.isEmpty()) return null
        if (rng.nextDouble(0.0, 1.0) < level.randomness) return legal.randomElement(rng)
        val p = pos(board)
        // Sofort gewinnen (alle Stufen ausser zufällig).
        for (c in order) if (c in legal && p.isWinning(c)) return c
        val scores = mutableListOf<Pair<Int, Int>>()
        for (c in order) {
            if (c !in legal) continue
            val q = p.copy()
            q.play(c)
            // Zug, nach dem der Gegner sofort gewinnt, vermeiden.
            val s = -negamax(q, level.depth - 1, -100_000, 100_000)
            scores.add(c to s)
        }
        val best = scores.maxOfOrNull { it.second } ?: 0
        val top = scores.filter { it.second == best }.map { it.first }
        return if (level == Connect4Level.SCHWER) top.firstOrNull() else top.randomElement(rng)
    }
}
