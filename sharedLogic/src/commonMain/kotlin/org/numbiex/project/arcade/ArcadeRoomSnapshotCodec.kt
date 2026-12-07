package org.numbiex.project.arcade

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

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
