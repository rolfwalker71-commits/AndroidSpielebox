package ch.rolfwalker.spielebox.core

import android.annotation.SuppressLint
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executor

/**
 * Verbindung zwischen genau zwei Android-Geräten im selben WLAN für Spiele zu zweit (ohne Internet).
 * Ersetzt MultipeerConnectivity der iOS-App: Der Gastgeber öffnet einen TCP-Port und meldet ihn per
 * DNS-SD / NSD (`_spielebox._tcp`, Attribut `game`) an, der Gast sucht, löst auf und verbindet sich.
 * Nachrichten sind JSON-Texte, die jedes Spiel selbst kodiert (Rahmenformat siehe [LinkWire]).
 *
 * Alle Zustände sind Compose-State und werden nur auf dem Hauptthread geändert; [onData] und [onLost]
 * kommen auf dem Hauptthread. Netzwerkarbeit läuft auf `Dispatchers.IO`.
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

    /** Lesbarer Gerätename (Einstellung «Gerätename», sonst Modell), z. B. «Pixel 9». */
    val myName: String get() = deviceName

    val isConnected: Boolean get() = phase == Phase.Connected

    /** Wird für jede empfangene Nachricht aufgerufen (Hauptthread). */
    var onData: ((String) -> Unit)? = null
    /** Verbindung nach dem Start verloren (Hauptthread). */
    var onLost: (() -> Unit)? = null
    /** Nur für Tests: Nachrichten gehen hierhin statt übers Netz. */
    var testSend: ((String) -> Unit)? = null

    // --- Interner Zustand (nur Hauptthread) ---

    private class Endpoint(val addresses: List<InetAddress>, val port: Int)

    /** Zählt jeden Start hoch; Rückrufe älterer Durchgänge werden verworfen. */
    private var session = 0
    private var scope: CoroutineScope? = null
    private var server: ServerSocket? = null
    private var connection: LinkConnection? = null
    private var pendingSocket: Socket? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    /** Android 14+: `NsdManager.ServiceInfoCallback` je Dienstname (als Any, damit ältere Geräte die Klasse nicht laden). */
    private val infoCallbacks = HashMap<String, Any>()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val endpoints = HashMap<String, Endpoint>()
    private var multicastLock: WifiManager.MulticastLock? = null

    private val main: Handler by lazy { Handler(Looper.getMainLooper()) }

    /** Auf dem Hauptthread ausführen, aber nur, solange derselbe Durchgang läuft. */
    private fun post(s: Int, block: () -> Unit) {
        main.post { if (s == session) block() }
    }

    fun start() {
        stop()
        session += 1
        val s = session
        if (!Prefs.ready) {
            phase = Phase.Failed("Das Spiel konnte nicht gestartet werden.")
            return
        }
        val context = Prefs.appContext
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (manager == null) {
            phase = Phase.Failed("Die Suche im WLAN ist auf diesem Gerät nicht verfügbar.")
            return
        }
        nsd = manager
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = sc
        when (role) {
            Role.HOST -> startHost(s, manager, sc)
            Role.GUEST -> startGuest(s, context, manager)
        }
    }

    fun join(host: Host) {
        if (role != Role.GUEST || phase != Phase.Browsing) return
        val ep = endpoints[host.id] ?: return
        val sc = scope ?: return
        val s = session
        phase = Phase.Connecting
        opponentName = host.name
        val me = myName
        sc.launch {
            var socket: Socket? = null
            try {
                val addresses = ep.addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
                var lastError: IOException = IOException("Keine Adresse")
                for (a in addresses) {
                    val candidate = Socket()
                    try {
                        candidate.connect(InetSocketAddress(a, ep.port), 5_000)
                        socket = candidate
                        break
                    } catch (e: IOException) {
                        lastError = e
                        try { candidate.close() } catch (_: IOException) { }
                    }
                }
                val sock = socket ?: throw lastError
                main.post { if (s == session) pendingSocket = sock else closeQuietly(sock) }
                val link = LinkSocket(sock)
                val hostName = LinkWire.guestHandshake(link, me, gameId)
                post(s) { connected(s, link, hostName) }
            } catch (_: Throwable) {
                socket?.let { closeQuietly(it) }
                // Wie iOS: zurück zur Liste der Spiele, der Gast kann es nochmals versuchen.
                post(s) {
                    pendingSocket = null
                    if (phase == Phase.Connecting) phase = Phase.Browsing
                }
            }
        }
    }

    fun stop() {
        session += 1
        connection?.close(); connection = null
        pendingSocket?.let { closeQuietly(it) }; pendingSocket = null
        server?.let { try { it.close() } catch (_: IOException) { } }; server = null
        stopAdvertising()
        stopBrowsing()
        scope?.cancel(); scope = null
        nsd = null
        if (phase != Phase.Idle) phase = Phase.Idle
    }

    fun <T> send(message: T, serializer: KSerializer<T>) {
        val text = Store.json.encodeToString(serializer, message)
        testSend?.let { it(text); return }
        connection?.send(text)
    }

    // MARK: Gastgeber

    private fun startHost(s: Int, manager: NsdManager, sc: CoroutineScope) {
        val socket = try {
            ServerSocket(0)
        } catch (e: IOException) {
            phase = Phase.Failed("Das Spiel konnte nicht gestartet werden: ${e.localizedMessage}")
            return
        }
        server = socket
        phase = Phase.Advertising

        val info = NsdServiceInfo().apply {
            serviceName = serviceNameFor(myName)
            serviceType = SERVICE_TYPE
            port = socket.localPort
            setAttribute("game", gameId)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                post(s) {
                    registration = null
                    if (phase == Phase.Advertising) {
                        stop()
                        phase = Phase.Failed("Das Spiel konnte nicht gestartet werden (Fehler $errorCode).")
                    }
                }
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            registration = listener
        } catch (e: Exception) {
            stop()
            phase = Phase.Failed("Das Spiel konnte nicht gestartet werden: ${e.localizedMessage}")
            return
        }

        val me = myName
        sc.launch {
            // Genau einen Gast annehmen; ungültige Verbindungen (falsches Spiel) werden verworfen.
            while (isActive) {
                val client = try { socket.accept() } catch (_: IOException) { break }
                val link = LinkSocket(client)
                val guestName = try { LinkWire.hostHandshake(link, me, gameId) } catch (_: Throwable) { null }
                if (guestName == null) { closeQuietly(client); continue }
                try { socket.close() } catch (_: IOException) { }
                post(s) { connected(s, link, guestName) }
                break
            }
        }
    }

    private fun stopAdvertising() {
        registration?.let { l -> try { nsd?.unregisterService(l) } catch (_: Exception) { } }
        registration = null
    }

    // MARK: Gast

    private fun startGuest(s: Int, context: Context, manager: NsdManager) {
        hosts = emptyList()
        endpoints.clear()
        phase = Phase.Browsing
        acquireMulticastLock(context)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                post(s) {
                    discovery = null
                    stop()
                    phase = Phase.Failed("Die Suche konnte nicht gestartet werden (Fehler $errorCode).")
                }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                post(s) { found(s, serviceInfo) }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                post(s) { lost(serviceInfo.serviceName) }
            }
        }
        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            discovery = listener
        } catch (e: Exception) {
            stop()
            phase = Phase.Failed("Die Suche konnte nicht gestartet werden: ${e.localizedMessage}")
        }
    }

    private fun found(s: Int, info: NsdServiceInfo) {
        if (!info.serviceType.contains("_spielebox")) return
        val manager = nsd ?: return
        val name = info.serviceName
        if (Build.VERSION.SDK_INT >= 34) {
            if (infoCallbacks.containsKey(name)) return
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    post(s) { infoCallbacks.remove(name) }
                }
                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    post(s) { resolved(serviceInfo, serviceInfo.hostAddresses) }
                }
                override fun onServiceLost() {
                    post(s) { lost(name) }
                }
                override fun onServiceInfoCallbackUnregistered() {}
            }
            val executor = Executor { main.post(it) }
            try {
                manager.registerServiceInfoCallback(info, executor, cb)
                infoCallbacks[name] = cb
            } catch (_: Exception) { }
        } else {
            if (resolveQueue.any { it.serviceName == name }) return
            resolveQueue.addLast(info)
            resolveNext(s)
        }
    }

    /** Vor Android 14 darf nur eine Auflösung gleichzeitig laufen, darum nacheinander. */
    @Suppress("DEPRECATION")
    private fun resolveNext(s: Int) {
        if (resolving) return
        val manager = nsd ?: return
        val info = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                post(s) { resolving = false; resolveNext(s) }
            }
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                post(s) {
                    resolving = false
                    resolved(serviceInfo, listOfNotNull(serviceInfo.host))
                    resolveNext(s)
                }
            }
        }
        try {
            manager.resolveService(info, listener)
        } catch (_: Exception) {
            resolving = false
        }
    }

    private fun resolved(info: NsdServiceInfo, addresses: List<InetAddress>) {
        val game = info.attributes["game"]?.decodeToString()
        val name = info.serviceName
        if (game != gameId || addresses.isEmpty() || info.port <= 0) {
            removeHost(name); return
        }
        endpoints[name] = Endpoint(addresses, info.port)
        if (hosts.none { it.id == name }) hosts = hosts + Host(id = name, name = name)
    }

    private fun removeHost(name: String) {
        endpoints.remove(name)
        if (hosts.any { it.id == name }) hosts = hosts.filterNot { it.id == name }
    }

    private fun lost(name: String) {
        removeHost(name)
        resolveQueue.removeAll { it.serviceName == name }
        if (Build.VERSION.SDK_INT >= 34) {
            infoCallbacks.remove(name)?.let { cb ->
                try { nsd?.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback) } catch (_: Exception) { }
            }
        }
    }

    private fun stopBrowsing() {
        discovery?.let { l -> try { nsd?.stopServiceDiscovery(l) } catch (_: Exception) { } }
        discovery = null
        if (Build.VERSION.SDK_INT >= 34) {
            for (cb in infoCallbacks.values) {
                try { nsd?.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback) } catch (_: Exception) { }
            }
        }
        infoCallbacks.clear()
        resolveQueue.clear()
        resolving = false
        multicastLock?.let { if (it.isHeld) try { it.release() } catch (_: Exception) { } }
        multicastLock = null
    }

    @SuppressLint("WifiManagerLeak")
    private fun acquireMulticastLock(context: Context) {
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            multicastLock = wifi.createMulticastLock("spielebox-nsd").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) { }
    }

    // MARK: Verbunden

    private fun connected(s: Int, link: LinkSocket, name: String) {
        if (phase == Phase.Connected) { closeQuietly(link.socket); return }
        pendingSocket = null
        opponentName = name
        stopAdvertising()
        stopBrowsing()
        server?.let { try { it.close() } catch (_: IOException) { } }; server = null
        val sc = scope ?: run { closeQuietly(link.socket); return }
        var conn: LinkConnection? = null
        conn = LinkConnection(
            link, sc,
            onMessage = { text -> post(s) { onData?.invoke(text) } },
            onClosed = { post(s) { if (connection === conn) connectionLost() } },
        )
        connection = conn
        phase = Phase.Connected
        conn.start()
    }

    private fun connectionLost() {
        val wasConnected = phase == Phase.Connected
        val name = opponentName
        stop()
        if (wasConnected) {
            phase = Phase.Failed("Verbindung zu $name verloren.")
            onLost?.invoke()
        }
    }

    private fun closeQuietly(socket: Socket) {
        try { socket.close() } catch (_: IOException) { }
    }

    companion object {
        const val SERVICE_TYPE = "_spielebox._tcp"

        private val deviceName: String by lazy {
            var name: String? = null
            if (Prefs.ready) {
                val cr = Prefs.appContext.contentResolver
                name = try { Settings.Global.getString(cr, Settings.Global.DEVICE_NAME) } catch (_: Exception) { null }
                if (name.isNullOrBlank()) name = try { Settings.Secure.getString(cr, "bluetooth_name") } catch (_: Exception) { null }
            }
            if (name.isNullOrBlank()) {
                val model = Build.MODEL ?: ""
                val maker = Build.MANUFACTURER ?: ""
                name = if (model.startsWith(maker, ignoreCase = true) || maker.isBlank()) model
                else "${maker.replaceFirstChar { it.uppercase() }} $model"
            }
            name?.trim().takeUnless { it.isNullOrBlank() } ?: "Android"
        }

        /** DNS-SD-Namen dürfen höchstens 63 Byte lang sein. */
        internal fun serviceNameFor(name: String): String {
            var n = name.replace('.', ' ').trim().ifEmpty { "Android" }
            while (n.encodeToByteArray().size > 63) n = n.dropLast(1)
            return n
        }
    }
}

