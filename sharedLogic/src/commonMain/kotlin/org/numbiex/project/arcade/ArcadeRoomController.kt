package org.numbiex.project.arcade

import kotlinx.coroutines.flow.StateFlow

data class ArcadeRoomState(
    val snapshot: ArcadeSnapshot?,
    val localRole: ArcadeRole?,
    val invitation: String? = null,
    val connected: Boolean = false,
    val status: String = "",
    val hostReady: Boolean = false,
    val guestReady: Boolean = false,
    val localIsHost: Boolean = false,
)

interface ArcadeRoomController {
    val state: StateFlow<ArcadeRoomState>

    fun host(
        game: ArcadeGame,
        playerName: String,
    )

    suspend fun join(
        invitation: String,
        playerName: String,
    )

    fun submit(action: ArcadeAction)

    fun ready()

    fun advance()

    fun rematch(swapRoles: Boolean)

    fun leave()

    fun close()
}
