package org.numbiex.project

import org.numbiex.project.theme.NumbiexTypography

import org.numbiex.project.theme.NumbiexColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.numbiex.project.arcade.ArcadeAction
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadePhase
import org.numbiex.project.arcade.ArcadeRole
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeRoomState
import org.numbiex.project.arcade.ArcadeSnapshot
import org.numbiex.project.arcade.ArcadeTimelineEvent
import org.numbiex.project.arcade.ArcadeRoundScoring
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import org.jetbrains.compose.resources.painterResource
import numbiex.sharedui.generated.resources.Res
import numbiex.sharedui.generated.resources.greenhouse_stage
import numbiex.sharedui.generated.resources.packet_post_stage
import numbiex.sharedui.generated.resources.arcade_guide_cat

private val ArcadeInk = NumbiexColors.Ink
private val ArcadeDim = NumbiexColors.Muted
private val ArcadePanel = NumbiexColors.Surface
private val ArcadeMint = NumbiexColors.Forest
private val ArcadeAmber = NumbiexColors.Ochre
private val ArcadeRed = NumbiexColors.Fault
private val PixelDark = NumbiexColors.ArcadeCream
private val ArcadeColorScheme = lightColorScheme(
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
internal fun ArcadeExperience(
    isDesktop: Boolean,
    onOpenTelemetry: (ArcadeSnapshot) -> Unit,
    roomController: ArcadeRoomController?,
    soundMuted: Boolean,
    onSoundMutedChange: (Boolean) -> Unit,
    onCue: (ArcadeCue) -> Unit,
) {
    val roomUi by (roomController?.state?.collectAsState() ?: remember { mutableStateOf(ArcadeRoomState(null, null)) })
    val scope = rememberCoroutineScope()
    var selectedGame by remember { mutableStateOf(ArcadeGame.GREENHOUSE_SHIFT) }
    var selectedRole by remember { mutableStateOf<ArcadeRole?>(null) }
    var engine by remember { mutableStateOf<ArcadeEngine?>(null) }
    var round by remember { mutableStateOf<ArcadeSnapshot?>(null) }
    var screen by remember { mutableStateOf("home") }
    var swapAfterRound by remember { mutableIntStateOf(0) }
    var onlineMode by remember { mutableStateOf(false) }
    var lastCueRevision by remember { mutableStateOf<Long?>(null) }
    var lastCuePhase by remember { mutableStateOf<ArcadePhase?>(null) }

    androidx.compose.runtime.LaunchedEffect(round?.revision) {
        val current = round ?: return@LaunchedEffect
        val previousRevision = lastCueRevision
        if (previousRevision != null && current.revision > previousRevision) {
            val event = current.timeline.lastOrNull()
            val cue = when {
                current.phase == ArcadePhase.DEBRIEF && lastCuePhase != ArcadePhase.DEBRIEF -> ArcadeCue.ROUND_END
                event?.kind == "fan_changed" && event.value == 1.0 -> ArcadeCue.FAN_START
                event?.kind == "mist_changed" && event.value == 1.0 -> ArcadeCue.MIST
                event?.kind == "packet_lost" -> ArcadeCue.PACKET_SEND
                event?.kind == "packet_received" -> ArcadeCue.PACKET_RECEIVE
                event?.kind in setOf("fan_changed", "mist_changed") -> ArcadeCue.SWITCH
                else -> null
            }
            if (!soundMuted && cue != null) onCue(cue)
        }
        lastCueRevision = current.revision
        lastCuePhase = current.phase
    }

    androidx.compose.runtime.LaunchedEffect(roomUi.snapshot, roomUi.connected, roomUi.hostReady, roomUi.guestReady, onlineMode) {
        val remote = roomUi.snapshot
        if (onlineMode && remote != null) {
            round = remote
            selectedRole = roomUi.localRole
            if (!roomUi.connected) screen = if (isDesktop) "host-lobby" else "join-lobby"
            else if (roomUi.hostReady && roomUi.guestReady) screen = if (remote.phase == ArcadePhase.DEBRIEF) "debrief" else "round"
            else if (screen == "round" || screen == "debrief") screen = if (isDesktop) "host-lobby" else "join-lobby"
        }
    }

    fun startPractice(role: ArcadeRole) {
        onlineMode = false
        roomController?.leave()
        selectedRole = role
        engine = ArcadeEngine.practice(selectedGame, role, seed = 173L + swapAfterRound)
        round = engine?.snapshot
        screen = "round"
    }

    fun send(role: ArcadeRole, action: ArcadeAction) {
        if (onlineMode) {
            roomController?.submit(action)
            return
        }
        val active = engine ?: return
        val state = active.snapshot
        val result = active.accept(active.command("c${state.revision}-${state.tick}", role, action))
        if (result == org.numbiex.project.arcade.ArcadeCommandResult.ACCEPTED) round = active.snapshot
    }

    fun advance() {
        if (onlineMode) {
            roomController?.advance()
            round = roomController?.state?.value?.snapshot ?: round
            return
        }
        round = engine?.advanceTick()
        if (round?.phase == ArcadePhase.DEBRIEF) screen = "debrief"
    }

    MaterialTheme(colorScheme = ArcadeColorScheme) {
    Column(Modifier.fillMaxSize().background(PixelDark).padding(if (isDesktop) 18.dp else 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onSoundMutedChange(!soundMuted) }) { Text(if (soundMuted) "Sound off" else "Sound on", color = ArcadeMint) }
            if (screen != "home") OutlinedButton(onClick = { screen = "home" }) { Text("Home") }
        }
        Spacer(Modifier.height(if (isDesktop) 14.dp else 6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
        when (screen) {
            "home" -> ArcadeHome(
                isDesktop = isDesktop,
                selectedGame = selectedGame,
                onSelectGame = { selectedGame = it },
                onPractice = { screen = "briefing" },
                onHost = {
                    onlineMode = true
                    roomController?.host(selectedGame, "Host")
                    screen = "host-lobby"
                },
                onJoin = {
                    onlineMode = true
                    screen = "join-lobby"
                },
            )
            "briefing" -> MissionBriefing(selectedGame, isDesktop, onBack = { screen = "home" }, onContinue = { screen = "roles" })
            "roles" -> RoleSelection(selectedGame, onBack = { screen = "briefing" }, onStart = ::startPractice)
            "host-lobby", "join-lobby" -> NearbyLobby(
                game = selectedGame,
                isHost = screen == "host-lobby",
                isDesktop = isDesktop,
                roomState = roomUi,
                onJoin = { invite, playerName -> scope.launch { roomController?.join(invite, playerName) } },
                onReady = { roomController?.ready() },
                onSwapRoles = { roomController?.rematch(true) },
                onStartPractice = { roomController?.leave(); onlineMode = false; screen = "roles" },
            )
            "round" -> round?.let { state ->
                val role = if (onlineMode) roomUi.localRole ?: defaultRole(state.game) else selectedRole ?: defaultRole(state.game)
                ArcadeRound(
                    isDesktop = isDesktop,
                    state = state,
                    role = role,
                    canAdvance = !onlineMode || (roomUi.localIsHost && roomUi.hostReady && roomUi.guestReady),
                    advanceLabel = if (onlineMode && !roomUi.localIsHost) "Host advances the round" else "Waiting for your partner…",
                    onAction = { action -> send(role, action) },
                    onAdvance = ::advance,
                    onSignal = { action -> send(role, action) },
                )
            }
            "debrief" -> round?.let { state ->
                val role = if (onlineMode) roomUi.localRole ?: defaultRole(state.game) else selectedRole ?: defaultRole(selectedGame)
                ArcadeDebrief(
                    state = state,
                    role = role,
                    onSelectEvent = { },
                    onRematch = {
                        if (onlineMode) { roomController?.rematch(false); screen = if (isDesktop) "host-lobby" else "join-lobby" }
                        else screen = "roles"
                    },
                    onSwapRoles = {
                        if (onlineMode) { roomController?.rematch(true); screen = if (isDesktop) "host-lobby" else "join-lobby" }
                        else {
                            swapAfterRound += 1
                            startPractice(partnerRole(selectedGame, role))
                        }
                    },
                    onOpenTelemetry = { onOpenTelemetry(state) },
                )
            }
        }
        }
    }
    }
}

