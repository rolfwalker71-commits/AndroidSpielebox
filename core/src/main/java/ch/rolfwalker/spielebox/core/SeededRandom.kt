package ch.rolfwalker.spielebox.core

import java.security.SecureRandom

/**
 * Zufallsquelle mit genau derselben Arithmetik wie Swifts `RandomNumberGenerator`.
 * Gleicher Startwert ergibt auf Android und iOS dasselbe Rätsel (Tagesrätsel), sofern die
 * Engines die Hilfsfunktionen unten in derselben Reihenfolge aufrufen wie der Swift-Code.
 */
interface RandomSource {
    /** Entspricht `generator.next()` (UInt64). */
    fun next(): ULong
}

/** Deterministischer Zufall (SplitMix64), wie `SeededRandom` in der iOS-App. */
class SeededRandom(seed: ULong) : RandomSource {
    private var state: ULong = seed + GOLDEN

    override fun next(): ULong {
        state += GOLDEN
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }

    companion object {
        private const val GOLDEN = 0x9E3779B97F4A7C15uL

        /** Startwert aus einem Text (FNV-1a über UTF-8), z. B. «sudoku-leicht-20261017». */
        fun seed(from: String): ULong {
            var h = 0xCBF29CE484222325uL
            for (b in from.encodeToByteArray()) h = (h xor (b.toUByte().toULong())) * 0x00000100000001B3uL
            return h
        }

        /** Zufälliger Startwert, wie `UInt64.random(in: .min ... .max)`. */
        fun randomSeed(): ULong = SystemRandom.next()

        /** Neuer Generator mit zufälligem Startwert. */
        fun random(): SeededRandom = SeededRandom(randomSeed())
    }
}

/** System-Zufall (entspricht `SystemRandomNumberGenerator`). */
object SystemRandom : RandomSource {
    private val rng = SecureRandom()
    override fun next(): ULong = rng.nextLong().toULong()
}

/** Obere 64 Bit des 128-Bit-Produkts (Swift `multipliedFullWidth(by:).high`). */
internal fun mulHigh(a: ULong, b: ULong): ULong {
    val aLo = a and 0xFFFFFFFFuL
    val aHi = a shr 32
    val bLo = b and 0xFFFFFFFFuL
    val bHi = b shr 32
    val lolo = aLo * bLo
    val hilo = aHi * bLo
    val lohi = aLo * bHi
    val hihi = aHi * bHi
    val cross = (lolo shr 32) + (hilo and 0xFFFFFFFFuL) + lohi
    return hihi + (hilo shr 32) + (cross shr 32)
}

/** Swift `next(upperBound:)` (Lemire, ohne Verzerrung). */
fun RandomSource.next(upperBound: ULong): ULong {
    require(upperBound != 0uL)
    var random = next()
    var low = random * upperBound
    var high = mulHigh(random, upperBound)
    if (low < upperBound) {
        val t = (0uL - upperBound) % upperBound
        while (low < t) {
            random = next()
            low = random * upperBound
            high = mulHigh(random, upperBound)
        }
    }
    return high
}

/** Swift `Int.random(in: from ..< until, using:)`. */
fun RandomSource.nextInt(from: Int, until: Int): Int {
    require(from < until)
    val delta = (until.toLong() - from.toLong()).toULong()
    return (from.toLong() + next(delta).toLong()).toInt()
}

/** Swift `Int.random(in: from ... to, using:)`. */
fun RandomSource.nextIntClosed(from: Int, to: Int): Int {
    require(from <= to)
    val delta = (to.toLong() - from.toLong()).toULong() + 1uL
    return (from.toLong() + next(delta).toLong()).toInt()
}

/** Swift `Double.random(in: from ..< until, using:)`. */
fun RandomSource.nextDouble(from: Double, until: Double): Double {
    require(from < until)
    val delta = until - from
    while (true) {
        val rand = next() and ((1uL shl 53) - 1uL)
        val unit = rand.toDouble() * (Math.ulp(1.0) / 2)
        val r = delta * unit + from
        if (r != until) return r
    }
}

/** Swift `Double.random(in: from ... to, using:)`. */
fun RandomSource.nextDoubleClosed(from: Double, to: Double): Double {
    require(from <= to)
    val delta = to - from
    val max = 1uL shl 53
    val rand = next(max + 1uL)
    if (rand == max) return to
    val unit = rand.toDouble() * (Math.ulp(1.0) / 2)
    return delta * unit + from
}

/** Swift `Bool.random(using:)`. */
fun RandomSource.nextBool(): Boolean = ((next() shr 17) and 1uL) == 0uL

/** Swift `randomElement(using:)`. */
fun <T> List<T>.randomElement(rng: RandomSource): T? =
    if (isEmpty()) null else this[rng.nextInt(0, size)]

/** Swift `shuffle(using:)` (vorwärts laufendes Fisher-Yates wie in der Standardbibliothek). */
fun <T> MutableList<T>.shuffleSwift(rng: RandomSource) {
    if (size <= 1) return
    var amount = size
    var current = 0
    while (amount > 1) {
        val random = rng.nextInt(0, amount)
        amount -= 1
        val j = current + random
        val tmp = this[current]; this[current] = this[j]; this[j] = tmp
        current += 1
    }
}

/** Swift `shuffled(using:)`. */
fun <T> List<T>.shuffledSwift(rng: RandomSource): List<T> = toMutableList().also { it.shuffleSwift(rng) }

fun IntArray.shuffleSwift(rng: RandomSource) {
    if (size <= 1) return
    var amount = size
    var current = 0
    while (amount > 1) {
        val random = rng.nextInt(0, amount)
        amount -= 1
        val j = current + random
        val tmp = this[current]; this[current] = this[j]; this[j] = tmp
        current += 1
    }
}
