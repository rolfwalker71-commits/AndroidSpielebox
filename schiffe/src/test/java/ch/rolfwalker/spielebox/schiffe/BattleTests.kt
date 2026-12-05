package ch.rolfwalker.spielebox.schiffe

import ch.rolfwalker.spielebox.core.PeerLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BattleTests {
    @Test
    fun randomFleetsValid() {
        repeat(100) {
            val ships = BattleSide.random()
            val side = BattleSide(ships)
            assertEquals(5, ships.size)
            assertEquals(17, ships.flatMap { it.cells }.toSet().size)
            for (s in ships) assertTrue(side.canPlace(s))
        }
    }

    @Test
    fun placementRules() {
        val side = BattleSide(listOf(PlacedShip(0, 0, true)))                      // Zeile 0, Spalten 0…4
        assertFalse(side.canPlace(PlacedShip(1, 10, true)))      // direkt darunter: berührt
        assertTrue(side.canPlace(PlacedShip(1, 20, true)))       // eine Zeile Abstand
        assertFalse(side.canPlace(PlacedShip(1, 97, true)))      // über den Rand
        assertFalse(side.canPlace(PlacedShip(1, 70, false)))     // senkrecht über den unteren Rand
    }

    @Test
    fun shotsAndSinking() {
        val side = BattleSide(listOf(PlacedShip(4, 0, true)))                      // Patrouillenboot: Felder 0, 1
        assertEquals(ShotOutcome.Miss, side.receive(55))
        assertNull(side.receive(55))
        assertEquals(ShotOutcome.Hit, side.receive(0))
        assertEquals(ShotOutcome.Sunk(4, listOf(0, 1)), side.receive(1))
    }

    @Test
    fun aiSinksFleetQuickly() {
        for (level in listOf(BattleLevel.SCHWER, BattleLevel.MITTEL, BattleLevel.LEICHT)) {
            var total = 0
            val games = 20
            repeat(games) {
                val side = BattleSide(BattleSide.random())
                val ai = BattleAI(level)
                var shots = 0
                while (!side.allSunk && shots < 100) {
                    val c = ai.nextShot()
                    val o = side.receive(c) ?: run { fail("doppelter Schuss"); return }
                    ai.record(c, o)
                    shots += 1
                }
                assertTrue(side.allSunk)
                total += shots
            }
            println("Schiffe ${level.raw}: Ø ${total / games} Schüsse")
            if (level == BattleLevel.SCHWER) assertTrue(total / games < 62)
        }
    }

    @Test
    fun placingByTapAndPickingUp() = runBlocking {
        val m = BattleModel(BattleModel.Mode.Ai(BattleLevel.LEICHT), this, extraTurn = true, sound = {})
        assertEquals(0, m.selectedType)
        assertTrue(m.place(8))                         // Schlachtschiff rutscht nach links: Felder 5…9
        assertEquals(PlacedShip(0, 5, true), m.side.ships.single())
        assertEquals(1, m.selectedType)
        assertFalse(m.place(15))                       // Kreuzer berührt das Schlachtschiff
        assertEquals(1, m.selectedType)
        m.selectedType = null
        assertTrue(m.place(7))                         // Schiff wieder aufnehmen
        assertTrue(m.side.ships.isEmpty())
        assertEquals(0, m.selectedType)
        coroutineContext.cancelChildren()
    }

    @Test
    fun messagesRoundTrip() {
        val msgs = listOf<BattleMessage>(
            BattleMessage.Ready(false), BattleMessage.Shot(42),
            BattleMessage.Result(3, ShotOutcome.Sunk(2, listOf(3, 4, 5)), lost = true),
            BattleMessage.Result(7, ShotOutcome.Miss, lost = false),
            BattleMessage.FleetShips(BattleSide.random()), BattleMessage.Rematch, BattleMessage.Leave,
        )
        for (m in msgs) assertEquals(m, BattleMessage.decode(m.encode().toString()))
    }

    /** Beispiele wörtlich aus docs/ONLINE.md (gleich wie in der iOS-App). */
    @Test
    fun messageFormatMatchesContract() {
        val examples = listOf(
            """{"m":"ready","extraTurn":true}""" to BattleMessage.Ready(true),
            """{"m":"shot","cell":42}""" to BattleMessage.Shot(42),
            """{"m":"result","cell":42,"outcome":"miss","lost":false}""" to BattleMessage.Result(42, ShotOutcome.Miss, false),
            """{"m":"result","cell":42,"outcome":"hit","lost":false}""" to BattleMessage.Result(42, ShotOutcome.Hit, false),
            """{"m":"result","cell":42,"outcome":"sunk","lost":false,"type":2,"cells":[40,41,42]}""" to
                BattleMessage.Result(42, ShotOutcome.Sunk(2, listOf(40, 41, 42)), false),
            """{"m":"fleet","ships":[{"type":0,"cell":0,"horizontal":true}]}""" to BattleMessage.FleetShips(listOf(PlacedShip(0, 0, true))),
            """{"m":"rematch"}""" to BattleMessage.Rematch,
            """{"m":"leave"}""" to BattleMessage.Leave,
        )
        for ((text, message) in examples) {
            assertEquals(message, BattleMessage.decode(text))
            assertEquals(text, message.encode().toString())
        }
        // Unbekannte Felder werden ignoriert, unbekannte und ungültige Nachrichten verworfen.
        assertEquals(BattleMessage.Shot(1), BattleMessage.decode("""{"neu":[1],"cell":1,"m":"shot"}"""))
        for (bad in listOf("""{"m":"chat"}""", """{"msg":"shot","cell":1}""", """{"m":"shot","cell":100}""", """{"m":"shot"}""", "[1]", "x")) {
            assertNull(bad, BattleMessage.decode(bad))
        }
    }
}