@Composable
private fun ArcadeHome(
    isDesktop: Boolean,
    selectedGame: ArcadeGame,
    onSelectGame: (ArcadeGame) -> Unit,
    onPractice: () -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Numbiex Arcade", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                Text("Choose a case", color = ArcadeInk, fontSize = if (isDesktop) NumbiexTypography.Headline else NumbiexTypography.HeadlineSmall, fontWeight = FontWeight.SemiBold)
                Text("Short co-op stories. Practice solo or bring a friend.", color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
        }
        item {
            val greenhouse = selectedGame == ArcadeGame.GREENHOUSE_SHIFT
            Box(
                Modifier.fillMaxWidth().height(if (isDesktop) 205.dp else 156.dp)
                    .clip(RoundedCornerShape(20.dp)),
            ) {
                Image(
                    painter = painterResource(if (greenhouse) Res.drawable.greenhouse_stage else Res.drawable.packet_post_stage),
                    contentDescription = if (greenhouse) "Pixel art greenhouse at night" else "Pixel art message dispatch desk at night",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, PixelDark.copy(alpha = .94f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (greenhouse) "Greenhouse Shift" else "Packet Post", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                    Text(if (greenhouse) "Save the greenhouse" else "Get the message through", color = ArcadeInk, fontSize = NumbiexTypography.HeadlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (greenhouse) "Keep the plants safe. Find the thermometer that stopped changing."
                        else "Messages go missing. Help the receiver know when a reading is old.",
                        color = ArcadeInk,
                        fontSize = NumbiexTypography.Label,
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameTile(ArcadeGame.GREENHOUSE_SHIFT, selectedGame == ArcadeGame.GREENHOUSE_SHIFT, onSelectGame, Modifier.weight(1f))
                GameTile(ArcadeGame.PACKET_POST, selectedGame == ArcadeGame.PACKET_POST, onSelectGame, Modifier.weight(1f))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onPractice, modifier = Modifier.fillMaxWidth()) { Text("Play this case") }
                Text("Eight turns. Practice alone or invite someone nearby.", color = ArcadeDim, fontSize = NumbiexTypography.Caption)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isDesktop) {
                    OutlinedButton(onClick = onHost, modifier = Modifier.weight(1f)) { Text("Host a friend", maxLines = 1) }
                    OutlinedButton(onClick = onJoin, modifier = Modifier.weight(1f)) { Text("Join a friend", maxLines = 1) }
                } else OutlinedButton(onClick = onJoin, modifier = Modifier.weight(1f)) { Text("Join a friend", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun MissionBriefing(game: ArcadeGame, isDesktop: Boolean, onBack: () -> Unit, onContinue: () -> Unit) {
    val isGreenhouse = game == ArcadeGame.GREENHOUSE_SHIFT
    Column(
        Modifier.fillMaxSize().widthIn(max = 820.dp).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
            Row(Modifier.fillMaxWidth().padding(if (isDesktop) 20.dp else 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(Res.drawable.arcade_guide_cat),
                    contentDescription = "Numbiex field guide cat holding a magnifying glass",
                    modifier = Modifier.size(if (isDesktop) 132.dp else 96.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Choose a scenario", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                    Text(if (isGreenhouse) "The stuck thermometer" else "The missing messages", color = ArcadeInk, fontSize = if (isDesktop) NumbiexTypography.Headline else NumbiexTypography.HeadlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (isGreenhouse) "One thermometer stopped changing. The greenhouse did not. Help the team protect the plants and find out which reading to trust."
                        else "A warm greenhouse reading is on its way, but some messages will disappear. Keep the receiver from acting on old information.",
                        color = ArcadeDim,
                    )
                }
            }
        }
        Text("How to play", color = ArcadeMint, fontSize = NumbiexTypography.TitleSmall)
        MissionStep("1", if (isGreenhouse) "Watch the two thermometers" else "Watch the temperature messages", if (isGreenhouse) "The backup thermometer keeps updating. Compare it with the main one." else "The sender chooses how often to send. The receiver sees the last message that arrived.")
        MissionStep("2", if (isGreenhouse) "Make a helpful change" else "Choose when a reading is too old", if (isGreenhouse) "Use the fan or mist to keep the air between 20° and 28°C." else "Fewer messages save effort, but long gaps can hide a change. Ask for a fresh reading when you need one.")
        MissionStep("3", "See what your choices changed", "Advance through eight moments, then review the result and the story of the round.")
        Text(if (isGreenhouse) "Play solo: your practice partner handles the other job. Swap roles after the round. No sensor or internet is needed." else "Play solo with a practice partner, or invite a friend nearby. This simulation uses made-up readings, not a real device.", color = ArcadeDim, fontSize = NumbiexTypography.Label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onContinue, modifier = Modifier.weight(1f)) { Text("Choose a role") }
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun MissionStep(number: String, title: String, description: String) {
    Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(number, color = ArcadeAmber, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = ArcadeInk, fontWeight = FontWeight.SemiBold)
                Text(description, color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
        }
    }
}

@Composable
private fun GameTile(game: ArcadeGame, selected: Boolean, onClick: (ArcadeGame) -> Unit, modifier: Modifier) {
    val title = if (game == ArcadeGame.GREENHOUSE_SHIFT) "Greenhouse Shift" else "Packet Post"
    val artwork = if (game == ArcadeGame.GREENHOUSE_SHIFT) Res.drawable.greenhouse_stage else Res.drawable.packet_post_stage
    Card(
        modifier = modifier.clickable { onClick(game) },
        colors = CardDefaults.cardColors(containerColor = if (selected) NumbiexColors.ForestWash else ArcadePanel),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, ArcadeMint) else null,
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Image(
                painter = painterResource(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(if (selected) 58.dp else 48.dp).clip(RoundedCornerShape(9.dp)),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                if (selected) CheckIcon(ArcadeMint)
            }
        }
    }
}

@Composable
private fun RoleSelection(game: ArcadeGame, onBack: () -> Unit, onStart: (ArcadeRole) -> Unit) {
    val roles = if (game == ArcadeGame.GREENHOUSE_SHIFT) listOf(ArcadeRole.OPERATOR, ArcadeRole.ENGINEER) else listOf(ArcadeRole.SENDER, ArcadeRole.RECEIVER)
    Column(Modifier.fillMaxWidth().widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pick your role", color = ArcadeInk, fontSize = NumbiexTypography.HeadlineSmall)
        Text("Playing solo? Your practice partner takes the other job. You can swap jobs after the round.", color = ArcadeDim)
        roles.forEach { role ->
            Card(colors = CardDefaults.cardColors(containerColor = ArcadePanel), modifier = Modifier.fillMaxWidth().clickable { onStart(role) }) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(roleTitle(role), color = ArcadeInk, fontSize = NumbiexTypography.Title)
                        Text(roleDescription(role, game), color = ArcadeDim, fontSize = NumbiexTypography.Label)
                    }
                        Button(onClick = { onStart(role) }, modifier = Modifier.widthIn(min = 74.dp)) { Text("Choose", maxLines = 1) }
                }
            }
        }
        OutlinedButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun NearbyLobby(
    game: ArcadeGame,
    isHost: Boolean,
    isDesktop: Boolean,
    roomState: ArcadeRoomState,
    onJoin: (String, String) -> Unit,
    onReady: () -> Unit,
    onSwapRoles: () -> Unit,
    onStartPractice: () -> Unit,
) {
    var invitationText by remember(roomState.invitation) { mutableStateOf(roomState.invitation.orEmpty()) }
    var playerName by remember { mutableStateOf("Player 2") }
    Column(Modifier.fillMaxWidth().widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (isHost) "Host a nearby room" else "Join a nearby room", color = ArcadeInk, fontSize = NumbiexTypography.HeadlineSmall)
        Card(colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (game == ArcadeGame.GREENHOUSE_SHIFT) "Greenhouse Shift" else "Packet Post", color = ArcadeInk)
                Text("Nearby play uses local Wi-Fi. Practice stays fully offline.", color = ArcadeDim)
                if (isHost) {
                    Text("You: ${if (game == ArcadeGame.GREENHOUSE_SHIFT) "Operator" else "Sender"} — Player 2: ${if (game == ArcadeGame.GREENHOUSE_SHIFT) "Engineer" else "Receiver"}", color = ArcadeMint)
                    roomState.invitation?.let { invite ->
                        Text("Invite address", color = ArcadeDim, fontSize = NumbiexTypography.Label)
                        QrCodeCanvas(invite, Modifier.size(176.dp).align(Alignment.CenterHorizontally))
                        Text("Scan this code, or copy the invite address below.", color = ArcadeDim, fontSize = NumbiexTypography.Label)
                        androidx.compose.foundation.text.selection.SelectionContainer { Text(invite, color = ArcadeAmber, fontSize = NumbiexTypography.Label) }
                    }
                    Text(roomState.status, color = if (roomState.connected) ArcadeMint else ArcadeDim)
                    if (roomState.connected) {
                        Text("Host ${if (roomState.hostReady) "ready" else "not ready"} — Player 2 ${if (roomState.guestReady) "ready" else "not ready"}", color = ArcadeDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onReady, enabled = !roomState.hostReady) { Text("Ready") }
                            OutlinedButton(onClick = onSwapRoles, enabled = !roomState.hostReady && !roomState.guestReady) { Text("Swap roles") }
                        }
                    }
                } else {
                    if (!roomState.connected) {
                        if (!isDesktop) Text("Start Host nearby in the Windows Arcade, then paste its invite address here.", color = ArcadeAmber, fontSize = NumbiexTypography.Label)
                        OutlinedTextField(value = playerName, onValueChange = { playerName = it.take(32) }, label = { Text("Player name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = invitationText, onValueChange = { invitationText = it.take(256) }, label = { Text("Paste Windows invite address") }, modifier = Modifier.fillMaxWidth())
                        Button(onClick = { onJoin(invitationText, playerName) }, enabled = invitationText.startsWith("http://")) { Text("Join room") }
                    } else {
                        Text("You: ${roomState.localRole?.name?.lowercase()}", color = ArcadeMint)
                        Text("${roomState.status} — host advances the shared round", color = ArcadeDim)
                        Text("Host ${if (roomState.hostReady) "ready" else "not ready"} — You ${if (roomState.guestReady) "ready" else "not ready"}", color = ArcadeDim)
                        Button(onClick = onReady, enabled = !roomState.guestReady) { Text("Ready") }
                    }
                }
            }
        }
        Button(onClick = onStartPractice) { Text("Play practice instead") }
    }
}

@Composable
private fun ArcadeRound(
    isDesktop: Boolean,
    state: ArcadeSnapshot,
    role: ArcadeRole,
    canAdvance: Boolean,
    advanceLabel: String,
    onAction: (ArcadeAction) -> Unit,
    onAdvance: () -> Unit,
    onSignal: (ArcadeAction) -> Unit,
) {
    val objective = when (role) {
        ArcadeRole.OPERATOR -> "Keep plants between 20° and 28°C with the fan and mist."
        ArcadeRole.ENGINEER -> if (state.primaryFrozen) "The main thermometer is stuck at 22°C. Check the probe to record the fault." else "Compare the thermometers. Watch for one that stops changing."
        ArcadeRole.SENDER -> "Choose how often to send. Fewer messages may miss a change."
        ArcadeRole.RECEIVER -> "Watch for an old reading. Request a fresh one when needed."
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "Greenhouse Shift" else "Packet Post", color = ArcadeInk, fontSize = if (isDesktop) NumbiexTypography.HeadlineSmall else NumbiexTypography.Title)
                Text("${roleTitle(role)} — moment ${state.tick + 1} of 8", color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
            Text("${state.tick}/8", color = ArcadeMint, fontSize = NumbiexTypography.Label, letterSpacing = 2.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(ArcadeEngine.GREENHOUSE_TICKS) { index ->
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(5.dp)).background(if (index < state.tick) ArcadeMint else ArcadePanel))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Your action this turn", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                Text(objective, color = ArcadeInk, fontSize = NumbiexTypography.Label)
            }
        }
        PixelScene(state, Modifier.fillMaxWidth().height(if (isDesktop) 300.dp else 140.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth > 720.dp) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoleViewCard(state, role, Modifier.weight(1f))
                PlayerControls(state, role, onAction, Modifier.weight(1f))
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RoleViewCard(state, role, Modifier.fillMaxWidth())
                PlayerControls(state, role, onAction, Modifier.fillMaxWidth())
            }
        }
        ActionFeedback(state)
        if (role in setOf(ArcadeRole.OPERATOR, ArcadeRole.SENDER)) {
            OutlinedButton(onClick = { onSignal(ArcadeAction.SendSignal("Check the probe")) }) { Text("Send “Check the probe”") }
        } else {
            OutlinedButton(onClick = { onSignal(ArcadeAction.SendSignal("Try the backup")) }) { Text("Send “Try the backup”") }
        }
        Button(
            onClick = onAdvance,
            enabled = state.phase == ArcadePhase.RUNNING && canAdvance,
            modifier = Modifier.fillMaxWidth().onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.Spacebar)) {
                    onAdvance(); true
                } else false
            }.focusable(),
        ) { Text(if (!canAdvance) advanceLabel else if (state.tick >= 7) "See your round report" else "Play the next moment") }
    }
}

