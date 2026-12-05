package ch.rolfwalker.spielebox.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject
private fun move(n: Int) = wireMessage("move") { put("col", n) }
private fun col(m: JsonObject?) = m?.int("col")

/** Umschlag: Verlust, Doppelte, erneutes Senden. */
class HubReliabilityTest {
    @Test
    fun envelopeFormat() {
        val r = HubReliability()
        assertEquals("""{"s":1,"g":{"m":"move","col":3}}""", r.wrap(move(3)).toString())
        assertEquals("""{"s":2,"g":{"m":"move","col":4}}""", r.wrap(move(4)).toString())
        assertEquals("""{"u":{"m":"drag"}}""", HubReliability.unreliable(wireMessage("drag")).toString())
        val got = HubReliability().receive(json("""{"s":1,"g":{"m":"leave"}}"""))
        assertEquals("""{"a":1}""", got.reply.toString())
        assertEquals("leave", got.deliver!!.str("m"))
    }

    @Test
    fun lossAndDuplicates() {
        val sender = HubReliability()
        val receiver = HubReliability()
        val e = (1..4).map { sender.wrap(move(it)) }
        assertEquals(1, col(receiver.receive(e[0]).deliver))
        // 2 geht verloren: 3 ist eine Lücke und wird verworfen, quittiert wird weiter 1.
        val gap = receiver.receive(e[2])
        assertNull(gap.deliver)
        assertEquals("""{"a":1}""", gap.reply.toString())
        // Doppelte
        val dup = receiver.receive(e[0])
        assertNull(dup.deliver)
        assertEquals("""{"a":1}""", dup.reply.toString())
        sender.receive(dup.reply!!)
        assertEquals(3, sender.unackedCount)
        // alles Unquittierte erneut, in der Reihenfolge
        val delivered = sender.unacked().mapNotNull { env ->
            val r = receiver.receive(env)
            sender.receive(r.reply!!)
            col(r.deliver)
        }
        assertEquals(listOf(2, 3, 4), delivered)
        assertEquals(0, sender.unackedCount)
        assertEquals(4L, receiver.received)
    }

    @Test
    fun gapBeforeFirstMessageIsAckedWithZero() {
        val r = HubReliability().receive(json("""{"s":2,"g":{"m":"go"}}"""))
        assertNull(r.deliver)
        assertEquals("""{"a":0}""", r.reply.toString())
    }

    @Test
    fun unreliableHasNoAck() {
        val r = HubReliability().receive(json("""{"u":{"m":"drag","piece":1,"x":1,"y":2}}"""))
        assertEquals("drag", r.deliver!!.str("m"))
        assertNull(r.reply)
    }
}

/** Nachbildung des Hubs: leitet weiter, speichert nichts für abwesende Teilnehmer. */
private class FakeHub {
    inner class Client(joinCode: String?, name: String) : HubListener {
        val id = if (joinCode == null) 0 else 1
        var online = false
        val sent = ArrayList<JsonObject>()
        val inbox = ArrayList<Int>()
        var room: String? = null
        var opponent: String? = null
        var peers = 0
        var away = false
        var offline = false
        var ended: String? = null
        val session = HubSession("spielebox-vier", name, joinCode, this) { m ->
            sent += m
            if (online) server(this, m)
        }
        override fun onRoom(code: String) { room = code }
        override fun onPeer(name: String) { opponent = name; peers++ }
        override fun onStatus(peerAway: Boolean, offline: Boolean) { away = peerAway; this.offline = offline }
        override fun onMessage(message: JsonObject) { inbox += message.int("col")!! }
        override fun onEnded(message: String) { ended = message }
    }

    val clients = ArrayList<Client>()
    private val queue = ArrayDeque<Pair<Client, JsonObject>>()
    /** Weiterzuleitende Spielnachrichten verwerfen (simulierter Verlust). */
    var lose: (JsonObject) -> Boolean = { false }

    private fun other(c: Client) = clients.firstOrNull { it !== c }

    private fun deliver(to: Client?, m: JsonObject) {
        if (to != null && to.online) queue.addLast(to to m)
    }

