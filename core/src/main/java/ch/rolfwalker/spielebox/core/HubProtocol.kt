package ch.rolfwalker.spielebox.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Spiel übers Internet mit dem GameHub-Server (github.com/rolfwalker71-commits/gameserver).
 * Vertrag mit der iOS-App: docs/ONLINE.md. Alles hier ist reine Logik ohne Netz (testbar);
 * die Verbindung selbst macht [HubClient].
 */

/**
 * Absicherung der Spielnachrichten im Umschlag `d`: Der Hub speichert nichts für abwesende Mitspieler,
 * darum behält der Sender jede Nachricht, bis sie quittiert ist.
 */
class HubReliability {
    private var sent = 0L
    private val pending = ArrayDeque<Pair<Long, JsonObject>>()

    /** Höchste lückenlos empfangene Nummer. */
    var received = 0L
        private set

    /** Zahl der noch nicht quittierten Nachrichten. */
    val unackedCount: Int get() = pending.size

    /** Zuverlässige Nachricht verpacken `{"s":n,"g":…}` und bis zur Quittung behalten. */
    fun wrap(game: JsonObject): JsonObject {
        sent += 1
        val envelope = envelope(sent, game)
        pending.addLast(sent to envelope)
        return envelope
    }

    /** Alle unquittierten Umschläge in der Reihenfolge des Sendens. */
    fun unacked(): List<JsonObject> = pending.map { it.second }

    /** [deliver]: ans Spiel weitergeben; [reply]: Umschlag, der zurückgeschickt werden muss. */
    class Incoming(val deliver: JsonObject? = null, val reply: JsonObject? = null)

    fun receive(d: JsonObject): Incoming {
        d.long("a")?.let { ack ->
            while (pending.isNotEmpty() && pending.first().first <= ack) pending.removeFirst()
            return Incoming()
        }
        d.long("s")?.let { s ->
            // Nur die nächste Nummer zählt: Doppelte und Nachrichten nach einer Lücke werden verworfen.
            var game: JsonObject? = null
            if (s == received + 1) {
                game = d.obj("g")
                received = s
            }
            return Incoming(deliver = game, reply = buildJsonObject { put("a", received) })
        }
        return Incoming(deliver = d.obj("u"))
    }

    private fun JsonObject.long(key: String): Long? = double(key)?.toLong()

    companion object {
        fun envelope(s: Long, game: JsonObject): JsonObject = buildJsonObject { put("s", s); put("g", game) }

        fun unreliable(game: JsonObject): JsonObject = buildJsonObject { put("u", game) }
    }
}

/** Deutsche Meldungen zu den Fehlern und Gründen des Servers. */
object HubText {
    const val UNREACHABLE = "Der Spielserver ist nicht erreichbar. Bitte prüfe deine Internetverbindung."
    const val GONE = "Das Spiel gibt es nicht mehr."

    /** [inRoom]: Der Platz im Spiel war schon vergeben (Fehler beim Wiederverbinden). */
    fun error(code: String, serverMessage: String, inRoom: Boolean): String = when (code) {
        "no-room" -> if (inRoom) GONE else "Kein Spiel mit diesem Code gefunden."
        "bad-token" -> "Dein Platz in diesem Spiel ist nicht mehr reserviert."
        "wrong-version" -> "Andere App-Version. Bitte aktualisiert beide Geräte."
        "wrong-protocol" -> "Diese App-Version passt nicht zum Spielserver. Bitte aktualisiere die App."
        "locked" -> "Das Spiel läuft bereits."
        "full" -> "Das Spiel ist schon voll."
        "limit" -> "Der Spielserver ist voll. Bitte versuche es später nochmals."
        "rate" -> "Zu viele Versuche. Bitte warte ein paar Minuten."
        "maintenance" -> "Wartung: Zurzeit können keine neuen Spiele eröffnet werden."
        "bad-key" -> "Der Spielserver verlangt einen App-Schlüssel."
        "bad-game" -> "Dieses Spiel ist auf dem Spielserver nicht freigeschaltet."
        else -> if (serverMessage.isBlank()) "Fehler des Spielservers." else "Fehler des Spielservers: $serverMessage"
    }

