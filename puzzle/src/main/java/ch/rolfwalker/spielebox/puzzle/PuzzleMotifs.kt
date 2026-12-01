package ch.rolfwalker.spielebox.puzzle

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.nextDoubleClosed
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Bildnachweis eines Fotos (Wikimedia Commons). */
@Serializable
data class PhotoCredit(
    val id: String,
    val file: String,
    val title: String,
    val category: String,
    val author: String,
    val license: String,
    val commonsTitle: String,
    val source: String,
)

/** Motive für das Puzzle: echte Fotos (frei lizenziert) und gezeichnete Bilder, alles offline. */
data class PuzzleMotif(val id: String, val title: String, val category: String, val credit: PhotoCredit?) {
    val isPhoto: Boolean get() = credit != null

    /** Kleine Vorschau (für die Auswahl), ohne das ganze Bild zu laden. */
    fun thumbnail(context: Context, maxPixel: Int = 420): Bitmap? {
        val credit = credit ?: return image(context, width = maxPixel)
        return runCatching {
            val path = "photos/${credit.file}"
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPixel) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val f = maxPixel.toDouble() / max(bmp.width, bmp.height)
            if (f >= 1) bmp else Bitmap.createScaledBitmap(bmp, (bmp.width * f).roundToInt(), (bmp.height * f).roundToInt(), true)
        }.getOrNull()
    }

    /** Foto aus dem Paket (höchstens 1600 px, wie die mitgelieferten Fotos), sonst gezeichnetes Bild im Format 3:2. */
    fun image(context: Context, width: Int = 1600): Bitmap {
        val c = credit
        if (c != null) {
            val bmp = runCatching { PuzzleImages.decodeAsset(context, "photos/${c.file}") }.getOrNull()
            if (bmp != null) return bmp
        }
        return drawnImage(width)
    }

    /** Gezeichnetes Bild im Format 3:2. */
    fun drawnImage(width: Int): Bitmap {
        val w = width.toFloat()
        val h = (width * 2.0 / 3.0).roundToInt().toFloat()
        val bmp = Bitmap.createBitmap(width, h.toInt(), Bitmap.Config.ARGB_8888)
        val g = Canvas(bmp)
        val rng = SeededRandom(SeededRandom.seed("motif-$id"))
        when (id) {
            "sonnenuntergang" -> Draw.sunset(g, w, h, rng)
            "berge" -> Draw.mountains(g, w, h, rng)
            "kreise" -> Draw.circles(g, w, h, rng)
            "wald" -> Draw.forest(g, w, h, rng)
            "mosaik" -> Draw.mosaic(g, w, h, rng)
            else -> Draw.sea(g, w, h, rng)
        }
        return bmp
    }

    companion object {
        val categories = listOf("Strand & Meer", "Berge", "Natur", "Reisen", "Illustrationen")

        private val json = Json { ignoreUnknownKeys = true }

        fun parseCredits(text: String): List<PhotoCredit> =
            runCatching { json.decodeFromString(ListSerializer(PhotoCredit.serializer()), text) }.getOrDefault(emptyList())

        @Volatile private var cachedPhotos: List<PuzzleMotif>? = null

        /** Fotos aus dem App-Paket (Bildnachweise in `foto-credits.json`). */
        fun photos(context: Context? = if (Prefs.ready) Prefs.appContext else null): List<PuzzleMotif> {
            cachedPhotos?.let { return it }
            val ctx = context ?: return emptyList()
            val list = runCatching {
                ctx.assets.open("photos/foto-credits.json").use { it.readBytes().decodeToString() }
            }.map { parseCredits(it) }.getOrDefault(emptyList())
                .map { PuzzleMotif(it.id, it.title, it.category, it) }
            cachedPhotos = list
            return list
        }

        /** Zur Laufzeit gezeichnete Bilder. */
        val drawn = listOf(
            PuzzleMotif("sonnenuntergang", "Sonnenuntergang", "Illustrationen", null),
            PuzzleMotif("berge", "Berge", "Illustrationen", null),
            PuzzleMotif("kreise", "Bunte Kreise", "Illustrationen", null),
            PuzzleMotif("wald", "Wald", "Illustrationen", null),
            PuzzleMotif("mosaik", "Mosaik", "Illustrationen", null),
            PuzzleMotif("meer", "Meer", "Illustrationen", null),
        )

        fun all(context: Context? = if (Prefs.ready) Prefs.appContext else null): List<PuzzleMotif> = photos(context) + drawn

        fun motif(id: String, context: Context? = if (Prefs.ready) Prefs.appContext else null): PuzzleMotif? =
            all(context).firstOrNull { it.id == id }
    }
}

