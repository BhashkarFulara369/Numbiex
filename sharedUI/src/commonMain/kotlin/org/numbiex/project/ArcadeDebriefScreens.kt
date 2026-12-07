package org.numbiex.project

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import numbiex.sharedui.generated.resources.Res
import numbiex.sharedui.generated.resources.arcade_guide_cat
import numbiex.sharedui.generated.resources.greenhouse_stage
import numbiex.sharedui.generated.resources.packet_post_stage
import org.jetbrains.compose.resources.painterResource
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadePhase
import org.numbiex.project.arcade.ArcadeRole
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeRoomState
import org.numbiex.project.arcade.ArcadeRoundScoring
import org.numbiex.project.arcade.ArcadeSnapshot
import org.numbiex.project.arcade.ArcadeTimelineEvent
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography

private val ArcadeInk = NumbiexColors.Ink
private val ArcadeDim = NumbiexColors.Muted
private val ArcadePanel = NumbiexColors.Surface
private val ArcadeMint = NumbiexColors.Forest
private val ArcadeAmber = NumbiexColors.Ochre
private val ArcadeRed = NumbiexColors.Fault
private val PixelDark = NumbiexColors.ArcadeCream
private val ArcadeColorScheme =
    lightColorScheme(
        primary = ArcadeMint,
        onPrimary = NumbiexColors.White,
        secondary = ArcadeAmber,
        onSecondary = NumbiexColors.White,
        background = NumbiexColors.Paper,
        surface = ArcadePanel,
        onSurface = ArcadeInk,
        surfaceVariant = NumbiexColors.ArcadeCream,
        onSurfaceVariant = ArcadeDim,
        outline = NumbiexColors.Border,
    )

@Composable
internal fun ActionFeedback(state: ArcadeSnapshot) {
    val actionEvent =
        state.timeline.lastOrNull { event ->
            event.tick == state.tick && event.kind in
                setOf(
                    "fan_changed",
                    "mist_changed",
                    "probe_checked",
                    "transmit_interval",
                    "freshness_limit",
                    "fresh_requested",
                    "signal",
                )
        } ?: return
    val (title, detail) =
        when (actionEvent.kind) {
            "fan_changed" -> {
                if (actionEvent.value ==
                    1.0
                ) {
                    "Fan is on" to "The greenhouse will cool faster this moment."
                } else {
                    "Fan is off" to "The greenhouse will cool more slowly."
                }
            }

            "mist_changed" -> {
                if (actionEvent.value ==
                    1.0
                ) {
                    "Mist is on" to "Mist helps most when the fan is running too."
                } else {
                    "Mist is off" to
                        "Your team is using less water this moment."
                }
            }

            "probe_checked" -> {
                "Fault recorded" to "The main thermometer is stuck at 22°C. The backup is changing."
            }

            "transmit_interval" -> {
                "Send rate updated" to "A longer gap saves messages but can hide a quick change."
            }

            "freshness_limit" -> {
                "Freshness limit updated" to "Readings older than this count will be marked stale."
            }

            "fresh_requested" -> {
                "Fresh reading requested" to "The next message that arrives will update the receiver."
            }

            else -> {
                "Message sent" to "Your partner can see your note in the round timeline."
            }
        }
    Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ArcadeCream)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = ArcadeMint, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
            Text(detail, color = ArcadeInk, fontSize = NumbiexTypography.Label)
        }
    }
}

