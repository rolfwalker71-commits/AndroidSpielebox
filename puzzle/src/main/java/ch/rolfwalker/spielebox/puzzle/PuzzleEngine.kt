package ch.rolfwalker.spielebox.puzzle

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import ch.rolfwalker.spielebox.core.SeededRandom
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Seiten eines Teils: +1 Zapfen nach aussen, -1 Einbuchtung, 0 gerade (Rand). */
data class PieceSides(val top: Int, val right: Int, val bottom: Int, val left: Int)

/** Aufteilung eines Bildes in Zeilen und Spalten samt Zapfen (Knubbel) zwischen den Teilen. */
@Serializable
data class PuzzleLayout(
    val rows: Int,
    val cols: Int,
    val seed: ULong,
    /** Zwischen (r, c) und (r+1, c): +1 = Zapfen ragt nach unten aus (r, c), -1 = nach oben aus (r+1, c). */
    val hEdges: List<Int>,
    /** Zwischen (r, c) und (r, c+1): +1 = Zapfen ragt nach rechts aus (r, c), -1 = nach links aus (r, c+1). */
    val vEdges: List<Int>,
) {
    val count: Int get() = rows * cols

    fun sides(r: Int, c: Int): PieceSides {
        val top = if (r > 0) -hEdges[(r - 1) * cols + c] else 0
        val bottom = if (r < rows - 1) hEdges[r * cols + c] else 0
        val left = if (c > 0) -vEdges[r * (cols - 1) + c - 1] else 0
        val right = if (c < cols - 1) vEdges[r * (cols - 1) + c] else 0
        return PieceSides(top, right, bottom, left)
    }

    fun isEdge(i: Int): Boolean {
        val r = i / cols
        val c = i % cols
        return r == 0 || c == 0 || r == rows - 1 || c == cols - 1
    }

    companion object {
        /** Wählt Zeilen und Spalten so, dass die Teilezahl nahe am Wunsch liegt und die Teile ungefähr quadratisch sind. */
        fun make(targetPieces: Int, aspect: Double, seed: ULong): PuzzleLayout {
            var bestRows = 3
            var bestCols = 4
            var bestScore = Double.POSITIVE_INFINITY
            for (cols in 2..36) {
                for (rows in 2..36) {
                    val count = (rows * cols).toDouble()
                    val cellAspect = (aspect / cols.toDouble()) / (1.0 / rows.toDouble())
                    val score = abs(count - targetPieces.toDouble()) / targetPieces.toDouble() + abs(ln(cellAspect)) * 1.5
                    if (score < bestScore) { bestScore = score; bestRows = rows; bestCols = cols }
                }
            }
            return make(bestRows, bestCols, seed)
        }

        fun make(rows: Int, cols: Int, seed: ULong): PuzzleLayout {
            val rng = SeededRandom(seed)
            // Swift `Int8.random(in: 0...1, using:)`: UInt8-Arithmetik, Ergebnis ist Bit 7 des nächsten Werts.
            fun bit(): Int = (((rng.next() and 0xFFuL) * 2uL) shr 8).toInt()
            val h = List(max(0, (rows - 1) * cols)) { if (bit() == 0) -1 else 1 }
            val v = List(max(0, rows * (cols - 1))) { if (bit() == 0) -1 else 1 }
            return PuzzleLayout(rows, cols, seed, h, v)
        }
    }
}

/** Umriss eines Puzzleteils mit Zapfen, als plattformunabhängige Liste von Pfadstücken. */
object PuzzleShape {
    /** Verhältnis der Zapfenhöhe zur Kantenlänge, bestimmt den Rand um die Zelle. */
    const val KNOB = 0.27

    fun padding(cellW: Double, cellH: Double): Double = max(cellW, cellH) * (KNOB + 0.03)

    sealed class Seg {
        data class Move(val x: Double, val y: Double) : Seg()
        data class Line(val x: Double, val y: Double) : Seg()
        data class Cubic(val c1x: Double, val c1y: Double, val c2x: Double, val c2y: Double, val x: Double, val y: Double) : Seg()
    }

    /** Pfad im Koordinatensystem des Teils; die Zelle beginnt bei (pad, pad). */
    fun segments(sides: PieceSides, cellW: Double, cellH: Double, pad: Double): List<Seg> {
        val out = ArrayList<Seg>(24)
        val tl = pad to pad
        val tr = pad + cellW to pad
        val br = pad + cellW to pad + cellH
        val bl = pad to pad + cellH
        out += Seg.Move(tl.first, tl.second)
        edge(out, tl, tr, 0.0, -1.0, sides.top)
        edge(out, tr, br, 1.0, 0.0, sides.right)
        edge(out, br, bl, 0.0, 1.0, sides.bottom)
        edge(out, bl, tl, -1.0, 0.0, sides.left)
        return out
    }

