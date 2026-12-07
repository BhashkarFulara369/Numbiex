package org.numbiex.project.arcade

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ArcadeWireCommand(
    val version: Int,
    val roomToken: String,
    val command: ArcadeCommand,
)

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
