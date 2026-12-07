package org.numbiex.project.signal

/** Deterministic channel edits for demonstrations and offline fault-analysis fixtures. */
sealed interface FaultInjection {
    val channelName: String
    val firstSampleIndex: Int
    val lastSampleIndex: Int

    data class Offset(
        override val channelName: String,
        override val firstSampleIndex: Int,
        override val lastSampleIndex: Int,
        val amount: Double,
    ) : FaultInjection

    data class Freeze(
        override val channelName: String,
        override val firstSampleIndex: Int,
        override val lastSampleIndex: Int,
    ) : FaultInjection

    data class Dropout(
        override val channelName: String,
        override val firstSampleIndex: Int,
        override val lastSampleIndex: Int,
    ) : FaultInjection
}

object FaultInjectionTransform {
    fun apply(
        session: SignalSession,
        faults: List<FaultInjection>,
    ): SignalSession {
        faults.forEach { fault ->
            require(fault.channelName.isNotBlank())
            require(fault.firstSampleIndex >= 0 && fault.lastSampleIndex >= fault.firstSampleIndex)
            if (fault is FaultInjection.Offset) require(fault.amount.isFinite())
        }
        var sampleIndex = 0
        val previousValues = mutableMapOf<String, TelemetryChannelValue>()
        val transformed =
            session.records.map { record ->
                if (record !is ReadingRecord) return@map record
                var sample = record.sample
                faults.filter { sampleIndex in it.firstSampleIndex..it.lastSampleIndex }.forEach { fault ->
                    val key = canonicalTelemetryChannel(fault.channelName).lowercase()
                    val current = sample.channelValue(fault.channelName)
                    when (fault) {
                        is FaultInjection.Offset -> {
                            if (current != null) {
                                sample = sample.withChannelValue(current.name, current.value + fault.amount, current.unit)
                            }
                        }

                        is FaultInjection.Freeze -> {
                            val held = previousValues[key]
                            if (held != null) sample = sample.withChannelValue(held.name, held.value, held.unit)
                        }

                        is FaultInjection.Dropout -> {
                            if (current != null) {
                                sample =
                                    sample.copy(
                                        channels =
                                            sample.channels.filterNot {
                                                canonicalTelemetryChannel(it.name).equals(key, ignoreCase = true)
                                            },
                                    )
                            }
                        }
                    }
                }
                sample.channels.forEach { channel -> previousValues[canonicalTelemetryChannel(channel.name).lowercase()] = channel }
                sampleIndex++
                ReadingRecord(sample)
            }
        return session.copy(records = transformed)
    }
}
