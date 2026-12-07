package org.numbiex.project.arcade

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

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

data class ArcadeRoundOutcome(
    val score: Int,
    val stars: Int,
    val headline: String,
    val detail: String,
)

object ArcadeRoundScoring {
    fun evaluate(snapshot: ArcadeSnapshot): ArcadeRoundOutcome =
        when (snapshot.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                val score = (snapshot.inRangeTicks * 10 + if (snapshot.probeChecked) 20 else 0).coerceIn(0, 100)
                val headline =
                    when {
                        score >= 90 -> "Greenhouse protected!"
                        score >= 65 -> "A strong recovery"
                        else -> "Try a different plan"
                    }
                ArcadeRoundOutcome(
                    score = score,
                    stars = stars(score),
                    headline = headline,
                    detail =
                        "The air stayed comfortable for ${snapshot.inRangeTicks} of 8 moments. " +
                            if (snapshot.probeChecked) {
                                "Your team also found the stuck thermometer."
                            } else {
                                "The stuck thermometer was not checked."
                            },
                )
            }

            ArcadeGame.PACKET_POST -> {
                val received = snapshot.timeline.count { it.kind == "packet_received" }
                val lost = snapshot.lostPacketTicks.size
                val staleMoments =
                    snapshot.timeline
                        .filter { it.kind == "stale" }
                        .map { it.tick }
                        .distinct()
                        .size
                val transmissions = received + lost
                val requestedFresh =
                    snapshot.acceptedCommands.any { it.action == ArcadeAction.RequestFreshReading } &&
                        snapshot.timeline.any {
                            it.kind == "packet_received" &&
                                it.tick >
                                (
                                    snapshot.acceptedCommands
                                        .lastOrNull { c ->
                                            c.action == ArcadeAction.RequestFreshReading
                                        }?.acceptedAtTick
                                        ?: Int.MAX_VALUE
                                )
                        }
                val score =
                    (
                        70 + received * 6 - lost * 15 - staleMoments * 6 - (transmissions - 4).coerceAtLeast(0) * 3 +
                            if (requestedFresh) 8 else 0
                    ).coerceIn(0, 100)
                ArcadeRoundOutcome(
                    score = score,
                    stars = stars(score),
                    headline = if (score >= 70) "Reliable delivery!" else "The receiver needed fresher data",
                    detail = "$received messages arrived, $lost were lost, and the receiver spotted stale data $staleMoments times.",
                )
            }
        }

    private fun stars(score: Int) =
        when {
            score >= 85 -> 3
            score >= 65 -> 2
            else -> 1
        }
}

data class ArcadeRoleView(
    val role: ArcadeRole,
    val tick: Int,
    val phase: ArcadePhase,
    val fanOn: Boolean? = null,
    val mistOn: Boolean? = null,
    val primaryTemperature: Double? = null,
    val backupTemperature: Double? = null,
    val primaryFresh: Boolean? = null,
    val probeChecked: Boolean? = null,
    val greenhouseTemperature: Double? = null,
    val lastReceivedTemperature: Double? = null,
    val readingAgeTicks: Int? = null,
    val stale: Boolean? = null,
    val transmitEveryTicks: Int? = null,
    val freshnessLimitTicks: Int? = null,
    val timeline: List<ArcadeTimelineEvent>,
)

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

enum class ArcadeCommandResult { ACCEPTED, DUPLICATE, WRONG_ROLE, STALE_REVISION, ROUND_ENDED, INVALID }

