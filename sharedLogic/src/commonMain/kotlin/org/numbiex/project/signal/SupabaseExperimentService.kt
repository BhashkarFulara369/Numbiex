package org.numbiex.project.signal

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class SupabaseLogin(
    val accessToken: String,
    val userId: String,
)

data class PublishedExperiment(
    val experimentId: String,
    val shareToken: String,
)

/** Uses only the public Supabase key and the signed-in user's JWT. The service-role key stays server-side. */
class SupabaseExperimentService(
    private val http: HttpClient,
    private val projectUrl: String,
    private val anonKey: String,
) {
    constructor(projectUrl: String, anonKey: String) : this(HttpClient(), projectUrl, anonKey)

    fun close() = http.close()

    suspend fun signIn(
        email: String,
        password: String,
    ): SupabaseLogin {
        val response =
            http.post("${baseUrl()}/auth/v1/token?grant_type=password") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody("{\"email\":${email.jsonQuote()},\"password\":${password.jsonQuote()}}")
            }
        val json = response.checkedJson("Sign-in failed")
        return SupabaseLogin(
            json.jsonObject.requiredString("access_token"),
            json.jsonObject
                .getValue("user")
                .jsonObject
                .requiredString("id"),
        )
    }

    suspend fun publish(
        login: SupabaseLogin,
        experiment: Experiment,
        runFiles: List<Pair<ExperimentRun, ByteArray>>,
    ): PublishedExperiment {
        require(runFiles.size == 2) { "An experiment needs exactly two recordings" }
        require(runFiles.map { it.first.id }.toSet().size == 2) { "Run identifiers must be unique" }
        val uploadedPaths = mutableListOf<String>()
        var publishTransactionStarted = false
        try {
            runFiles.forEach { (run, bytes) ->
                // Upload first; the transaction that creates the share runs only after both files exist.
                val path = "${login.userId}/${experiment.id.asUuid()}/${run.id.asUuid()}.nmbx"
                val response =
                    http.post("${baseUrl()}/storage/v1/object/numbiex-recordings/$path") {
                        authorized(login)
                        header("x-upsert", "true")
                        contentType(ContentType.Application.OctetStream)
                        setBody(bytes)
                    }
                response.checked("Recording upload failed")
                uploadedPaths += path
            }
            val jsonRuns =
                runFiles
                    .map { (run, _) ->
                        val runId = run.id.asUuid()
                        val path = "${login.userId}/${experiment.id.asUuid()}/$runId.nmbx"
                        "{\"id\":${runId.jsonQuote()},\"label\":${run.label.jsonQuote()}," +
                            "\"note\":${run.note.jsonQuote()},\"object_path\":${path.jsonQuote()}}"
                    }.joinToString(",")
            publishTransactionStarted = true
            val response =
                http.post("${baseUrl()}/rest/v1/rpc/publish_numbiex_experiment") {
                    authorized(login)
                    contentType(ContentType.Application.Json)
                    setBody(
                        "{\"p_client_id\":${experiment.id.asUuid().jsonQuote()},\"p_title\":${experiment.title.jsonQuote()}," +
                            "\"p_note\":${experiment.note.jsonQuote()},\"p_runs\":[$jsonRuns]}",
                    )
                }
            val data = response.checkedJson("Publish failed")
            val objectValue = if (data is JsonArray) data.firstOrNull()?.jsonObject ?: error("Empty publish response") else data.jsonObject
            return PublishedExperiment(
                experimentId = objectValue.requiredString("experiment_id"),
                shareToken = objectValue.requiredString("share_token"),
            )
        } catch (failure: Throwable) {
            if (!publishTransactionStarted) {
                uploadedPaths.forEach { path ->
                    runCatching {
                        http.delete("${baseUrl()}/storage/v1/object/numbiex-recordings/$path") { authorized(login) }
                    }
                }
            }
            throw failure
        }
    }

    suspend fun revoke(
        login: SupabaseLogin,
        experimentId: String,
    ) {
        http
            .post("${baseUrl()}/rest/v1/rpc/revoke_numbiex_share") {
                authorized(login)
                contentType(ContentType.Application.Json)
                setBody("{\"p_experiment_id\":${experimentId.jsonQuote()}}")
            }.checked("Could not revoke share")
    }

    private fun io.ktor.client.request.HttpRequestBuilder.authorized(login: SupabaseLogin) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer ${login.accessToken}")
    }

    private fun baseUrl() = projectUrl.trimEnd('/')
}

private suspend fun io.ktor.client.statement.HttpResponse.checked(message: String) {
    if (!status.isSuccess()) error("$message (HTTP ${status.value})")
}

private suspend fun io.ktor.client.statement.HttpResponse.checkedJson(message: String): kotlinx.serialization.json.JsonElement {
    if (!status.isSuccess()) error("$message (HTTP ${status.value})")
    return Json.parseToJsonElement(bodyAsText())
}

private fun JsonObject.requiredString(key: String) = getValue(key).jsonPrimitive.content

private fun String.jsonQuote(): String =
    buildString {
        append('"')
        this@jsonQuote.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u${char.code.toString(16).padStart(4, '0')}") else append(char)
            }
        }
        append('"')
    }

private fun String.asUuid(): String {
    val hex = replace("-", "").lowercase()
    require(hex.matches(Regex("[0-9a-f]{32}"))) { "Local experiment identifiers must be UUIDs" }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}
