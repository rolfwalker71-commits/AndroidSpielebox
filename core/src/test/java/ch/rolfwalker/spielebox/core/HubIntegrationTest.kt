package ch.rolfwalker.spielebox.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Zwei [HubClient] über einen echten Hub, samt erzwungenem Verbindungsabbruch. Läuft nur, wenn
 * HUB_TEST_URL (oder -DhubTestUrl) auf einen erreichbaren Testserver zeigt, z. B. ws://127.0.0.1:5471/ws.
 * Nie gegen den Produktivserver laufen lassen.
 */
class HubIntegrationTest {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val scheduler = object : HubScheduler {
        override fun post(block: () -> Unit) {
            executor.execute(block)
        }

        override fun postDelayed(millis: Long, block: () -> Unit): () -> Unit {
            val f = executor.schedule(block, millis, TimeUnit.MILLISECONDS)
            return { f.cancel(false) }
        }
    }
    private var url = ""

    @Before
    fun hubReachable() {
        url = System.getProperty("hubTestUrl") ?: System.getenv("HUB_TEST_URL").orEmpty()
        assumeTrue("HUB_TEST_URL nicht gesetzt", url.isNotEmpty())
        val u = URI(url)
        val reachable = runCatching { Socket().use { it.connect(InetSocketAddress(u.host, u.port), 1000) } }.isSuccess
        assumeTrue("Hub $url nicht erreichbar", reachable)
    }

    @After
    fun tearDown() {
        executor.shutdownNow()
    }

    private inner class Side(joinCode: String?, name: String) : HubListener {
        val events = LinkedBlockingQueue<String>()
        val messages = LinkedBlockingQueue<JsonObject>()
        val client = HubClient(url, "spielebox-vier", name, joinCode, scheduler, this)
        private var offline = false
        private var away = false

        override fun onRoom(code: String) { events.put("room $code") }
        override fun onPeer(name: String) { events.put("peer $name") }
        override fun onStatus(peerAway: Boolean, offline: Boolean) {
            if (offline != this.offline) events.put(if (offline) "offline" else "online")
            if (peerAway != away) events.put(if (peerAway) "away" else "back")
            this.offline = offline
            away = peerAway
        }
        override fun onMessage(message: JsonObject) { messages.put(message) }
        override fun onEnded(message: String) { events.put("ended $message") }

        fun run(block: HubClient.() -> Unit) {
            executor.submit { client.block() }.get(5, TimeUnit.SECONDS)
        }
        fun event(): String = events.poll(10, TimeUnit.SECONDS) ?: error("kein Ereignis")
        fun col(): Int = (messages.poll(10, TimeUnit.SECONDS) ?: error("keine Nachricht")).int("col")!!
    }

    private fun move(n: Int) = wireMessage("move") { put("col", n) }

    @Test
    fun twoClientsSurviveDroppedSockets() {
        val host = Side(null, "Anna")
        host.run { start() }
        val code = host.event().removePrefix("room ")
        assertEquals(6, code.length)
        val guest = Side(code.lowercase(), "Ben")
        guest.run { start() }
        assertEquals("peer Anna", guest.event())
        assertEquals("peer Ben", host.event())

        host.run { send(move(1)) }
        assertEquals(1, guest.col())
        guest.run { send(move(2)); send(wireMessage("drag") { put("col", 3) }, reliable = false) }
        assertEquals(2, host.col())
        assertEquals(3, host.col())

        // Gast verliert die Verbindung; beide senden weiter.
        guest.run { dropConnection() }
        assertEquals("offline", guest.event())
        assertEquals("away", host.event())
        host.run { for (n in 10..14) send(move(n)) }
        guest.run { send(move(20)); send(move(21)) }
        assertEquals("online", guest.event())
        assertEquals("back", host.event())
        for (n in 10..14) assertEquals(n, guest.col())
        assertEquals(20, host.col())
        assertEquals(21, host.col())

        // Dasselbe beim Gastgeber
        host.run { dropConnection() }
        assertEquals("offline", host.event())
        assertEquals("away", guest.event())
        guest.run { send(move(30)) }
        assertEquals(30, host.col())
        assertEquals("online", host.event())
        assertEquals("back", guest.event())

        // Grosse Nachricht (Bildstück)
        host.run { send(wireMessage("image") { put("col", 40); put("data", "A".repeat(60_000)) }) }
        assertEquals(40, guest.col())

        // Verlassen: erst die Spielnachricht, dann «leave» an den Hub.
        guest.run { send(move(50)); stop() }
        assertEquals(50, host.col())
        assertEquals("ended Ben hat das Spiel verlassen.", host.event())
        host.run { stop() }
        assertEquals(null, guest.messages.poll(300, TimeUnit.MILLISECONDS))

        // Falscher Code
        val lost = Side("AAAAAA", "x")
        lost.run { start() }
        assertEquals("ended Kein Spiel mit diesem Code gefunden.", lost.event())
    }
}
