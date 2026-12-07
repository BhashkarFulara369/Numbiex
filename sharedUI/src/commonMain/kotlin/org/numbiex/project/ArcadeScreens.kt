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
import androidx.compose.runtime.LaunchedEffect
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
import org.numbiex.project.arcade.ArcadeCommandResult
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

private enum class ArcadePage {
    HOME,
    BRIEFING,
    ROLE_SELECTION,
    HOST_LOBBY,
    JOIN_LOBBY,
    ROUND,
    DEBRIEF,
}

@Composable
internal fun ArcadeExperience(
    isDesktop: Boolean,
    onOpenTelemetry: (ArcadeSnapshot) -> Unit,
    roomController: ArcadeRoomController?,
    soundMuted: Boolean,
    onSoundMutedChange: (Boolean) -> Unit,
    onCue: (ArcadeCue) -> Unit,
    initialJoinInvitation: String? = null,
    onJoinInvitationConsumed: () -> Unit = {},
) {
    val roomUi by (roomController?.state?.collectAsState() ?: remember { mutableStateOf(ArcadeRoomState(null, null)) })
    val scope = rememberCoroutineScope()
    val nearbyLobby = if (isDesktop) ArcadePage.HOST_LOBBY else ArcadePage.JOIN_LOBBY
    var selectedGame by remember { mutableStateOf(ArcadeGame.GREENHOUSE_SHIFT) }
    var selectedRole by remember { mutableStateOf<ArcadeRole?>(null) }
    var engine by remember { mutableStateOf<ArcadeEngine?>(null) }
    var round by remember { mutableStateOf<ArcadeSnapshot?>(null) }
    var screen by remember { mutableStateOf(ArcadePage.HOME) }
    var swapAfterRound by remember { mutableIntStateOf(0) }
    var onlineMode by remember { mutableStateOf(false) }
    var joinInvitePrefill by remember { mutableStateOf<String?>(null) }
    var lastCueRevision by remember { mutableStateOf<Long?>(null) }
    var lastCuePhase by remember { mutableStateOf<ArcadePhase?>(null) }

    LaunchedEffect(initialJoinInvitation) {
        if (!initialJoinInvitation.isNullOrBlank()) {
            joinInvitePrefill = initialJoinInvitation
            onlineMode = true
            screen = ArcadePage.JOIN_LOBBY
            onJoinInvitationConsumed()
        }
    }

    LaunchedEffect(round?.revision) {
        val current = round ?: return@LaunchedEffect
        val previousRevision = lastCueRevision
        if (previousRevision != null && current.revision > previousRevision) {
            val event = current.timeline.lastOrNull()
            val cue =
                when {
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

    LaunchedEffect(roomUi.snapshot, roomUi.connected, roomUi.hostReady, roomUi.guestReady, onlineMode) {
        val remote = roomUi.snapshot
        if (onlineMode && remote != null) {
            round = remote
            selectedGame = remote.game
            selectedRole = roomUi.localRole
            if (!roomUi.connected) {
                screen = nearbyLobby
            } else if (roomUi.hostReady &&
                roomUi.guestReady
            ) {
                screen = if (remote.phase == ArcadePhase.DEBRIEF) ArcadePage.DEBRIEF else ArcadePage.ROUND
            } else if (screen == ArcadePage.ROUND || screen == ArcadePage.DEBRIEF) {
                screen = nearbyLobby
            }
        }
    }

    fun startPractice(role: ArcadeRole) {
        onlineMode = false
        roomController?.leave()
        selectedRole = role
        engine = ArcadeEngine.practice(selectedGame, role, seed = 173L + swapAfterRound)
        round = engine?.snapshot
        screen = ArcadePage.ROUND
    }

    fun send(
        role: ArcadeRole,
        action: ArcadeAction,
    ) {
        if (onlineMode) {
            roomController?.submit(action)
            return
        }
        val active = engine ?: return
        val state = active.snapshot
        val result = active.accept(active.command("c${state.revision}-${state.tick}", role, action))
        if (result == ArcadeCommandResult.ACCEPTED) round = active.snapshot
    }

    fun advance() {
        if (onlineMode) {
            roomController?.advance()
            round = roomController?.state?.value?.snapshot ?: round
            return
        }
        round = engine?.advanceTick()
        if (round?.phase == ArcadePhase.DEBRIEF) screen = ArcadePage.DEBRIEF
    }

    ArcadeLayout(
        isDesktop = isDesktop,
        soundMuted = soundMuted,
        onToggleSound = {
            onSoundMutedChange(!soundMuted)
            if (soundMuted) onCue(ArcadeCue.SWITCH)
        },
        onHome =
            if (screen == ArcadePage.HOME) {
                null
            } else {
                { screen = ArcadePage.HOME }
            },
    ) {
        when (screen) {
            ArcadePage.HOME -> {
                ArcadeHome(
                    isDesktop = isDesktop,
                    selectedGame = selectedGame,
                    onSelectGame = { selectedGame = it },
                    onPractice = { screen = ArcadePage.BRIEFING },
                    onHost = {
                        onlineMode = true
                        roomController?.host(selectedGame, "Host")
                        screen = ArcadePage.HOST_LOBBY
                    },
                    onJoin = {
                        onlineMode = true
                        screen = ArcadePage.JOIN_LOBBY
                    },
                )
            }

            ArcadePage.BRIEFING -> {
                MissionBriefing(selectedGame, isDesktop, onBack = { screen = ArcadePage.HOME }, onContinue = {
                    screen =
                        ArcadePage.ROLE_SELECTION
                })
            }

            ArcadePage.ROLE_SELECTION -> {
                RoleSelection(selectedGame, onBack = { screen = ArcadePage.BRIEFING }, onStart = ::startPractice)
            }

            ArcadePage.HOST_LOBBY, ArcadePage.JOIN_LOBBY -> {
                NearbyLobby(
                    game = selectedGame,
                    isHost = screen == ArcadePage.HOST_LOBBY,
                    isDesktop = isDesktop,
                    roomState = roomUi,
                    initialInvitation = joinInvitePrefill,
                    onJoin = { invite, playerName -> scope.launch { roomController?.join(invite, playerName) } },
                    onReady = { roomController?.ready() },
                    onSwapRoles = { roomController?.rematch(true) },
                    onStartPractice = {
                        roomController?.leave()
                        onlineMode = false
                        screen = ArcadePage.ROLE_SELECTION
                    },
                )
            }

            ArcadePage.ROUND -> {
                round?.let { state ->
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
            }

            ArcadePage.DEBRIEF -> {
                round?.let { state ->
                    val role = if (onlineMode) roomUi.localRole ?: defaultRole(state.game) else selectedRole ?: defaultRole(selectedGame)
                    ArcadeDebrief(
                        state = state,
                        role = role,
                        onSelectEvent = { },
                        onRematch = {
                            if (onlineMode) {
                                roomController?.rematch(swapRoles = false)
                                screen = nearbyLobby
                            } else {
                                screen = ArcadePage.ROLE_SELECTION
                            }
                        },
                        onSwapRoles = {
                            if (onlineMode) {
                                roomController?.rematch(swapRoles = true)
                                screen = nearbyLobby
                            } else {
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

@Composable
private fun ArcadeLayout(
    isDesktop: Boolean,
    soundMuted: Boolean,
    onToggleSound: () -> Unit,
    onHome: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = ArcadeColorScheme) {
        Column(Modifier.fillMaxSize().background(PixelDark).padding(if (isDesktop) 18.dp else 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onToggleSound) {
                    Text(if (soundMuted) "Sound off" else "Sound on", color = ArcadeMint)
                }
                if (onHome != null) {
                    OutlinedButton(onClick = onHome) { Text("Home") }
                }
            }
            Spacer(Modifier.height(if (isDesktop) 14.dp else 6.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content()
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
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(bottom = 12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Numbiex Arcade", color = ArcadeMint, fontSize = NumbiexTypography.Label)
                Text(
                    "Choose a case",
                    color = ArcadeInk,
                    fontSize = if (isDesktop) NumbiexTypography.Headline else NumbiexTypography.HeadlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("Short co-op stories. Practice solo or bring a friend.", color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
        }
        item {
            val greenhouse = selectedGame == ArcadeGame.GREENHOUSE_SHIFT
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (isDesktop) 205.dp else 156.dp)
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
                    Text(
                        if (greenhouse) "Save the greenhouse" else "Get the message through",
                        color = ArcadeInk,
                        fontSize = NumbiexTypography.HeadlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (greenhouse) {
                            "Keep the plants safe. Find the thermometer that stopped changing."
                        } else {
                            "Messages go missing. Help the receiver know when a reading is old."
                        },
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
                } else {
                    OutlinedButton(onClick = onJoin, modifier = Modifier.weight(1f)) { Text("Join a friend", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun MissionBriefing(
    game: ArcadeGame,
    isDesktop: Boolean,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val isGreenhouse = game == ArcadeGame.GREENHOUSE_SHIFT
    Column(
        Modifier
            .fillMaxSize()
            .widthIn(max = 820.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
            Column(Modifier.fillMaxWidth().padding(if (isDesktop) 20.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isDesktop) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(painterResource(Res.drawable.arcade_guide_cat), "Numbiex field guide cat", Modifier.size(132.dp))
                        MissionCopy(isGreenhouse, Modifier.weight(1f), isDesktop)
                    }
                } else {
                    Image(
                        painter = painterResource(Res.drawable.arcade_guide_cat),
                        contentDescription = "Numbiex field guide cat holding a magnifying glass",
                        modifier = Modifier.size(120.dp).align(Alignment.CenterHorizontally),
                    )
                    MissionCopy(isGreenhouse, Modifier.fillMaxWidth(), isDesktop)
                }
            }
        }
        Text("How to play", color = ArcadeMint, fontSize = NumbiexTypography.TitleSmall)
        MissionStep(
            "1",
            if (isGreenhouse) "Watch the two thermometers" else "Watch the temperature messages",
            if (isGreenhouse) {
                "The backup thermometer keeps updating. Compare it with the main one."
            } else {
                "The sender chooses how often to send. The receiver sees the last message that arrived."
            },
        )
        MissionStep(
            "2",
            if (isGreenhouse) "Make a helpful change" else "Choose when a reading is too old",
            if (isGreenhouse) {
                "Use the fan or mist to keep the air between 20° and 28°C."
            } else {
                "Fewer messages save effort, but long gaps can hide a change. Ask for a fresh reading when you need one."
            },
        )
        MissionStep(
            "3",
            "See what your choices changed",
            "Advance through eight moments, then review the result and the story of the round.",
        )
        Text(
            if (isGreenhouse) {
                "Play solo: your practice partner handles the other job. Swap roles after the round. No sensor or internet is needed."
            } else {
                "Play solo with a practice partner, or invite a friend nearby. This simulation uses made-up readings, not a real device."
            },
            color = ArcadeDim,
            fontSize = NumbiexTypography.Label,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onContinue, modifier = Modifier.weight(1f)) { Text("Choose a role") }
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun MissionCopy(
    isGreenhouse: Boolean,
    modifier: Modifier = Modifier,
    isDesktop: Boolean,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("Choose a scenario", color = ArcadeMint, fontSize = NumbiexTypography.Label)
        Text(
            if (isGreenhouse) "The stuck thermometer" else "The missing messages",
            color = ArcadeInk,
            fontSize = if (isDesktop) NumbiexTypography.Headline else NumbiexTypography.HeadlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            if (isGreenhouse) {
                "One thermometer stopped changing. The greenhouse did not. Help the team protect the plants and find out which reading to trust."
            } else {
                "A warm greenhouse reading is on its way, but some messages will disappear. Keep the receiver from acting on old information."
            },
            color = ArcadeDim,
        )
    }
}

@Composable
private fun MissionStep(
    number: String,
    title: String,
    description: String,
) {
    Card(colors = CardDefaults.cardColors(containerColor = NumbiexColors.ForestWash)) {
        Row(
            Modifier.fillMaxWidth().padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(number, color = ArcadeAmber, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = ArcadeInk, fontWeight = FontWeight.SemiBold)
                Text(description, color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
        }
    }
}

@Composable
private fun GameTile(
    game: ArcadeGame,
    selected: Boolean,
    onClick: (ArcadeGame) -> Unit,
    modifier: Modifier,
) {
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
                Text(
                    title,
                    color = ArcadeInk,
                    fontSize = NumbiexTypography.Label,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) CheckIcon(ArcadeMint)
            }
        }
    }
}

@Composable
private fun RoleSelection(
    game: ArcadeGame,
    onBack: () -> Unit,
    onStart: (ArcadeRole) -> Unit,
) {
    val roles =
        if (game ==
            ArcadeGame.GREENHOUSE_SHIFT
        ) {
            listOf(ArcadeRole.OPERATOR, ArcadeRole.ENGINEER)
        } else {
            listOf(ArcadeRole.SENDER, ArcadeRole.RECEIVER)
        }
    Column(Modifier.fillMaxWidth().widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pick your role", color = ArcadeInk, fontSize = NumbiexTypography.HeadlineSmall)
        Text("Playing solo? Your practice partner takes the other job. You can swap jobs after the round.", color = ArcadeDim)
        roles.forEach { role ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ArcadePanel),
                modifier = Modifier.fillMaxWidth().clickable { onStart(role) },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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
    initialInvitation: String? = null,
    onJoin: (String, String) -> Unit,
    onReady: () -> Unit,
    onSwapRoles: () -> Unit,
    onStartPractice: () -> Unit,
) {
    var invitationText by remember(roomState.invitation, initialInvitation) {
        mutableStateOf(initialInvitation.orEmpty().ifBlank { roomState.invitation.orEmpty() })
    }
    var playerName by remember { mutableStateOf("Player 2") }
    Column(Modifier.fillMaxWidth().widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (isHost) "Host a nearby room" else "Join a nearby room", color = ArcadeInk, fontSize = NumbiexTypography.HeadlineSmall)
        Card(colors = CardDefaults.cardColors(containerColor = ArcadePanel)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (game == ArcadeGame.GREENHOUSE_SHIFT) "Greenhouse Shift" else "Packet Post", color = ArcadeInk)
                Text("Nearby play uses local Wi-Fi. Practice stays fully offline.", color = ArcadeDim)
                if (isHost) {
                    Text(
                        "You: ${if (game == ArcadeGame.GREENHOUSE_SHIFT) "Operator" else "Sender"}" +
                            " — Player 2: ${if (game == ArcadeGame.GREENHOUSE_SHIFT) "Engineer" else "Receiver"}",
                        color = ArcadeMint,
                    )
                    roomState.invitation?.let { invite ->
                        Text("Invite address", color = ArcadeDim, fontSize = NumbiexTypography.Label)
                        QrCodeCanvas(invite, Modifier.size(176.dp).align(Alignment.CenterHorizontally))
                        Text(
                            "Scan with your phone camera, open the invite page, then tap Open Numbiex.",
                            color = ArcadeDim,
                            fontSize = NumbiexTypography.Label,
                        )
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(
                                invite,
                                color = ArcadeAmber,
                                fontSize = NumbiexTypography.Label,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Text(
                            "Both devices must be on the same Wi-Fi. If the phone cannot connect, allow Numbiex through Windows Defender Firewall on Private networks.",
                            color = ArcadeDim,
                            fontSize = NumbiexTypography.Caption,
                        )
                    }
                    Text(roomState.status, color = if (roomState.connected) ArcadeMint else ArcadeDim)
                    if (roomState.connected) {
                        Text(
                            "Host ${if (roomState.hostReady) "ready" else "not ready"}" +
                                " — Player 2 ${if (roomState.guestReady) "ready" else "not ready"}",
                            color = ArcadeDim,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onReady, enabled = !roomState.hostReady) { Text("Ready") }
                            OutlinedButton(
                                onClick = onSwapRoles,
                                enabled = !roomState.hostReady && !roomState.guestReady,
                            ) { Text("Swap roles") }
                        }
                    }
                } else {
                    if (!roomState.connected) {
                        if (!isDesktop) {
                            Text(
                                "On Windows, choose Arcade → Host a friend. Scan its QR and tap Open Numbiex, or paste the full invite address below.",
                                color = ArcadeAmber,
                                fontSize = NumbiexTypography.Label,
                            )
                        }
                        OutlinedTextField(value = playerName, onValueChange = {
                            playerName = it.take(32)
                        }, label = { Text("Player name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = invitationText, onValueChange = {
                            invitationText = it.take(256)
                        }, label = { Text("Paste Windows invite address") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = { onJoin(invitationText, playerName) },
                            enabled = invitationText.startsWith("http://"),
                        ) { Text("Join room") }
                    } else {
                        Text("You: ${roomState.localRole?.name?.lowercase()}", color = ArcadeMint)
                        Text("${roomState.status} — host advances the shared round", color = ArcadeDim)
                        Text(
                            "Host ${if (roomState.hostReady) "ready" else "not ready"}" +
                                " — You ${if (roomState.guestReady) "ready" else "not ready"}",
                            color = ArcadeDim,
                        )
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
    val objective =
        when (role) {
            ArcadeRole.OPERATOR -> {
                "Keep plants between 20° and 28°C with the fan and mist."
            }

            ArcadeRole.ENGINEER -> {
                if (state.primaryFrozen) {
                    "The main thermometer is stuck at 22°C. Check the probe to record the fault."
                } else {
                    "Compare the thermometers. Watch for one that stops changing."
                }
            }

            ArcadeRole.SENDER -> {
                "Choose how often to send. Fewer messages may miss a change."
            }

            ArcadeRole.RECEIVER -> {
                "Watch for an old reading. Request a fresh one when needed."
            }
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(
                    if (state.game ==
                        ArcadeGame.GREENHOUSE_SHIFT
                    ) {
                        "Greenhouse Shift"
                    } else {
                        "Packet Post"
                    },
                    color = ArcadeInk,
                    fontSize = if (isDesktop) NumbiexTypography.HeadlineSmall else NumbiexTypography.Title,
                )
                Text("${roleTitle(role)} — moment ${state.tick + 1} of 8", color = ArcadeDim, fontSize = NumbiexTypography.Label)
            }
            Text("${state.tick}/8", color = ArcadeMint, fontSize = NumbiexTypography.Label, letterSpacing = 2.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(ArcadeEngine.GREENHOUSE_TICKS) { index ->
                Box(
                    Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(5.dp)).background(
                        if (index <
                            state.tick
                        ) {
                            ArcadeMint
                        } else {
                            ArcadePanel
                        },
                    ),
                )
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
            if (maxWidth > 720.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoleViewCard(state, role, Modifier.weight(1f))
                    PlayerControls(state, role, onAction, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoleViewCard(state, role, Modifier.fillMaxWidth())
                    PlayerControls(state, role, onAction, Modifier.fillMaxWidth())
                }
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
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.Spacebar)) {
                            onAdvance()
                            true
                        } else {
                            false
                        }
                    }.focusable(),
        ) {
            Text(
                if (!canAdvance) {
                    advanceLabel
                } else if (state.tick >= 7) {
                    "See your round report"
                } else {
                    "Play the next moment"
                },
            )
        }
    }
}
