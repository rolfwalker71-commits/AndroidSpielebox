package ch.rolfwalker.spielebox.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Übertragung zwischen zwei Geräten über eine TCP-Verbindung (ohne Android-Abhängigkeiten, testbar).
 *
 * Rahmen: 1 Byte Typ, 4 Byte Länge (big endian), danach die Nutzdaten in UTF-8.
 * - [HELLO]: Begrüssung `{"v":1,"name":…,"game":…}` (Gast zuerst, Gastgeber antwortet)
 * - [DATA]: eine Spielnachricht (JSON-Text des Spiels)
 * - [PING]: Lebenszeichen alle [PING_MS], damit ein Abbruch (z. B. WLAN weg) erkannt wird
 */
internal object LinkWire {
    const val HELLO = 1
    const val DATA = 2
    const val PING = 3
    const val VERSION = 1
    const val PING_MS = 2_000L
    /** Ohne Daten oder Lebenszeichen so lange gilt die Verbindung als verloren. */
    const val TIMEOUT_MS = 9_000
    const val HANDSHAKE_MS = 6_000
    const val MAX_FRAME = 16 * 1024 * 1024

    fun write(out: DataOutputStream, type: Int, payload: ByteArray) {
        out.writeByte(type)
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    /** Liest einen Rahmen; wirft [EOFException], wenn die Gegenseite geschlossen hat. */
    fun read(input: DataInputStream): Pair<Int, ByteArray> {
        val type = input.read()
        if (type < 0) throw EOFException()
        val len = input.readInt()
        if (len < 0 || len > MAX_FRAME) throw IOException("Ungültige Rahmenlänge $len")
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return type to bytes
    }

    fun hello(name: String, game: String): ByteArray =
        JsonObject(mapOf("v" to JsonPrimitive(VERSION), "name" to JsonPrimitive(name), "game" to JsonPrimitive(game)))
            .toString().encodeToByteArray()

    /** Name und Spiel aus einer Begrüssung, oder null, wenn sie ungültig ist. */
    fun parseHello(bytes: ByteArray): Pair<String, String>? = try {
        val o = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
        o.getValue("name").jsonPrimitive.content to o.getValue("game").jsonPrimitive.content
    } catch (_: Exception) {
        null
    }

    /**
     * Gastgeber-Seite: wartet auf die Begrüssung des Gastes und antwortet.
     * Liefert den Namen des Gastes oder null (falsches Spiel, ungültig); wirft bei Netzfehlern.
     */
    fun hostHandshake(link: LinkSocket, myName: String, gameId: String): String? {
        link.socket.soTimeout = HANDSHAKE_MS
        val (type, bytes) = read(link.input)
        if (type != HELLO) return null
        val (name, game) = parseHello(bytes) ?: return null
        if (game != gameId) return null
        write(link.out, HELLO, hello(myName, gameId))
        return name
    }

    /** Gast-Seite: begrüsst den Gastgeber und liefert dessen Namen; wirft, wenn er ablehnt oder nicht antwortet. */
    fun guestHandshake(link: LinkSocket, myName: String, gameId: String): String {
        link.socket.soTimeout = HANDSHAKE_MS
        write(link.out, HELLO, hello(myName, gameId))
        val (type, bytes) = read(link.input)
        if (type != HELLO) throw IOException("Unerwartete Antwort")
        val (name, game) = parseHello(bytes) ?: throw IOException("Ungültige Begrüssung")
        if (game != gameId) throw IOException("Anderes Spiel")
        return name
    }
}

/** Socket mit seinen gepufferten Strömen (Begrüssung und Verbindung lesen aus demselben Puffer). */
internal class LinkSocket(val socket: Socket) {
    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
}

/**
 * Laufende Verbindung nach der Begrüssung: liest und schreibt auf Hintergrund-Coroutinen ([scope] sollte
 * `Dispatchers.IO` verwenden). Die Rückrufe kommen auf dem Lese-Thread; [onClosed] genau einmal, aber nur,
 * wenn die Verbindung nicht mit [close] selbst beendet wurde.
 */
internal class LinkConnection(
    private val link: LinkSocket,
    private val scope: CoroutineScope,
    private val onMessage: (String) -> Unit,
    private val onClosed: (Throwable?) -> Unit,
) {
    private val outbox = Channel<Pair<Int, ByteArray>>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)

    val isOpen: Boolean get() = !closed.get()

    fun start(): LinkConnection {
        try {
            link.socket.tcpNoDelay = true
            link.socket.keepAlive = true
            link.socket.soTimeout = LinkWire.TIMEOUT_MS
        } catch (e: IOException) {
            fail(e); return this
        }
        val input = link.input
        val out = link.out
        scope.launch {
            try {
                while (isActive && !closed.get()) {
                    val (type, bytes) = LinkWire.read(input)
                    if (type == LinkWire.DATA) onMessage(bytes.decodeToString())
                }
            } catch (e: Throwable) {
                fail(e)
            }
        }
        scope.launch {
            try {
                for ((type, bytes) in outbox) LinkWire.write(out, type, bytes)
            } catch (e: Throwable) {
                fail(e)
            }
        }
        scope.launch {
            while (isActive && !closed.get()) {
                delay(LinkWire.PING_MS)
                outbox.trySend(LinkWire.PING to ByteArray(0))
            }
        }
        return this
    }

    /** Nachricht in die Warteschlange stellen (blockiert nie). */
    fun send(text: String) {
        if (closed.get()) return
        outbox.trySend(LinkWire.DATA to text.encodeToByteArray())
    }

    /** Verbindung beenden, ohne [onClosed] aufzurufen. Mehrfach aufrufbar. */
    fun close() {
        if (closed.compareAndSet(false, true)) shutdown()
    }

    private fun fail(e: Throwable?) {
        if (closed.compareAndSet(false, true)) {
            shutdown()
            onClosed(e)
        }
    }

    private fun shutdown() {
        outbox.close()
        try { link.socket.close() } catch (_: IOException) { }
    }
}