// MARK: - Lobby

/** Wartezimmer: Gastgeber wartet, Gast sucht und wählt. Ist die Verbindung da, erscheint [content]. */
@Composable
fun LinkLobby(
    link: PeerLink,
    title: String,
    icon: ImageVector,
    tint: Color,
    onCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    LaunchedEffect(link) { if (link.phase == PeerLink.Phase.Idle) link.start() }
    DisposableEffect(link) {
        onDispose { if (link.phase != PeerLink.Phase.Connected) link.stop() }
    }
    if (link.phase == PeerLink.Phase.Connected) {
        content()
    } else {
        val cancel by rememberUpdatedState(onCancel)
        BackHandler { link.stop(); cancel() }
        LobbyScreen(link, title, icon, tint) { link.stop(); cancel() }
    }
}

@Composable
private fun LobbyScreen(link: PeerLink, title: String, icon: ImageVector, tint: Color, onCancel: () -> Unit) {
    val phase = link.phase
    val pulsing = phase == PeerLink.Phase.Advertising || phase == PeerLink.Phase.Browsing
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse",
    )
    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = tint)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                Text(
                    title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        if (link.role == PeerLink.Role.HOST) Icons.Rounded.WifiTethering else Icons.Rounded.Search,
                        contentDescription = null, tint = tint,
                        modifier = Modifier.size(64.dp).alpha(if (pulsing) pulse else 1f),
                    )
                    Text(
                        headline(link), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                        color = Theme.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    val detail = detail(link, title)
                    if (detail.isNotEmpty()) {
                        Text(
                            detail, fontSize = 15.sp, lineHeight = 20.sp, color = Theme.secondary,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp),
                        )
                    }
                    if (link.role == PeerLink.Role.GUEST && phase == PeerLink.Phase.Browsing && link.hosts.isNotEmpty()) {
                        Column(
                            Modifier.padding(horizontal = 24.dp).widthIn(max = 480.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (h in link.hosts) HostRow(h, icon, tint) { link.join(h) }
                        }
                    }
                    if (phase is PeerLink.Phase.Failed) {
                        Button(
                            onClick = { link.start() },
                            colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White),
                        ) { Text("Nochmal versuchen", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            Button(
                onClick = onCancel,
                colors = ButtonDefaults.buttonColors(containerColor = tint.copy(alpha = 0.15f), contentColor = tint),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 24.dp),
            ) { Text("Abbrechen", fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable
private fun HostRow(host: PeerLink.Host, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Theme.cell, shape)
            .border(1.dp, Theme.line, shape)
            .bounceClick(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            host.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(4.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Theme.ink.copy(alpha = 0.3f))
    }
}

private fun headline(link: PeerLink): String = when (val p = link.phase) {
    PeerLink.Phase.Idle, PeerLink.Phase.Advertising -> "Warte auf Mitspieler …"
    PeerLink.Phase.Browsing -> if (link.hosts.isEmpty()) "Suche Spiele in der Nähe …" else "Spiel auswählen"
    PeerLink.Phase.Connecting -> "Verbinde …"
    PeerLink.Phase.Connected -> "Verbunden"
    is PeerLink.Phase.Failed -> p.message
}

private fun detail(link: PeerLink, title: String): String = when (link.phase) {
    PeerLink.Phase.Idle, PeerLink.Phase.Advertising ->
        "Dein Gerät heisst «${link.myName}». Der Mitspieler wählt «Beitreten» und tippt auf deinen Namen. " +
            "Beide Geräte müssen im selben WLAN sein, Internet braucht es nicht."
    PeerLink.Phase.Browsing -> "Der Mitspieler muss «$title eröffnen» gewählt haben und im selben WLAN sein."
    else -> ""
}
