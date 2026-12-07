package org.numbiex.project.signal

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class SupabaseExperimentServiceTest {
    @Test
    fun publishingUploadsBothRunsBeforeCreatingOneShare() =
        runBlocking {
            val seen = mutableListOf<String>()
            val client =
                HttpClient(
                    MockEngine { request ->
                        seen += "${request.method.value} ${request.url.encodedPath}"
                        when {
                            request.url.encodedPath.endsWith("/auth/v1/token") -> {
                                respond(
                                    """{"access_token":"user-jwt","user":{"id":"user-1"}}""",
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            }

                            request.url.encodedPath.endsWith("/publish_numbiex_experiment") -> {
                                respond(
                                    """{"experiment_id":"local-id","share_token":"${"a".repeat(64)}"}""",
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            }

                            else -> {
                                respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                            }
                        }
                    },
                )
            val cloud = SupabaseExperimentService(client, "https://example.supabase.co", "anon")
            val login = cloud.signIn("test@example.com", "password")
            val experiment = Experiment("12345678123412341234123456789012", "Window test", "same sensor")
            val runs =
                listOf(
                    ExperimentRun("11111111111111111111111111111111", "Window closed"),
                    ExperimentRun("22222222222222222222222222222222", "Window open"),
                )
            val result = cloud.publish(login, experiment, runs.map { it to byteArrayOf(1, 2, 3) })
            assertEquals("local-id", result.experimentId)
            assertEquals(64, result.shareToken.length)
            assertEquals(1, seen.count { it.contains("auth/v1/token") })
            assertEquals(2, seen.count { it.contains("/storage/v1/object/") })
            assertTrue(seen.any { it.contains("/user-1/12345678-1234-1234-1234-123456789012/11111111-1111-1111-1111-111111111111.nmbx") })
            assertEquals(1, seen.count { it.contains("publish_numbiex_experiment") })
            assertTrue(
                seen.indexOfFirst { it.contains("publish_numbiex_experiment") } > seen.indexOfLast { it.contains("/storage/v1/object/") },
            )
            cloud.revoke(login, result.experimentId)
            assertEquals(1, seen.count { it.contains("revoke_numbiex_share") })
            cloud.close()
        }

    @Test
    fun secondUploadFailureDoesNotPublishAndCleansTheFirstObject() =
        runBlocking {
            val seen = mutableListOf<String>()
            var uploads = 0
            val client =
                HttpClient(
                    MockEngine { request ->
                        seen += "${request.method.value} ${request.url.encodedPath}"
                        when {
                            request.url.encodedPath.endsWith("/auth/v1/token") -> {
                                respond(
                                    """{"access_token":"user-jwt","user":{"id":"user-1"}}""",
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            }

                            request.url.encodedPath.contains("/storage/v1/object/") && request.method == HttpMethod.Post -> {
                                uploads++
                                if (uploads == 2) {
                                    respond("upload failed", HttpStatusCode.InternalServerError)
                                } else {
                                    respond("{}", HttpStatusCode.OK)
                                }
                            }

                            else -> {
                                respond("{}", HttpStatusCode.OK)
                            }
                        }
                    },
                )
            val cloud = SupabaseExperimentService(client, "https://example.supabase.co", "anon")
            val experiment = Experiment("12345678123412341234123456789012", "Window test", "")
            val runs =
                listOf(
                    ExperimentRun("11111111111111111111111111111111", "closed"),
                    ExperimentRun("22222222222222222222222222222222", "open"),
                )
            assertFails {
                runBlocking {
                    val login = cloud.signIn("test@example.com", "password")
                    cloud.publish(login, experiment, runs.map { it to byteArrayOf(1) })
                }
            }
            assertTrue(seen.none { it.contains("publish_numbiex_experiment") })
            assertTrue(seen.any { it.startsWith("DELETE ") })
            cloud.close()
        }
}