/** Deterministic game rules. Tick advancement receives no wall-clock input. */
class ArcadeEngine private constructor(
    private var current: ArcadeSnapshot,
    private val practicePlayerRole: ArcadeRole?,
) {
    val snapshot: ArcadeSnapshot get() = current

    fun command(
        commandId: String,
        role: ArcadeRole,
        action: ArcadeAction,
    ) = ArcadeCommand(commandId, current.revision, role, action, current.tick)

    fun roleView(role: ArcadeRole): ArcadeRoleView =
        when (current.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                if (role == ArcadeRole.OPERATOR) {
                    ArcadeRoleView(
                        role = role,
                        tick = current.tick,
                        phase = current.phase,
                        fanOn = current.fanOn,
                        mistOn = current.mistOn,
                        greenhouseTemperature = current.greenhouseTemperature,
                        timeline = visibleTimeline(role),
                    )
                } else {
                    ArcadeRoleView(
                        role = role,
                        tick = current.tick,
                        phase = current.phase,
                        primaryTemperature = current.primaryTemperature,
                        backupTemperature = current.backupTemperature,
                        primaryFresh = !current.primaryFrozen,
                        probeChecked = current.probeChecked,
                        timeline = visibleTimeline(role),
                    )
                }
            }

            ArcadeGame.PACKET_POST -> {
                if (role == ArcadeRole.SENDER) {
                    ArcadeRoleView(
                        role = role,
                        tick = current.tick,
                        phase = current.phase,
                        transmitEveryTicks = current.transmitEveryTicks,
                        timeline = visibleTimeline(role),
                    )
                } else {
                    val age = current.lastReceivedTick?.let { current.tick - it }
                    ArcadeRoleView(
                        role = role,
                        tick = current.tick,
                        phase = current.phase,
                        lastReceivedTemperature = current.lastReceivedTemperature,
                        readingAgeTicks = age,
                        stale = age?.let { it > current.freshnessLimitTicks },
                        freshnessLimitTicks = current.freshnessLimitTicks,
                        timeline = visibleTimeline(role),
                    )
                }
            }
        }

    fun accept(command: ArcadeCommand): ArcadeCommandResult {
        if (command.commandId.isBlank() || command.commandId.length > MAX_COMMAND_ID) return ArcadeCommandResult.INVALID
        if (command.commandId in current.seenCommandIds) return ArcadeCommandResult.DUPLICATE
        if (current.phase != ArcadePhase.RUNNING) return ArcadeCommandResult.ROUND_ENDED
        if (command.expectedRevision != current.revision ||
            command.acceptedAtTick != current.tick
        ) {
            return ArcadeCommandResult.STALE_REVISION
        }
        if (!roleAllowed(command.role)) return ArcadeCommandResult.WRONG_ROLE
        val next =
            when (val action = command.action) {
                is ArcadeAction.SetFan -> {
                    if (current.game == ArcadeGame.GREENHOUSE_SHIFT &&
                        command.role == ArcadeRole.OPERATOR
                    ) {
                        current.copy(fanOn = action.enabled)
                    } else {
                        null
                    }
                }

                is ArcadeAction.SetMist -> {
                    if (current.game == ArcadeGame.GREENHOUSE_SHIFT &&
                        command.role == ArcadeRole.OPERATOR
                    ) {
                        current.copy(mistOn = action.enabled)
                    } else {
                        null
                    }
                }

                ArcadeAction.CheckProbe -> {
                    if (current.game == ArcadeGame.GREENHOUSE_SHIFT &&
                        command.role == ArcadeRole.ENGINEER
                    ) {
                        current.copy(probeChecked = true)
                    } else {
                        null
                    }
                }

                is ArcadeAction.SetTransmitEvery -> {
                    if (current.game == ArcadeGame.PACKET_POST && command.role == ArcadeRole.SENDER &&
                        action.ticks in 1..5
                    ) {
                        current.copy(transmitEveryTicks = action.ticks)
                    } else {
                        null
                    }
                }

                is ArcadeAction.SetFreshnessLimit -> {
                    if (current.game == ArcadeGame.PACKET_POST && command.role == ArcadeRole.RECEIVER &&
                        action.ticks in 1..5
                    ) {
                        current.copy(freshnessLimitTicks = action.ticks)
                    } else {
                        null
                    }
                }

                ArcadeAction.RequestFreshReading -> {
                    if (current.game == ArcadeGame.PACKET_POST &&
                        command.role == ArcadeRole.RECEIVER
                    ) {
                        current.copy(freshRequestPending = true)
                    } else {
                        null
                    }
                }

                is ArcadeAction.SendSignal -> {
                    if (action.text in QUICK_SIGNALS && command.role in validRoles()) current else null
                }
            } ?: return ArcadeCommandResult.WRONG_ROLE

        val events = next.timeline.toMutableList()
        when (val action = command.action) {
            is ArcadeAction.SetFan -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "fan_changed",
                        "Operator turned the fan ${if (action.enabled) "on" else "off"}",
                        if (action.enabled) 1.0 else 0.0,
                        setOf(ArcadeRole.OPERATOR),
                    )
            }

            is ArcadeAction.SetMist -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "mist_changed",
                        "Operator turned the mist ${if (action.enabled) "on" else "off"}",
                        if (action.enabled) 1.0 else 0.0,
                        setOf(ArcadeRole.OPERATOR),
                    )
            }

            is ArcadeAction.SetTransmitEvery -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "transmit_interval",
                        "Sender set the interval to ${action.ticks} moments",
                        action.ticks.toDouble(),
                        setOf(ArcadeRole.SENDER),
                    )
            }

            is ArcadeAction.SetFreshnessLimit -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "freshness_limit",
                        "Receiver set stale threshold to ${action.ticks} moments",
                        action.ticks.toDouble(),
                        setOf(ArcadeRole.RECEIVER),
                    )
            }

            ArcadeAction.CheckProbe -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "probe_checked",
                        "Primary probe stuck at 22°C; backup reads ${format(current.backupTemperature)}°C",
                        current.backupTemperature,
                        setOf(ArcadeRole.ENGINEER),
                    )
            }

            ArcadeAction.RequestFreshReading -> {
                events +=
                    ArcadeTimelineEvent(
                        current.tick,
                        "fresh_requested",
                        "Receiver requested a fresh reading",
                        audience = setOf(ArcadeRole.RECEIVER),
                    )
            }

            is ArcadeAction.SendSignal -> {
                events += ArcadeTimelineEvent(current.tick, "signal", action.text)
            }
        }
        current =
            next.copy(
                revision = current.revision + 1,
                timeline = events,
                acceptedCommands = current.acceptedCommands + command,
                seenCommandIds = current.seenCommandIds + command.commandId,
            )
        return ArcadeCommandResult.ACCEPTED
    }

    fun advanceTick(): ArcadeSnapshot {
        if (current.phase != ArcadePhase.RUNNING) return current
        val tick = current.tick + 1
        val events = current.timeline.toMutableList()
        val updated =
            when (current.game) {
                ArcadeGame.GREENHOUSE_SHIFT -> {
                    val fanOn = current.fanOn || (current.playerRole == ArcadeRole.ENGINEER && tick >= 3)
                    val delta =
                        when {
                            fanOn && current.mistOn -> -1.1
                            fanOn -> -0.7
                            current.mistOn -> -0.2
                            else -> 0.9
                        }
                    val greenhouse = (current.greenhouseTemperature + delta + seededDrift(current.seed, tick)).coerceIn(16.0, 36.0)
                    val frozen = tick >= 3
                    if (tick ==
                        3
                    ) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "probe_frozen",
                                "Primary probe stopped changing while the greenhouse warmed",
                                22.0,
                                setOf(ArcadeRole.ENGINEER),
                            )
                    }
                    var probeChecked = current.probeChecked
                    if (tick == 3 && current.playerRole == ArcadeRole.OPERATOR) {
                        probeChecked = true
                        events +=
                            ArcadeTimelineEvent(tick, "practice_hint", "Engineer: Check the probe", audience = setOf(ArcadeRole.OPERATOR))
                    }
                    if (tick == 3 &&
                        current.playerRole == ArcadeRole.ENGINEER
                    ) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "practice_bot",
                                "Practice operator starts the fan",
                                audience = setOf(ArcadeRole.ENGINEER),
                            )
                    }
                    val primary = if (frozen) 22.0 else greenhouse
                    val backup = greenhouse
                    if (greenhouse in
                        20.0..28.0
                    ) {
                        events +=
                            ArcadeTimelineEvent(tick, "in_range", "Conditions stayed in range", greenhouse, setOf(ArcadeRole.OPERATOR))
                    } else {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "out_of_range",
                                "Conditions moved outside the 20–28°C target",
                                greenhouse,
                                setOf(ArcadeRole.OPERATOR),
                            )
                    }
                    current.copy(
                        tick = tick,
                        revision = current.revision + 1,
                        greenhouseTemperature = greenhouse,
                        primaryTemperature = primary,
                        backupTemperature = backup,
                        primaryFrozen = frozen,
                        fanOn = fanOn,
                        probeChecked = probeChecked,
                        inRangeTicks = current.inRangeTicks + if (greenhouse in 20.0..28.0) 1 else 0,
                        phase = if (tick >= GREENHOUSE_TICKS) ArcadePhase.DEBRIEF else ArcadePhase.RUNNING,
                        timeline = events,
                    )
                }

                ArcadeGame.PACKET_POST -> {
                    val temperature = packetTemperature(current.seed, tick)
                    val lost = tick in PACKET_LOSS_TICKS
                    if (tick ==
                        5
                    ) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "conditions_shift",
                                "Conditions warmed while a burst of messages went missing",
                                temperature,
                                setOf(ArcadeRole.SENDER),
                            )
                    }
                    val transmit = tick % current.transmitEveryTicks == 0 || current.freshRequestPending
                    val received = transmit && !lost
                    if (transmit &&
                        lost
                    ) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "packet_lost",
                                "Game signal missed (simulated packet loss)",
                                temperature,
                                setOf(ArcadeRole.SENDER),
                            )
                    }
                    if (received) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "packet_received",
                                "Receiver got a new reading",
                                temperature,
                                setOf(ArcadeRole.RECEIVER, ArcadeRole.SENDER),
                            )
                    }
                    val lastValue = if (received) temperature else current.lastReceivedTemperature
                    val lastTick = if (received) tick else current.lastReceivedTick
                    val age = lastTick?.let { tick - it }
                    if (age != null &&
                        age > current.freshnessLimitTicks
                    ) {
                        events +=
                            ArcadeTimelineEvent(
                                tick,
                                "stale",
                                "Safe reading is now stale (age $age ticks)",
                                lastValue,
                                setOf(ArcadeRole.RECEIVER),
                            )
                    }
                    current.copy(
                        tick = tick,
                        revision = current.revision + 1,
                        greenhouseTemperature = temperature,
                        lastReceivedTemperature = lastValue,
                        lastReceivedTick = lastTick,
                        freshRequestPending = current.freshRequestPending && !received,
                        lostPacketTicks = if (lost) current.lostPacketTicks + tick else current.lostPacketTicks,
                        phase = if (tick >= PACKET_POST_TICKS) ArcadePhase.DEBRIEF else ArcadePhase.RUNNING,
                        timeline = events,
                    )
                }
            }
        current = updated
        return current
    }

    fun replay(): ArcadeSnapshot = replay(current.seed, current.game, current.connection, current.acceptedCommands, current.playerRole)

    private fun roleAllowed(role: ArcadeRole): Boolean = role in validRoles()

    private fun validRoles() =
        if (current.game ==
            ArcadeGame.GREENHOUSE_SHIFT
        ) {
            setOf(ArcadeRole.OPERATOR, ArcadeRole.ENGINEER)
        } else {
            setOf(ArcadeRole.SENDER, ArcadeRole.RECEIVER)
        }

    companion object {
        const val PROTOCOL_VERSION = 1
        const val MAX_WIRE_BYTES = 4096
        const val MAX_COMMAND_ID = 64
        const val GREENHOUSE_TICKS = 8
        const val PACKET_POST_TICKS = 8
        val QUICK_SIGNALS = setOf("Check the probe", "Try the backup", "Request a fresh reading", "Reading looks stale")
        val PACKET_LOSS_TICKS = setOf(5, 6)

        fun practice(
            game: ArcadeGame,
            playerRole: ArcadeRole,
            seed: Long = 173,
        ): ArcadeEngine {
            val valid =
                if (game ==
                    ArcadeGame.GREENHOUSE_SHIFT
                ) {
                    setOf(ArcadeRole.OPERATOR, ArcadeRole.ENGINEER)
                } else {
                    setOf(ArcadeRole.SENDER, ArcadeRole.RECEIVER)
                }
            require(playerRole in valid)
            return create(game, seed, ArcadeConnection.PRACTICE, "You", "Practice partner", playerRole)
        }

        fun host(
            game: ArcadeGame,
            seed: Long,
            hostName: String,
            guestName: String = "Player 2",
        ): ArcadeEngine = create(game, seed, ArcadeConnection.LAN, hostName, guestName, null)

        fun replay(
            seed: Long,
            game: ArcadeGame,
            connection: ArcadeConnection,
            commands: List<ArcadeCommand>,
            playerRole: ArcadeRole? = null,
        ): ArcadeSnapshot {
            require(commands.size <= MAX_REPLAY_COMMANDS)
            val engine = create(game, seed, connection, "Player 1", "Player 2", playerRole)
            commands.forEach { command ->
                while (engine.current.tick < command.acceptedAtTick) engine.advanceTick()
                require(engine.accept(command) == ArcadeCommandResult.ACCEPTED) { "Replay command no longer matches the game history" }
            }
            while (engine.current.phase == ArcadePhase.RUNNING) engine.advanceTick()
            return engine.snapshot
        }

        /** Replays a finished round one simulation tick at a time for lossless telemetry export. */
        fun history(snapshot: ArcadeSnapshot): List<ArcadeSnapshot> {
            val engine =
                create(snapshot.game, snapshot.seed, snapshot.connection, snapshot.operatorName, snapshot.engineerName, snapshot.playerRole)
            val commands = snapshot.acceptedCommands.sortedBy { it.acceptedAtTick }
            var commandIndex = 0
            val history = mutableListOf<ArcadeSnapshot>()
            while (engine.current.phase == ArcadePhase.RUNNING) {
                while (commands.getOrNull(commandIndex)?.acceptedAtTick == engine.current.tick) {
                    val command = commands[commandIndex++]
                    require(engine.accept(command) == ArcadeCommandResult.ACCEPTED) { "Replay command no longer matches the game history" }
                }
                val before = engine.current.tick
                engine.advanceTick()
                history += engine.snapshot
                require(engine.current.tick > before) { "Arcade replay stopped before the finished round" }
            }
            require(commandIndex == commands.size) { "Arcade replay contains a command after the round ended" }
            return history
        }

        private fun create(
            game: ArcadeGame,
            seed: Long,
            connection: ArcadeConnection,
            first: String,
            second: String,
            practiceRole: ArcadeRole?,
        ): ArcadeEngine =
            ArcadeEngine(
                ArcadeSnapshot(
                    game = game,
                    seed = seed,
                    connection = connection,
                    phase = ArcadePhase.RUNNING,
                    tick = 0,
                    revision = 0,
                    playerRole = practiceRole,
                    operatorName = first,
                    engineerName = second,
                    fanOn = false,
                    mistOn = false,
                    greenhouseTemperature = 22.0,
                    primaryTemperature = 22.0,
                    backupTemperature = 22.0,
                    primaryFrozen = false,
                    probeChecked = false,
                    transmitEveryTicks = 1,
                    freshnessLimitTicks = 1,
                    lastReceivedTemperature = 22.0,
                    lastReceivedTick = 0,
                    freshRequestPending = false,
                    lostPacketTicks = emptySet(),
                    inRangeTicks = 0,
                    timeline = emptyList(),
                    acceptedCommands = emptyList(),
                    seenCommandIds = emptySet(),
                ),
                practiceRole,
            )

        private fun packetTemperature(
            seed: Long,
            tick: Int,
        ): Double = if (tick < 5) 22.0 else 31.0

        private fun seededDrift(
            seed: Long,
            tick: Int,
        ): Double {
            val mixed = (seed xor (tick.toLong() * -7046029254386353131L)).ushr(33)
            return ((mixed % 5) - 2) * 0.04
        }

        private fun format(value: Double) = (value * 10).toInt() / 10.0
    }

    private fun visibleTimeline(role: ArcadeRole): List<ArcadeTimelineEvent> =
        current.timeline.filter { current.phase == ArcadePhase.DEBRIEF || it.audience == null || role in it.audience }
}

