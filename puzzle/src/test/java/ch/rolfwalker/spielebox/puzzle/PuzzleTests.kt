package ch.rolfwalker.spielebox.puzzle

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

private val assets = File("src/main/assets/photos")

class PuzzleEngineTests {
    @Test
    fun testLayoutCloseToTarget() {
        for (target in listOf(12, 24, 48, 96, 150, 225, 400)) {
            for (aspect in listOf(1.5, 1.0, 0.75, 1.78, 2.2, 0.5)) {
                val l = PuzzleLayout.make(target, aspect, 1uL)
                assertEquals("$target @ $aspect", target.toDouble(), l.count.toDouble(), target * 0.35)
                assertEquals((l.rows - 1) * l.cols, l.hEdges.size)
                assertEquals(l.rows * (l.cols - 1), l.vEdges.size)
            }
        }
    }

    @Test
    fun testNeighbouringEdgesFitTogether() {
        val l = PuzzleLayout.make(6, 8, 99uL)
        for (r in 0 until l.rows) for (c in 0 until l.cols) {
            val s = l.sides(r, c)
            if (c < l.cols - 1) assertEquals(s.right, -l.sides(r, c + 1).left)
            if (r < l.rows - 1) assertEquals(s.bottom, -l.sides(r + 1, c).top)
            if (c == 0) assertEquals(0, s.left)
            if (r == 0) assertEquals(0, s.top)
            if (c == l.cols - 1) assertEquals(0, s.right)
            if (r == l.rows - 1) assertEquals(0, s.bottom)
        }
    }

    @Test
    fun testShapeStaysInsidePiece() {
        val cw = 200.0
        val ch = 150.0
        val pad = PuzzleShape.padding(cw, ch)
        for (sign in listOf(-1, 1)) {
            val segs = PuzzleShape.segments(PieceSides(sign, sign, sign, sign), cw, ch, pad)
            // Alle Punkte inklusive Kontrollpunkte (strenger als iOS `boundingBoxOfPath`).
            val pts = segs.flatMap {
                when (it) {
                    is PuzzleShape.Seg.Move -> listOf(it.x to it.y)
                    is PuzzleShape.Seg.Line -> listOf(it.x to it.y)
                    is PuzzleShape.Seg.Cubic -> listOf(it.c1x to it.c1y, it.c2x to it.c2y, it.x to it.y)
                }
            }
            for ((x, y) in pts) {
                assertTrue("Zapfen ragt aus dem Teil: $x, $y", x >= 0 && y >= 0 && x <= cw + 2 * pad && y <= ch + 2 * pad)
            }
        }
    }

    @Test
    fun testScoring() {
        val fast = PuzzleScoring.score(24, 60.0, 0, 0)
        val slow = PuzzleScoring.score(24, 600.0, 0, 0)
        val sloppy = PuzzleScoring.score(24, 60.0, 5, 1)
        assertTrue(fast > slow)
        assertTrue(fast > sloppy)
        assertEquals(2400, slow)
        assertEquals(2400 + 84 * 5, fast)
        assertTrue(PuzzleScoring.score(12, 9999.0, 999, 99) >= 0)
        assertTrue(PuzzleScoring.score(96, 500.0, 0, 0) > fast)
    }

    @Test
    fun testLiveMessagesRoundTrip() {
        val msgs = listOf(
            LiveMessage.Setup(PuzzleLayout.make(3, 4, ULong.MAX_VALUE - 5uL), 12, "Meer"),
            LiveMessage.Image(0, 1, "AAEC"),
            LiveMessage.Ready, LiveMessage.Go, LiveMessage.Placed(4, 2), LiveMessage.Drag(3, 0.4, 0.7), LiveMessage.Drag(null, 0.0, 0.0),
            LiveMessage.Finished(61.5, 1234), LiveMessage.Leave,
        )
        for (m in msgs) assertEquals(m, LiveMessage.decode(m.encode().toString()))
        assertNull(LiveMessage.decode("kein json"))
    }

