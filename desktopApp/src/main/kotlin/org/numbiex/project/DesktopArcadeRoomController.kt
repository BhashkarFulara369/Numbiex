package org.numbiex.project

import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeCommandResult
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeLanClient
import org.numbiex.project.arcade.ArcadeMessageCodec
import org.numbiex.project.arcade.ArcadeRole
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeRoomSnapshotCodec
import org.numbiex.project.arcade.ArcadeRoomState
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import io.ktor.client.engine.cio.CIO as ClientCIO

class DesktopArcadeRoomController(
    private val preferredPort: Int = PORT,
) : ArcadeRoomController {
    private val mutableState = MutableStateFlow(ArcadeRoomState(null, null, status = "No nearby room"))
    override val state: StateFlow<ArcadeRoomState> = mutableState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ids = AtomicLong()
    private var engine: ArcadeEngine? = null
    private var server: EmbeddedServer<*, *>? = null
    private var hostHeartbeatJob: kotlinx.coroutines.Job? = null
    private var remotePollJob: kotlinx.coroutines.Job? = null
    private var remoteHttp: HttpClient? = null
    private var remoteClient: ArcadeLanClient? = null
    private var remoteBaseUrl: String? = null
    private var remoteToken: String? = null
    private var remoteName: String = "Player 2"
    private var boundPort: Int? = null
    private var roomToken: String? = null
    private var inviteAddress: String? = null
    private var guestRole: ArcadeRole? = null
    private var guestName = "Player 2"
    private var assignedGuestName: String? = null
    private var hostName = "Host"
    private var hostRole: ArcadeRole? = null
    private var hostReady = false
    private var guestReady = false

    @Volatile private var lastGuestHeartbeat = 0L

    override fun host(
        game: ArcadeGame,
        playerName: String,
    ) {
        close()
        val gameEngine = ArcadeEngine.host(game, SecureRandom().nextLong(), playerName.take(32))
        engine = gameEngine
        hostName = playerName.take(32).ifBlank { "Host" }
        hostRole = gameRole(game, first = true)
        guestRole = gameRole(game, first = false)
        hostReady = false
        guestReady = false
        guestName = "Player 2"
        assignedGuestName = null
        inviteAddress = null
        val token = ByteArray(24).also(SecureRandom()::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        roomToken = token
        val module: Application.() -> Unit = {
            routing {
                get("/arcade") {
                    val invitation = inviteAddress
                    if (call.request.queryParameters["token"] != roomToken || this@DesktopArcadeRoomController.engine == null ||
                        invitation == null
                    ) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        call.respondText(inviteLandingPage(invitation), ContentType.Text.Html)
                    }
                }
                get("/arcade/join") {
                    if (call.request.queryParameters["token"] != roomToken || this@DesktopArcadeRoomController.engine == null) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        val requestedName =
                            call.request.queryParameters["name"]
                                .orEmpty()
                                .take(32)
                                .ifBlank { "Player 2" }
                        val joinError =
                            synchronized(this@DesktopArcadeRoomController) {
                                if (assignedGuestName != null && assignedGuestName != requestedName) {
                                    "Room already has a guest"
                                } else {
                                    guestName = requestedName
                                    assignedGuestName = requestedName
                                    lastGuestHeartbeat = System.currentTimeMillis()
                                    updateState("Player joined · choose roles, then Ready")
                                    null
                                }
                            }
                        if (joinError == null) {
                            call.respondText(guestRole!!.name)
                        } else {
                            call.respondText(joinError, status = HttpStatusCode.Conflict)
                        }
                    }
                }
                get("/arcade/state") {
                    if (!validGuest(call.request.queryParameters["token"])) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        lastGuestHeartbeat = System.currentTimeMillis()
                        val current = synchronized(this@DesktopArcadeRoomController) { this@DesktopArcadeRoomController.engine!!.snapshot }
                        call.respondBytes(ArcadeRoomSnapshotCodec.encode(withPlayerNames(current), guestRole!!))
                    }
                }
                get("/arcade/status") {
                    if (!validGuest(call.request.queryParameters["token"])) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        call.respondText("$hostReady,$guestReady")
                    }
                }
                post("/arcade/command") {
                    if (!validGuest(call.request.queryParameters["token"])) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        val bytes = call.receiveText().encodeToByteArray()
                        if (bytes.size > MAX_MESSAGE_BYTES) {
                            call.respondText("Arcade command is too large", status = HttpStatusCode.PayloadTooLarge)
                            return@post
                        }
                        val wire =
                            runCatching { ArcadeMessageCodec.decode(bytes) }.getOrElse {
                                call.respondText("Invalid Arcade command", status = HttpStatusCode.BadRequest)
                                return@post
                            }
                        val result =
                            synchronized(this@DesktopArcadeRoomController) {
                                if (!hostReady || !guestReady) {
                                    ArcadeCommandResult.ROUND_ENDED
                                } else if (wire.roomToken != roomToken || wire.command.role != guestRole) {
                                    ArcadeCommandResult.WRONG_ROLE
                                } else {
                                    this@DesktopArcadeRoomController.engine?.accept(wire.command) ?: ArcadeCommandResult.ROUND_ENDED
                                }
                            }
                        updateState("Guest command: ${result.name.lowercase()}")
                        call.respondText(result.name)
                    }
                }
                post("/arcade/ready") {
                    if (!validGuest(call.request.queryParameters["token"])) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        val role = call.request.queryParameters["role"]?.let { runCatching { ArcadeRole.valueOf(it) }.getOrNull() }
                        if (role != guestRole) {
                            call.respondText("Wrong room role", status = HttpStatusCode.Forbidden)
                        } else {
                            guestReady = true
                            updateState(if (hostReady) "Both players ready · round can begin" else "Guest ready · waiting for host")
                            call.respondText("READY")
                        }
                    }
                }
            }
        }
        try {
            server = startHostServer(module, preferredPort)
            boundPort = server
                ?.engine
                ?.let { activeEngine -> runBlocking { activeEngine.resolvedConnectors() } }
                ?.firstOrNull()
                ?.port
                ?: error("The nearby server did not report its bound port")
        } catch (failure: Throwable) {
            server?.stop(0, 0)
            server = null
            engine = null
            roomToken = null
            mutableState.value =
                ArcadeRoomState(null, null, status = "Could not start nearby host: ${failure.message ?: "port unavailable"}")
            return
        }
        val address =
            lanAddress() ?: run {
                leave()
                mutableState.value = ArcadeRoomState(null, null, status = "Could not find an active Wi-Fi or Ethernet IPv4 address")
                return
            }
        val invite = "http://$address:$boundPort/arcade?token=$token"
        inviteAddress = invite
        mutableState.value =
            ArcadeRoomState(gameEngine.snapshot, hostRole, invite, false, "Room open · waiting for one player", localIsHost = true)
        hostHeartbeatJob =
            scope.launch {
                while (engine != null && roomToken == token) {
                    delay(900)
                    if (mutableState.value.connected && System.currentTimeMillis() - lastGuestHeartbeat > 3_500) {
                        mutableState.value =
                            mutableState.value.copy(connected = false, status = "Player disconnected · round paused until they rejoin")
                    }
                }
            }
    }

    override suspend fun join(
        invitation: String,
        playerName: String,
    ) {
        leave()
        mutableState.value = mutableState.value.copy(status = "Connecting to nearby room…")
        try {
            val uri = URI(invitation.trim())
            require(uri.scheme == "http" && !uri.host.isNullOrBlank()) { "Paste the full http:// invitation address" }
            val query =
                uri.rawQuery
                    .orEmpty()
                    .split('&')
                    .mapNotNull { pair ->
                        val values = pair.split('=', limit = 2)
                        if (values.size == 2) values[0] to java.net.URLDecoder.decode(values[1], Charsets.UTF_8.name()) else null
                    }.toMap()
            val inviteToken = query["token"] ?: error("Invitation token is missing")
            val base = "${uri.scheme}://${uri.host}:${if (uri.port < 0) 80 else uri.port}"
            val http = HttpClient(ClientCIO)
            val client = ArcadeLanClient(http)
            val cleanName = playerName.take(32).ifBlank { "Player 2" }
            val role = client.join(base, inviteToken, cleanName)
            val snapshot = client.state(base, inviteToken).first
            val ready = client.readyStatus(base, inviteToken)
            remoteHttp = http
            remoteClient = client
            remoteBaseUrl = base
            remoteToken = inviteToken
            remoteName = cleanName
            mutableState.value =
                ArcadeRoomState(
                    snapshot,
                    role,
                    invitation.trim(),
                    connected = true,
                    status = "Connected over local Wi-Fi · ${role.name.lowercase()}",
                    hostReady = ready.first,
                    guestReady = ready.second,
                )
            startRemotePolling()
        } catch (failure: Throwable) {
            remoteHttp?.close()
            remoteHttp = null
            remoteClient = null
            remoteBaseUrl = null
            remoteToken = null
            mutableState.value = mutableState.value.copy(connected = false, status = failure.message ?: "Could not join the room")
        }
    }

    override fun ready() {
        if (remoteBaseUrl != null) {
            val base = remoteBaseUrl ?: return
            val token = remoteToken ?: return
            val role = mutableState.value.localRole ?: return
            scope.launch {
                runCatching { remoteClient?.ready(base, token, role) }
                    .onSuccess {
                        mutableState.value =
                            mutableState.value.copy(guestReady = true, status = "You are ready · waiting for the host")
                    }.onFailure { markRemoteDisconnected(it.message) }
            }
            return
        }
        if (!mutableState.value.connected) return
        hostReady = true
        updateState(if (guestReady) "Both players ready · round can begin" else "You are ready · waiting for the other player")
    }

    override fun submit(action: ArcadeAction) {
        if (remoteBaseUrl != null) {
            val current = mutableState.value.snapshot ?: return
            val role = mutableState.value.localRole ?: return
            val base = remoteBaseUrl ?: return
            val token = remoteToken ?: return
            val command =
                org.numbiex.project.arcade.ArcadeCommand(
                    "desktop-${ids.incrementAndGet()}",
                    current.revision,
                    role,
                    action,
                    current.tick,
                )
            scope.launch {
                runCatching { remoteClient?.submit(base, token, command) }
                    .onSuccess { refreshRemote() }
                    .onFailure { markRemoteDisconnected(it.message) }
            }
            return
        }
        val current = engine ?: return
        val role = hostRole ?: return
        val snapshot = current.snapshot
        if (!mutableState.value.connected || !hostReady || !guestReady ||
            snapshot.phase != org.numbiex.project.arcade.ArcadePhase.RUNNING
        ) {
            return
        }
        val result = current.accept(current.command("host-${ids.incrementAndGet()}", role, action))
        updateState("${role.name.lowercase().replaceFirstChar(Char::uppercase)} action · ${result.name.lowercase()}")
    }

    override fun advance() {
        if (remoteBaseUrl != null) {
            mutableState.value = mutableState.value.copy(status = "The host advances the shared round")
            return
        }
        val current = engine ?: return
        if (!mutableState.value.connected || !hostReady || !guestReady) return
        current.advanceTick()
        updateState(if (current.snapshot.phase.name == "DEBRIEF") "Round complete" else "Moment ${current.snapshot.tick}")
    }

    override fun rematch(swapRoles: Boolean) {
        if (remoteBaseUrl != null) {
            mutableState.value = mutableState.value.copy(status = "Waiting for the host to start the rematch")
            return
        }
        val old = engine ?: return
        val previousGuestRole = guestRole ?: return
        val nextHostRole = if (swapRoles) previousGuestRole else hostRole ?: return
        val nextGuestRole = if (swapRoles) hostRole ?: return else previousGuestRole
        engine = ArcadeEngine.host(old.snapshot.game, SecureRandom().nextLong(), hostName, guestName)
        hostRole = nextHostRole
        guestRole = nextGuestRole
        hostReady = false
        guestReady = false
        updateState("Rematch ready · both players choose Ready")
    }

    override fun leave() {
        hostHeartbeatJob?.cancel()
        hostHeartbeatJob = null
        remotePollJob?.cancel()
        remotePollJob = null
        remoteHttp?.close()
        remoteHttp = null
        remoteClient = null
        remoteBaseUrl = null
        remoteToken = null
        server?.stop(250, 500)
        server = null
        boundPort = null
        engine = null
        roomToken = null
        inviteAddress = null
        guestRole = null
        hostRole = null
        assignedGuestName = null
        hostReady = false
        guestReady = false
        mutableState.value = ArcadeRoomState(null, null, status = "No nearby room")
    }

    override fun close() = leave()

    private fun validGuest(token: String?) =
        token != null && token == roomToken && mutableState.value.connected && guestRole != null && engine != null

    private fun nameFor(role: ArcadeRole) = if (role == hostRole) hostName else guestName

    private fun withPlayerNames(current: org.numbiex.project.arcade.ArcadeSnapshot) =
        when (current.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                current.copy(
                    operatorName = nameFor(ArcadeRole.OPERATOR),
                    engineerName = nameFor(ArcadeRole.ENGINEER),
                )
            }

            ArcadeGame.PACKET_POST -> {
                current.copy(operatorName = nameFor(ArcadeRole.SENDER), engineerName = nameFor(ArcadeRole.RECEIVER))
            }
        }

    private fun updateState(message: String) {
        val current = engine?.snapshot ?: return
        val connected = mutableState.value.connected || lastGuestHeartbeat > 0
        val hostRoleValue = hostRole
        val status = if (!connected) "Room open · waiting for one player" else message
        mutableState.value =
            mutableState.value.copy(
                snapshot = withPlayerNames(current),
                connected = connected,
                status = status,
                localRole = hostRoleValue,
                hostReady = hostReady,
                guestReady = guestReady,
            )
    }

    private fun startRemotePolling() {
        remotePollJob?.cancel()
        remotePollJob =
            scope.launch {
                while (remoteBaseUrl != null) {
                    delay(500)
                    refreshRemote()
                }
            }
    }

    private suspend fun refreshRemote() {
        val base = remoteBaseUrl ?: return
        val token = remoteToken ?: return
        runCatching {
            val snapshot = remoteClient!!.state(base, token).first
            snapshot to remoteClient!!.readyStatus(base, token)
        }.onSuccess { (snapshot, readiness) ->
            mutableState.value =
                mutableState.value.copy(
                    snapshot = snapshot,
                    connected = true,
                    status =
                        if (snapshot.phase == org.numbiex.project.arcade.ArcadePhase.DEBRIEF) {
                            "Round complete · both perspectives unlocked"
                        } else if (readiness.first && readiness.second) {
                            "Both players ready · host advances the round"
                        } else {
                            "Connected over local Wi-Fi · $remoteName"
                        },
                    hostReady = readiness.first,
                    guestReady = readiness.second,
                )
        }.onFailure { markRemoteDisconnected(it.message) }
    }

    private fun markRemoteDisconnected(detail: String?) {
        mutableState.value =
            mutableState.value.copy(
                connected = false,
                status = "Disconnected · round paused${detail?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()}",
            )
    }

    private fun startHostServer(
        module: Application.() -> Unit,
        port: Int,
    ): EmbeddedServer<*, *> {
        val preferred = embeddedServer(CIO, host = "0.0.0.0", port = port, module = module)
        return try {
            preferred.start(wait = false)
            preferred
        } catch (_: Throwable) {
            runCatching { preferred.stop(0, 0) }
            embeddedServer(CIO, host = "0.0.0.0", port = 0, module = module).start(wait = false)
        }
    }

    private fun lanAddress(): String? =
        runCatching {
            NetworkInterface
                .getNetworkInterfaces()
                .toList()
                .asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .filterNot(::isVirtualAdapter)
                .flatMap { network ->
                    val priority = interfacePriority(network)
                    network.inetAddresses
                        .toList()
                        .filterIsInstance<Inet4Address>()
                        .filter(::isPrivateIpv4)
                        .map { priority to it.hostAddress }
                }.sortedWith(compareBy<Pair<Int, String>> { it.first }.thenBy { it.second })
                .firstOrNull()
                ?.second
        }.getOrNull()

    private fun isVirtualAdapter(network: NetworkInterface): Boolean {
        val label = "${network.name} ${network.displayName}".lowercase()
        return listOf(
            "virtual",
            "vethernet",
            "hyper-v",
            "wsl",
            "vpn",
            "vmware",
            "virtualbox",
            "tap-",
            "tun",
            "loopback",
            "docker",
            "bluetooth",
            "teredo",
        ).any { label.contains(it) }
    }

    private fun interfacePriority(network: NetworkInterface): Int {
        val label = "${network.name} ${network.displayName}".lowercase()
        return when {
            listOf("wi-fi", "wifi", "wlan", "wireless").any(label::contains) -> 0
            listOf("ethernet", "wired", "lan").any(label::contains) -> 1
            else -> 2
        }
    }

    private fun isPrivateIpv4(address: Inet4Address): Boolean {
        val octets = address.address.map { it.toInt() and 0xff }
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
    }

    private fun inviteLandingPage(invitation: String): String {
        val safeInvitation =
            invitation
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Join a Numbiex Arcade room</title>
              <style>
                body { margin: 0; padding: 24px; background: #f4f1e9; color: #242521; font: 16px system-ui, sans-serif; }
                main { max-width: 560px; margin: 8vh auto; padding: 24px; border-radius: 20px; background: white; }
                h1 { margin-top: 0; font-size: 1.6rem; }
                li { margin: 12px 0; }
                input { box-sizing: border-box; width: 100%; padding: 12px; border: 1px solid #b8b8b2; border-radius: 8px; font: 14px monospace; }
                .hint { color: #60645f; }
              </style>
            </head>
            <body><main>
              <h1>Join a Numbiex Arcade room</h1>
              <p>This invite works while your phone and the host PC are on the same Wi-Fi network.</p>
              <ol>
                <li>Tap <strong>Open Numbiex</strong> to open the Android join screen with this invite filled in.</li>
                <li>If Numbiex is not installed or the button does not open it, copy the invitation below and paste it under <strong>Arcade → Join a friend</strong>.</li>
                <li>Tap <strong>Join room</strong>.</li>
              </ol>
              <p><a href="#" onclick="location.href='numbiex://arcade/join?invite='+encodeURIComponent(document.getElementById('invite').value);return false;">Open Numbiex</a></p>
              <label for="invite">Invitation address</label>
              <input id="invite" value="$safeInvitation" readonly onclick="this.select()">
              <p class="hint">Tap the address to select and copy it. Both devices must use the same Wi-Fi. If the app cannot connect, allow Numbiex through Windows Defender Firewall on Private networks.</p>
            </main></body>
            </html>
            """.trimIndent()
    }

    private fun gameRole(
        game: ArcadeGame,
        first: Boolean,
    ) = when (game) {
        ArcadeGame.GREENHOUSE_SHIFT -> if (first) ArcadeRole.OPERATOR else ArcadeRole.ENGINEER
        ArcadeGame.PACKET_POST -> if (first) ArcadeRole.SENDER else ArcadeRole.RECEIVER
    }

    private companion object {
        const val PORT = 38579
        const val MAX_MESSAGE_BYTES = ArcadeEngine.MAX_WIRE_BYTES
    }
}