data class ArcadeWireCommand(
    val version: Int,
    val roomToken: String,
    val command: ArcadeCommand,
)

data class ArcadeReplay(
    val game: ArcadeGame,
    val seed: Long,
    val playerRole: ArcadeRole?,
    val commands: List<ArcadeCommand>,
) {
    fun run(connection: ArcadeConnection = ArcadeConnection.PRACTICE): ArcadeSnapshot =
        ArcadeEngine.replay(seed, game, connection, commands, playerRole)
}

/** Small, versioned command envelope with a strict byte budget. */
object ArcadeMessageCodec {
    fun encode(message: ArcadeWireCommand): ByteArray {
        require(message.version == ArcadeEngine.PROTOCOL_VERSION)
        require(message.roomToken.length in 16..128)
        val (type, value) =
            when (val action = message.command.action) {
                is ArcadeAction.SetFan -> "fan" to action.enabled.toString()
                is ArcadeAction.SetMist -> "mist" to action.enabled.toString()
                ArcadeAction.CheckProbe -> "check" to ""
                is ArcadeAction.SetTransmitEvery -> "transmit" to action.ticks.toString()
                is ArcadeAction.SetFreshnessLimit -> "freshness" to action.ticks.toString()
                ArcadeAction.RequestFreshReading -> "request" to ""
                is ArcadeAction.SendSignal -> "signal" to action.text
            }
        val role = message.command.role.name
        val json =
            buildJsonObject {
                put("v", message.version)
                put("token", message.roomToken)
                put("id", message.command.commandId)
                put("revision", message.command.expectedRevision)
                put("tick", message.command.acceptedAtTick)
                put("role", role)
                put("type", type)
                put("value", value)
            }.toString().encodeToByteArray()
        require(json.size <= ArcadeEngine.MAX_WIRE_BYTES)
        return json
    }

