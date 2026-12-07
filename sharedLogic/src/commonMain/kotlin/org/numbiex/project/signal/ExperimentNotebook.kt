package org.numbiex.project.signal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

data class ExperimentRun(
    val id: String,
    val label: String,
    val note: String = "",
    val fileName: String = "$id.nmbx",
)

data class Experiment(
    val id: String,
    val title: String,
    val note: String,
    val runs: List<ExperimentRun> = emptyList(),
)

data class ExperimentNotebookState(
    val experiments: List<Experiment> = emptyList(),
    val selectedExperimentId: String? = null,
    val message: String? = null,
)

/** Platform storage keeps the notebook index and each original .nmbx in app-managed files. */
interface ExperimentNotebookStorage {
    fun loadIndex(): ByteArray?

    fun saveIndex(bytes: ByteArray)

    fun saveRecording(
        fileName: String,
        bytes: ByteArray,
    )

    fun loadRecording(fileName: String): ByteArray?
}

class MemoryExperimentNotebookStorage : ExperimentNotebookStorage {
    private var index: ByteArray? = null
    private val recordings = mutableMapOf<String, ByteArray>()

    override fun loadIndex() = index?.copyOf()

    override fun saveIndex(bytes: ByteArray) {
        index = bytes.copyOf()
    }

    override fun saveRecording(
        fileName: String,
        bytes: ByteArray,
    ) {
        recordings[fileName] = bytes.copyOf()
    }

    override fun loadRecording(fileName: String) = recordings[fileName]?.copyOf()
}

class ExperimentNotebookController(
    private val storage: ExperimentNotebookStorage,
) {
    private val initialLoad = runCatching { storage.loadIndex()?.let(ExperimentNotebookCodec::decode).orEmpty() }
    private val mutableState =
        MutableStateFlow(
            ExperimentNotebookState(
                experiments = initialLoad.getOrDefault(emptyList()),
                message = initialLoad.exceptionOrNull()?.let { "Saved notebook could not be read: ${it.message ?: "invalid index"}" },
            ),
        )
    val state: StateFlow<ExperimentNotebookState> = mutableState.asStateFlow()

    fun createExperiment(
        title: String,
        note: String,
    ): String {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Enter an experiment title" }
        require(cleanTitle.length <= 160) { "Experiment titles may contain up to 160 characters" }
        require(note.length <= 4_000) { "Experiment notes may contain up to 4,000 characters" }
        val id = Random.nextBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        update { it + Experiment(id, cleanTitle, note.trim()) }
        selectExperiment(id)
        return id
    }

    fun selectExperiment(id: String?) {
        mutableState.value = mutableState.value.copy(selectedExperimentId = id, message = null)
    }

    fun attachCurrentRecording(
        label: String,
        note: String,
        sessionBytes: ByteArray,
    ): ExperimentRun {
        val experiment = selectedExperiment() ?: error("Select an experiment first")
        require(experiment.runs.size < 2) { "An experiment holds two runs" }
        val cleanLabel = label.trim()
        require(cleanLabel.isNotEmpty()) { "Enter a run label" }
        require(cleanLabel.length <= 120) { "Run labels may contain up to 120 characters" }
        require(note.length <= 4_000) { "Run notes may contain up to 4,000 characters" }
        SessionCodec.decode(sessionBytes)
        val runId = Random.nextBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        val run = ExperimentRun(runId, cleanLabel, note.trim())
        storage.saveRecording(run.fileName, sessionBytes.copyOf())
        update { experiments ->
            experiments.map { current ->
                if (current.id == experiment.id) current.copy(runs = current.runs + run) else current
            }
        }
        return run
    }

    fun selectedExperiment(): Experiment? =
        mutableState.value.experiments.firstOrNull {
            it.id == mutableState.value.selectedExperimentId
        }

    fun recording(run: ExperimentRun): ByteArray? = storage.loadRecording(run.fileName)

    fun report(message: String) {
        mutableState.value = mutableState.value.copy(message = message)
    }

    private fun update(transform: (List<Experiment>) -> List<Experiment>) {
        val experiments = transform(mutableState.value.experiments)
        storage.saveIndex(ExperimentNotebookCodec.encode(experiments))
        mutableState.value = mutableState.value.copy(experiments = experiments, message = null)
    }
}

data class AlignedRunPoint(
    val sampleIndex: Int,
    val sequence: Long,
    val originalTimestampNanos: Long,
    val elapsedNanos: Long,
    val value: Double,
    val breakBefore: Boolean,
)

data class RunSummary(
    val first: Double,
    val last: Double,
    val change: Double,
)

data class AlignedRun(
    val points: List<AlignedRunPoint>,
    val summary: RunSummary?,
    val unit: String,
)

data class ExperimentComparison(
    val channelName: String,
    val unit: String,
    val first: AlignedRun,
    val second: AlignedRun,
)

/** Aligns each recording to its own first valid sample and retains discontinuities. */
object ExperimentComparisonEngine {
    fun compare(
        first: SignalSession,
        second: SignalSession,
        channelName: String,
    ): ExperimentComparison {
        require(channelName.isNotBlank()) { "Choose a channel to compare" }
        val firstUnit =
            first.records
                .filterIsInstance<ReadingRecord>()
                .firstNotNullOfOrNull { it.sample.channelValue(channelName)?.unit }
        val secondUnit =
            second.records
                .filterIsInstance<ReadingRecord>()
                .firstNotNullOfOrNull { it.sample.channelValue(channelName)?.unit }
        val unit = firstUnit ?: secondUnit.orEmpty()
        val firstRun = align(first, channelName, unit)
        val secondRun = align(second, channelName, unit)
        return ExperimentComparison(canonicalTelemetryChannel(channelName), unit, firstRun, secondRun)
    }