@Composable
private fun ActionFeedback(state: ArcadeSnapshot) {
    val actionEvent = state.timeline.lastOrNull { event ->
        event.tick == state.tick && event.kind in setOf(
            "fan_changed", "mist_changed", "probe_checked", "transmit_interval", "freshness_limit", "fresh_requested", "signal",
        )
    } ?: return
    val (title, detail) = when (actionEvent.kind) {
        "fan_changed" -> if (actionEvent.value == 1.0) "Fan is on" to "The greenhouse will cool faster this moment." else "Fan is off" to "The greenhouse will cool more slowly."
        "mist_changed" -> if (actionEvent.value == 1.0) "Mist is on" to "Mist helps most when the fan is running too." else "Mist is off" to "Your team is using less water this moment."
        "probe_checked" -> "Fault recorded" to "The main thermometer is stuck at 22°C. The backup is changing."
        "transmit_interval" -> "Send rate updated" to "A longer gap saves messages but can hide a quick change."
        "freshness_limit" -> "Freshness limit updated" to "Readings older than this count will be marked stale."
        "fresh_requested" -> "Fresh reading requested" to "The next message that arrives will update the receiver."
        else -> "Message sent" to "Your partner can see your note in the round timeline."
    }
    Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ArcadeCream)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = ArcadeMint, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
            Text(detail, color = ArcadeInk, fontSize = NumbiexTypography.Label)
        }
    }
}