    fun decode(bytes: ByteArray): ArcadeWireCommand {
        require(bytes.size in 1..ArcadeEngine.MAX_WIRE_BYTES) { "Arcade message exceeds size limit" }
        val root = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
        val version =
            root
                .getValue("v")
                .jsonPrimitive.content
                .toInt()
        require(version == ArcadeEngine.PROTOCOL_VERSION) { "Unsupported Arcade protocol version" }
        val role = ArcadeRole.valueOf(root.getValue("role").jsonPrimitive.content)
        val type = root.getValue("type").jsonPrimitive.content
        val rawValue = root.getValue("value").jsonPrimitive.content
        val action =
            when (type) {
                "fan" -> ArcadeAction.SetFan(rawValue.toBooleanStrict())
                "mist" -> ArcadeAction.SetMist(rawValue.toBooleanStrict())
                "check" -> ArcadeAction.CheckProbe
                "transmit" -> ArcadeAction.SetTransmitEvery(rawValue.toInt())
                "freshness" -> ArcadeAction.SetFreshnessLimit(rawValue.toInt())
                "request" -> ArcadeAction.RequestFreshReading
                "signal" -> ArcadeAction.SendSignal(rawValue.also { require(it.length <= 64) })
                else -> error("Unknown Arcade command")
            }
        val token = root.getValue("token").jsonPrimitive.content
        require(token.length in 16..128)
        val id = root.getValue("id").jsonPrimitive.content
        require(id.isNotBlank() && id.length <= ArcadeEngine.MAX_COMMAND_ID)
        val tick =
            root
                .getValue("tick")
                .jsonPrimitive.content
                .toInt()
        require(tick in 0..ArcadeEngine.PACKET_POST_TICKS)
        return ArcadeWireCommand(
            version,
            token,
            ArcadeCommand(
                id,
                root
                    .getValue("revision")
                    .jsonPrimitive.content
                    .toLong(),
                role,
                action,
                tick,
            ),
        )
    }
}

