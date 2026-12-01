package ch.rolfwalker.spielebox.solitaire

import kotlin.math.max
import kotlin.math.min

/** Rechteck in dp. */
data class CardRect(val x: Float, val y: Float, val width: Float, val height: Float) {
    val midX: Float get() = x + width / 2
    val midY: Float get() = y + height / 2
    fun offsetBy(dx: Float, dy: Float) = CardRect(x + dx, y + dy, width, height)

    /** Fläche der Überschneidung (0, wenn keine). */
    fun intersectionArea(o: CardRect): Float {
        val w = min(x + width, o.x + o.width) - max(x, o.x)
        val h = min(y + height, o.y + o.height) - max(y, o.y)
        return if (w <= 0f || h <= 0f) 0f else w * h
    }

    companion object { val Zero = CardRect(0f, 0f, 0f, 0f) }
}

/**
 * Anordnung des Tisches (alle Werte in dp), wie `SolitaireLayout` in iOS.
 * Die Kartengrösse ergibt sich aus Breite und Höhe, damit sieben Spalten und die Ablagen immer Platz haben.
 */
class SolitaireLayout(val width: Float, val height: Float, maxCard: Float = 150f) {
    val gap: Float
    val cardW: Float
    val cardH: Float
    val left: Float
    val topY: Float
    val tabY: Float

    init {
        val margin = 6f
        gap = max(4f, width * 0.012f)
        var w = (width - 2 * margin - 6 * gap) / 7
        w = min(min(w, height * 0.16f), maxCard)
        cardW = max(w, 20f)
        cardH = cardW * 1.42f
        left = (width - (7 * cardW + 6 * gap)) / 2
        topY = margin
        tabY = margin + cardH + max(10f, gap * 1.6f)
    }

    fun colX(c: Int): Float = left + c * (cardW + gap)

    fun slot(pile: SolitairePile): CardRect = when (pile) {
        SolitairePile.Stock -> CardRect(colX(0), topY, cardW, cardH)
        SolitairePile.Waste -> CardRect(colX(1), topY, cardW, cardH)
        is SolitairePile.Foundation -> CardRect(colX(3 + pile.suit), topY, cardW, cardH)
        is SolitairePile.Tableau -> CardRect(colX(pile.index), tabY, cardW, cardH)
    }

    data class Place(val rect: CardRect, val faceUp: Boolean, val z: Float, val pile: SolitairePile, val index: Int)

    fun places(g: SolitaireGame): List<Place> {
        val result = MutableList(52) { Place(CardRect.Zero, false, 0f, SolitairePile.Stock, 0) }
        g.stock.forEachIndexed { k, c -> result[c] = Place(slot(SolitairePile.Stock), false, k.toFloat(), SolitairePile.Stock, k) }
        val fan = min(3, g.waste.size)
        g.waste.forEachIndexed { k, c ->
            val shown = k - (g.waste.size - fan)          // 0…2 für die obersten Karten
            var r = slot(SolitairePile.Waste)
            if (g.drawCount == 3 && shown >= 0) r = r.offsetBy(shown * cardW * 0.26f, 0f)
            result[c] = Place(r, true, k.toFloat(), SolitairePile.Waste, k)
        }
        for (s in 0 until 4) {
            g.foundations[s].forEachIndexed { k, c ->
                result[c] = Place(slot(SolitairePile.Foundation(s)), true, k.toFloat(), SolitairePile.Foundation(s), k)
            }
        }
        val stepDown = cardH * 0.17f
        val stepUp = cardH * 0.40f
        val avail = height - tabY - cardH - 6
        for (t in 0 until 7) {
            val p = g.tableau[t]
            val d = min(g.down[t], p.size)
            val natural = d * stepDown + max(0, p.size - d - 1) * stepUp
            val k = if (natural > avail && natural > 0) max(0.35f, avail / natural) else 1f
            var y = tabY
            p.forEachIndexed { i, c ->
                result[c] = Place(CardRect(colX(t), y, cardW, cardH), i >= d, 100f + i, SolitairePile.Tableau(t), i)
                y += (if (i < d) stepDown else stepUp) * k
            }
        }
        return result
    }
}