    /** Der Server hat den Raum geschlossen oder uns entfernt. */
    fun closed(reason: String, opponent: String): String = when (reason) {
        "host-closed", "host-left" -> "$opponent hat das Spiel beendet."
        "host-timeout" -> "$opponent war zu lange ohne Verbindung. Das Spiel wurde beendet."
        "admin" -> "Das Spiel wurde vom Betreiber des Servers beendet."
        "idle", "expired" -> "Das Spiel wurde wegen Inaktivität beendet."
        "kicked" -> "Der Gastgeber hat dich entfernt."
        "timeout" -> "Du warst zu lange ohne Verbindung."
        else -> "Das Spiel wurde beendet."
    }

    /** Der Mitspieler ist endgültig weg. */
    fun left(reason: String, opponent: String): String =
        if (reason == "timeout") "Verbindung zu $opponent verloren." else "$opponent hat das Spiel verlassen."
}

/** Was [HubSession] nach aussen meldet. */
interface HubListener {
    /** Gastgeber: Der Raum ist offen, Mitspieler treten mit [code] bei. */
    fun onRoom(code: String)

    /** Der Mitspieler ist da, das Spiel kann beginnen (genau einmal). */
    fun onPeer(name: String)

    /** [peerAway]: Mitspieler kurz weg; [offline]: eigene Verbindung weg. */
    fun onStatus(peerAway: Boolean, offline: Boolean)

    /** Spielnachricht des Mitspielers. */
    fun onMessage(message: JsonObject)

    /** Endgültig vorbei (Fehler, Raum geschlossen, Mitspieler gegangen). */
    fun onEnded(message: String)
}

/**
 * Ablauf eines Online-Spiels für genau zwei Teilnehmer nach docs/ONLINE.md, unabhängig von der Verbindung:
 * [out] schickt eine Nachricht an den Server (nur sinnvoll, solange die Verbindung offen ist),
 * [opened], [receive] und [socketLost] melden, was mit der Verbindung passiert.
 * Alle Aufrufe müssen auf demselben Thread kommen.
 */