class BattleLinkedTests {
    private fun pair(): Pair<PeerLink, PeerLink> {
        val h = PeerLink(PeerLink.Role.HOST, "t")
        val g = PeerLink(PeerLink.Role.GUEST, "t")
        h.testSend = { d -> g.onData?.invoke(d) }
        g.testSend = { d -> h.onData?.invoke(d) }
        return h to g
    }

    private fun model(link: PeerLink, scope: CoroutineScope, extraTurn: Boolean = true) =
        BattleModel(BattleModel.Mode.Link(link), scope, extraTurn = extraTurn, sound = {})

    @Test
    fun battleshipOverLinkPlaysToTheEnd() = runBlocking {
        val (hl, gl) = pair()
        val h = model(hl, this)
        val g = model(gl, this)
        h.randomFleet(); g.randomFleet()
        h.ready()
        assertEquals(BattleModel.Phase.Waiting, h.phase)
        g.ready()
        assertEquals(BattleModel.Phase.MyTurn, h.phase)
        assertEquals(BattleModel.Phase.TheirTurn, g.phase)
        var steps = 0
        while (steps < 300) {
            steps += 1
            if (h.phase is BattleModel.Phase.Over) break
            val shooter = if (h.phase == BattleModel.Phase.MyTurn) h else g
            assertEquals(BattleModel.Phase.MyTurn, shooter.phase)
            val cell = (0 until 100).firstOrNull { shooter.shots[it] == 0 } ?: run { fail("kein Feld mehr"); return@runBlocking }
            shooter.fire(cell)
        }
        val hp = h.phase as? BattleModel.Phase.Over ?: run { fail("Spiel nicht beendet"); return@runBlocking }
        val gp = g.phase as? BattleModel.Phase.Over ?: run { fail("Spiel nicht beendet"); return@runBlocking }
        assertNotEquals(hp.won, gp.won)
        assertEquals(1, h.wins[0] + g.wins[0])
        // Der Verlierer hat seine Flotte offengelegt
        val (winner, loser) = if (hp.won) h to g else g to h
        assertEquals(5, winner.revealed.size)
        assertTrue(loser.side.allSunk)
        assertEquals(5, winner.sunkEnemy.size)
        // Nochmal
        h.rematch()
        g.rematch()
        assertEquals(BattleModel.Phase.Placing, h.phase)
        assertEquals(BattleModel.Phase.Placing, g.phase)
        assertTrue(h.side.ships.isEmpty())
        coroutineContext.cancelChildren()
    }

    @Test
    fun battleshipRuleWithoutExtraTurn() = runBlocking {
        val (hl, gl) = pair()
        val h = model(hl, this, extraTurn = false)
        val g = model(gl, this, extraTurn = true)
        h.randomFleet(); g.randomFleet()
        h.ready(); g.ready()
        assertFalse("der Gast übernimmt die Regel des Gastgebers", g.extraTurn)
        // Treffer finden: Der Zug wechselt trotzdem
        val hitCell = g.side.ships[0].cells[0]
        h.fire(hitCell)
        assertEquals(2, h.shots[hitCell])
        assertEquals(BattleModel.Phase.TheirTurn, h.phase)
        assertEquals(BattleModel.Phase.MyTurn, g.phase)
        coroutineContext.cancelChildren()
    }

    @Test
    fun battleshipAIGameCompletes() = runBlocking {
        val m = BattleModel(BattleModel.Mode.Ai(BattleLevel.SCHWER), this, sound = {})
        m.aiDelay = 0
        m.shotDelay = 0
        m.randomFleet()
        m.ready()
        var guardCount = 0
        while (guardCount < 3000) {
            guardCount += 1
            if (m.phase is BattleModel.Phase.Over) break
            if (m.phase == BattleModel.Phase.MyTurn) (0 until 100).firstOrNull { m.shots[it] == 0 }?.let { m.fire(it) }
            delay(1)
        }
        assertTrue("Spiel gegen das Gerät endet nicht", m.phase is BattleModel.Phase.Over)
        coroutineContext.cancelChildren()
    }
}