    fun pump() {
        while (queue.isNotEmpty()) {
            val (to, m) = queue.removeFirst()
            if (to.online) to.session.receive(m.toString())
        }
    }

    private fun welcome(c: Client, type: String) = buildJsonObject {
        put("t", type); put("code", "K7M4QX"); put("peer", c.id); put("token", "geheim${c.id}")
        put("peers", buildJsonArray { for (p in clients) addJsonObject { put("id", p.id); put("name", "P${p.id}"); put("connected", p.online) } })
    }

    private fun peerEvent(event: String, id: Int) = buildJsonObject { put("t", "peer"); put("event", event); put("peer", id); put("name", "P$id") }

    private fun server(c: Client, m: JsonObject) {
        when (m.str("t")) {
            "create", "join" -> {
                clients += c
                deliver(c, welcome(c, if (m.str("t") == "create") "created" else "joined"))
                deliver(other(c), peerEvent("join", c.id))
            }
            "resume" -> {
                deliver(c, welcome(c, "resumed"))
                deliver(other(c), peerEvent("back", c.id))
            }
            "send" -> {
                val d = m.obj("d")!!
                if (!lose(d)) deliver(other(c), buildJsonObject { put("t", "msg"); put("from", c.id); put("d", d) })
            }
            "leave" -> deliver(other(c), peerEvent("left", c.id))
        }
        pump()
    }

    fun connect(c: Client) {
        c.online = true
        c.session.opened()
        pump()
    }

    fun drop(c: Client) {
        c.online = false
        c.session.socketLost()
        deliver(other(c), peerEvent("away", c.id))
        pump()
    }
}

class HubSessionTest {
    private fun started(): Triple<FakeHub, FakeHub.Client, FakeHub.Client> {
        val hub = FakeHub()
        val host = hub.Client(null, "Anna")
        hub.connect(host)
        val guest = hub.Client("k7m4qx ", "")
        hub.connect(guest)
        return Triple(hub, host, guest)
    }

    @Test
    fun handshakeMessagesAndMeta() {
        val (_, host, guest) = started()
        assertEquals(
            """{"t":"create","protocol":1,"game":"spielebox-vier","gameVersion":"1","name":"Anna","maxPeers":2}""",
            host.sent[0].toString(),
        )
        assertEquals(
            """{"t":"join","protocol":1,"game":"spielebox-vier","gameVersion":"1","name":"Mitspieler","code":"K7M4QX"}""",
            guest.sent[0].toString(),
        )
        assertEquals("""{"t":"meta","status":"lobby","locked":false}""", host.sent[1].toString())
        assertEquals("""{"t":"meta","status":"playing","locked":true}""", host.sent[2].toString())
        assertEquals("K7M4QX", host.room)
        assertEquals("P1", host.opponent)
        assertEquals("P0", guest.opponent)
        assertEquals(1, host.peers)
        assertEquals(1, guest.peers)
        host.session.publish("finished")
        assertEquals("""{"t":"meta","status":"finished","locked":true}""", host.sent.last().toString())
        guest.session.publish("finished")
        assertFalse(guest.sent.any { it.str("t") == "meta" })
    }

    @Test
    fun resendAfterPeerBackAndOwnResume() {
        val (hub, host, guest) = started()
        host.session.send(move(1))
        hub.pump()
        assertEquals(listOf(1), guest.inbox)
        assertEquals(0, host.session.reliability.unackedCount)

        // Gast weg: Der Gastgeber sendet weiter, der Hub verwirft alles.
        hub.drop(guest)
        assertTrue(host.away)
        assertTrue(guest.offline)
        host.session.send(move(2))
        host.session.send(move(3))
        // Der Gast ist nicht im Raum und puffert nur.
        val before = guest.sent.size
        guest.session.send(move(4))
        guest.session.send(wireMessage("drag"), reliable = false)
        assertEquals(before, guest.sent.size)
        hub.connect(guest)
        assertEquals("""{"t":"resume","code":"K7M4QX","token":"geheim1"}""", guest.sent[before].toString())
        assertFalse(host.away)
        assertFalse(guest.offline)
        assertEquals(listOf(1, 2, 3), guest.inbox)
        assertEquals(listOf(4), host.inbox)
        assertEquals(0, host.session.reliability.unackedCount)
        assertEquals(0, guest.session.reliability.unackedCount)
        assertEquals(1, guest.peers)
    }