@Composable
internal fun RoleViewCard(
    state: ArcadeSnapshot,
    role: ArcadeRole,
    modifier: Modifier,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (role ==
                    ArcadeRole.OPERATOR
                ) {
                    "Your greenhouse"
                } else if (role ==
                    ArcadeRole.ENGINEER
                ) {
                    "Your instruments"
                } else if (role ==
                    ArcadeRole.SENDER
                ) {
                    "Your station"
                } else {
                    "Your receiver"
                },
                color = ArcadeMint,
                fontSize = NumbiexTypography.Label,
            )
            when (role) {
                ArcadeRole.OPERATOR -> {
                    Text("Air ${state.greenhouseTemperature.toInt()}°C", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text(
                        "Target 20–28°C — fan ${if (state.fanOn) "on" else "off"} — mist ${if (state.mistOn) "on" else "off"}",
                        color = ArcadeDim,
                        fontSize = NumbiexTypography.Label,
                    )
                }

                ArcadeRole.ENGINEER -> {
                    Text("Primary ${state.primaryTemperature.toInt()}°C", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text(
                        "${if (state.primaryFrozen) "Frozen" else "Fresh"} — backup ${state.backupTemperature.toInt()}°C",
                        color = if (state.primaryFrozen) ArcadeRed else ArcadeMint,
                    )
                }

                ArcadeRole.SENDER -> {
                    Text("Send every ${state.transmitEveryTicks} moments", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text("A short burst can be missed", color = ArcadeAmber)
                }

                ArcadeRole.RECEIVER -> {
                    val age = state.lastReceivedTick?.let { state.tick - it } ?: 0
                    Text(
                        "Last ${state.lastReceivedTemperature?.toInt() ?: "—"}°C — age $age",
                        color = ArcadeInk,
                        fontSize = NumbiexTypography.Label,
                    )
                    Text(
                        if (age >
                            state.freshnessLimitTicks
                        ) {
                            "Stale — game packets only"
                        } else {
                            "Fresh — game packets only"
                        },
                        color =
                            if (age >
                                state.freshnessLimitTicks
                            ) {
                                ArcadeAmber
                            } else {
                                ArcadeMint
                            },
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlayerControls(
    state: ArcadeSnapshot,
    role: ArcadeRole,
    onAction: (ArcadeAction) -> Unit,
    modifier: Modifier,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Choose an action", color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
            Text(
                when (role) {
                    ArcadeRole.OPERATOR -> "The fan cools steadily. Mist has a stronger effect with the fan."
                    ArcadeRole.ENGINEER -> "Checking the probe records the fault for your team."
                    ArcadeRole.SENDER -> "Choose a send interval. Shorter intervals use more messages."
                    ArcadeRole.RECEIVER -> "Set when a reading should count as too old, or request a new one."
                },
                color = ArcadeDim,
                fontSize = NumbiexTypography.Label,
            )
            when (role) {
                ArcadeRole.OPERATOR -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onAction(ArcadeAction.SetFan(!state.fanOn)) }) { Text(if (state.fanOn) "Fan off" else "Fan on") }
                        OutlinedButton(
                            onClick = { onAction(ArcadeAction.SetMist(!state.mistOn)) },
                        ) { Text(if (state.mistOn) "Mist off" else "Mist on") }
                    }
                }

                ArcadeRole.ENGINEER -> {
                    Button(onClick = {
                        onAction(ArcadeAction.CheckProbe)
                    }, enabled = !state.probeChecked) { Text(if (state.probeChecked) "Probe checked" else "Check probe") }
                }

                ArcadeRole.SENDER -> {
                    Text("Transmission interval ${state.transmitEveryTicks}", color = ArcadeDim)
                    Slider(
                        value = state.transmitEveryTicks.toFloat(),
                        onValueChange = { onAction(ArcadeAction.SetTransmitEvery(it.toInt().coerceIn(1, 5))) },
                        valueRange =
                            1f..5f,
                        steps = 3,
                    )
                }

                ArcadeRole.RECEIVER -> {
                    Text("Stale after ${state.freshnessLimitTicks} moments", color = ArcadeDim)
                    Slider(
                        value = state.freshnessLimitTicks.toFloat(),
                        onValueChange = { onAction(ArcadeAction.SetFreshnessLimit(it.toInt().coerceIn(1, 5))) },
                        valueRange =
                            1f..5f,
                        steps = 3,
                    )
                    OutlinedButton(onClick = { onAction(ArcadeAction.RequestFreshReading) }) { Text("Request a fresh reading") }
                }
            }
        }
    }
}

