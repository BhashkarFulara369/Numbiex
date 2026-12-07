package org.numbiex.project

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeCommandResult
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeLanClient
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeRoomState
import java.net.URI
import java.util.concurrent.atomic.AtomicLong

class AndroidArcadeRoomController(
    private val http: HttpClient = HttpClient(Android),
) : ArcadeRoomController {
    private val mutableState = MutableStateFlow(ArcadeRoomState(null, null, status = "Join a Windows host over local Wi-Fi"))
    override val state: StateFlow<ArcadeRoomState> = mutableState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = ArcadeLanClient(http)
    private val commandIds = AtomicLong()
    private var pollJob: Job? = null
    private var baseUrl: String? = null
    private var token: String? = null
    private var name: String = "Player 2"

    override fun host(
        game: ArcadeGame,
        playerName: String,
    ) {
        mutableState.value = mutableState.value.copy(status = "Start Host nearby on the Windows app, then paste its invitation here")
    }

    override suspend fun join(
        invitation: String,
        playerName: String,
    ) {
        runCatching {
            val uri = URI(invitation.trim())
            require(uri.scheme == "http" && !uri.host.isNullOrBlank()) { "Use the full http:// address shown by the Windows host" }
            val query =
                uri.rawQuery
                    .orEmpty()
                    .split('&')
                    .mapNotNull { pair ->
                        val parts = pair.split('=', limit = 2)
                        if (parts.size == 2) parts[0] to java.net.URLDecoder.decode(parts[1], Charsets.UTF_8.name()) else null
                    }.toMap()
            val inviteToken = query["token"] ?: error("Invitation token is missing")
            val base = "${uri.scheme}://${uri.host}:${if (uri.port < 0) 80 else uri.port}"
            mutableState.value = ArcadeRoomState(null, null, status = "Connecting to nearby room…")
            val role = client.join(base, inviteToken, playerName.take(32).ifBlank { "Player 2" })
            baseUrl = base
            token = inviteToken
            name = playerName.take(32).ifBlank { "Player 2" }
            val current = client.state(base, inviteToken).first
            val readiness = client.readyStatus(base, inviteToken)
            mutableState.value =
                ArcadeRoomState(
                    current,
                    role,
                    invitation = invitation.trim(),
                    connected = true,
                    status = "Connected over local Wi-Fi · ${role.name.lowercase()}",
                    hostReady = readiness.first,
                    guestReady = readiness.second,
                )
            startPolling()
        }.onFailure { error ->
            mutableState.value = mutableState.value.copy(connected = false, status = error.message ?: "Could not join the room")
        }
    }

    override fun submit(action: ArcadeAction) {
        val current = mutableState.value.snapshot ?: return
        val role = mutableState.value.localRole ?: return
        val base = baseUrl ?: return
        val inviteToken = token ?: return
        val command =
            org.numbiex.project.arcade.ArcadeCommand(
                commandId = "phone-${commandIds.incrementAndGet()}",
                expectedRevision = current.revision,
                role = role,
                action = action,
                acceptedAtTick = current.tick,
            )
        scope.launch {
            runCatching { client.submit(base, inviteToken, command) }
                .onSuccess { result ->
                    if (result == ArcadeCommandResult.ACCEPTED) {
                        refresh()
                    } else {
                        mutableState.value =
                            mutableState.value.copy(status = "Action was ${result.name.lowercase()} · reconnect if the host has moved on")
                    }
                }.onFailure { error -> markDisconnected(error.message) }
        }
    }

    override fun advance() {
        mutableState.value = mutableState.value.copy(status = "The Windows host advances the shared round")
    }

    override fun rematch(swapRoles: Boolean) {
        mutableState.value =
            mutableState.value.copy(
                status = if (swapRoles) "Waiting for the host to swap roles and restart" else "Waiting for the host to start a rematch",
            )
    }

    override fun ready() {
        val base = baseUrl ?: return
        val inviteToken = token ?: return
        val role = mutableState.value.localRole ?: return
        scope.launch {
            runCatching { client.ready(base, inviteToken, role) }
                .onSuccess {
                    mutableState.value =
                        mutableState.value.copy(guestReady = true, status = "You are ready · waiting for the Windows host")
                }.onFailure { markDisconnected(it.message) }
        }
    }

    override fun leave() {
        pollJob?.cancel()
        pollJob = null
        baseUrl = null
        token = null
        mutableState.value = ArcadeRoomState(null, null, status = "Nearby room closed")
    }

    override fun close() {
        leave()
        scope.cancel()
        http.close()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob =
            scope.launch {
                while (true) {
                    delay(500)
                    refresh()
                }
            }
    }

    private suspend fun refresh() {
        val base = baseUrl ?: return
        val inviteToken = token ?: return
        runCatching { client.state(base, inviteToken) }
            .onSuccess { (snapshot, role) ->
                val readiness = runCatching { client.readyStatus(base, inviteToken) }.getOrDefault(false to false)
                mutableState.value =
                    ArcadeRoomState(
                        snapshot,
                        role,
                        invitation = mutableState.value.invitation,
                        connected = true,
                        status =
                            if (snapshot.phase.name ==
                                "DEBRIEF"
                            ) {
                                "Round complete · both perspectives unlocked"
                            } else if (readiness.first &&
                                readiness.second
                            ) {
                                "Both players ready · host advances the round"
                            } else {
                                "Connected over local Wi-Fi · ${role.name.lowercase()}"
                            },
                        hostReady = readiness.first,
                        guestReady = readiness.second,
                    )
            }.onFailure { markDisconnected(it.message) }
    }

    private fun markDisconnected(detail: String?) {
        mutableState.value =
            mutableState.value.copy(
                connected = false,
                status =
                    if (detail?.contains("Room not found", ignoreCase = true) ==
                        true
                    ) {
                        "Room ended by host · return to Arcade home"
                    } else {
                        "Disconnected · round paused · reconnect to the same invite${detail?.takeIf(
                            String::isNotBlank,
                        )?.let { " ($it)" }.orEmpty()}"
                    },
            )
    }
}