    /** Beispiele wörtlich aus docs/ONLINE.md (gleich wie in der iOS-App). */
    @Test
    fun testMessageFormatMatchesContract() {
        val setup = """{"m":"setup","layout":{"rows":2,"cols":2,"seed":"13588389937348115630","hEdges":[1,-1],"vEdges":[1,-1]},"pieces":48,"motif":"…"}"""
        val examples = listOf(
            setup to LiveMessage.Setup(PuzzleLayout(2, 2, 13588389937348115630uL, listOf(1, -1), listOf(1, -1)), 48, "…"),
            """{"m":"image","i":0,"n":5,"data":"QUJD"}""" to LiveMessage.Image(0, 5, "QUJD"),
            """{"m":"ready"}""" to LiveMessage.Ready,
            """{"m":"go"}""" to LiveMessage.Go,
            """{"m":"placed","index":5,"count":12}""" to LiveMessage.Placed(5, 12),
            """{"m":"drag","piece":5,"x":120.5,"y":80.0}""" to LiveMessage.Drag(5, 120.5, 80.0),
            """{"m":"drag","piece":null,"x":0.0,"y":0.0}""" to LiveMessage.Drag(null, 0.0, 0.0),
            """{"m":"finished","time":83.2,"score":4650}""" to LiveMessage.Finished(83.2, 4650),
            """{"m":"leave"}""" to LiveMessage.Leave,
        )
        for ((text, message) in examples) {
            assertEquals(message, LiveMessage.decode(text))
            assertEquals(text, message.encode().toString())
        }
        // Der Hub schreibt ganze Zahlen ohne Nachkommastelle zurück; «piece» darf beim Loslassen fehlen.
        assertEquals(LiveMessage.Drag(5, 120.0, 80.0), LiveMessage.decode("""{"m":"drag","piece":5,"x":120,"y":80,"neu":1}"""))
        assertEquals(LiveMessage.Drag(null, 0.0, 0.0), LiveMessage.decode("""{"m":"drag"}"""))
        assertEquals(LiveMessage.Finished(83.0, 1), LiveMessage.decode("""{"m":"finished","time":83,"score":1}"""))
        // Der Startwert muss eine Zeichenkette sein, die Kantenlisten müssen zum Raster passen.
        assertNull(LiveMessage.decode(setup.replace("\"13588389937348115630\"", "13588389937348115630")))
        assertNull(LiveMessage.decode(setup.replace("\"hEdges\":[1,-1]", "\"hEdges\":[1]")))
        assertNull(LiveMessage.decode("""{"m":"image","i":5,"n":5,"data":""}"""))
        assertNull(LiveMessage.decode("""{"m":"chat"}"""))
    }

    /** Spielstände von Version 0.1.0 (Startwert als JSON-Zahl) bleiben lesbar; nur das Netzformat ist neu. */
    @Test
    fun testSavedLayoutFormatUnchanged() {
        val layout = PuzzleLayout(2, 2, ULong.MAX_VALUE - 5uL, listOf(1, -1), listOf(1, -1))
        val text = """{"rows":2,"cols":2,"seed":18446744073709551610,"hEdges":[1,-1],"vEdges":[1,-1]}"""
        assertEquals(layout, Store.json.decodeFromString(PuzzleLayout.serializer(), text))
        assertEquals(text, Store.json.encodeToString(PuzzleLayout.serializer(), layout))
    }

    @Test
    fun testImageChunks() {
        val jpeg = ByteArray(200_000) { (it * 31 % 251).toByte() }
        val parts = LiveMessage.images(jpeg)
        assertEquals(5, parts.size)
        assertTrue(parts.all { it.data.length <= 60_000 && it.n == 5 })
        assertEquals(listOf(0, 1, 2, 3, 4), parts.map { it.i })
        assertTrue(java.util.Base64.getDecoder().decode(parts.joinToString("") { it.data }).contentEquals(jpeg))
        // Der Gast setzt die Stücke zusammen und meldet erst dann «ready».
        val link = PeerLink(PeerLink.Role.GUEST, "puzzle")
        val sent = ArrayList<String>()
        link.testSend = { sent += it }
        var received: ByteArray? = null
        val guest = PuzzleLive(link, null, null) { setup, data ->
            received = data
            PuzzleSession(800, 533, data, setup.pieces, setup.motif, layout = setup.layout)
        }
        guest.handle(LiveMessage.Setup(PuzzleLayout.make(3, 4, 5uL), 12, "Meer"))
        for (p in parts.dropLast(1)) guest.handleText(p.encode().toString())
        assertNull(guest.session)
        assertTrue(sent.isEmpty())
        guest.handleText(parts.last().encode().toString())
        assertNotNull(guest.session)
        assertTrue(received!!.contentEquals(jpeg))
        assertEquals(listOf("""{"m":"ready"}"""), sent)
    }