    private fun align(
        session: SignalSession,
        channelName: String,
        expectedUnit: String? = null,
    ): AlignedRun {
        val samples = mutableListOf<Pair<Int, SensorSample>>()
        var sampleIndex = 0
        session.records.forEach { record ->
            when (record) {
                is ReadingRecord -> {
                    samples += sampleIndex to record.sample
                    sampleIndex++
                }

                is SequenceGap, is DataLossMarker -> {
                    Unit
                }
            }
        }
        val unit = expectedUnit ?: samples.firstNotNullOfOrNull { it.second.channelValue(channelName)?.unit }.orEmpty()
        val origin =
            samples.firstOrNull { it.second.channelValue(channelName)?.unit == unit }?.second?.capturedAtNanos
                ?: return AlignedRun(emptyList(), null, unit)
        val points = mutableListOf<AlignedRunPoint>()
        sampleIndex = 0
        var breakNext = false
        var previousSequence: Long? = null
        session.records.forEach { record ->
            when (record) {
                is SequenceGap, is DataLossMarker -> {
                    breakNext = true
                }

                is ReadingRecord -> {
                    val sample = record.sample
                    val sourceIndex = sampleIndex++
                    if (previousSequence?.let { sample.sampleSequence != it + 1L } == true) breakNext = true
                    val reading = sample.channelValue(channelName)?.takeIf { it.unit == unit }
                    if (reading == null) {
                        breakNext = true
                        previousSequence = sample.sampleSequence
                        return@forEach
                    }
                    points +=
                        AlignedRunPoint(
                            sampleIndex = sourceIndex,
                            sequence = sample.sampleSequence,
                            originalTimestampNanos = sample.capturedAtNanos,
                            elapsedNanos = (sample.capturedAtNanos - origin).coerceAtLeast(0L),
                            value = reading.value,
                            breakBefore = points.isEmpty() || breakNext,
                        )
                    breakNext = false
                    previousSequence = sample.sampleSequence
                }
            }
        }
        val values = points.map { it.value }
        val summary = if (values.isEmpty()) null else RunSummary(values.first(), values.last(), values.last() - values.first())
        return AlignedRun(points, summary, unit)
    }
}

/** Compact binary notebook index; recording payloads remain normal, backward-compatible .nmbx files. */
object ExperimentNotebookCodec {
    private val magic = "NMBNB1".encodeToByteArray()

    fun encode(experiments: List<Experiment>): ByteArray {
        require(experiments.size <= 10_000) { "Notebook has too many experiments" }
        experiments.forEach { experiment ->
            require(experiment.title.length in 1..160 && experiment.note.length <= 4_000)
            require(experiment.runs.size <= 2 && experiment.runs.all { it.label.length in 1..120 && it.note.length <= 4_000 })
        }
        return NotebookWriter()
            .apply {
                bytes(magic)
                int(experiments.size)
                experiments.forEach { experiment ->
                    string(experiment.id)
                    string(experiment.title)
                    string(experiment.note)
                    int(experiment.runs.size)
                    experiment.runs.forEach { run ->
                        string(run.id)
                        string(run.label)
                        string(run.note)
                        string(run.fileName)
                    }
                }
            }.result()
    }

    fun decode(bytes: ByteArray): List<Experiment> {
        val reader = NotebookReader(bytes)
        require(reader.bytes(magic.size).contentEquals(magic)) { "Notebook index is not recognized" }
        val experimentCount = reader.count(10_000)
        val experiments =
            List(experimentCount) {
                val id = reader.string()
                val title = reader.string()
                val note = reader.string()
                val runCount = reader.count(2)
                Experiment(
                    id,
                    title,
                    note,
                    List(runCount) { ExperimentRun(reader.string(), reader.string(), reader.string(), reader.string()) },
                )
            }
        require(reader.remaining == 0) { "Unexpected data in notebook index" }
        return experiments
    }
}

private class NotebookWriter {
    private val output = ArrayList<Byte>()

    fun bytes(bytes: ByteArray) {
        bytes.forEach(output::add)
    }

    fun int(value: Int) {
        repeat(4) { shift -> output += (value ushr (24 - shift * 8)).toByte() }
    }

    fun string(value: String) {
        val bytes = value.encodeToByteArray()
        int(bytes.size)
        bytes(bytes)
    }

    fun result() = ByteArray(output.size) { output[it] }
}

private class NotebookReader(
    private val source: ByteArray,
) {
    private var offset = 0
    val remaining get() = source.size - offset

    fun bytes(count: Int): ByteArray {
        require(count >= 0 && remaining >= count) { "Notebook index is truncated" }
        return source.copyOfRange(offset, offset + count).also { offset += count }
    }

    fun count(max: Int): Int {
        val value = bytes(4).fold(0) { result, byte -> (result shl 8) or (byte.toInt() and 0xff) }
        require(value in 0..max) { "Notebook index exceeds its limits" }
        return value
    }

    fun string(): String = bytes(count(64 * 1024)).decodeToString()
}