object ArcadeReplayCodec {
    private const val MAX_REPLAY_BYTES = 64 * 1024
    private const val REPLAY_TOKEN = "NumbiexReplay001"

    fun encode(replay: ArcadeReplay): ByteArray {
        require(replay.commands.size <= MAX_REPLAY_COMMANDS)
        val json =
            buildJsonObject {
                put("version", ArcadeEngine.PROTOCOL_VERSION)
                put("game", replay.game.name)
                put("seed", replay.seed)
                put("playerRole", replay.playerRole?.name ?: "")
                put(
                    "commands",
                    JsonArray(
                        replay.commands.map {
                            JsonPrimitive(
                                ArcadeMessageCodec
                                    .encode(
                                        ArcadeWireCommand(ArcadeEngine.PROTOCOL_VERSION, REPLAY_TOKEN, it),
                                    ).decodeToString(),
                            )
                        },
                    ),
                )
            }.toString().encodeToByteArray()
        require(json.size <= MAX_REPLAY_BYTES)
        return json
    }

    fun decode(bytes: ByteArray): ArcadeReplay {
        require(bytes.size in 1..MAX_REPLAY_BYTES) { "Replay is empty or exceeds its size limit" }
        val root = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
        require(
            root
                .getValue("version")
                .jsonPrimitive.content
                .toInt() == ArcadeEngine.PROTOCOL_VERSION,
        ) { "Unsupported replay version" }
        val commands =
            root.getValue("commands").jsonArray.map { encoded ->
                ArcadeMessageCodec
                    .decode(
                        encoded.jsonPrimitive.content.encodeToByteArray(),
                    ).also { require(it.roomToken == REPLAY_TOKEN) }
                    .command
            }
        require(commands.size <= MAX_REPLAY_COMMANDS)
        val roleText = root.getValue("playerRole").jsonPrimitive.content
        return ArcadeReplay(
            game = ArcadeGame.valueOf(root.getValue("game").jsonPrimitive.content),
            seed =
                root
                    .getValue("seed")
                    .jsonPrimitive.content
                    .toLong(),
            playerRole = roleText.takeIf(String::isNotEmpty)?.let(ArcadeRole::valueOf),
            commands = commands,
        )
    }
}