    @Test
    fun testBundledPhotosAndCredits() {
        val credits = PuzzleMotif.parseCredits(File(assets, "foto-credits.json").readText())
        assertTrue(credits.size >= 20)
        val allowed = listOf("CC0", "Public domain", "CC BY 4.0", "CC BY 3.0")
        for (c in credits) {
            assertTrue("${c.id}: ${c.license}", c.license in allowed)
            assertFalse(c.author.isEmpty())
            assertTrue(c.source.startsWith("https://commons.wikimedia.org/wiki/File:"))
            assertTrue(c.category in PuzzleMotif.categories)
            val f = File(assets, c.file)
            assertTrue("${c.file} fehlt", f.exists())
            val img = ImageIO.read(f)
            assertTrue(img.width > 1000)
            assertTrue(max(img.width, img.height) <= PuzzleImages.MAX_SIDE)
        }
    }

    @Test
    fun testPreparedSizeAndSampleSize() {
        assertEquals(1600 to 1200, PuzzleRenderer.preparedSize(4000, 3000))
        assertEquals(800 to 533, PuzzleRenderer.preparedSize(800, 533))
        assertEquals(1067 to 1600, PuzzleRenderer.preparedSize(3000, 4500))
        assertEquals(2, PuzzleImages.sampleSize(4000, 3000))
        assertEquals(1, PuzzleImages.sampleSize(1600, 1067))
        assertEquals(4, PuzzleImages.sampleSize(8000, 6000))
    }

    /** Referenzwerte aus Swift (iOS-Code mit demselben Startwert). */
    @Test
    fun testLayoutMatchesSwift() {
        assertEquals(3 to 4, PuzzleLayout.make(12, 1.5, 1uL).let { it.rows to it.cols })
        assertEquals(16 to 24, PuzzleLayout.make(400, 1.5, 1uL).let { it.rows to it.cols })
        assertEquals(14 to 11, PuzzleLayout.make(150, 0.75, 1uL).let { it.rows to it.cols })
        assertEquals(11 to 20, PuzzleLayout.make(225, 1.78, 1uL).let { it.rows to it.cols })
        assertEquals(5 to 5, PuzzleLayout.make(24, 1.0, 1uL).let { it.rows to it.cols })
        val m = PuzzleLayout.make(3, 4, 5uL)
        assertEquals(listOf(1, -1, -1, 1, -1, -1, -1, 1), m.hEdges)
        assertEquals(listOf(-1, 1, -1, 1, -1, -1, -1, -1, 1), m.vEdges)
    }

    private fun ints(s: String) = s.split(",").map { it.trim().toInt() }