    private fun edge(out: MutableList<Seg>, a: Pair<Double, Double>, b: Pair<Double, Double>, nx: Double, ny: Double, sign: Int) {
        if (sign == 0) { out += Seg.Line(b.first, b.second); return }
        val tx = b.first - a.first
        val ty = b.second - a.second
        val len = hypot(tx, ty)
        val s = sign.toDouble()
        fun px(u: Double, h: Double) = a.first + tx * u + nx * h * len * s
        fun py(u: Double, h: Double) = a.second + ty * u + ny * h * len * s
        out += Seg.Line(px(0.36, 0.0), py(0.36, 0.0))
        out += Seg.Cubic(px(0.40, 0.02), py(0.40, 0.02), px(0.38, 0.07), py(0.38, 0.07), px(0.41, 0.10), py(0.41, 0.10))
        out += Seg.Cubic(px(0.30, 0.17), py(0.30, 0.17), px(0.40, 0.27), py(0.40, 0.27), px(0.50, 0.27), py(0.50, 0.27))
        out += Seg.Cubic(px(0.60, 0.27), py(0.60, 0.27), px(0.70, 0.17), py(0.70, 0.17), px(0.59, 0.10), py(0.59, 0.10))
        out += Seg.Cubic(px(0.62, 0.07), py(0.62, 0.07), px(0.60, 0.02), py(0.60, 0.02), px(0.64, 0.0), py(0.64, 0.0))
        out += Seg.Line(b.first, b.second)
    }

    fun androidPath(segs: List<Seg>): Path {
        val p = Path()
        for (s in segs) when (s) {
            is Seg.Move -> p.moveTo(s.x.toFloat(), s.y.toFloat())
            is Seg.Line -> p.lineTo(s.x.toFloat(), s.y.toFloat())
            is Seg.Cubic -> p.cubicTo(s.c1x.toFloat(), s.c1y.toFloat(), s.c2x.toFloat(), s.c2y.toFloat(), s.x.toFloat(), s.y.toFloat())
        }
        p.close()
        return p
    }
}

/** Zugeschnittene Teile eines Bildes. */
class PuzzlePieces(
    /** Teilebilder Zeile für Zeile, je Zelle plus Rand `pad` ringsum. */
    val images: List<Bitmap>,
    /** Zellengrösse in Bildpixeln. */
    val cellW: Float,
    val cellH: Float,
    val pad: Float,
)

object PuzzleRenderer {
    /** Zielgrösse wie in iOS: höchstens `maxSide` Pixel, gerundet. */
    fun preparedSize(width: Int, height: Int, maxSide: Double = 1600.0): Pair<Int, Int> {
        val f = min(1.0, maxSide / max(width, height).toDouble())
        return (width * f).roundToInt() to (height * f).roundToInt()
    }

    /** Bild für das Puzzle vorbereiten: auf höchstens `maxSide` Pixel verkleinern, deckend (ohne Alpha). */
    fun prepare(image: Bitmap, maxSide: Double = 1600.0): Bitmap? {
        if (image.width <= 0 || image.height <= 0) return null
        val (w, h) = preparedSize(image.width, image.height, maxSide)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(android.graphics.Color.WHITE)
        c.drawBitmap(image, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Schneidet alle Teile aus (Reihenfolge Zeile für Zeile). Läuft synchron, besser im Hintergrund aufrufen. */
    fun render(image: Bitmap, layout: PuzzleLayout): PuzzlePieces {
        val w = image.width.toDouble()
        val h = image.height.toDouble()
        val cellW = w / layout.cols
        val cellH = h / layout.rows
        val pad = PuzzleShape.padding(cellW, cellH)
        val bw = kotlin.math.ceil(cellW + 2 * pad).toInt()
        val bh = kotlin.math.ceil(cellH + 2 * pad).toInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        fill.shader = shader
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.argb((0.38 * 255).roundToInt(), 0, 0, 0)
            strokeWidth = max(1.2, cellW / 70).toFloat()
            strokeJoin = Paint.Join.ROUND
        }
        val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.argb((0.22 * 255).roundToInt(), 255, 255, 255)
            strokeWidth = max(0.8, cellW / 140).toFloat()
            strokeJoin = Paint.Join.ROUND
        }
        val m = Matrix()
        val images = ArrayList<Bitmap>(layout.count)
        for (r in 0 until layout.rows) {
            for (c in 0 until layout.cols) {
                val path = PuzzleShape.androidPath(PuzzleShape.segments(layout.sides(r, c), cellW, cellH, pad))
                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                m.setTranslate((pad - c * cellW).toFloat(), (pad - r * cellH).toFloat())
                shader.setLocalMatrix(m)
                canvas.drawPath(path, fill)
                canvas.drawPath(path, dark)
                canvas.drawPath(path, light)
                bmp.setHasMipMap(true)
                images += bmp
            }
        }
        return PuzzlePieces(images, cellW.toFloat(), cellH.toFloat(), pad.toFloat())
    }
}

/** Punkte für ein gelöstes Puzzle. */
object PuzzleScoring {
    fun parTime(pieces: Int): Double = pieces * 6.0

    fun score(pieces: Int, time: Double, mistakes: Int, hints: Int): Int {
        val base = pieces * 100
        val bonus = (max(0.0, parTime(pieces) - time) * 5).toInt()
        val penalty = mistakes * 25 + hints * 150
        return max(0, base + bonus - penalty)
    }
}
