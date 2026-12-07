package org.numbiex.project.arcade

enum class ArcadeGame { GREENHOUSE_SHIFT, PACKET_POST }

enum class ArcadeRole { OPERATOR, ENGINEER, SENDER, RECEIVER }

enum class ArcadePhase { LOBBY, RUNNING, DEBRIEF, CLOSED }

enum class ArcadeConnection { PRACTICE, LAN }

sealed interface ArcadeAction {
    data class SetFan(
        val enabled: Boolean,
    ) : ArcadeAction

    data class SetMist(
        val enabled: Boolean,
    ) : ArcadeAction

    data object CheckProbe : ArcadeAction

    data class SetTransmitEvery(
        val ticks: Int,
    ) : ArcadeAction

    data class SetFreshnessLimit(
        val ticks: Int,
    ) : ArcadeAction

    data object RequestFreshReading : ArcadeAction

    data class SendSignal(
        val text: String,
    ) : ArcadeAction
}

data class ArcadeCommand(
    val commandId: String,
    val expectedRevision: Long,
    val role: ArcadeRole,
    val action: ArcadeAction,
    val acceptedAtTick: Int,
)

data class ArcadeTimelineEvent(
    val tick: Int,
    val kind: String,
    val message: String,
    val value: Double? = null,
    val audience: Set<ArcadeRole>? = null,
)

data class ArcadeSnapshot(
    val game: ArcadeGame,
    val seed: Long,
    val connection: ArcadeConnection,
    val phase: ArcadePhase,
    val tick: Int,
    val revision: Long,
    val playerRole: ArcadeRole?,
    val operatorName: String,
    val engineerName: String,
    val fanOn: Boolean,
    val mistOn: Boolean,
    val greenhouseTemperature: Double,
    val primaryTemperature: Double,
    val backupTemperature: Double,
    val primaryFrozen: Boolean,
    val probeChecked: Boolean,
    val transmitEveryTicks: Int,
    val freshnessLimitTicks: Int,
    val lastReceivedTemperature: Double?,
    val lastReceivedTick: Int?,
    val freshRequestPending: Boolean,
    val lostPacketTicks: Set<Int>,
    val inRangeTicks: Int,
    val timeline: List<ArcadeTimelineEvent>,
    val acceptedCommands: List<ArcadeCommand>,
    val seenCommandIds: Set<String>,
)

enum class ArcadeCommandResult { ACCEPTED, DUPLICATE, WRONG_ROLE, STALE_REVISION, ROUND_ENDED, INVALID }
