package ch.rolfwalker.spielebox.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@Serializable
private data class Move(val column: Int, val text: String)

/** Rahmen, Begrüssung und Verbindung über zwei Sockets auf localhost (ohne NsdManager). */
class LinkConnectionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() { scope.cancel() }

    @Test
    fun framingRoundTrip() {
        val buf = ByteArrayOutputStream()
        val out = DataOutputStream(buf)
        LinkWire.write(out, LinkWire.DATA, "{\"a\":\"Zeile 1\\nZeile 2 – äöü\"}".encodeToByteArray())
        LinkWire.write(out, LinkWire.PING, ByteArray(0))
        val input = DataInputStream(ByteArrayInputStream(buf.toByteArray()))
        val (t1, b1) = LinkWire.read(input)
        assertEquals(LinkWire.DATA, t1)
        assertEquals("{\"a\":\"Zeile 1\\nZeile 2 – äöü\"}", b1.decodeToString())
        val (t2, b2) = LinkWire.read(input)
        assertEquals(LinkWire.PING, t2)
        assertEquals(0, b2.size)
        try { LinkWire.read(input); fail() } catch (_: IOException) { }
    }

    @Test
    fun helloParses() {
        assertEquals("Pixel «9»" to "vier", LinkWire.parseHello(LinkWire.hello("Pixel «9»", "vier")))
        assertNull(LinkWire.parseHello("kein json".encodeToByteArray()))
    }

    private class Pair2(val host: LinkSocket, val guest: LinkSocket, val hostSawName: String?, val guestSawName: String)

    private fun handshake(server: ServerSocket, guestGame: String = "vier"): Pair2 {
        var hostName: String? = null
        var hostLink: LinkSocket? = null
        val t = thread {
            val s = server.accept()
            hostLink = LinkSocket(s)
            hostName = LinkWire.hostHandshake(hostLink!!, "Gastgeber", "vier")
        }
        val g = LinkSocket(Socket(InetAddress.getLoopbackAddress(), server.localPort))
        val name = LinkWire.guestHandshake(g, "Gast", guestGame)
        t.join(5000)
        return Pair2(hostLink!!, g, hostName, name)
    }

    @Test
    fun handshakeAndMessages() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val p = handshake(server)
            assertEquals("Gast", p.hostSawName)
            assertEquals("Gastgeber", p.guestSawName)

            val atHost = LinkedBlockingQueue<String>()
            val atGuest = LinkedBlockingQueue<String>()
            val hostClosed = CountDownLatch(1)
            val host = LinkConnection(p.host, scope, { atHost.put(it) }, { hostClosed.countDown() }).start()
            val guest = LinkConnection(p.guest, scope, { atGuest.put(it) }, { }).start()

            val msg = Store.json.encodeToString(Move.serializer(), Move(3, "Hallo\nWelt"))
            guest.send(msg)
            for (i in 0 until 50) host.send("{\"n\":$i}")
            assertEquals(msg, atHost.poll(5, TimeUnit.SECONDS))
            for (i in 0 until 50) assertEquals("{\"n\":$i}", atGuest.poll(5, TimeUnit.SECONDS))

            // Gast beendet: Gastgeber merkt den Verlust, der Gast selbst bekommt keinen Rückruf.
            guest.close()
            guest.close()
            assertTrue(hostClosed.await(5, TimeUnit.SECONDS))
            assertTrue(!host.isOpen)
        }
    }

    @Test
    fun wrongGameIsRejected() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            var hostName: String? = "x"
            val t = thread {
                server.accept().use { s -> hostName = LinkWire.hostHandshake(LinkSocket(s), "Gastgeber", "vier") }
            }
            val g = LinkSocket(Socket(InetAddress.getLoopbackAddress(), server.localPort))
            try {
                LinkWire.guestHandshake(g, "Gast", "schiffe")
                fail("Gast hätte abgelehnt werden müssen")
            } catch (_: IOException) { }
            t.join(5000)
            assertNull(hostName)
        }
    }

    @Test
    fun peerLinkTestSend() {
        val link = PeerLink(PeerLink.Role.HOST, "vier")
        val sent = mutableListOf<String>()
        link.testSend = { sent.add(it) }
        link.send(listOf(1, 2, 3), ListSerializer(Int.serializer()))
        assertEquals(listOf("[1,2,3]"), sent)
        assertEquals(PeerLink.Phase.Idle, link.phase)
        assertTrue(!link.isConnected)
    }

    @Test
    fun serviceNameIsShortened() {
        assertEquals("Pixel 9", PeerLink.serviceNameFor("Pixel 9"))
        assertTrue(PeerLink.serviceNameFor("ä".repeat(60)).encodeToByteArray().size <= 63)
    }
}