    /** Tagespuzzle: gleiches Motiv, gleiche Teileformen und Reihenfolge wie iOS. */
    @Test
    fun testDailyMatchesIOS() {
        val credits = PuzzleMotif.parseCredits(File(assets, "foto-credits.json").readText())
        data class Ref(val day: String, val seed: ULong, val motif: String, val rows: Int, val cols: Int, val h: String, val v: String, val tray: String)
        val refs = listOf(
            Ref("20261201", 2504635918231016726uL, "foto-03", 5, 8,
                "1,-1,-1,-1,1,-1,1,-1,-1,1,1,1,-1,1,1,-1,-1,-1,-1,1,-1,1,-1,1,1,1,-1,1,-1,1,1,1",
                "-1,-1,-1,-1,1,-1,1,1,-1,-1,-1,1,1,1,1,1,1,1,-1,-1,1,-1,-1,-1,1,1,1,1,1,-1,1,-1,1,1,-1",
                "12,1,11,7,20,18,36,2,34,35,24,4,39,30,26,32,29,0,5,22,27,19,14,38,15,16,3,28,8,37,23,9,31,33,25,13,6,17,21,10"),
            Ref("20261018", 1224695531677715762uL, "foto-17", 5, 9,
                "-1,1,-1,1,-1,1,-1,-1,-1,1,1,-1,1,-1,1,-1,-1,-1,-1,1,-1,-1,-1,-1,1,-1,1,-1,1,1,1,-1,-1,-1,-1,-1",
                "-1,1,1,-1,1,1,1,-1,-1,-1,-1,1,1,-1,-1,-1,-1,1,1,1,1,-1,-1,1,-1,-1,1,-1,-1,-1,-1,-1,1,1,1,-1,1,1,-1,1",
                "44,2,35,3,9,10,32,38,19,17,6,20,30,16,36,23,31,1,33,25,18,41,28,34,43,29,26,14,37,24,5,12,21,0,8,13,39,11,7,15,22,40,42,4,27"),
            Ref("20270101", 7143806433783215501uL, "foto-20", 5, 9,
                "1,-1,-1,-1,-1,-1,-1,-1,1,-1,-1,1,1,-1,1,-1,1,1,1,1,-1,1,1,-1,-1,-1,-1,1,-1,1,-1,1,-1,-1,1,-1",
                "1,-1,-1,-1,1,-1,-1,-1,-1,1,-1,1,1,1,1,-1,-1,1,1,-1,1,1,1,1,-1,-1,-1,1,-1,-1,-1,-1,-1,1,1,-1,-1,1,1,1",
                "8,20,30,31,42,38,41,13,29,23,1,43,18,3,16,40,19,6,17,12,10,27,44,32,25,35,0,39,36,33,7,34,11,28,24,2,4,9,37,5,22,14,21,26,15"),
        )
        for (r in refs) {
            assertEquals(r.seed, PuzzleDaily.seed(r.day))
            val c = PuzzleDaily.pick(r.day, credits)
            assertEquals(r.motif, c.id)
            val img = ImageIO.read(File(assets, c.file))
            val (w, h) = PuzzleRenderer.preparedSize(img.width, img.height)
            val s = PuzzleSession(w, h, ByteArray(0), PuzzleDaily.PIECES, c.title, seed = PuzzleDaily.seed(r.day), dailyKey = r.day)
            assertEquals(r.rows, s.layout.rows)
            assertEquals(r.cols, s.layout.cols)
            assertEquals(ints(r.h), s.layout.hEdges)
            assertEquals(ints(r.v), s.layout.vEdges)
            assertEquals(ints(r.tray), s.tray)
        }
    }
}

class PuzzleSessionTests {
    /** Wie iOS: gezeichnetes Bild 800 px breit (3:2 → 800×533), 12 Teile, Startwert 11. */
    private fun makeSession(pieces: Int = 12) = PuzzleSession(800, 533, ByteArray(0), pieces, "Berge", seed = 11uL)

    private val area = Rect(0f, 0f, 400f, 300f)

    @Test
    fun testLoosePieceStaysFullyInsideBoardFrame() {
        val s = makeSession()
        val g = s.geometry(area)
        val piece = s.tray[0]
        for (outside in listOf(Offset(-500f, -500f), Offset(5000f, 5000f), Offset(g.rect.left, g.rect.bottom))) {
            s.drop(piece, outside, g)
            val c = s.looseCenter(piece, g)!!
            val body = Rect(c.x - g.cellOnScreen.width / 2, c.y - g.cellOnScreen.height / 2,
                c.x + g.cellOnScreen.width / 2, c.y + g.cellOnScreen.height / 2)
            val frame = g.rect.inflate(0.5f)
            assertTrue("$body ausserhalb ${g.rect}",
                body.left >= frame.left && body.top >= frame.top && body.right <= frame.right && body.bottom <= frame.bottom)
        }
    }

    @Test
    fun testDropNearSlotSnapsAndFarLeavesPieceLoose() {
        val s = makeSession()
        val g = s.geometry(area)
        val piece = s.tray[0]
        val slot = g.slotCenter(piece)
        // weit weg vom Feld: bleibt frei liegen, kein Fehler
        val far = Offset(slot.x + g.cellOnScreen.width * 2, slot.y)
        assertEquals(PuzzleDropResult.LOOSE, s.drop(piece, far, g))
        assertEquals(0, s.placed.size)
        assertFalse(piece in s.tray)
        assertEquals(listOf(piece), s.looseOrder)
        assertEquals(0, s.mistakes)
        val c = s.looseCenter(piece, g)!!
        assertEquals(minOf(far.x, g.rect.right - g.cellOnScreen.width / 2), c.x, 0.5f)
        // später an den richtigen Ort schieben: rastet ein
        assertEquals(PuzzleDropResult.PLACED, s.drop(piece, Offset(slot.x + 3, slot.y - 3), g))
        assertTrue(piece in s.placed)
        assertTrue(s.looseOrder.isEmpty())
        assertTrue(s.loose.isEmpty())
    }

