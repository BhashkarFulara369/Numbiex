package org.numbiex.project.arcade

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType

private val lanIpv4BaseUrl = Regex("^http://(\\d{1,3}(?:\\.\\d{1,3}){3}):([0-9]{1,5})/?$")

/** The Android manifest needs cleartext for dynamic LAN IPs; keep app requests on private IPv4 only. */
internal fun requirePrivateLanBaseUrl(baseUrl: String): String {
    val match =
        requireNotNull(lanIpv4BaseUrl.matchEntire(baseUrl)) {
            "Nearby play accepts only a private IPv4 invite from the Windows host"
        }
    val address = match.groupValues[1]
    val parts = address.split('.')
    val octets = parts.map { it.toInt() }
    require(octets.all { it in 0..255 } && parts.indices.none { i -> parts[i].length > 1 && parts[i].startsWith('0') }) {
        "Nearby invite address is invalid"
    }
    val first = octets[0]
    val second = octets[1]
    val isPrivate =
        first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            first == 127 ||
            (first == 169 && second == 254)
    require(isPrivate) { "Nearby play only connects to a private or loopback IPv4 address" }
    val port = match.groupValues[2].toInt()
    require(port in 1..65535) { "Nearby invite port is invalid" }
    return "http://${octets.joinToString(".")}:$port"
}

/** HTTP polling keeps LAN transport small and lets offline practice use no socket client. */
class ArcadeLanClient(
    private val client: HttpClient,
) {
    suspend fun join(
        baseUrl: String,
        token: String,
        playerName: String,
    ): ArcadeRole {
        val base = requirePrivateLanBaseUrl(baseUrl)
        val response =
            client.get("$base/arcade/join") {
                parameter("token", token)
                parameter("name", playerName.take(32))
            }
        check(response.status.value in 200..299) { response.bodyAsText().take(160) }
        return ArcadeRole.valueOf(response.bodyAsText().trim())
    }

    suspend fun state(
        baseUrl: String,
        token: String,
    ): Pair<ArcadeSnapshot, ArcadeRole> {
        val base = requirePrivateLanBaseUrl(baseUrl)
        val response = client.get("$base/arcade/state") { parameter("token", token) }
        check(response.status.value in 200..299) { response.bodyAsText().take(160) }
        return ArcadeRoomSnapshotCodec.decode(response.body<ByteArray>())
    }

    suspend fun submit(
        baseUrl: String,
        token: String,
        command: ArcadeCommand,
    ): ArcadeCommandResult {
        val base = requirePrivateLanBaseUrl(baseUrl)
        val response =
            client.post("$base/arcade/command") {
                parameter("token", token)
                contentType(ContentType.Application.Json)
                setBody(ArcadeMessageCodec.encode(ArcadeWireCommand(ArcadeEngine.PROTOCOL_VERSION, token, command)))
            }
        check(response.status.value in 200..299) { response.bodyAsText().take(160) }
        return ArcadeCommandResult.valueOf(response.bodyAsText().trim())
    }

    suspend fun ready(
        baseUrl: String,
        token: String,
        role: ArcadeRole,
    ) {
        val base = requirePrivateLanBaseUrl(baseUrl)
        val response =
            client.post("$base/arcade/ready") {
                parameter("token", token)
                parameter("role", role.name)
            }
        check(response.status.value in 200..299) { response.bodyAsText().take(160) }
    }

    suspend fun readyStatus(
        baseUrl: String,
        token: String,
    ): Pair<Boolean, Boolean> {
        val base = requirePrivateLanBaseUrl(baseUrl)
        val response = client.get("$base/arcade/status") { parameter("token", token) }
        check(response.status.value in 200..299) { response.bodyAsText().take(160) }
        val parts = response.bodyAsText().trim().split(',')
        require(parts.size == 2)
        return parts[0].toBooleanStrict() to parts[1].toBooleanStrict()
    }
}
