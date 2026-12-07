package org.numbiex.project

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeCommandResult
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeLanClient
import org.numbiex.project.arcade.ArcadePhase
import org.numbiex.project.arcade.ArcadeRole
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopArcadeRoomControllerTest {
    @Test
    fun packetPostRoomKeepsSenderAndReceiverNamesDistinct() {
        val host = DesktopArcadeRoomController()
        try {
            host.host(ArcadeGame.PACKET_POST, "Host sender")

            assertEquals(
                "Host sender",
                host.state.value.snapshot
                    ?.operatorName,
            )
            assertEquals(
                "Player 2",
                host.state.value.snapshot
                    ?.engineerName,
            )
        } finally {
            host.close()
        }
    }

    @Test
    fun androidStyleLanClientJoinsPlaysAndReceivesDebrief() =
        runBlocking {
            val host = DesktopArcadeRoomController()
            val http = HttpClient(CIO)
            try {
                host.host(ArcadeGame.GREENHOUSE_SHIFT, "Host")
                val invite =
                    host.state.value.invitation
                        .orEmpty()
                val token = invite.substringAfter("token=")
                val client = ArcadeLanClient(http)
                val baseUrl = invite.substringBefore("/arcade?")
                assertEquals(ArcadeRole.ENGINEER, client.join(baseUrl, token, "Guest"))
                assertEquals(ArcadeRole.ENGINEER, client.state(baseUrl, token).second)
                client.ready(baseUrl, token, ArcadeRole.ENGINEER)
                host.ready()

                repeat(3) { host.advance() }
                val (liveView, _) = client.state(baseUrl, token)
                assertTrue(liveView.primaryFrozen)
                assertEquals(22.0, liveView.primaryTemperature)
                assertTrue(liveView.backupTemperature > 22.0)
                assertTrue(liveView.timeline.none { it.kind == "in_range" })

                val command =
                    org.numbiex.project.arcade.ArcadeCommand(
                        "guest-check-1",
                        liveView.revision,
                        ArcadeRole.ENGINEER,
                        ArcadeAction.CheckProbe,
                        liveView.tick,
                    )
                assertEquals(ArcadeCommandResult.ACCEPTED, client.submit(baseUrl, token, command))
                assertEquals(ArcadeCommandResult.DUPLICATE, client.submit(baseUrl, token, command))
                repeat(5) { host.advance() }

                val (report, _) = client.state(baseUrl, token)
                assertEquals(ArcadePhase.DEBRIEF, report.phase)
                assertTrue(report.timeline.any { it.kind == "probe_checked" })
                assertTrue(report.timeline.any { it.kind == "in_range" })
            } finally {
                http.close()
                host.close()
            }
        }

    @Test
    fun packetPostLanSnapshotKeepsSenderAndReceiverNamesDistinct() =
        runBlocking {
            val host = DesktopArcadeRoomController()
            val http = HttpClient(CIO)
            try {
                host.host(ArcadeGame.PACKET_POST, "Sender host")
                val invite =
                    host.state.value.invitation
                        .orEmpty()
                val baseUrl = invite.substringBefore("/arcade?")
                val token = invite.substringAfter("token=")
                val client = ArcadeLanClient(http)
                assertEquals(ArcadeRole.RECEIVER, client.join(baseUrl, token, "Receiver guest"))
                val snapshot = client.state(baseUrl, token).first
                assertEquals("Sender host", snapshot.operatorName)
                assertEquals("Receiver guest", snapshot.engineerName)
            } finally {
                http.close()
                host.close()
            }
        }

    @Test
    fun busyPreferredPortFallsBackAndInviteUsesBoundPort() {
        val occupied = ServerSocket(0)
        val preferredPort = occupied.localPort
        val host = DesktopArcadeRoomController(preferredPort)
        try {
            host.host(ArcadeGame.GREENHOUSE_SHIFT, "Host")
            val invite =
                host.state.value.invitation
                    .orEmpty()
            val actualPort =
                invite
                    .substringAfter("http://")
                    .substringBefore('/')
                    .substringAfterLast(':')
                    .toInt()
            assertTrue(actualPort != preferredPort)
            assertTrue(actualPort in 1..65535)
        } finally {
            host.close()
            occupied.close()
        }
    }
}
