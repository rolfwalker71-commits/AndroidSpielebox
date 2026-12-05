package ch.rolfwalker.spielebox.core

import android.os.Handler
import android.os.Looper
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/** Thread, auf dem ein [HubClient] arbeitet (in der App der Hauptthread). */
interface HubScheduler {
    fun post(block: () -> Unit)

    /** Verzögert ausführen; der Rückgabewert bricht den Auftrag ab. */
    fun postDelayed(millis: Long, block: () -> Unit): () -> Unit
}

class MainScheduler : HubScheduler {
    private val handler = Handler(Looper.getMainLooper())

    override fun post(block: () -> Unit) {
        handler.post(block)
    }

    override fun postDelayed(millis: Long, block: () -> Unit): () -> Unit {
        val r = Runnable(block)
        handler.postDelayed(r, millis)
        return { handler.removeCallbacks(r) }
    }
}

/**
 * WebSocket-Verbindung zum GameHub: öffnet die Verbindung, schickt alle [PING_MS] ein «ping» und verbindet nach
 * einem Abbruch mit wachsendem Abstand (1, 2, 4, 8 s) neu. Die Spielregeln des Protokolls macht [HubSession].
 * Alle Methoden auf dem Thread von [scheduler] aufrufen; die Rückrufe an [listener] kommen dort.
 */
class HubClient(
    private val url: String,
    game: String,
    name: String,
    joinCode: String?,
    private val scheduler: HubScheduler,
    listener: HubListener,
) {
    private val session = HubSession(game, name, joinCode, listener) { m -> socket?.send(m.toString()) }
    private var socket: WebSocket? = null
    private var open = false
    private var retries = 0
    private var stopped = false
    private var cancelRetry: (() -> Unit)? = null
    private var cancelPing: (() -> Unit)? = null

    val code: String? get() = session.code

    fun start() = connect()

    fun send(message: JsonObject, reliable: Boolean = true) {
        if (!stopped) session.send(message, reliable)
    }

    fun publish(status: String) {
        if (!stopped) session.publish(status)
    }

    /** Raum verlassen und Verbindung schliessen. Danach kommen keine Rückrufe mehr. */
    fun stop() {
        if (stopped) return
        session.leave()
        stopped = true
        cancelTimers()
        val s = socket
        socket = null
        // close() schickt die wartenden Nachrichten («leave») noch ab.
        if (open) s?.close(1000, null) else s?.cancel()
        open = false
    }

    /** Nur für Tests: Verbindung hart abbrechen, wie bei einem Netzausfall. */
    internal fun dropConnection() {
        socket?.cancel()
    }

    private fun connect() {
        cancelRetry = null
        if (stopped || session.ended) return
        val request = try {
            Request.Builder().url(url).build()
        } catch (_: IllegalArgumentException) {
            session.socketLost()
            return
        }
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = on(webSocket) {
                open = true
                session.opened()
                schedulePing()
            }

            override fun onMessage(webSocket: WebSocket, text: String) = on(webSocket) {
                val usable = session.receive(text)
                if (session.inRoom) retries = 0
                if (session.ended) shutDown() else if (!usable) lost()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                on(webSocket) { lost() }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = on(webSocket) { lost() }
        })
    }

    /** [block] auf dem Arbeitsthread ausführen, falls die Verbindung nicht inzwischen ersetzt wurde. */
    private fun on(from: WebSocket, block: () -> Unit) {
        scheduler.post { if (!stopped && from === socket) block() }
    }

    private fun lost() {
        val s = socket ?: return
        socket = null
        open = false
        s.cancel()
        cancelTimers()
        if (!session.socketLost()) return
        val delay = reconnectDelay(retries)
        retries += 1
        cancelRetry = scheduler.postDelayed(delay) { connect() }
    }

    private fun shutDown() {
        cancelTimers()
        socket?.close(1000, null)
        socket = null
        open = false
    }

    private fun schedulePing() {
        cancelPing = scheduler.postDelayed(PING_MS) {
            if (stopped || !open) return@postDelayed
            socket?.send("""{"t":"ping"}""")
            schedulePing()
        }
    }

    private fun cancelTimers() {
        cancelRetry?.invoke(); cancelRetry = null
        cancelPing?.invoke(); cancelPing = null
    }

    companion object {
        const val PING_MS = 25_000L

        fun reconnectDelay(retry: Int): Long = 1000L shl retry.coerceIn(0, 3)

        private val http by lazy {
            // pingInterval erkennt eine tote Verbindung (z. B. WLAN weg).
            OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).connectTimeout(10, TimeUnit.SECONDS).build()
        }
    }
}