class HubSession(
    /** Spielkennung am Server, z. B. «spielebox-vier». */
    private val game: String,
    name: String,
    /** Beim Gast der Code des Gastgebers, beim Gastgeber null. */
    joinCode: String?,
    private val listener: HubListener,
    private val out: (JsonObject) -> Unit,
) {
    val isHost = joinCode == null
    private val name = playerName(name)
    private val joinCode = joinCode?.trim()?.uppercase()
    val reliability = HubReliability()

    var code: String? = null
        private set
    private var token: String? = null
    /** Auf der laufenden Verbindung im Raum angemeldet. */
    var inRoom = false
        private set
    var ended = false
        private set
    private var peerId: Int? = null
    private var peerName = FALLBACK_NAME
    private var peerConnected = false
    private var status = "lobby"

    /** Verbindung steht: Raum eröffnen, beitreten oder den Platz zurückholen. */
    fun opened() {
        if (ended) return
        val t = token
        out(
            buildJsonObject {
                if (t != null) {
                    put("t", "resume")
                    put("code", code.orEmpty())
                    put("token", t)
                } else {
                    put("t", if (isHost) "create" else "join")
                    put("protocol", PROTOCOL)
                    put("game", game)
                    put("gameVersion", GAME_VERSION)
                    put("name", name)
                    if (isHost) put("maxPeers", 2) else put("code", joinCode.orEmpty())
                }
            },
        )
    }

    /**
     * Verbindung weg. Liefert true, wenn neu verbunden werden soll (wir haben schon einen Platz),
     * sonst ist das Spiel damit beendet.
     */
    fun socketLost(): Boolean {
        inRoom = false
        if (ended) return false
        if (token == null) {
            end(HubText.UNREACHABLE)
            return false
        }
        notifyStatus()
        return true
    }

    /**
     * Nachricht des Servers. Liefert false, wenn die Verbindung unbrauchbar ist und neu aufgebaut werden soll.
     */
    fun receive(text: String): Boolean {
        if (ended) return true
        val m = parseWire(text) ?: return true
        when (m.str("t")) {
            "created", "joined", "resumed" -> welcome(m)
            "peer" -> peer(m)
            "msg" -> message(m)
            "closed" -> end(HubText.closed(m.str("reason").orEmpty(), peerName))
            "error" -> {
                val c = m.str("code").orEmpty()
                val seated = token != null
                // Vor dem Platz beendet jeder Fehler den Versuch, danach nur noch ein verlorener Raum.
                if (!seated || c == "no-room" || c == "bad-token") end(HubText.error(c, m.str("message").orEmpty(), seated))
                else if (!inRoom) return false
            }
        }
        return true
    }

    private fun welcome(m: JsonObject) {
        val resumed = m.str("t") == "resumed"
        val me = m.int("peer") ?: return
        token = m.str("token") ?: return
        code = m.str("code")
        inRoom = true
        val other = m.array("peers").orEmpty().filterIsInstance<JsonObject>().firstOrNull { it.int("id") != me }
        val first = peerId == null && other != null
        if (other != null) {
            peerId = other.int("id")
            peerName = playerName(other.str("name").orEmpty())
            peerConnected = other.bool("connected") ?: true
            if (first) status = "playing"
        } else if (resumed && peerId != null) {
            // Der Mitspieler ist gegangen, während wir weg waren.
            end(HubText.left("left", peerName))
            return
        }
        if (isHost) {
            if (!resumed) listener.onRoom(code.orEmpty())
            sendMeta()
        }
        if (resumed && peerConnected) resend()
        notifyStatus()
        if (first && !ended) listener.onPeer(peerName)
    }

    private fun peer(m: JsonObject) {
        val id = m.int("peer") ?: return
        when (m.str("event")) {
            "join" -> if (isHost && peerId == null) arrived(id, m)
            "away" -> if (id == peerId) {
                peerConnected = false
                notifyStatus()
            }
            "back" -> if (id == peerId) {
                peerConnected = true
                resend()
                notifyStatus()
            } else if (isHost && peerId == null) {
                arrived(id, m)
            }
            "left" -> if (id == peerId) end(HubText.left(m.str("reason").orEmpty(), peerName))
        }
    }

    private fun arrived(id: Int, m: JsonObject) {
        peerId = id
        peerName = playerName(m.str("name").orEmpty())
        peerConnected = true
        status = "playing"
        sendMeta()
        notifyStatus()
        listener.onPeer(peerName)
    }

    private fun message(m: JsonObject) {
        if (m.int("from") != peerId) return
        val d = m.obj("d") ?: return
        val incoming = reliability.receive(d)
        incoming.reply?.let { relay(it) }
        incoming.deliver?.let { listener.onMessage(it) }
    }

    private fun resend() {
        for (envelope in reliability.unacked()) relay(envelope)
    }

    private fun relay(d: JsonObject) {
        if (inRoom && !ended) out(buildJsonObject { put("t", "send"); put("d", d) })
    }

    /** Spielnachricht senden. Nicht zuverlässige (nur Puzzle «drag») verfallen ohne Verbindung. */
    fun send(message: JsonObject, reliable: Boolean = true) {
        if (ended) return
        if (reliable) relay(reliability.wrap(message))
        else if (peerId != null && peerConnected) relay(HubReliability.unreliable(message))
    }

    /** Gastgeber: Stand des Raums («lobby», «playing», «finished») für den Server. */
    fun publish(newStatus: String) {
        if (status == newStatus) return
        status = newStatus
        sendMeta()
    }

    private fun sendMeta() {
        if (!isHost || !inRoom || ended) return
        out(buildJsonObject { put("t", "meta"); put("status", status); put("locked", peerId != null) })
    }

    /** Raum endgültig verlassen (die Spielnachricht «leave» schickt vorher das Spiel). */
    fun leave() {
        if (ended) return
        if (inRoom) out(buildJsonObject { put("t", "leave") })
        ended = true
        inRoom = false
    }

    private fun end(message: String) {
        if (ended) return
        ended = true
        inRoom = false
        listener.onEnded(message)
    }

    private fun notifyStatus() {
        if (!ended) listener.onStatus(peerAway = peerId != null && !peerConnected, offline = token != null && !inRoom)
    }

    companion object {
        const val PROTOCOL = 1
        const val GAME_VERSION = "1"
        const val MAX_NAME = 20
        const val FALLBACK_NAME = "Mitspieler"

        /** Name wie in docs/ONLINE.md: höchstens 20 Zeichen, nie leer. */
        fun playerName(raw: String): String {
            var n = raw.trim().take(MAX_NAME)
            if (n.isNotEmpty() && n.last().isHighSurrogate()) n = n.dropLast(1)
            return n.trim().ifEmpty { FALLBACK_NAME }
        }
    }
}
