package org.numbiex.project

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.numbiex.project.signal.CsvChannelMapping
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.NumericCsvAutoDetector
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.NumericCsvPresetEngine
import org.numbiex.project.signal.PipelineComparisonResult
import org.numbiex.project.signal.PlotSample
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SessionIntegrity
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.ThresholdPipeline
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.deriveAlerts
import org.numbiex.project.signal.symbol
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography
import kotlin.math.roundToInt

@Composable
internal fun PipelineLabDialog(
    isDesktop: Boolean,
    state: WorkbenchState,
    replay: SessionReplay,
    result: PipelineComparisonResult,
    selectedSampleIndex: Int,
    selectedSequence: Long?,
    onDismiss: () -> Unit,
    onFirstSettingsChange: (DetectorSettings) -> Unit,
    onSecondSettingsChange: (DetectorSettings) -> Unit,
    onSelectSample: (Int, Long) -> Unit,
) {
    var selectedRule by rememberSaveable { mutableIntStateOf(0) }
    val activeRule = if (selectedRule == 0) result.first else result.second
    val markers =
        if (isDesktop) {
            result.first.alerts.map { it to FirstPipelineColor } + result.second.alerts.map { it to SecondPipelineColor }
        } else {
            activeRule.alerts.map { it to if (selectedRule == 0) FirstPipelineColor else SecondPipelineColor }
        }
    val visibleSampleResults =
        if (isDesktop) {
            result.sampleResults
        } else {
            result.sampleResults.filter {
                if (selectedRule == 0) it.firstAlert != null else it.secondAlert != null
            }
        }
    val session = state.session ?: return
    val channels = availableTelemetryChannels(session)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = if (isDesktop) 1_080.dp else 560.dp)
                .heightIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(18.dp))
                .background(Night)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Rule comparison", color = Ink, fontSize = NumbiexTypography.Title)
                    Text("Same ${replay.samples.size} readings — ${session.sourceLabel}", color = Muted, fontSize = NumbiexTypography.Label)
                }
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }

            if (isDesktop) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PipelineRuleEditor(result.first, FirstPipelineColor, channels, onFirstSettingsChange, Modifier.weight(1f))
                    PipelineRuleEditor(result.second, SecondPipelineColor, channels, onSecondSettingsChange, Modifier.weight(1f))
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedRule == 0) {
                        Button(onClick = { selectedRule = 0 }, modifier = Modifier.weight(1f)) {
                            Text("${result.first.name} — ${result.first.alerts.size}")
                        }
                    } else {
                        OutlinedButton(onClick = { selectedRule = 0 }, modifier = Modifier.weight(1f)) {
                            Text("${result.first.name} — ${result.first.alerts.size}")
                        }
                    }
                    if (selectedRule == 1) {
                        Button(onClick = { selectedRule = 1 }, modifier = Modifier.weight(1f)) {
                            Text("${result.second.name} — ${result.second.alerts.size}")
                        }
                    } else {
                        OutlinedButton(onClick = { selectedRule = 1 }, modifier = Modifier.weight(1f)) {
                            Text("${result.second.name} — ${result.second.alerts.size}")
                        }
                    }
                }
                PipelineRuleEditor(
                    activeRule,
                    if (selectedRule == 0) FirstPipelineColor else SecondPipelineColor,
                    channels,
                    if (selectedRule == 0) onFirstSettingsChange else onSecondSettingsChange,
                    Modifier.fillMaxWidth(),
                )
            }

            PlotCard(
                state = state,
                selectedIndex = selectedSampleIndex,
                replay = replay,
                liveSelectedSequence = selectedSequence,
                modifier = Modifier.fillMaxWidth().height(if (isDesktop) 260.dp else 220.dp),
                comparisonAlerts = markers,
                showSessionAlerts = false,
            )
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "Sample ${selectedSampleIndex + 1} — sequence ${replay.samples.getOrNull(selectedSampleIndex)?.sampleSequence ?: "—"}",
                    color = Muted,
                    fontSize = NumbiexTypography.Label,
                    style = NumbiexTypography.Tabular,
                )
                val lastSliderIndex =
                    replay.samples.lastIndex
                        .coerceAtLeast(1)
                        .toFloat()
                Slider(
                    value = selectedSampleIndex.coerceIn(0, replay.samples.lastIndex.coerceAtLeast(0)).toFloat(),
                    onValueChange = { index ->
                        replay.samples.getOrNull(index.roundToInt())?.let { onSelectSample(index.roundToInt(), it.sampleSequence) }
                    },
                    valueRange = 0f..lastSliderIndex,
                    enabled = replay.samples.size > 1,
                )
            }

            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Text("Signal episodes", color = Ink, fontSize = NumbiexTypography.Label)
                }
                itemsIndexed(result.episodes) { _, episode ->
                    val line =
                        when {
                            episode.firstCaught && episode.secondCaught -> {
                                val firstAt = episode.firstAlerts.joinToString { "${it.sampleIndex + 1}" }
                                val secondAt = episode.secondAlerts.joinToString { "${it.sampleIndex + 1}" }
                                "Both caught this run — ${result.first.name} at sample $firstAt, ${result.second.name} at sample $secondAt"
                            }

                            episode.firstCaught -> {
                                "Only ${result.first.name} caught this run — sample ${episode.firstAlerts.joinToString {
                                    "${it.sampleIndex + 1}"
                                }}"
                            }

                            episode.secondCaught -> {
                                "Only ${result.second.name} caught this run — sample ${episode.secondAlerts.joinToString {
                                    "${it.sampleIndex + 1}"
                                }}"
                            }

                            else -> {
                                "Neither rule fired in this run"
                            }
                        }
                    Text(
                        "Samples ${episode.firstSampleIndex + 1}–${episode.lastSampleIndex + 1}: $line",
                        color = if (episode.firstCaught && episode.secondCaught) Ink else Muted,
                        fontSize = NumbiexTypography.Label,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Panel)
                                .padding(9.dp),
                    )
                }
                item {
                    Text("Trigger samples (index starts at zero)", color = Ink, fontSize = NumbiexTypography.Label)
                }
                itemsIndexed(visibleSampleResults) { _, sampleResult ->
                    ComparisonResultRow(
                        sampleResult.sampleIndex,
                        sampleResult.sample,
                        sampleResult.firstAlert,
                        sampleResult.secondAlert,
                        result.first,
                        result.second,
                        replay.samples.size,
                        onClick = { onSelectSample(sampleResult.sampleIndex, sampleResult.sample.sampleSequence) },
                    )
                }
                if (visibleSampleResults.isEmpty()) {
                    item { Text("Neither rule produced a trigger for this recording.", color = Muted, fontSize = NumbiexTypography.Label) }
                }
            }
        }
    }
}