@Composable
private fun RoleViewCard(state: ArcadeSnapshot, role: ArcadeRole, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (role == ArcadeRole.OPERATOR) "Your greenhouse" else if (role == ArcadeRole.ENGINEER) "Your instruments" else if (role == ArcadeRole.SENDER) "Your station" else "Your receiver", color = ArcadeMint, fontSize = NumbiexTypography.Label)
            when (role) {
                ArcadeRole.OPERATOR -> {
                    Text("Air ${state.greenhouseTemperature.toInt()}°C", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text("Target 20–28°C — fan ${if (state.fanOn) "on" else "off"} — mist ${if (state.mistOn) "on" else "off"}", color = ArcadeDim, fontSize = NumbiexTypography.Label)
                }
                ArcadeRole.ENGINEER -> {
                    Text("Primary ${state.primaryTemperature.toInt()}°C", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text("${if (state.primaryFrozen) "Frozen" else "Fresh"} — backup ${state.backupTemperature.toInt()}°C", color = if (state.primaryFrozen) ArcadeRed else ArcadeMint)
                }
                ArcadeRole.SENDER -> {
                    Text("Send every ${state.transmitEveryTicks} moments", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text("A short burst can be missed", color = ArcadeAmber)
                }
                ArcadeRole.RECEIVER -> {
                    val age = state.lastReceivedTick?.let { state.tick - it } ?: 0
                    Text("Last ${state.lastReceivedTemperature?.toInt() ?: "—"}°C — age $age", color = ArcadeInk, fontSize = NumbiexTypography.Label)
                    Text(if (age > state.freshnessLimitTicks) "Stale — game packets only" else "Fresh — game packets only", color = if (age > state.freshnessLimitTicks) ArcadeAmber else ArcadeMint)
                }
            }
        }
    }
}

