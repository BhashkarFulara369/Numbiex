package org.numbiex.project.arcade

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

    fun roleView(role: ArcadeRole): ArcadeRoleView = current.viewFor(role)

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
}