@Composable
internal fun PipelineRuleEditor(
    rule: ThresholdPipeline,
    color: Color,
    channels: List<TelemetryChannelValue>,
    onChange: (DetectorSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var channelMenuExpanded by remember(rule.settings.channelName) { mutableStateOf(false) }
    var comparisonMenuExpanded by remember(rule.settings.comparison) { mutableStateOf(false) }
    var thresholdText by remember(rule.name) { mutableStateOf(rule.settings.threshold.toString()) }
    LaunchedEffect(rule.settings.threshold) { thresholdText = rule.settings.threshold.toString() }
    val channel = channels.firstOrNull { it.name == rule.settings.channelName } ?: channels.first()
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(rule.name, color = color, fontSize = NumbiexTypography.Caption)
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = { channelMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${channel.name} — ${channel.unit}",
                        color = color,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ChevronDownIcon(color)
                }
            }
            DropdownMenu(expanded = channelMenuExpanded, onDismissRequest = { channelMenuExpanded = false }) {
                channels.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.name} — ${option.unit}") },
                        onClick = {
                            onChange(rule.settings.copy(channelName = option.name))
                            channelMenuExpanded = false
                        },
                    )
                }
            }
        }
        Text("Threshold", color = Muted, fontSize = NumbiexTypography.Label)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onChange(rule.settings.copy(threshold = rule.settings.threshold - 1.0)) }) { Text("−", color = color) }
            Box {
                TextButton(onClick = { comparisonMenuExpanded = true }) { Text(rule.settings.comparison.symbol, color = color) }
                DropdownMenu(expanded = comparisonMenuExpanded, onDismissRequest = { comparisonMenuExpanded = false }) {
                    ThresholdComparison.entries.forEach { comparison ->
                        DropdownMenuItem(
                            text = { Text(comparison.symbol) },
                            onClick = {
                                onChange(rule.settings.copy(comparison = comparison))
                                comparisonMenuExpanded = false
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { input ->
                    thresholdText = input
                    input.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { onChange(rule.settings.copy(threshold = it)) }
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(channel.unit) },
            )
            TextButton(onClick = { onChange(rule.settings.copy(threshold = rule.settings.threshold + 1.0)) }) { Text("+", color = color) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Consecutive", color = Muted, fontSize = NumbiexTypography.Label, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                onChange(rule.settings.copy(requiredConsecutiveSamples = (rule.settings.requiredConsecutiveSamples - 1).coerceAtLeast(1)))
            }) { Text("−", color = color) }
            val requiredSamples = rule.settings.requiredConsecutiveSamples
            Text("$requiredSamples ${if (requiredSamples == 1) "reading" else "readings"}", color = Ink, fontSize = NumbiexTypography.Label)
            TextButton(onClick = {
                onChange(rule.settings.copy(requiredConsecutiveSamples = (rule.settings.requiredConsecutiveSamples + 1).coerceAtMost(100)))
            }) { Text("+", color = color) }
        }
    }
}

@Composable
internal fun ComparisonResultRow(
    sampleIndex: Int,
    sample: SensorSample,
    firstAlert: DetectorAlert?,
    secondAlert: DetectorAlert?,
    first: ThresholdPipeline,
    second: ThresholdPipeline,
    sampleCount: Int,
    onClick: () -> Unit,
) {
    val relation =
        when {
            firstAlert != null && secondAlert != null -> "Both rules fired on this sample"
            firstAlert != null -> "Only ${first.name} fired on this sample"
            else -> "Only ${second.name} fired on this sample"
        }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = NumbiexColors.Well)) {
        Column(Modifier.padding(9.dp)) {
            Text(
                relation,
                color =
                    if (firstAlert != null &&
                        secondAlert != null
                    ) {
                        HumidityColor
                    } else {
                        EventColor
                    },
                fontSize = NumbiexTypography.Label,
            )
            val reading = sample.channelValue(first.settings.channelName)
            Text(
                "Index $sampleIndex — sequence ${sample.sampleSequence} — ${reading?.value ?: "—"} ${reading?.unit.orEmpty()} — ${(sample.capturedAtNanos / 1_000_000L)} ms",
                color = Ink,
                fontSize = NumbiexTypography.Label,
            )
            Text(
                "${first.name}: ${first.settings.comparison.symbol}${first.settings.threshold} ${reading?.unit.orEmpty()} ×${first.settings.requiredConsecutiveSamples} — ${if (firstAlert != null) "fires" else "—"}   |   ${second.name}: ${second.settings.comparison.symbol}${second.settings.threshold} ${reading?.unit.orEmpty()} ×${second.settings.requiredConsecutiveSamples} — ${if (secondAlert != null) "fires" else "—"}   |   ${sampleIndex + 1}/$sampleCount",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
    }
}
