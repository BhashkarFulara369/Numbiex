package org.numbiex.project

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeRole
import org.numbiex.project.arcade.ArcadeRoomSnapshotCodec
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidArcadeRoomControllerTest {
    @Test
    fun controllerJoinsMockHostAndRetainsAssignedRoleAndInvite() =
        runBlocking {
            val snapshot = ArcadeEngine.practice(ArcadeGame.GREENHOUSE_SHIFT, ArcadeRole.ENGINEER).snapshot
            val stateBytes = ArcadeRoomSnapshotCodec.encode(snapshot, ArcadeRole.ENGINEER)
            val seenPaths = mutableListOf<String>()
            val http =
                HttpClient(
                    MockEngine { request ->
                        seenPaths += request.url.encodedPath
                        when (request.url.encodedPath) {
                            "/arcade/join" -> {
                                respond("ENGINEER")
                            }

                            "/arcade/state" -> {
                                respond(
                                    stateBytes,
                                    HttpStatusCode.OK,
                                    headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()),
                                )
                            }

                            "/arcade/status" -> {
                                respond("false,false")
                            }

                            "/arcade/ready" -> {
                                respond("READY")
                            }

                            else -> {
                                respond("not found", HttpStatusCode.NotFound)
                            }
                        }
                    },
                )
            val controller = AndroidArcadeRoomController(http)
            try {
                controller.join("http://192.168.1.12:38579/arcade?token=abcdefghijklmnop", "Guest")
                assertTrue(controller.state.value.connected)
                assertEquals(ArcadeRole.ENGINEER, controller.state.value.localRole)
                assertEquals(
                    ArcadeGame.GREENHOUSE_SHIFT,
                    controller.state.value.snapshot
                        ?.game,
                )
                assertTrue(
                    controller.state.value.invitation
                        .orEmpty()
                        .contains("token="),
                )
                controller.ready()
                delay(50)
                assertTrue("/arcade/ready" in seenPaths)
            } finally {
                controller.close()
            }
        }
}