/** Serializes only the connected player's live view; debriefs reveal both perspectives. */
object ArcadeRoomSnapshotCodec {
    fun encode(
        snapshot: ArcadeSnapshot,
        role: ArcadeRole,
    ): ByteArray {
        val reveal = snapshot.phase == ArcadePhase.DEBRIEF
        val allowed = snapshot.timeline.filter { reveal || it.audience == null || role in it.audience }
        val json =
            buildJsonObject {
                put("version", ArcadeEngine.PROTOCOL_VERSION)
                put("game", snapshot.game.name)
                put("seed", snapshot.seed)
                put("connection", snapshot.connection.name)
                put("phase", snapshot.phase.name)
                put("tick", snapshot.tick)
                put("revision", snapshot.revision)
                put("role", role.name)
                put("playerRole", snapshot.playerRole?.name ?: "")
                put("operatorName", snapshot.operatorName)
                put("engineerName", snapshot.engineerName)
                put("fanOn", if (reveal || role == ArcadeRole.OPERATOR) JsonPrimitive(snapshot.fanOn) else JsonNull)
                put("mistOn", if (reveal || role == ArcadeRole.OPERATOR) JsonPrimitive(snapshot.mistOn) else JsonNull)
                put(
                    "greenhouseTemperature",
                    if (reveal ||
                        role == ArcadeRole.OPERATOR
                    ) {
                        JsonPrimitive(snapshot.greenhouseTemperature)
                    } else {
                        JsonNull
                    },
                )
                put(
                    "primaryTemperature",
                    if (reveal ||
                        role == ArcadeRole.ENGINEER
                    ) {
                        JsonPrimitive(snapshot.primaryTemperature)
                    } else {
                        JsonNull
                    },
                )
                put("backupTemperature", if (reveal || role == ArcadeRole.ENGINEER) JsonPrimitive(snapshot.backupTemperature) else JsonNull)
                put("primaryFrozen", if (reveal || role == ArcadeRole.ENGINEER) JsonPrimitive(snapshot.primaryFrozen) else JsonNull)
                put("probeChecked", if (reveal || role == ArcadeRole.ENGINEER) JsonPrimitive(snapshot.probeChecked) else JsonNull)
                put("transmitEveryTicks", if (reveal || role == ArcadeRole.SENDER) JsonPrimitive(snapshot.transmitEveryTicks) else JsonNull)
                put(
                    "freshnessLimitTicks",
                    if (reveal ||
                        role == ArcadeRole.RECEIVER
                    ) {
                        JsonPrimitive(snapshot.freshnessLimitTicks)
                    } else {
                        JsonNull
                    },
                )
                put(
                    "lastReceivedTemperature",
                    if (reveal ||
                        role == ArcadeRole.RECEIVER
                    ) {
                        snapshot.lastReceivedTemperature?.let(::JsonPrimitive) ?: JsonNull
                    } else {
                        JsonNull
                    },
                )
                put(
                    "lastReceivedTick",
                    if (reveal ||
                        role == ArcadeRole.RECEIVER
                    ) {
                        snapshot.lastReceivedTick?.let(::JsonPrimitive) ?: JsonNull
                    } else {
                        JsonNull
                    },
                )
                put("freshRequestPending", reveal || (role == ArcadeRole.RECEIVER && snapshot.freshRequestPending))
                put("inRangeTicks", if (reveal || role == ArcadeRole.OPERATOR) snapshot.inRangeTicks else 0)
                put(
                    "lostPacketTicks",
                    if (reveal) JsonArray(snapshot.lostPacketTicks.sorted().map(::JsonPrimitive)) else JsonArray(emptyList()),
                )
                put("timeline", JsonArray(allowed.map(::eventJson)))
                put(
                    "commands",
                    JsonArray(
                        if (reveal) {
                            snapshot.acceptedCommands.map { command ->
                                JsonPrimitive(
                                    ArcadeMessageCodec
                                        .encode(
                                            ArcadeWireCommand(ArcadeEngine.PROTOCOL_VERSION, "NumbiexReplay001", command),
                                        ).decodeToString(),
                                )
                            }
                        } else {
                            emptyList()
                        },
                    ),
                )
            }.toString().encodeToByteArray()
        require(json.size <= ArcadeEngine.MAX_WIRE_BYTES * 16)
        return json
    }