    @Test
    fun lossIsRepairedOnBackAndAcksMayGetLost() {
        val (hub, host, guest) = started()
        // 1 kommt an, die Quittung geht verloren; 2 geht verloren; 3 ist beim Gast eine Lücke.
        hub.lose = { it.containsKey("a") }
        host.session.send(move(1))
        hub.lose = { it.int("s") == 2 || it.containsKey("a") }
        host.session.send(move(2))
        host.session.send(move(3))
        hub.pump()
        assertEquals(listOf(1), guest.inbox)
        assertEquals(3, host.session.reliability.unackedCount)
        hub.lose = { false }
        hub.drop(host)
        hub.connect(host)
        assertEquals(listOf(1, 2, 3), guest.inbox)
        assertEquals(0, host.session.reliability.unackedCount)
    }

    @Test
    fun guestJoinsWhileHostIsAway() {
        val hub = FakeHub()
        val host = hub.Client(null, "Anna")
        hub.connect(host)
        hub.drop(host)
        val guest = hub.Client("K7M4QX", "Ben")
        hub.connect(guest)
        assertTrue(guest.away)
        hub.connect(host)
        assertEquals("P1", host.opponent)
        assertFalse(guest.away)
        host.session.send(move(5))
        hub.pump()
        assertEquals(listOf(5), guest.inbox)
    }

    @Test
    fun leaveEndsTheGameForTheOther() {
        val (hub, host, guest) = started()
        guest.session.leave()
        hub.pump()
        assertEquals("""{"t":"leave"}""", guest.sent.last().toString())
        assertEquals("P1 hat das Spiel verlassen.", host.ended)
        assertNull(guest.ended)
    }

    @Test
    fun errorsAndClosedInGerman() {
        fun client(code: String?) = FakeHub().let { it.Client(code, "x") }
        val a = client("ABCDEF")
        a.session.receive("""{"t":"error","code":"no-room","message":"…"}""")
        assertEquals("Kein Spiel mit diesem Code gefunden.", a.ended)
        val b = client("ABCDEF")
        b.session.receive("""{"t":"error","code":"locked","message":"…"}""")
        assertEquals("Das Spiel läuft bereits.", b.ended)
        // Verbindungsfehler ohne Platz
        val c = client(null)
        assertFalse(c.session.socketLost())
        assertEquals(HubText.UNREACHABLE, c.ended)

        val (hub, host, guest) = started()
        guest.session.receive("""{"t":"error","code":"rate","message":"Zu viele Nachrichten"}""")
        assertNull("im Spiel unwichtig", guest.ended)
        guest.session.receive("""{"t":"closed","reason":"host-left"}""")
        assertEquals("P0 hat das Spiel beendet.", guest.ended)
        hub.drop(host)
        host.session.opened()
        host.session.receive("""{"t":"error","code":"bad-token","message":"…"}""")
        assertEquals("Dein Platz in diesem Spiel ist nicht mehr reserviert.", host.ended)
    }

    @Test
    fun messagesFromStrangersAndUnknownTypesAreIgnored() {
        val (_, host, _) = started()
        host.session.receive("""{"t":"msg","from":7,"d":{"s":1,"g":{"m":"move","col":1}}}""")
        host.session.receive("""{"t":"pong"}""")
        host.session.receive("kein json")
        assertTrue(host.inbox.isEmpty())
        assertNull(host.ended)
    }

    @Test
    fun playerNames() {
        assertEquals("Mitspieler", HubSession.playerName("   "))
        assertEquals("a".repeat(20), HubSession.playerName("a".repeat(30)))
        assertEquals("a".repeat(19), HubSession.playerName("a".repeat(19) + "😀"))
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 8000L), (0..4).map { HubClient.reconnectDelay(it) })
        assertEquals("spielebox-schiffe", PeerLink.hubGameId("schiffe"))
    }
}
