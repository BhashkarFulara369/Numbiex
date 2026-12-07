package org.numbiex.project

import io.ktor.http.HttpStatusCode
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.server.application.call
import io.ktor.server.application.Application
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeCommandResult
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeMessageCodec
import org.numbiex.project.arcade.ArcadeRole
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeRoomSnapshotCodec
import org.numbiex.project.arcade.ArcadeRoomState
import org.numbiex.project.arcade.ArcadeLanClient
import java.net.URI
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking

class DesktopArcadeRoomController(private val preferredPort: Int = PORT) : ArcadeRoomController {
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
    private var guestRole: ArcadeRole? = null
    private var guestName = "Player 2"
    private var assignedGuestName: String? = null
    private var hostName = "Host"
    private var hostRole: ArcadeRole? = null
    private var hostReady = false
    private var guestReady = false
    @Volatile private var lastGuestHeartbeat = 0L

    override fun host(game: ArcadeGame, playerName: String) {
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
        val token = ByteArray(24).also(SecureRandom()::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        roomToken = token
        val module: Application.() -> Unit = {
            routing {
                get("/arcade/join") {
                    if (call.request.queryParameters["token"] != roomToken || this@DesktopArcadeRoomController.engine == null) {
                        call.respondText("Room not found", status = HttpStatusCode.NotFound)
                    } else {
                        val requestedName = call.request.queryParameters["name"].orEmpty().take(32).ifBlank { "Player 2" }
                        val joinError = synchronized(this@DesktopArcadeRoomController) {
                            if (assignedGuestName != null && assignedGuestName != requestedName) "Room already has a guest"
                            else {
                            guestName = requestedName
                            assignedGuestName = requestedName
                            lastGuestHeartbeat = System.currentTimeMillis()
                            updateState("Player joined · choose roles, then Ready")
                                null
                            }
                        }
                        if (joinError == null) call.respondText(guestRole!!.name)
                        else call.respondText(joinError, status = HttpStatusCode.Conflict)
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
                        val wire = runCatching { ArcadeMessageCodec.decode(bytes) }.getOrElse {
                            call.respondText("Invalid Arcade command", status = HttpStatusCode.BadRequest)
                            return@post
                        }
                        val result = synchronized(this@DesktopArcadeRoomController) {
                            if (!hostReady || !guestReady) ArcadeCommandResult.ROUND_ENDED
                            else if (wire.roomToken != roomToken || wire.command.role != guestRole) ArcadeCommandResult.WRONG_ROLE
                            else this@DesktopArcadeRoomController.engine?.accept(wire.command) ?: ArcadeCommandResult.ROUND_ENDED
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
            boundPort = server?.engine?.let { activeEngine -> runBlocking { activeEngine.resolvedConnectors() } }
                ?.firstOrNull()?.port
                ?: error("The nearby server did not report its bound port")
        } catch (failure: Throwable) {
            server?.stop(0, 0)
            server = null
            engine = null
            roomToken = null
            mutableState.value = ArcadeRoomState(null, null, status = "Could not start nearby host: ${failure.message ?: "port unavailable"}")
            return
        }
        val invite = "http://${lanAddress()}:${boundPort}/arcade?token=$token"
        mutableState.value = ArcadeRoomState(gameEngine.snapshot, hostRole, invite, false, "Room open · waiting for one player", localIsHost = true)
        hostHeartbeatJob = scope.launch {
            while (engine != null && roomToken == token) {
                delay(900)
                if (mutableState.value.connected && System.currentTimeMillis() - lastGuestHeartbeat > 3_500) {
                    mutableState.value = mutableState.value.copy(connected = false, status = "Player disconnected · round paused until they rejoin")
                }
            }
        }
    }

    override suspend fun join(invitation: String, playerName: String) {
        leave()
        mutableState.value = mutableState.value.copy(status = "Connecting to nearby room…")
        try {
            val uri = URI(invitation.trim())
            require(uri.scheme == "http" && !uri.host.isNullOrBlank()) { "Paste the full http:// invitation address" }
            val query = uri.rawQuery.orEmpty().split('&').mapNotNull { pair ->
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
            mutableState.value = ArcadeRoomState(
                snapshot, role, invitation.trim(), connected = true,
                status = "Connected over local Wi-Fi · ${role.name.lowercase()}",
                hostReady = ready.first, guestReady = ready.second,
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
                    .onSuccess { mutableState.value = mutableState.value.copy(guestReady = true, status = "You are ready · waiting for the host") }
                    .onFailure { markRemoteDisconnected(it.message) }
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
            val command = org.numbiex.project.arcade.ArcadeCommand(
                "desktop-${ids.incrementAndGet()}", current.revision, role, action, current.tick,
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
        if (!mutableState.value.connected || !hostReady || !guestReady || snapshot.phase != org.numbiex.project.arcade.ArcadePhase.RUNNING) return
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
        guestRole = null
        hostRole = null
        assignedGuestName = null
        hostReady = false
        guestReady = false
        mutableState.value = ArcadeRoomState(null, null, status = "No nearby room")
    }

    override fun close() = leave()

    private fun validGuest(token: String?) = token != null && token == roomToken && mutableState.value.connected && guestRole != null && engine != null

    private fun nameFor(role: ArcadeRole) = if (role == hostRole) hostName else guestName

    private fun withPlayerNames(current: org.numbiex.project.arcade.ArcadeSnapshot) = when (current.game) {
        ArcadeGame.GREENHOUSE_SHIFT -> current.copy(operatorName = nameFor(ArcadeRole.OPERATOR), engineerName = nameFor(ArcadeRole.ENGINEER))
        ArcadeGame.PACKET_POST -> current.copy(operatorName = nameFor(ArcadeRole.SENDER), engineerName = nameFor(ArcadeRole.RECEIVER))
    }

    private fun updateState(message: String) {
        val current = engine?.snapshot ?: return
        val connected = mutableState.value.connected || lastGuestHeartbeat > 0
        val hostRoleValue = hostRole
        val status = if (!connected) "Room open · waiting for one player" else message
        mutableState.value = mutableState.value.copy(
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
        remotePollJob = scope.launch {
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
            mutableState.value = mutableState.value.copy(
                snapshot = snapshot,
                connected = true,
                status = if (snapshot.phase == org.numbiex.project.arcade.ArcadePhase.DEBRIEF) "Round complete · both perspectives unlocked"
                    else if (readiness.first && readiness.second) "Both players ready · host advances the round"
                    else "Connected over local Wi-Fi · $remoteName",
                hostReady = readiness.first,
                guestReady = readiness.second,
            )
        }.onFailure { markRemoteDisconnected(it.message) }
    }

    private fun markRemoteDisconnected(detail: String?) {
        mutableState.value = mutableState.value.copy(
            connected = false,
            status = "Disconnected · round paused${detail?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()}",
        )
    }

    private fun startHostServer(module: Application.() -> Unit, port: Int): EmbeddedServer<*, *> {
        val preferred = embeddedServer(CIO, host = "0.0.0.0", port = port, module = module)
        return try {
            preferred.start(wait = false)
            preferred
        } catch (_: Throwable) {
            runCatching { preferred.stop(0, 0) }
            embeddedServer(CIO, host = "0.0.0.0", port = 0, module = module).start(wait = false)
        }
    }

    private fun lanAddress(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .first { it.isSiteLocalAddress && !it.isLoopbackAddress }
            .hostAddress!!
    }.getOrDefault("127.0.0.1")

    private fun gameRole(game: ArcadeGame, first: Boolean) = when (game) {
        ArcadeGame.GREENHOUSE_SHIFT -> if (first) ArcadeRole.OPERATOR else ArcadeRole.ENGINEER
        ArcadeGame.PACKET_POST -> if (first) ArcadeRole.SENDER else ArcadeRole.RECEIVER
    }

    private companion object {
        const val PORT = 38579
        const val MAX_MESSAGE_BYTES = ArcadeEngine.MAX_WIRE_BYTES
    }
}
