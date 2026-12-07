package org.numbiex.project.arcade

import org.numbiex.project.signal.DataLossMarker
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SequenceGap
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.channelValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArcadeEngineTest {
    @Test
    fun greenhouseScoreRewardsBothProtectingPlantsAndFindingTheFaultyThermometer() {
        val round = ArcadeEngine.practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.ENGINEER).snapshot
        val complete = ArcadeRoundScoring.evaluate(round.copy(inRangeTicks = 8, probeChecked = true))
        val safeButUndiagnosed = ArcadeRoundScoring.evaluate(round.copy(inRangeTicks = 8, probeChecked = false))

        assertEquals(100, complete.score)
        assertEquals(3, complete.stars)
        assertEquals(80, safeButUndiagnosed.score)
        assertEquals(2, safeButUndiagnosed.stars)
    }

    @Test
    fun packetPostScoreStaysBoundedAndExplainsDeliveryOutcome() {
        val round =
            ArcadeEngine.practice(ArcadeGame.PACKET_POST, ArcadeRole.RECEIVER).snapshot.copy(
                lostPacketTicks = setOf(5, 6),
                timeline =
                    listOf(
                        ArcadeTimelineEvent(1, "packet_received", "Reading arrived"),
                        ArcadeTimelineEvent(5, "packet_lost", "Reading lost"),
                        ArcadeTimelineEvent(6, "stale", "Last reading is old"),
                    ),
            )
        val result = ArcadeRoundScoring.evaluate(round)

        assertTrue(result.score in 0..100)
        assertTrue(result.detail.contains("1 messages arrived"))
        assertTrue(result.detail.contains("2 were lost"))
    }

    @Test
    fun greenhouseRolesSeeDifferentFactsAndDiagnoseTheFrozenProbe() {
        val engine = ArcadeEngine.practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.OPERATOR, seed = 9)
        repeat(3) { engine.advanceTick() }

        val operatorView = engine.roleView(ArcadeRole.OPERATOR)
        val engineerView = engine.roleView(ArcadeRole.ENGINEER)
        assertNull(operatorView.primaryTemperature)
        assertNotNull(operatorView.greenhouseTemperature)
        assertNull(engineerView.fanOn)
        assertEquals(22.0, engineerView.primaryTemperature)
        assertTrue(engineerView.backupTemperature!! > engineerView.primaryTemperature!!)
        assertTrue(operatorView.timeline.any { it.kind == "practice_hint" })
        assertFalse(engineerView.timeline.any { it.kind == "practice_hint" })

        val check = engine.command("check-1", ArcadeRole.ENGINEER, ArcadeAction.CheckProbe)
        assertEquals(ArcadeCommandResult.ACCEPTED, engine.accept(check))
        assertEquals(ArcadeCommandResult.DUPLICATE, engine.accept(check))
        assertTrue(engine.snapshot.probeChecked)
        repeat(5) { engine.advanceTick() }
        assertEquals(ArcadePhase.DEBRIEF, engine.snapshot.phase)
        assertTrue(engine.snapshot.timeline.any { it.kind == "probe_checked" })
    }

    @Test
    fun rejectedCommandsDoNotChangeRevisionAndReplayIsExact() {
        val engine = ArcadeEngine.host(ArcadeGame.GREENHOUSE_SHIFT, seed = 44, hostName = "Host")
        val wrongRole = engine.command("wrong-1", ArcadeRole.ENGINEER, ArcadeAction.SetFan(true))
        assertEquals(ArcadeCommandResult.WRONG_ROLE, engine.accept(wrongRole))
        assertEquals(0L, engine.snapshot.revision)

        repeat(3) { engine.advanceTick() }
        val fan = engine.command("fan-on-1", ArcadeRole.OPERATOR, ArcadeAction.SetFan(true))
        assertEquals(ArcadeCommandResult.ACCEPTED, engine.accept(fan))
        engine.advanceTick()
        val mist = engine.command("mist-on-1", ArcadeRole.OPERATOR, ArcadeAction.SetMist(true))
        assertEquals(ArcadeCommandResult.ACCEPTED, engine.accept(mist))
        repeat(4) { engine.advanceTick() }

        val replay = ArcadeEngine.replay(44, ArcadeGame.GREENHOUSE_SHIFT, ArcadeConnection.LAN, engine.snapshot.acceptedCommands)
        assertEquals(engine.snapshot.tick, replay.tick)
        assertEquals(engine.snapshot.greenhouseTemperature, replay.greenhouseTemperature)
        assertEquals(engine.snapshot.timeline, replay.timeline)
        assertEquals(engine.snapshot.inRangeTicks, replay.inRangeTicks)
    }

    @Test
    fun replayHistoryRetainsEachProbeReadingAndPacketLossTick() {
        val greenhouse =
            ArcadeEngine
                .practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.ENGINEER, seed = 9)
                .apply {
                    repeat(8) { advanceTick() }
                }.snapshot
        val greenhouseHistory = ArcadeEngine.history(greenhouse)
        assertEquals(8, greenhouseHistory.size)
        assertEquals(22.0, greenhouseHistory[2].primaryTemperature)
        assertTrue(greenhouseHistory[2].backupTemperature > greenhouseHistory[2].primaryTemperature)

        val packet =
            ArcadeEngine
                .practice(ArcadeGame.PACKET_POST, ArcadeRole.SENDER, seed = 9)
                .apply {
                    repeat(8) { advanceTick() }
                }.snapshot
        val packetHistory = ArcadeEngine.history(packet)
        assertTrue(packetHistory.any { moment -> moment.timeline.any { it.tick == moment.tick && it.kind == "packet_lost" } })
        assertEquals(packet.greenhouseTemperature, packetHistory.last().greenhouseTemperature)
    }

    @Test
    fun packetPostShowsSimulatedLossAndLetsReceiverRequestFreshReading() {
        val engine = ArcadeEngine.practice(ArcadeGame.PACKET_POST, ArcadeRole.RECEIVER)
        repeat(6) { engine.advanceTick() }
        val receiver = engine.roleView(ArcadeRole.RECEIVER)
        assertEquals(22.0, receiver.lastReceivedTemperature)
        assertEquals(2, receiver.readingAgeTicks)
        assertEquals(true, receiver.stale)
        assertTrue(engine.snapshot.timeline.any { it.kind == "packet_lost" })

        val request = engine.command("fresh-1", ArcadeRole.RECEIVER, ArcadeAction.RequestFreshReading)
        assertEquals(ArcadeCommandResult.ACCEPTED, engine.accept(request))
        engine.advanceTick()
        assertEquals(
            31.0,
            engine
                .roleView(ArcadeRole.RECEIVER)
                .lastReceivedTemperature
                ?.toInt()
                ?.toDouble(),
        )
        assertFalse(engine.roleView(ArcadeRole.RECEIVER).stale == true)
    }

    @Test
    fun exportedArcadeTelemetryPreservesProbeReadingsAndPacketGaps() {
        val greenhouse = ArcadeEngine.practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.ENGINEER, seed = 9)
        val packet = ArcadeEngine.practice(ArcadeGame.PACKET_POST, ArcadeRole.RECEIVER)
        repeat(8) {
            greenhouse.advanceTick()
            packet.advanceTick()
        }

        val greenhouseSession = SessionCodec.decode(SessionCodec.encode(greenhouse.snapshot.toTelemetrySession())).session
        val frozenReading = greenhouseSession.records.filterIsInstance<ReadingRecord>()[2].sample
        assertEquals(22.0, frozenReading.channelValue("Primary Probe")?.value)
        assertTrue(assertNotNull(frozenReading.channelValue("Backup Probe")).value > 22.0)

        val packetSession = SessionCodec.decode(SessionCodec.encode(packet.snapshot.toTelemetrySession())).session
        assertEquals(listOf(5L, 6L), packetSession.records.filterIsInstance<SequenceGap>().map { it.firstMissingSequence })
        assertEquals(2, packetSession.records.filterIsInstance<DataLossMarker>().size)
    }

    @Test
    fun versionedCommandAndReplayCodecsPreserveAcceptedHistory() {
        val engine = ArcadeEngine.practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.ENGINEER, seed = 31)
        repeat(3) { engine.advanceTick() }
        val command = engine.command("fan-31", ArcadeRole.OPERATOR, ArcadeAction.SetFan(true))
        val encodedCommand = ArcadeMessageCodec.encode(ArcadeWireCommand(ArcadeEngine.PROTOCOL_VERSION, "RoomTokenForTest1", command))
        val decodedCommand = ArcadeMessageCodec.decode(encodedCommand)
        assertEquals(command, decodedCommand.command)
        assertEquals("RoomTokenForTest1", decodedCommand.roomToken)

        engine.accept(command)
        repeat(5) { engine.advanceTick() }
        val packageBytes =
            ArcadeReplayCodec.encode(
                ArcadeReplay(ArcadeGame.GREENHOUSE_SHIFT, 31, ArcadeRole.ENGINEER, engine.snapshot.acceptedCommands),
            )
        val restored = ArcadeReplayCodec.decode(packageBytes).run()
        assertEquals(engine.snapshot.timeline, restored.timeline)
        assertEquals(engine.snapshot.greenhouseTemperature, restored.greenhouseTemperature)
    }

    @Test
    fun liveRoomSnapshotsHideTheOtherRoleUntilDebrief() {
        val engine = ArcadeEngine.host(ArcadeGame.GREENHOUSE_SHIFT, 55, "Host")
        repeat(3) { engine.advanceTick() }
        val operatorBytes = ArcadeRoomSnapshotCodec.encode(engine.snapshot, ArcadeRole.OPERATOR)
        val engineerBytes = ArcadeRoomSnapshotCodec.encode(engine.snapshot, ArcadeRole.ENGINEER)
        val (operator, _) = ArcadeRoomSnapshotCodec.decode(operatorBytes)
        val (engineer, _) = ArcadeRoomSnapshotCodec.decode(engineerBytes)
        assertFalse(operator.timeline.any { it.kind == "probe_frozen" })
        assertFalse(engineer.timeline.any { it.kind == "in_range" })
        assertEquals(22.0, operator.primaryTemperature)
        assertEquals(22.0, engineer.greenhouseTemperature)

        repeat(5) { engine.advanceTick() }
        val (debrief, _) = ArcadeRoomSnapshotCodec.decode(ArcadeRoomSnapshotCodec.encode(engine.snapshot, ArcadeRole.ENGINEER))
        assertTrue(debrief.timeline.any { it.kind == "probe_frozen" })
        assertTrue(debrief.timeline.any { it.kind == "in_range" })
    }
}
