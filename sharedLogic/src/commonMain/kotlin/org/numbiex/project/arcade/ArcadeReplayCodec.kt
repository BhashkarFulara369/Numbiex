package org.numbiex.project.arcade

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val MAX_REPLAY_COMMANDS = 256

data class ArcadeReplay(
    val game: ArcadeGame,
    val seed: Long,
    val playerRole: ArcadeRole?,
    val commands: List<ArcadeCommand>,
) {
    fun run(connection: ArcadeConnection = ArcadeConnection.PRACTICE): ArcadeSnapshot =
        ArcadeEngine.replay(seed, game, connection, commands, playerRole)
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