@Composable
private fun PlayerControls(state: ArcadeSnapshot, role: ArcadeRole, onAction: (ArcadeAction) -> Unit, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Choose an action", color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
            Text(when (role) {
                ArcadeRole.OPERATOR -> "The fan cools steadily. Mist has a stronger effect with the fan."
                ArcadeRole.ENGINEER -> "Checking the probe records the fault for your team."
                ArcadeRole.SENDER -> "Choose a send interval. Shorter intervals use more messages."
                ArcadeRole.RECEIVER -> "Set when a reading should count as too old, or request a new one."
            }, color = ArcadeDim, fontSize = NumbiexTypography.Label)
            when (role) {
                ArcadeRole.OPERATOR -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onAction(ArcadeAction.SetFan(!state.fanOn)) }) { Text(if (state.fanOn) "Fan off" else "Fan on") }
                    OutlinedButton(onClick = { onAction(ArcadeAction.SetMist(!state.mistOn)) }) { Text(if (state.mistOn) "Mist off" else "Mist on") }
                }
                ArcadeRole.ENGINEER -> Button(onClick = { onAction(ArcadeAction.CheckProbe) }, enabled = !state.probeChecked) { Text(if (state.probeChecked) "Probe checked" else "Check probe") }
                ArcadeRole.SENDER -> {
                    Text("Transmission interval ${state.transmitEveryTicks}", color = ArcadeDim)
                    Slider(value = state.transmitEveryTicks.toFloat(), onValueChange = { onAction(ArcadeAction.SetTransmitEvery(it.toInt().coerceIn(1, 5))) }, valueRange = 1f..5f, steps = 3)
                }
                ArcadeRole.RECEIVER -> {
                    Text("Stale after ${state.freshnessLimitTicks} moments", color = ArcadeDim)
                    Slider(value = state.freshnessLimitTicks.toFloat(), onValueChange = { onAction(ArcadeAction.SetFreshnessLimit(it.toInt().coerceIn(1, 5))) }, valueRange = 1f..5f, steps = 3)
                    OutlinedButton(onClick = { onAction(ArcadeAction.RequestFreshReading) }) { Text("Request a fresh reading") }
                }
            }
        }
    }
}

