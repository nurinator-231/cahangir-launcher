package com.cahangir.launcher.data.flight

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.SystemClock
import com.cahangir.launcher.core.cahangir.UrlConnectionTransport
import com.cahangir.launcher.core.flight.CopilotAddress
import com.cahangir.launcher.core.flight.CopilotApi
import com.cahangir.launcher.core.flight.CopilotError
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.flight.FlightController
import com.cahangir.launcher.core.flight.FlightState
import com.cahangir.launcher.core.flight.MeshConnect
import com.cahangir.launcher.core.flight.MeshSigner
import com.cahangir.launcher.core.flight.ServerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.net.URLConnection

/**
 * Flight Mode's connection to Cahangir Copilot. Polls only between [start] and [stop] (the Flight screen
 * calls them when it is shown and the launcher is resumed): no background work, no service, no wake lock.
 *
 * Two ways in: the phone is paired with the CahangirAI server, so it finds Copilot in the server's device list
 * and signs requests with the server's mesh key (automatic, no code: [connectViaServer]); or the 6-digit code
 * shown by Copilot ([pair]), for a phone that isn't paired with the server.
 */
class FlightRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private val server: (suspend () -> ServerView)? = null,
) {
    private val vault = CopilotVault(context)
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val controller = FlightController(elapsedMs = SystemClock::elapsedRealtime)
    val state: StateFlow<FlightState> = controller.state

    private var loop: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var callback: ConnectivityManager.NetworkCallback? = null

    init {
        applyLink(vault.read())
    }

    private val _auto = MutableStateFlow<AutoState>(AutoState.Idle)
    /** The last automatic (server) connection attempt, for the Connection panel. */
    val auto: StateFlow<AutoState> = _auto.asStateFlow()

    private var lastServerTry = 0L
    private var autoJob: Job? = null

    private fun applyLink(link: CopilotVault.Link?) {
        val api = link?.let { l -> apiFor(l.baseUrl, l, 1024 * 1024, 2_500) }
        controller.configure(api, link?.baseUrl, link?.encrypted ?: false)
    }

    private fun apiFor(baseUrl: String, l: CopilotVault.Link?, maxBytes: Int, timeoutMs: Int): CopilotApi {
        val signer: ((String, String) -> Map<String, String>?)? = l?.takeIf { it.viaServer }?.let { link ->
            { method: String, path: String -> MeshSigner.headers(link.meshKey!!, link.meshDeviceId!!, method, path, System.currentTimeMillis()) }
        }
        return CopilotApi(UrlConnectionTransport(maxResponseBytes = maxBytes, open = ::openOnLocalNetwork), baseUrl, { l?.token }, timeoutMs, signer)
    }

    sealed interface AutoState {
        data object Idle : AutoState
        data object Working : AutoState
        data class Done(val outcome: MeshConnect.Outcome) : AutoState
    }

    /**
     * Finds Copilot through the CahangirAI server and connects with the server's mesh key. Keeps a working
     * 6-digit link untouched unless [replace]. Safe to call often: it is rate-limited unless [force].
     */
    suspend fun connectViaServer(force: Boolean = true, replace: Boolean = false): MeshConnect.Outcome? = withContext(Dispatchers.IO) {
        val ask = server ?: return@withContext null
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastServerTry < SERVER_RETRY_MS) return@withContext null
        lastServerTry = now
        val current = vault.read()
        if (current != null && !current.viaServer && !replace) return@withContext null
        _auto.value = AutoState.Working
        val view = try { ask() } catch (_: Exception) { ServerView.Offline }
        val ready = view as? ServerView.Ready
        val outcome = MeshConnect.choose(view, ready?.mesh?.deviceId) { c ->
            val probeLink = CopilotVault.Link(c.baseUrl, c.encrypted, null, null, ready!!.mesh.key, ready.mesh.deviceId, c.deviceId)
            apiFor(c.baseUrl, probeLink, 64 * 1024, 4_000).health()
        }
        if (outcome is MeshConnect.Outcome.Found && ready != null) {
            val c = outcome.candidate
            val link = CopilotVault.Link(c.baseUrl, c.encrypted, null, null, ready.mesh.key, ready.mesh.deviceId, c.deviceId)
            if (link != current) {
                vault.write(link)
                applyLink(link)
            }
            refresh()
        } else if (ready != null && current?.viaServer == true && current.meshKey != ready.mesh.key) {
            // Copilot is unreachable right now, but keep the current key: it is what Copilot will expect.
            val updated = current.copy(meshKey = ready.mesh.key, meshDeviceId = ready.mesh.deviceId)
            vault.write(updated)
            applyLink(updated)
        }
        _auto.value = AutoState.Done(outcome)
        outcome
    }

    /** A server-route link that Copilot refuses (key rotated) or no longer answers (address changed) heals itself. */
    private fun healServerLink() {
        val link = vault.read() ?: return
        if (!link.viaServer || autoJob?.isActive == true) return
        val s = controller.state.value
        val needs = s.link == CopilotLink.PAIRING_REQUIRED || (s.link == CopilotLink.UNREACHABLE && s.consecutiveFailures >= 3)
        if (needs) autoJob = scope.launch { connectViaServer(force = false) }
    }

    val savedAddress: String? get() = vault.read()?.baseUrl

    /** The current link came from the CahangirAI server (no 6-digit code). */
    val viaServer: Boolean get() = vault.read()?.viaServer == true

    // --- lifecycle -------------------------------------------------------------------------------------
    fun start() {
        if (loop?.isActive == true) return
        controller.setPolling(true)
        registerNetworkCallback()
        // Paired with the server and no Copilot link yet: connect without asking for a code.
        if (vault.read() == null && server != null && autoJob?.isActive != true) {
            autoJob = scope.launch { connectViaServer(force = false) }
        }
        loop = scope.launch(Dispatchers.IO) {
            while (isActive) {
                controller.tick()
                healServerLink()
                val delayMs = controller.nextDelayMs()
                if (delayMs == null) wake.receive() else withTimeoutOrNull(delayMs) { wake.receive() }
            }
        }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        controller.setPolling(false)
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
    }

    /** Try again now (user tap, or a network came up). */
    fun refresh() { wake.trySend(Unit) }

    private fun registerNetworkCallback() {
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
        }
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED).build(), cb)
            callback = cb
        }
    }

    // --- pairing ---------------------------------------------------------------------------------------
    sealed interface PairResult {
        data object Ok : PairResult
        data class InvalidAddress(val problem: CopilotAddress.Problem) : PairResult
        data class Unreachable(val reason: String) : PairResult
        data class NotCopilot(val detail: String) : PairResult
        data class Refused(val code: String, val message: String?) : PairResult
    }

    /**
     * Checks that a Copilot answers at [host]:[port], then exchanges the 6-digit [code] for a device token.
     * If Copilot reports that no token is required (it is this phone's own loopback, e.g. development), the link
     * is saved without one.
     */
    suspend fun pair(host: String, port: String, code: String): PairResult = withContext(Dispatchers.IO) {
        val addr = when (val r = CopilotAddress.parse(host, port)) {
            is CopilotAddress.Result.Rejected -> return@withContext PairResult.InvalidAddress(r.problem)
            is CopilotAddress.Result.Ok -> r
        }
        val transport = UrlConnectionTransport(maxResponseBytes = 64 * 1024, open = ::openOnLocalNetwork)
        val probe = CopilotApi(transport, addr.baseUrl, { null }, timeoutMs = 4_000)
        try {
            val health = probe.health()
            val token = if (!health.authRequired) null else probe.pair(code.filter(Char::isDigit), deviceName()).token
            vault.write(CopilotVault.Link(addr.baseUrl, addr.encrypted, token, null))
            applyLink(vault.read())
            refresh()
            PairResult.Ok
        } catch (e: CopilotError.Unreachable) {
            PairResult.Unreachable(e.reason)
        } catch (e: CopilotError.BadResponse) {
            PairResult.NotCopilot(e.detail)
        } catch (e: CopilotError.Refused) {
            PairResult.Refused(e.code, e.serverMessage)
        } catch (e: CopilotError) {
            PairResult.NotCopilot(e.message ?: "error")
        }
    }

    /** Forgets the address and token on this phone (remove the phone in Copilot's Settings as well). */
    suspend fun forget() = withContext(Dispatchers.IO) {
        vault.write(null)
        applyLink(null)
        lastServerTry = SystemClock.elapsedRealtime()   // don't reconnect by itself right after "Forget"
        _auto.value = AutoState.Idle
    }

    companion object {
        /** Automatic server lookups at most this often (a tap on "Connect via server" always tries). */
        const val SERVER_RETRY_MS = 60_000L
    }

    private fun deviceName(): String = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }
        .joinToString(" ").replaceFirstChar { it.uppercase() }.take(40)

    // --- network selection ------------------------------------------------------------------------------
    /**
     * Opens the connection on the network that actually contains the Copilot address. Android keeps mobile data
     * as the default network while a Wi-Fi has no internet (e.g. the ESP32's own access point), and a private
     * 192.168.x.y address would then be tried over mobile data and fail. Falls back to the default network.
     */
    private fun openOnLocalNetwork(url: URL): URLConnection {
        val target = runCatching { InetAddress.getByName(url.host) }.getOrNull()
        val network = target?.let(::networkContaining)
        return network?.openConnection(url) ?: url.openConnection()
    }

    private fun networkContaining(target: InetAddress): Network? {
        if (target !is Inet4Address || target.isLoopbackAddress) return null
        @Suppress("DEPRECATION")
        val networks = cm.allNetworks
        return networks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstOrNull false
            val lp = cm.getLinkProperties(n) ?: return@firstOrNull false
            lp.linkAddresses.any { la -> la.address is Inet4Address && sameSubnet(la.address.address, target.address, la.prefixLength) }
        }
    }

    private fun sameSubnet(a: ByteArray, b: ByteArray, prefix: Int): Boolean {
        if (prefix !in 1..32) return false
        val ia = ((a[0].toInt() and 255) shl 24) or ((a[1].toInt() and 255) shl 16) or ((a[2].toInt() and 255) shl 8) or (a[3].toInt() and 255)
        val ib = ((b[0].toInt() and 255) shl 24) or ((b[1].toInt() and 255) shl 16) or ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255)
        val mask = if (prefix == 32) -1 else ((-1) shl (32 - prefix))
        return (ia and mask) == (ib and mask)
    }
}