    @Test
    fun testDropOnFinalSlotWorksRightAway() {
        val s = makeSession()
        val g = s.geometry(area)
        // Teil, dessen Feld ganz unten liegt: der Finger befindet sich dort schon über der Ablage.
        val piece = (0 until s.count).filter { it in s.tray }.maxBy { g.slotCenter(it).y }
        val slot = g.slotCenter(piece)
        assertEquals(PuzzleDropResult.PLACED, s.drop(piece, slot, g, toTray = true))
        assertTrue(piece in s.placed)
        assertTrue(s.loose.isEmpty())
    }

    @Test
    fun testLooseStackOrderAndReturnToTray() {
        val s = makeSession()
        val g = s.geometry(area)
        val (a, b, c) = Triple(s.tray[0], s.tray[1], s.tray[2])
        val spot = g.rect.center
        for (p in listOf(a, b, c)) {
            // bewusst nicht auf das eigene Feld legen
            var pos = spot
            if (hypot(g.slotCenter(p).x - pos.x, g.slotCenter(p).y - pos.y) <= g.tolerance) pos = Offset(g.rect.left + 2, pos.y)
            s.drop(p, pos, g)
        }
        assertEquals(listOf(a, b, c), s.looseOrder)
        // a nochmals bewegen: wandert nach oben im Stapel
        s.drop(a, Offset(g.rect.left + 1, g.rect.bottom - 1), g)
        assertEquals(a, s.looseOrder.last())
        // zurück in die Ablage
        assertEquals(PuzzleDropResult.RETURNED, s.drop(b, spot, g, toTray = true))
        assertTrue(b in s.tray)
        assertFalse(b in s.looseOrder)
        s.returnAllLoose()
        assertTrue(s.looseOrder.isEmpty())
        assertEquals(s.count, s.tray.size)
    }

    @Test
    fun testHintAlsoPlacesLoosePieces() {
        val s = makeSession()
        val g = s.geometry(area)
        // alle Teile lose ablegen (Ecke), dann per Tipp lösen
        for (p in s.tray.toList()) s.drop(p, Offset(g.rect.left, g.rect.top), g)
        assertTrue(s.tray.isEmpty() || s.placed.isNotEmpty())
        while (!s.completed) s.hint()
        assertEquals(s.count, s.placed.size)
    }

    @Test
    fun testCompletionAndScore() {
        val s = makeSession()
        s.elapsed = 30.0
        while (!s.completed) s.hint()
        assertEquals(s.count, s.placed.size)
        assertEquals(s.count, s.hints)
        assertTrue(s.score >= 0)
        assertEquals(PuzzleScoring.score(s.count, 30.0, 0, s.count), s.score)
        assertTrue(s.tray.isEmpty())
    }

    @Test
    fun testSaveAndRestore() {
        val s = makeSession()
        s.hint(); s.hint(); s.elapsed = 42.0
        val g = s.geometry(area)
        val lo = s.tray[0]
        var spot = g.rect.center
        if (hypot(g.slotCenter(lo).x - spot.x, g.slotCenter(lo).y - spot.y) <= g.tolerance) spot = Offset(g.rect.left + 2, spot.y)
        s.drop(lo, spot, g)
        // über JSON wie im Store
        val text = Store.json.encodeToString(PuzzleSave.serializer(), s.makeSave())
        val save = Store.json.decodeFromString(PuzzleSave.serializer(), text)
        val restored = PuzzleSession(800, 533, ByteArray(0), s.requestedPieces, s.motifTitle, restore = save)
        assertEquals(s.placed, restored.placed)
        assertEquals(42.0, restored.elapsed, 0.0)
        assertEquals(s.layout, restored.layout)
        assertEquals(s.count - 3, restored.tray.size)
        assertEquals(listOf(lo), restored.looseOrder)
        val g2 = restored.geometry(area)
        assertEquals(spot.x, restored.looseCenter(lo, g2)!!.x, 1f)
    }