@Composable
internal fun ArcadeDebrief(
    state: ArcadeSnapshot,
    role: ArcadeRole,
    onSelectEvent: (Int) -> Unit,
    onRematch: () -> Unit,
    onSwapRoles: () -> Unit,
    onOpenTelemetry: () -> Unit,
) {
    val outcome = remember(state) { ArcadeRoundScoring.evaluate(state) }
    val decisiveIndex =
        remember(state) {
            val kind = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "probe_frozen" else "packet_lost"
            state.timeline.indexOfFirst { it.kind == kind }.takeIf { it >= 0 } ?: state.timeline.lastIndex
        }
    var selected by remember(state) { mutableIntStateOf(decisiveIndex) }
    val selectedEvent = state.timeline.getOrNull(selected)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash)) {
            Row(
                Modifier.fillMaxWidth().padding(9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(painterResource(Res.drawable.arcade_guide_cat), "Numbiex field guide", Modifier.size(58.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Case finished", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                    Text(outcome.headline, color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
                    Text(outcome.detail, color = ArcadeDim, fontSize = NumbiexTypography.Label)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${"★".repeat(outcome.stars)}${"☆".repeat(3 - outcome.stars)}", color = ArcadeAmber)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(PixelDark),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(
                                        outcome.score / 100f,
                                    ).height(7.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ArcadeMint),
                            )
                        }
                        Text("${outcome.score}", color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text(
            "Round report — ${if (state.connection.name == "PRACTICE") "Solo practice" else "Nearby team"}",
            color = ArcadeAmber,
            fontSize = NumbiexTypography.Label,
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > 760.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        PixelScene(state, Modifier.fillMaxWidth().height(220.dp))
                        selectedEvent?.let { EventPerspective(state, it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onRematch) { Text("Rematch") }
                            OutlinedButton(onClick = onSwapRoles) { Text("Swap roles") }
                        }
                        OutlinedButton(onClick = onOpenTelemetry) { Text("Open telemetry in Workbench") }
                    }
                    EventTimeline(state, selected, {
                        selected = it
                        onSelectEvent(it)
                    }, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelScene(state, Modifier.fillMaxWidth().height(170.dp))
                    selectedEvent?.let { EventPerspective(state, it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = onRematch) { Text("Rematch") }
                        OutlinedButton(onClick = onSwapRoles) { Text("Swap roles") }
                    }
                    OutlinedButton(onClick = onOpenTelemetry, modifier = Modifier.fillMaxWidth()) { Text("Open telemetry in Workbench") }
                    EventTimeline(state, selected, {
                        selected = it
                        onSelectEvent(it)
                    }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EventPerspective(
    state: ArcadeSnapshot,
    event: ArcadeTimelineEvent,
) {
    val firstRole = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "Operator" else "Sender"
    val secondRole = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "Engineer" else "Receiver"
    val temperatureAtMoment =
        state.timeline
            .lastOrNull {
                it.tick == event.tick &&
                    it.kind in setOf("in_range", "out_of_range", "conditions_shift", "packet_received", "packet_lost")
            }?.value
    val fanAtMoment =
        state.timeline
            .lastOrNull { it.tick <= event.tick && it.kind == "fan_changed" }
            ?.value
            ?.let { it > 0.0 } ?: false
    val mistAtMoment =
        state.timeline
            .lastOrNull { it.tick <= event.tick && it.kind == "mist_changed" }
            ?.value
            ?.let { it > 0.0 } ?: false
    val intervalAtMoment =
        state.timeline
            .lastOrNull { it.tick <= event.tick && it.kind == "transmit_interval" }
            ?.value
            ?.toInt() ?: 1
    val thresholdAtMoment =
        state.timeline
            .lastOrNull { it.tick <= event.tick && it.kind == "freshness_limit" }
            ?.value
            ?.toInt() ?: 1
    val firstKnows =
        when (state.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                "Greenhouse ${(temperatureAtMoment ?: state.greenhouseTemperature).toInt()}°C — " +
                    "fan ${if (fanAtMoment) "on" else "off"}, mist ${if (mistAtMoment) "on" else "off"}"
            }

            ArcadeGame.PACKET_POST -> {
                "Transmission interval $intervalAtMoment moments — burst loss is a game event"
            }
        }
    val secondKnows =
        when (state.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                val backup = temperatureAtMoment ?: state.backupTemperature
                val primary = if (event.tick >= 3) 22.0 else backup
                "Probe ${primary.toInt()}°C${if (event.tick >= 3) " (frozen)" else ""} — backup ${backup.toInt()}°C"
            }

            ArcadeGame.PACKET_POST -> {
                val latest = state.timeline.lastOrNull { it.kind == "packet_received" && it.tick <= event.tick }
                val lastValue = latest?.value ?: 22.0
                "Last ${lastValue.toInt()}°C — age ${event.tick - (latest?.tick ?: 0)} — stale after $thresholdAtMoment"
            }
        }
    Card(
        colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("At moment ${event.tick}: ${event.message}", color = ArcadeInk, fontSize = NumbiexTypography.Label)
            Text("$firstRole knew: $firstKnows", color = ArcadeMint, fontSize = NumbiexTypography.Label)
            Text("$secondRole knew: $secondKnows", color = ArcadeAmber, fontSize = NumbiexTypography.Label)
        }
    }
}

@Composable
private fun EventTimeline(
    state: ArcadeSnapshot,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        Text("Both players' timeline", color = ArcadeInk, fontSize = NumbiexTypography.Label)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            itemsIndexed(state.timeline) { index, event ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onSelect(index) },
                    colors = CardDefaults.cardColors(containerColor = if (index == selected) NumbiexColors.ForestWash else ArcadePanel),
                ) {
                    Row(Modifier.padding(9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${event.tick}", color = ArcadeAmber)
                        Column {
                            Text(event.message, color = ArcadeInk, fontSize = NumbiexTypography.Label)
                            if (index ==
                                selected
                            ) {
                                Text(
                                    "Both roles can review this moment after the round.",
                                    color = ArcadeMint,
                                    fontSize = NumbiexTypography.Label,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PixelScene(
    state: ArcadeSnapshot,
    modifier: Modifier = Modifier,
) {
    val game = state.game
    val tick = state.tick
    val motion = rememberInfiniteTransition(label = "arcade scene motion")
    val fanAngle by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart),
        label = "fan rotation",
    )
    val breeze by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "breeze",
    )
    val packetProgress by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart),
        label = "packet travel",
    )
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(NumbiexColors.ArcadeCream)) {
        Image(
            painter =
                painterResource(
                    if (game ==
                        ArcadeGame.GREENHOUSE_SHIFT
                    ) {
                        Res.drawable.greenhouse_stage
                    } else {
                        Res.drawable.packet_post_stage
                    },
                ),
            contentDescription = if (game == ArcadeGame.GREENHOUSE_SHIFT) "Night greenhouse" else "Packet dispatch desk",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (game == ArcadeGame.GREENHOUSE_SHIFT) {
                val fanCenter = Offset(w * .72f, h * .31f)
                val radius = minOf(w, h) * .075f
                drawCircle(NumbiexColors.Forest, radius * .9f, fanCenter, style = Stroke(radius * .12f))
                val bladeAngle = if (state.fanOn) fanAngle else -24f
                rotate(bladeAngle, fanCenter) {
                    repeat(4) { blade ->
                        rotate(blade * 90f, fanCenter) {
                            drawRoundRect(
                                ArcadeAmber,
                                Offset(fanCenter.x - radius * .13f, fanCenter.y - radius * .84f),
                                androidx.compose.ui.geometry
                                    .Size(radius * .26f, radius * .78f),
                            )
                        }
                    }
                }
                drawCircle(if (state.fanOn) ArcadeMint else ArcadeDim, radius * .18f, fanCenter)
                if (state.mistOn) {
                    val nozzle = Offset(w * .82f, h * .48f)
                    repeat(4) { index ->
                        val spread = (index - 1.5f) * (0.045f + breeze * .012f)
                        drawLine(
                            NumbiexColors.ArcadeSky.copy(alpha = .55f),
                            nozzle,
                            Offset(
                                nozzle.x - w * (.12f + breeze * .015f),
                                nozzle.y + h * spread,
                            ),
                            strokeWidth = 2.2f,
                        )
                    }
                }
                val probeColor = if (state.primaryFrozen) ArcadeRed else ArcadeMint
                listOf(.43f, .59f).forEachIndexed { index, x ->
                    val stem = Offset(w * x, h * .65f)
                    drawLine(if (index == 0) probeColor else ArcadeMint, stem, Offset(stem.x, stem.y - h * .19f), strokeWidth = 3f)
                    drawCircle(if (index == 0) probeColor else ArcadeMint, 5f, Offset(stem.x, stem.y - h * .20f))
                }
                val sway = (breeze - .5f) * 6f
                listOf(.27f, .50f, .73f).forEachIndexed { index, x ->
                    val base = Offset(w * x, h * .82f)
                    val leaf = Offset(base.x + sway, base.y - h * (.10f + index % 2 * .035f))
                    drawLine(ArcadeMint, base, leaf, strokeWidth = 4f)
                    drawCircle(NumbiexColors.ArcadeLeaf, 7f, leaf)
                }
            } else {
                val sender = Offset(w * .20f, h * .53f)
                val receiver = Offset(w * .81f, h * .53f)
                val route =
                    Path().apply {
                        moveTo(sender.x, sender.y)
                        cubicTo(w * .38f, h * .35f, w * .62f, h * .70f, receiver.x, receiver.y)
                    }
                drawPath(route, ArcadeMint.copy(alpha = .75f), style = Stroke(3f))
                drawCircle(ArcadeMint, 8f, sender)
                drawCircle(if (state.lostPacketTicks.contains(tick) || state.roleViewIsStale()) ArcadeAmber else ArcadeMint, 10f, receiver)
                if (tick in ArcadeEngine.PACKET_LOSS_TICKS || tick in state.lostPacketTicks) {
                    val drop = Offset(w * .51f, h * .52f)
                    drawLine(ArcadeRed, Offset(drop.x - 10f, drop.y - 10f), Offset(drop.x + 10f, drop.y + 10f), 4f)
                    drawLine(ArcadeRed, Offset(drop.x + 10f, drop.y - 10f), Offset(drop.x - 10f, drop.y + 10f), 4f)
                } else {
                    val t = packetProgress
                    val packet = Offset(w * (.20f + .61f * t), h * (.53f + .03f * kotlin.math.sin(t * 6.2831855f)))
                    drawRoundRect(
                        ArcadeAmber,
                        Offset(packet.x - 8f, packet.y - 7f),
                        androidx.compose.ui.geometry
                            .Size(16f, 14f),
                    )
                }
                state.lastReceivedTemperature?.let { value ->
                    val age = (state.tick - (state.lastReceivedTick ?: state.tick)).coerceAtLeast(0)
                    drawCircle(if (age > state.freshnessLimitTicks) ArcadeRed else ArcadeMint, 5f, Offset(receiver.x, receiver.y - 30f))
                }
            }
        }
        Text(
            if (game ==
                ArcadeGame.GREENHOUSE_SHIFT
            ) {
                "Fan ${if (state.fanOn) "on" else "off"} — mist ${if (state.mistOn) "on" else "off"} — probe ${if (state.primaryFrozen) "frozen" else "live"}"
            } else {
                "Sender → receiver — ${if (state.lastReceivedTick?.let {
                        state.tick - it > state.freshnessLimitTicks
                    } == true
                ) {
                    "reading stale"
                } else {
                    "reading ${state.lastReceivedTemperature?.toInt()?.let { "$it°C" } ?: "waiting"}"
                }}"
            },
            color = ArcadeInk,
            fontSize = NumbiexTypography.Label,
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(
                        RoundedCornerShape(6.dp),
                    ).background(NumbiexColors.Ink.copy(alpha = .82f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

private fun ArcadeSnapshot.roleViewIsStale(): Boolean = lastReceivedTick?.let { tick - it > freshnessLimitTicks } == true

internal fun defaultRole(game: ArcadeGame) = if (game == ArcadeGame.GREENHOUSE_SHIFT) ArcadeRole.OPERATOR else ArcadeRole.SENDER

internal fun partnerRole(
    game: ArcadeGame,
    role: ArcadeRole,
) = if (game == ArcadeGame.GREENHOUSE_SHIFT) {
    if (role == ArcadeRole.OPERATOR) ArcadeRole.ENGINEER else ArcadeRole.OPERATOR
} else if (role == ArcadeRole.SENDER) {
    ArcadeRole.RECEIVER
} else {
    ArcadeRole.SENDER
}

internal fun roleTitle(role: ArcadeRole) =
    when (role) {
        ArcadeRole.OPERATOR -> "Operator"
        ArcadeRole.ENGINEER -> "Engineer"
        ArcadeRole.SENDER -> "Sender"
        ArcadeRole.RECEIVER -> "Receiver"
    }

internal fun roleDescription(
    role: ArcadeRole,
    game: ArcadeGame,
) = when (role) {
    ArcadeRole.OPERATOR -> "Use the fan and mist to keep the plants comfortable."
    ArcadeRole.ENGINEER -> "Compare the two thermometers and flag the one that is stuck."
    ArcadeRole.SENDER -> "Pick how often messages are sent."
    ArcadeRole.RECEIVER -> "Spot old information and ask for a fresh message."
}