/** Zeichnen der Illustrationen, 1:1 wie in iOS (gleicher Zufall, gleiche Reihenfolge). */
private object Draw {
    private fun rgb(r: Double, g: Double, b: Double, a: Double = 1.0): Int =
        android.graphics.Color.argb((a * 255).roundToInt(), (r * 255).roundToInt(), (g * 255).roundToInt(), (b * 255).roundToInt())

    private fun hsb(h: Double, s: Double, b: Double, a: Double = 1.0): Int =
        android.graphics.Color.HSVToColor((a * 255).roundToInt(), floatArrayOf((h * 360).toFloat().coerceIn(0f, 359.999f), s.toFloat(), b.toFloat()))

    private fun RandomSource.cg(from: Double, to: Double): Float = nextDoubleClosed(from, to).toFloat()

    private fun gradient(g: Canvas, rect: RectF, colors: IntArray) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(rect.centerX(), rect.top, rect.centerX(), rect.bottom, colors, null, Shader.TileMode.CLAMP)
        g.drawRect(rect, p)
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }

    private fun ridge(g: Canvas, w: Float, h: Float, baseY: Float, amp: Float, color: Int, rng: RandomSource, steps: Int = 14) {
        val path = Path()
        path.moveTo(0f, h)
        for (i in 0..steps) {
            val x = w * i / steps
            val y = baseY - rng.cg(0.0, amp.toDouble())
            path.lineTo(x, y)
        }
        path.lineTo(w, h)
        path.close()
        g.drawPath(path, fill(color))
    }

    fun sunset(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        gradient(g, RectF(0f, 0f, w, h), intArrayOf(
            rgb(0.18, 0.14, 0.40), rgb(0.78, 0.24, 0.45), rgb(0.98, 0.58, 0.25), rgb(1.0, 0.84, 0.45),
        ))
        g.drawOval(RectF(w * 0.58f, h * 0.42f, w * 0.58f + w * 0.14f, h * 0.42f + w * 0.14f), fill(rgb(1.0, 0.93, 0.70)))
        ridge(g, w, h, h * 0.72f, h * 0.16f, rgb(0.42, 0.16, 0.38), rng)
        ridge(g, w, h, h * 0.82f, h * 0.12f, rgb(0.24, 0.10, 0.30), rng)
        ridge(g, w, h, h * 0.94f, h * 0.08f, rgb(0.10, 0.05, 0.16), rng)
    }

    fun mountains(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        gradient(g, RectF(0f, 0f, w, h), intArrayOf(rgb(0.07, 0.12, 0.30), rgb(0.35, 0.52, 0.80), rgb(0.85, 0.90, 0.97)))
        g.drawOval(RectF(w * 0.14f, h * 0.12f, w * 0.14f + w * 0.07f, h * 0.12f + w * 0.07f), fill(rgb(1.0, 1.0, 1.0, 0.95)))
        val tones = listOf(rgb(0.62, 0.72, 0.88), rgb(0.42, 0.56, 0.78), rgb(0.25, 0.38, 0.62), rgb(0.13, 0.22, 0.42))
        for ((i, t) in tones.withIndex()) {
            ridge(g, w, h, h * (0.55f + 0.12f * i), h * 0.25f, t, rng, steps = 9 + i * 3)
        }
    }

    fun circles(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        g.drawRect(0f, 0f, w, h, fill(rgb(0.08, 0.09, 0.14)))
        repeat(170) {
            val r = rng.cg(w * 0.02, w * 0.09)
            val x = rng.cg(0.0, w.toDouble())
            val y = rng.cg(0.0, h.toDouble())
            val hue = rng.nextDoubleClosed(0.0, 1.0)
            g.drawOval(RectF(x - r, y - r, x + r, y + r), fill(hsb(hue, 0.7, 0.95, 0.82)))
        }
    }

    fun forest(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        gradient(g, RectF(0f, 0f, w, h), intArrayOf(rgb(0.74, 0.88, 0.84), rgb(0.93, 0.96, 0.86)))
        for (layer in 0 until 5) {
            val base = h * (0.50f + 0.11f * layer)
            val tone = 0.55 - 0.09 * layer
            repeat(16 + layer * 7) {
                val x = rng.cg(-20.0, w + 20.0)
                val th = rng.cg(h * 0.16, h * 0.34) * (0.8f + 0.1f * layer)
                val tw = th * 0.45f
                val p = Path()
                p.moveTo(x, base - th)
                p.lineTo(x - tw / 2, base)
                p.lineTo(x + tw / 2, base)
                p.close()
                g.drawPath(p, fill(rgb(0.10 + 0.05 * layer, tone, 0.30 + 0.02 * layer)))
            }
        }
    }

    fun mosaic(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        val n = 16
        val rowsN = n * 2 / 3
        val cw = w / n
        val ch = h / rowsN
        for (r in 0 until rowsN) {
            for (c in 0 until n) {
                val hue = (c.toDouble() / n * 0.6 + r.toDouble() / n * 0.2 + rng.nextDoubleClosed(-0.06, 0.06)) % 1.0
                val sat = rng.nextDoubleClosed(0.45, 0.9)
                val bri = rng.nextDoubleClosed(0.65, 1.0)
                g.drawRect(c * cw, r * ch, c * cw + cw + 1, r * ch + ch + 1, fill(hsb(abs(hue), sat, bri)))
            }
        }
    }

    fun sea(g: Canvas, w: Float, h: Float, rng: RandomSource) {
        gradient(g, RectF(0f, 0f, w, h * 0.42f), intArrayOf(rgb(0.55, 0.80, 0.95), rgb(0.90, 0.96, 1.0)))
        gradient(g, RectF(0f, h * 0.42f, w, h), intArrayOf(rgb(0.10, 0.55, 0.70), rgb(0.02, 0.20, 0.40)))
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        repeat(60) {
            val y = rng.cg(h * 0.44, h.toDouble())
            val x = rng.cg(0.0, w.toDouble())
            val ww = rng.cg(w * 0.04, w * 0.16)
            stroke.color = rgb(1.0, 1.0, 1.0, rng.nextDoubleClosed(0.15, 0.45))
            stroke.strokeWidth = rng.cg(2.0, 6.0)
            val p = Path()
            p.moveTo(x, y)
            p.quadTo(x + ww / 2, y - 14, x + ww, y)
            g.drawPath(p, stroke)
        }
        // Segelboot
        val bx = w * 0.62f
        val by = h * 0.50f
        val sail = Path()
        sail.moveTo(bx, by - h * 0.22f); sail.lineTo(bx + w * 0.07f, by - h * 0.02f); sail.lineTo(bx, by - h * 0.02f); sail.close()
        g.drawPath(sail, fill(android.graphics.Color.WHITE))
        g.drawRect(bx - w * 0.06f, by - h * 0.015f, bx - w * 0.06f + w * 0.14f, by - h * 0.015f + h * 0.03f, fill(rgb(0.85, 0.25, 0.25)))
    }
}