    @Test
    fun testResumeEntryText() {
        val s = makeSession()
        s.hint()
        s.elapsed = 75.0
        val e = PuzzleSaves.resumeEntry(s.makeSave())
        assertEquals("puzzle", e.kind)
        assertEquals("Puzzle · 12 Teile", e.title)
        assertEquals("1 von 12 gesetzt", e.detail)
        assertEquals(75.0, e.elapsed, 0.0)
        val d = PuzzleSession(800, 533, ByteArray(0), 48, "X", seed = 1uL, dailyKey = "20261201")
        assertEquals("Tagespuzzle · ${d.count} Teile", PuzzleSaves.resumeEntry(d.makeSave()).title)
    }
}

class PuzzleFrameTests {
    private fun check(wDp: Float, hDp: Float, density: Float, pieces: Int, live: Boolean = false) {
        val s = PuzzleSession(1600, 1067, ByteArray(0), pieces, "T", seed = 3uL)
        val w = wDp * density
        val h = hDp * density
        val f = PuzzleFrame.compute(s, w, h, density, live)
        val tag = "${wDp}x$hDp@$density $pieces"
        // Ablage, Leiste und Brett liegen ganz auf dem Bildschirm (kein Abschneiden im Querformat)
        for (r in listOf(f.trayRect, f.rowRect, f.g0.rect, f.grid.rect)) {
            assertTrue("$tag $r", r.left >= -0.5f && r.top >= -0.5f && r.right <= w + 0.5f && r.bottom <= h + 0.5f)
        }
        assertTrue(tag, f.grid.itemW > 4 && f.grid.itemH > 4)
        assertTrue(tag, f.grid.lines >= 1)
        // Teile der Ablage passen in die Ablage
        if (f.side) assertTrue(tag, f.grid.lines * f.grid.itemW <= f.grid.rect.width + 0.5f)
        else assertTrue(tag, f.grid.lines * f.grid.itemH <= f.grid.rect.height + 0.5f)
        // Brett überlappt die Ablage nicht
        assertFalse(tag, f.g0.rect.overlaps(f.trayRect))
        assertTrue(tag, f.g0.rect.width > 50 * density)
    }

    @Test
    fun testLayoutsFitOnPhonesAndTablets() {
        for (n in listOf(12, 48, 400)) {
            check(392f, 780f, 2.75f, n)       // Handy hochkant
            check(800f, 340f, 2.75f, n)       // Handy quer
            check(600f, 900f, 2f, n)          // 7"-Tablet hochkant
            check(960f, 560f, 2f, n)          // 7"-Tablet quer
            check(1024f, 1300f, 2f, n)        // 13"-Tablet hochkant
            check(1366f, 960f, 2f, n)         // 13"-Tablet quer
            check(392f, 780f, 2.75f, n, live = true)
            check(1366f, 960f, 2f, n, live = true)
        }
    }

    @Test
    fun testTrayGridHitsAndPaging() {
        val g = TrayGrid(Rect(0f, 0f, 300f, 100f), false, 2, 40f, 40f, 4f, 8f, 1f)
        assertEquals(0, g.indexAt(Offset(10f, 10f), 0f, 10))
        assertEquals(1, g.indexAt(Offset(10f, 60f), 0f, 10))
        assertEquals(2, g.indexAt(Offset(55f, 10f), 0f, 10))
        assertNull(g.indexAt(Offset(10f, 10f), 0f, 0))
        assertEquals(0f, g.maxScroll(4), 0f)
        assertTrue(g.maxScroll(40) > 0)
        assertEquals(g.maxScroll(40), g.clamp(1e6f, 40), 0f)
        assertTrue(g.pageStep() > 0)
        val r = g.visibleRange(0f, 40)
        assertTrue(0 in r && 12 in r)
    }

