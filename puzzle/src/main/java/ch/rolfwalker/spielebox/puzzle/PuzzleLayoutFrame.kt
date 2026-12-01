package ch.rolfwalker.spielebox.puzzle

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Raster der Ablage. Waagrecht (unten): Spalten mit `lines` Zeilen, seitwärts gescrollt.
 * Senkrecht (seitlich im Querformat): Zeilen mit `lines` Spalten, auf und ab gescrollt.
 */
internal class TrayGrid(
    val rect: Rect,
    val vertical: Boolean,
    val lines: Int,
    val itemW: Float,
    val itemH: Float,
    val gap: Float,
    val padding: Float,
    /** Bildschirmpixel pro Bildpixel der Teile in der Ablage. */
    val scale: Float,
) {
    private val main: Float get() = if (vertical) itemH else itemW
    private val viewport: Float get() = if (vertical) rect.height else rect.width

    fun contentLength(n: Int): Float {
        if (n == 0) return 0f
        val groups = ceil(n / lines.toFloat())
        return padding * 2 + groups * (main + gap) - gap
    }

    fun maxScroll(n: Int): Float = max(0f, contentLength(n) - viewport)

    fun clamp(scroll: Float, n: Int): Float = scroll.coerceIn(0f, maxScroll(n))

    /** Linke obere Ecke des k-ten Eintrags. */
    fun itemTopLeft(k: Int, scroll: Float): Offset {
        val group = k / lines
        val pos = k % lines
        return if (!vertical) {
            val cross = lines * itemH + (lines - 1) * gap
            Offset(rect.left + padding + group * (itemW + gap) - scroll, rect.top + (rect.height - cross) / 2 + pos * (itemH + gap))
        } else {
            val cross = lines * itemW + (lines - 1) * gap
            Offset(rect.left + (rect.width - cross) / 2 + pos * (itemW + gap), rect.top + padding + group * (itemH + gap) - scroll)
        }
    }

    /** Sichtbare Einträge (Bereich der Indizes). */
    fun visibleRange(scroll: Float, n: Int): IntRange {
        if (n == 0) return IntRange.EMPTY
        val first = floor((scroll - padding) / (main + gap)).toInt().coerceAtLeast(0)
        val last = floor((scroll + viewport - padding) / (main + gap)).toInt()
        return (first * lines)..min(n - 1, (last + 1) * lines - 1)
    }

    fun indexAt(p: Offset, scroll: Float, n: Int): Int? {
        if (!rect.contains(p)) return null
        for (k in visibleRange(scroll, n)) {
            val tl = itemTopLeft(k, scroll)
            if (p.x >= tl.x && p.x <= tl.x + itemW && p.y >= tl.y && p.y <= tl.y + itemH) return k
        }
        return null
    }

    /** Eine Seite weiter (Blätterknöpfe): eine Spalte bzw. Zeile bleibt zur Orientierung stehen. */
    fun pageStep(): Float {
        val groups = max(1, floor((viewport - padding) / (main + gap)).toInt())
        return max(1, groups - 1) * (main + gap)
    }
}

/**
 * Aufteilung des Bildschirms: Brett, Leiste, Ablage, Gegneransicht. Alle Werte in Pixeln
 * im Koordinatensystem des Spielbereichs (unter der Kopfzeile).
 */
