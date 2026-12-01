package ch.rolfwalker.spielebox.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.KSerializer

// STUB – wird vom Core-Agenten durch die echte Verbindung (NSD + TCP im lokalen WLAN) ersetzt.
// Die öffentliche API bleibt gleich.

/**
 * Verbindung zwischen genau zwei Android-Geräten im selben WLAN für Spiele zu zweit (ohne Internet).
 * Ersetzt MultipeerConnectivity der iOS-App. Nachrichten sind JSON-Texte, die jedes Spiel selbst kodiert.
 */
class PeerLink(role: Role, val gameId: String) {
    enum class Role { HOST, GUEST }

    sealed class Phase {
        data object Idle : Phase()
        /** Gastgeber wartet. */
        data object Advertising : Phase()
        /** Gast sucht. */
        data object Browsing : Phase()
        data object Connecting : Phase()
        data object Connected : Phase()
        data class Failed(val message: String) : Phase()
    }

    data class Host(val id: String, val name: String)

    var role by mutableStateOf(role)
        private set
    var phase by mutableStateOf<Phase>(Phase.Idle)
        private set
    var hosts by mutableStateOf<List<Host>>(emptyList())
        private set
    var opponentName by mutableStateOf("Mitspieler")
        private set
    val myName: String get() = "Android"
    val isConnected: Boolean get() = phase == Phase.Connected

    /** Wird für jede empfangene Nachricht aufgerufen (Hauptthread). */
    var onData: ((String) -> Unit)? = null
    /** Verbindung nach dem Start verloren (Hauptthread). */
    var onLost: (() -> Unit)? = null
    /** Nur für Tests: Nachrichten gehen hierhin statt übers Netz. */
    var testSend: ((String) -> Unit)? = null

    fun start() {}
    fun join(host: Host) {}
    fun stop() {}

    fun <T> send(message: T, serializer: KSerializer<T>) {
        val text = Store.json.encodeToString(serializer, message)
        testSend?.invoke(text)
    }
}

/** Wartezimmer: Gastgeber wartet, Gast sucht und wählt. Ist die Verbindung da, erscheint [content]. */
@Composable
fun LinkLobby(
    link: PeerLink,
    title: String,
    icon: ImageVector,
    tint: Color,
    onCancel: () -> Unit,
    content: @Composable () -> Unit,
) {}
