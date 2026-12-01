package ch.rolfwalker.spielebox.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import ch.rolfwalker.spielebox.core.GameKind
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * Bilder für die Widgets. Glance kann keine Compose-Symbole und keine Verläufe zeichnen,
 * darum werden Symbole (dieselben Material-Symbole wie in der App) und Verläufe als kleine Bitmaps gerendert.
 */
internal object WidgetGraphics {
    private fun density(context: Context): Float = context.resources.displayMetrics.density.coerceIn(1f, 3f)

    private fun px(context: Context, dp: Float): Int = (dp * density(context)).toInt().coerceAtLeast(1)

    /** Material-Symbol in einer Farbe zeichnen. */
    private fun drawVector(canvas: Canvas, vector: ImageVector, left: Float, top: Float, size: Float, color: Int) {
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(size / vector.viewportWidth, size / vector.viewportHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        fun draw(group: VectorGroup) {
            canvas.save()
            canvas.translate(group.pivotX + group.translationX, group.pivotY + group.translationY)
            canvas.rotate(group.rotation)
            canvas.scale(group.scaleX, group.scaleY)
            canvas.translate(-group.pivotX, -group.pivotY)
            for (node in group) {
                when (node) {
                    is VectorGroup -> draw(node)
                    is VectorPath -> {
                        val path = node.pathData.toPath().asAndroidPath()
                        path.fillType = if (node.pathFillType == PathFillType.EvenOdd) android.graphics.Path.FillType.EVEN_ODD
                        else android.graphics.Path.FillType.WINDING
                        paint.color = color
                        paint.alpha = (android.graphics.Color.alpha(color) * node.fillAlpha).toInt().coerceIn(0, 255)
                        canvas.drawPath(path, paint)
                    }
                }
            }
            canvas.restore()
        }
        draw(vector.root)
        canvas.restore()
    }

    /** Einzelnes Symbol. */
    fun icon(context: Context, vector: ImageVector, dp: Float, color: ComposeColor): Bitmap {
        val s = px(context, dp)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        drawVector(Canvas(bmp), vector, 0f, 0f, s.toFloat(), color.toArgb())
        return bmp
    }

    /** Spielmarke wie `Badge` im iOS-Widget: Verlauf color → color2, weisses Symbol. Optional grüner Punkt «angefangen». */
    fun badge(context: Context, kind: GameKind, dp: Float, dot: Boolean = false): Bitmap {
        val s = px(context, dp)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), kind.color.toArgb(), kind.color2.toArgb(), Shader.TileMode.CLAMP)
        val r = s * 0.3f
        c.drawRoundRect(RectF(0f, 0f, s.toFloat(), s.toFloat()), r, r, paint)
        val iconSize = s * 0.5f
        drawVector(c, kind.icon, (s - iconSize) / 2, (s - iconSize) / 2, iconSize, android.graphics.Color.WHITE)
        if (dot) {
            val d = s * 0.30f
            val cx = s - d / 2 - s * 0.02f
            val cy = d / 2 + s * 0.02f
            paint.shader = null
            paint.color = android.graphics.Color.WHITE
            c.drawCircle(cx, cy, d / 2, paint)
            paint.color = 0xFF34C759.toInt()
            c.drawCircle(cx, cy, d / 2 - s * 0.05f, paint)
        }
        return bmp
    }

    /** Runder Knopf mit Symbol (z. B. «play.fill» im Kreis). */
    fun circleIcon(context: Context, vector: ImageVector, dp: Float, background: ComposeColor): Bitmap {
        val s = px(context, dp)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawCircle(s / 2f, s / 2f, s / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background.toArgb() })
        val iconSize = s * 0.55f
        drawVector(c, vector, (s - iconSize) / 2, (s - iconSize) / 2, iconSize, android.graphics.Color.WHITE)
        return bmp
    }

    /** Diagonaler Verlauf (oben links → unten rechts) als kleine Bitmap zum Strecken. */
    fun gradient(colors: List<ComposeColor>): Bitmap {
        val s = 96
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), colors.map { it.toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP)
        }
        Canvas(bmp).drawRect(0f, 0f, s.toFloat(), s.toFloat(), paint)
        return bmp
    }
}