    fun decode(bytes: ByteArray): Pair<ArcadeSnapshot, ArcadeRole> {
        require(bytes.size in 1..ArcadeEngine.MAX_WIRE_BYTES * 16)
        val root = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
        require(
            root
                .getValue("version")
                .jsonPrimitive.content
                .toInt() == ArcadeEngine.PROTOCOL_VERSION,
        )

        fun string(key: String) = root.getValue(key).jsonPrimitive.content

        fun int(
            key: String,
            fallback: Int = 0,
        ) = root[key]
            ?.takeUnless { it == JsonNull }
            ?.jsonPrimitive
            ?.content
            ?.toInt() ?: fallback

        fun long(
            key: String,
            fallback: Long = 0,
        ) = root[key]
            ?.takeUnless { it == JsonNull }
            ?.jsonPrimitive
            ?.content
            ?.toLong() ?: fallback

        fun double(
            key: String,
            fallback: Double = 22.0,
        ) = root[key]
            ?.takeUnless { it == JsonNull }
            ?.jsonPrimitive
            ?.content
            ?.toDouble() ?: fallback

        fun boolean(
            key: String,
            fallback: Boolean = false,
        ) = root[key]
            ?.takeUnless { it == JsonNull }
            ?.jsonPrimitive
            ?.content
            ?.toBooleanStrict() ?: fallback
        val role = ArcadeRole.valueOf(string("role"))
        val timeline =
            root.getValue("timeline").jsonArray.map { element ->
                val event = element.jsonObject
                ArcadeTimelineEvent(
                    tick =
                        event
                            .getValue("tick")
                            .jsonPrimitive.content
                            .toInt(),
                    kind = event.getValue("kind").jsonPrimitive.content,
                    message = event.getValue("message").jsonPrimitive.content,
                    value =
                        event["value"]
                            ?.takeUnless { it == JsonNull }
                            ?.jsonPrimitive
                            ?.content
                            ?.toDouble(),
                    audience =
                        event["audience"]
                            ?.takeUnless { it == JsonNull }
                            ?.jsonArray
                            ?.map {
                                ArcadeRole.valueOf(
                                    it.jsonPrimitive.content,
                                )
                            }?.toSet(),
                )
            }
        val commands =
            root.getValue("commands").jsonArray.map { encoded ->
                ArcadeMessageCodec.decode(encoded.jsonPrimitive.content.encodeToByteArray()).command
            }
        val playerRole = string("playerRole").takeIf(String::isNotEmpty)?.let(ArcadeRole::valueOf)
        val snapshot =
            ArcadeSnapshot(
                game = ArcadeGame.valueOf(string("game")),
                seed = long("seed"),
                connection = ArcadeConnection.valueOf(string("connection")),
                phase = ArcadePhase.valueOf(string("phase")),
                tick = int("tick"),
                revision = long("revision"),
                playerRole = playerRole,
                operatorName = string("operatorName"),
                engineerName = string("engineerName"),
                fanOn = boolean("fanOn"),
                mistOn = boolean("mistOn"),
                greenhouseTemperature = double("greenhouseTemperature"),
                primaryTemperature = double("primaryTemperature"),
                backupTemperature = double("backupTemperature"),
                primaryFrozen = boolean("primaryFrozen"),
                probeChecked = boolean("probeChecked"),
                transmitEveryTicks = int("transmitEveryTicks", 2),
                freshnessLimitTicks = int("freshnessLimitTicks", 2),
                lastReceivedTemperature =
                    root["lastReceivedTemperature"]
                        ?.takeUnless { it == JsonNull }
                        ?.jsonPrimitive
                        ?.content
                        ?.toDouble(),
                lastReceivedTick =
                    root["lastReceivedTick"]
                        ?.takeUnless { it == JsonNull }
                        ?.jsonPrimitive
                        ?.content
                        ?.toInt(),
                freshRequestPending = boolean("freshRequestPending"),
                lostPacketTicks =
                    root
                        .getValue("lostPacketTicks")
                        .jsonArray
                        .map { it.jsonPrimitive.content.toInt() }
                        .toSet(),
                inRangeTicks = int("inRangeTicks"),
                timeline = timeline,
                acceptedCommands = commands,
                seenCommandIds = commands.map { it.commandId }.toSet(),
            )
        return snapshot to role
    }

    private fun eventJson(event: ArcadeTimelineEvent) =
        buildJsonObject {
            put("tick", event.tick)
            put("kind", event.kind)
            put("message", event.message)
            put("value", event.value?.let(::JsonPrimitive) ?: JsonNull)
            put("audience", event.audience?.let { JsonArray(it.map { role -> JsonPrimitive(role.name) }) } ?: JsonNull)
        }
}

private const val MAX_REPLAY_COMMANDS = 256