    @Test
    fun testZoomKeepsBoardInsideTable() {
        val s = PuzzleSession(1600, 1067, ByteArray(0), 48, "T", seed = 3uL)
        val f = PuzzleFrame.compute(s, 1080f, 2100f, 2.75f, false)
        assertEquals(f.g0.origin, f.zoomedOrigin(1f, Offset.Zero))
        val g = f.zoomed(3f, Offset(1e5f, 1e5f))
        // Brett grösser als der Ausschnitt: es deckt den Ausschnitt immer ganz ab
        assertTrue(g.rect.left <= f.view.left + 0.5f && g.rect.right >= f.view.right - 0.5f)
        assertTrue(g.rect.top <= f.view.top + 0.5f && g.rect.bottom >= f.view.bottom - 0.5f)
        val settled = f.settledPan(3f, Offset(1e5f, 1e5f))
        assertEquals(g.origin, f.zoomedOrigin(3f, settled))
        assertTrue(abs(settled.x) < 1e5f)
    }
}

class PuzzleRaceTests {
    /** Zwei Geräte, Nachrichten direkt weitergereicht (wie `LinkedGameTests` in iOS). */
    @Test
    fun testRaceOverLink() {
        val hostSession = PuzzleSession(800, 533, byteArrayOf(1, 2, 3, 4), 12, "Meer", seed = 7uL)
        val hostLink = PeerLink(PeerLink.Role.HOST, "puzzle")
        val guestLink = PeerLink(PeerLink.Role.GUEST, "puzzle")
        val host = PuzzleLive(hostLink, hostSession, null)
        var received: ByteArray? = null
        val guest = PuzzleLive(guestLink, null, null) { setup, data ->
            received = data
            PuzzleSession(800, 533, data, setup.pieces, setup.motif, layout = setup.layout)
        }
        val toGuest = ArrayList<String>()
        val toHost = ArrayList<String>()
        hostLink.testSend = { toGuest += it }
        guestLink.testSend = { toHost += it }
        fun pump() {
            while (toGuest.isNotEmpty() || toHost.isNotEmpty()) {
                if (toGuest.isNotEmpty()) guest.handleText(toGuest.removeAt(0))
                if (toHost.isNotEmpty()) host.handleText(toHost.removeAt(0))
            }
        }
        guest.connected()
        host.connected()
        assertEquals(PuzzleLive.Phase.Transferring, host.phase)
        pump()
        // Gast hat dasselbe Puzzle, beide zählen herunter
        val gs = guest.session
        assertNotNull(gs)
        assertEquals(hostSession.layout, gs!!.layout)
        assertEquals(hostSession.tray, gs.tray)
        assertEquals(listOf<Byte>(1, 2, 3, 4), received!!.toList())
        assertEquals(PuzzleLive.Phase.Countdown(3), host.phase)
        assertEquals(PuzzleLive.Phase.Countdown(3), guest.phase)
        host.skipCountdown(); guest.skipCountdown()
        assertTrue(host.canPlay && guest.canPlay)

        // Gesetzte Teile und Ziehen erscheinen beim Gegner
        host.sendPlaced(5, 1)
        guest.sendDrag(3, 0.25, 0.5, now = 10_000)
        guest.sendDrag(4, 0.3, 0.5, now = 10_010)   // gedrosselt
        pump()
        assertEquals(setOf(5), guest.opponentPlaced)
        assertEquals(PuzzleLive.OpponentDrag(3, 0.25, 0.5), host.opponentDrag)
        guest.sendDrag(null, 0.0, 0.0, now = 10_020) // Loslassen immer
        pump()
        assertNull(host.opponentDrag)

        // Gast löst zuerst
        guest.sendFinished(61.0, 1500)
        pump()
        assertTrue(host.opponentFinished)
        assertEquals(61.0, host.opponentTime!!, 0.0)
        assertEquals(1500, host.opponentScore)
        assertEquals(PuzzleLive.Phase.Ended, host.phase)
    }

    @Test
    fun testOpponentLeavesDuringPlay() {
        val hostLink = PeerLink(PeerLink.Role.HOST, "puzzle")
        val host = PuzzleLive(hostLink, PuzzleSession(800, 533, ByteArray(1), 12, "Meer", seed = 7uL), null)
        hostLink.testSend = {}
        host.connected()
        host.handle(LiveMessage.Ready)
        host.skipCountdown()
        host.handle(LiveMessage.Leave)
        assertTrue(host.phase is PuzzleLive.Phase.Failed)
        assertEquals("Mitspieler hat das Spiel verlassen.", (host.phase as PuzzleLive.Phase.Failed).message)
    }
}