@Composable
private fun ArcadeDebrief(
    state: ArcadeSnapshot,
    role: ArcadeRole,
    onSelectEvent: (Int) -> Unit,
    onRematch: () -> Unit,
    onSwapRoles: () -> Unit,
    onOpenTelemetry: () -> Unit,
) {
    val outcome = remember(state) { ArcadeRoundScoring.evaluate(state) }
    val decisiveIndex = remember(state) {
        val kind = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "probe_frozen" else "packet_lost"
        state.timeline.indexOfFirst { it.kind == kind }.takeIf { it >= 0 } ?: state.timeline.lastIndex
    }
    var selected by remember(state) { mutableIntStateOf(decisiveIndex) }
    val selectedEvent = state.timeline.getOrNull(selected)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash)) {
            Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(Res.drawable.arcade_guide_cat), "Numbiex field guide", Modifier.size(58.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Case finished", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                    Text(outcome.headline, color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.SemiBold)
                    Text(outcome.detail, color = ArcadeDim, fontSize = NumbiexTypography.Label)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${"★".repeat(outcome.stars)}${"☆".repeat(3 - outcome.stars)}", color = ArcadeAmber)
                        Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(8.dp)).background(PixelDark)) {
                            Box(Modifier.fillMaxWidth(outcome.score / 100f).height(7.dp).clip(RoundedCornerShape(8.dp)).background(ArcadeMint))
                        }
                        Text("${outcome.score}", color = ArcadeInk, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text("Round report — ${if (state.connection.name == "PRACTICE") "Solo practice" else "Nearby team"}", color = ArcadeAmber, fontSize = NumbiexTypography.Label)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > 760.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    PixelScene(state, Modifier.fillMaxWidth().height(220.dp))
                    selectedEvent?.let { EventPerspective(state, it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRematch) { Text("Rematch") }
                        OutlinedButton(onClick = onSwapRoles) { Text("Swap roles") }
                    }
                    OutlinedButton(onClick = onOpenTelemetry) { Text("Open telemetry in Workbench") }
                }
                EventTimeline(state, selected, { selected = it; onSelectEvent(it) }, Modifier.weight(1f))
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelScene(state, Modifier.fillMaxWidth().height(170.dp))
                selectedEvent?.let { EventPerspective(state, it) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onRematch) { Text("Rematch") }
                    OutlinedButton(onClick = onSwapRoles) { Text("Swap roles") }
                }
                OutlinedButton(onClick = onOpenTelemetry, modifier = Modifier.fillMaxWidth()) { Text("Open telemetry in Workbench") }
                EventTimeline(state, selected, { selected = it; onSelectEvent(it) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EventPerspective(state: ArcadeSnapshot, event: ArcadeTimelineEvent) {
    val firstRole = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "Operator" else "Sender"
    val secondRole = if (state.game == ArcadeGame.GREENHOUSE_SHIFT) "Engineer" else "Receiver"
    val temperatureAtMoment = state.timeline.lastOrNull { it.tick == event.tick && it.kind in setOf("in_range", "out_of_range", "conditions_shift", "packet_received", "packet_lost") }?.value
    val fanAtMoment = state.timeline.lastOrNull { it.tick <= event.tick && it.kind == "fan_changed" }?.value?.let { it > 0.0 } ?: false
    val mistAtMoment = state.timeline.lastOrNull { it.tick <= event.tick && it.kind == "mist_changed" }?.value?.let { it > 0.0 } ?: false
    val intervalAtMoment = state.timeline.lastOrNull { it.tick <= event.tick && it.kind == "transmit_interval" }?.value?.toInt() ?: 1
    val thresholdAtMoment = state.timeline.lastOrNull { it.tick <= event.tick && it.kind == "freshness_limit" }?.value?.toInt() ?: 1
    val firstKnows = when (state.game) {
        ArcadeGame.GREENHOUSE_SHIFT -> "Greenhouse ${(temperatureAtMoment ?: state.greenhouseTemperature).toInt()}°C — fan ${if (fanAtMoment) "on" else "off"}, mist ${if (mistAtMoment) "on" else "off"}"
        ArcadeGame.PACKET_POST -> "Transmission interval $intervalAtMoment moments — burst loss is a game event"
    }
    val secondKnows = when (state.game) {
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
    Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("At moment ${event.tick}: ${event.message}", color = ArcadeInk, fontSize = NumbiexTypography.Label)
            Text("$firstRole knew: $firstKnows", color = ArcadeMint, fontSize = NumbiexTypography.Label)
            Text("$secondRole knew: $secondKnows", color = ArcadeAmber, fontSize = NumbiexTypography.Label)
        }
    }
}

@Composable
private fun EventTimeline(state: ArcadeSnapshot, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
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
                            if (index == selected) Text("Both roles can review this moment after the round.", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PixelScene(state: ArcadeSnapshot, modifier: Modifier = Modifier) {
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
            painter = painterResource(if (game == ArcadeGame.GREENHOUSE_SHIFT) Res.drawable.greenhouse_stage else Res.drawable.packet_post_stage),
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
                            drawRoundRect(ArcadeAmber, Offset(fanCenter.x - radius * .13f, fanCenter.y - radius * .84f), androidx.compose.ui.geometry.Size(radius * .26f, radius * .78f))
                        }
                    }
                }
                drawCircle(if (state.fanOn) ArcadeMint else ArcadeDim, radius * .18f, fanCenter)
                if (state.mistOn) {
                    val nozzle = Offset(w * .82f, h * .48f)
                    repeat(4) { index ->
                        val spread = (index - 1.5f) * (0.045f + breeze * .012f)
                        drawLine(NumbiexColors.ArcadeSky.copy(alpha = .55f), nozzle, Offset(nozzle.x - w * (.12f + breeze * .015f), nozzle.y + h * spread), strokeWidth = 2.2f)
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
                val route = Path().apply { moveTo(sender.x, sender.y); cubicTo(w * .38f, h * .35f, w * .62f, h * .70f, receiver.x, receiver.y) }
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
                    drawRoundRect(ArcadeAmber, Offset(packet.x - 8f, packet.y - 7f), androidx.compose.ui.geometry.Size(16f, 14f))
                }
                state.lastReceivedTemperature?.let { value ->
                    val age = (state.tick - (state.lastReceivedTick ?: state.tick)).coerceAtLeast(0)
                    drawCircle(if (age > state.freshnessLimitTicks) ArcadeRed else ArcadeMint, 5f, Offset(receiver.x, receiver.y - 30f))
                }
            }
        }
        Text(
            if (game == ArcadeGame.GREENHOUSE_SHIFT) "Fan ${if (state.fanOn) "on" else "off"} — mist ${if (state.mistOn) "on" else "off"} — probe ${if (state.primaryFrozen) "frozen" else "live"}"
            else "Sender → receiver — ${if (state.lastReceivedTick?.let { state.tick - it > state.freshnessLimitTicks } == true) "reading stale" else "reading ${state.lastReceivedTemperature?.toInt()?.let { "${it}°C" } ?: "waiting"}"}",
            color = ArcadeInk,
            fontSize = NumbiexTypography.Label,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                .clip(RoundedCornerShape(6.dp)).background(NumbiexColors.Ink.copy(alpha = .82f)).padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

private fun ArcadeSnapshot.roleViewIsStale(): Boolean = lastReceivedTick?.let { tick - it > freshnessLimitTicks } == true

private fun defaultRole(game: ArcadeGame) = if (game == ArcadeGame.GREENHOUSE_SHIFT) ArcadeRole.OPERATOR else ArcadeRole.SENDER
private fun partnerRole(game: ArcadeGame, role: ArcadeRole) = if (game == ArcadeGame.GREENHOUSE_SHIFT) {
    if (role == ArcadeRole.OPERATOR) ArcadeRole.ENGINEER else ArcadeRole.OPERATOR
} else if (role == ArcadeRole.SENDER) ArcadeRole.RECEIVER else ArcadeRole.SENDER
private fun roleTitle(role: ArcadeRole) = when (role) {
    ArcadeRole.OPERATOR -> "Operator"
    ArcadeRole.ENGINEER -> "Engineer"
    ArcadeRole.SENDER -> "Sender"
    ArcadeRole.RECEIVER -> "Receiver"
}
private fun roleDescription(role: ArcadeRole, game: ArcadeGame) = when (role) {
    ArcadeRole.OPERATOR -> "Use the fan and mist to keep the plants comfortable."
    ArcadeRole.ENGINEER -> "Compare the two thermometers and flag the one that is stuck."
    ArcadeRole.SENDER -> "Pick how often messages are sent."
    ArcadeRole.RECEIVER -> "Spot old information and ask for a fresh message."
}