internal class PuzzleFrame(
    val width: Float,
    val height: Float,
    /** Ablage seitlich (Querformat) statt unten. */
    val side: Boolean,
    val density: Float,
    val topInset: Float,
    val g0: PuzzleBoardGeometry,
    /** Ausschnitt des Tisches: das Brett bei Zoom 1. */
    val view: Rect,
    val clip: Rect,
    val rowRect: Rect,
    val trayRect: Rect,
    val trayHeader: Rect,
    val grid: TrayGrid,
    val opponentRect: Rect?,
) {
    fun dp(v: Float) = v * density

    /** Brett im aktuellen Zoom: Mittelpunkt der Tischfläche bleibt fest, das Brett lässt sich innerhalb des Tisches verschieben. */
    fun zoomedOrigin(zoom: Float, pan: Offset): Offset {
        val area = view
        val c = area.center
        val w = g0.size.width * zoom
        val h = g0.size.height * zoom
        val rawX = c.x + (g0.origin.x - c.x) * zoom + pan.x
        val rawY = c.y + (g0.origin.y - c.y) * zoom + pan.y
        val x = if (w > area.width) min(area.left, max(area.right - w, rawX)) else min(max(area.left, rawX), area.right - w)
        val y = if (h > area.height) min(area.top, max(area.bottom - h, rawY)) else min(max(area.top, rawY), area.bottom - h)
        return Offset(x, y)
    }

    fun zoomed(zoom: Float, pan: Offset): PuzzleBoardGeometry =
        g0.copy(scale = g0.scale * zoom, origin = zoomedOrigin(zoom, pan))

    /** Verschiebung so begrenzen, dass sie zur tatsächlichen Lage passt (nach dem Loslassen). */
    fun settledPan(zoom: Float, pan: Offset): Offset {
        if (zoom <= 1f) return Offset.Zero
        val c = view.center
        val o = zoomedOrigin(zoom, pan)
        return Offset(o.x - (c.x + (g0.origin.x - c.x) * zoom), o.y - (c.y + (g0.origin.y - c.y) * zoom))
    }

    /** Liegt das Teil selbst über der Ablage? */
    fun isOverTray(center: Offset): Boolean = if (side) center.x > trayRect.left else center.y > trayRect.top

    /** Bereiche mit Knöpfen, die das Ziehen nicht auslösen. */
    fun isControl(p: Offset): Boolean =
        rowRect.contains(p) || trayHeader.contains(p) || (opponentRect?.contains(p) ?: false)

    companion object {
        fun compute(
            session: PuzzleSession, width: Float, height: Float, density: Float, live: Boolean,
        ): PuzzleFrame {
            fun dp(v: Float) = v * density
            val topInset = if (live) dp(126f) else 0f
            val side = width > height * 1.05f && width >= dp(560f)
            val pieceW = session.cell.width + 2 * session.pad
            val pieceH = session.cell.height + 2 * session.pad
            val gap = dp(4f)
            val opponent = if (live) Rect(dp(12f), dp(6f), width - dp(12f), topInset - dp(2f)) else null
            if (!side) {
                // Unter dem Brett bleibt Platz für Leiste (40), Abstände und mindestens die kleinste Ablage,
                // sonst ragt sie im Querformat über den Bildschirmrand und lässt sich nicht scrollen.
                val trayMin = dp(104f + 36f)
                val reserved = dp(8f + 40f + 6f) + trayMin + dp(6f)
                val area = Rect(dp(12f), topInset + dp(6f), width - dp(12f), topInset + dp(6f) + max(dp(120f), height - reserved - topInset - dp(6f)))
                val g0 = session.geometry(area, dp(14f))
                val view = g0.rect
                val rowTop = view.bottom + dp(8f)
                val trayTop = rowTop + dp(40f + 6f)
                val trayH = min(dp(360f), max(trayMin, height - trayTop - dp(6f)))
                val pieceH0 = pieceH * g0.scale
                val clipTop = max(topInset, view.top - pieceH0 * 0.5f)
                val clip = Rect(0f, clipTop, width, max(clipTop + 1f, rowTop - dp(2f)))
                val rowRect = Rect(0f, rowTop, width, rowTop + dp(40f))
                val trayRect = Rect(dp(12f), trayTop, width - dp(12f), trayTop + trayH)
                val header = Rect(trayRect.left, trayRect.top, trayRect.right, trayRect.top + dp(40f))
                val gridRect = Rect(trayRect.left, header.bottom, trayRect.right, trayRect.bottom)
                val gridH = gridRect.height
                val basePieceH = pieceH * g0.scale
                val rows = if (gridH >= 3 * basePieceH * 0.8f + dp(24f)) 3 else if (gridH >= 2 * basePieceH * 0.8f + dp(20f)) 2 else 1
                val itemH = (gridH - dp(16f) - gap * (rows - 1)) / rows
                val ts = min(g0.scale, itemH / pieceH)
                val grid = TrayGrid(gridRect, false, rows, pieceW * ts, pieceH * ts, gap, dp(8f), ts)
                return PuzzleFrame(width, height, false, density, topInset, g0, view, clip, rowRect, trayRect, header, grid, opponent)
            } else {
                val sideW = min(max(width * 0.32f, dp(300f)), min(dp(400f), width - dp(220f)))
                val sideLeft = width - dp(12f) - sideW
                val area = Rect(dp(12f), topInset + dp(6f), sideLeft - dp(12f), height - dp(6f))
                val gTop = session.geometry(area, dp(14f))
                // Brett senkrecht mittig
                val g0 = gTop.copy(origin = Offset(gTop.origin.x, area.top + (area.height - gTop.size.height) / 2))
                val view = g0.rect
                val clip = Rect(0f, topInset, sideLeft - dp(4f), height)
                val rowRect = Rect(sideLeft, topInset + dp(6f), width - dp(12f), topInset + dp(46f))
                val trayRect = Rect(sideLeft, rowRect.bottom + dp(6f), width - dp(12f), height - dp(6f))
                val header = Rect(trayRect.left, trayRect.top, trayRect.right, trayRect.top + dp(40f))
                val gridRect = Rect(trayRect.left, header.bottom, trayRect.right, trayRect.bottom)
                val avail = gridRect.width - dp(16f)
                val baseW = pieceW * g0.scale
                val cols = max(2, floor((avail + gap) / (baseW * 0.8f + gap)).toInt())
                val itemW = (avail - gap * (cols - 1)) / cols
                val ts = min(g0.scale, itemW / pieceW)
                val grid = TrayGrid(gridRect, true, cols, pieceW * ts, pieceH * ts, gap, dp(8f), ts)
                return PuzzleFrame(width, height, true, density, topInset, g0, view, clip, rowRect, trayRect, header, grid, opponent)
            }
        }
    }
}
