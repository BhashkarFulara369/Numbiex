package org.numbiex.project.signal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SignalEngineTest {
    @Test
    fun numericCsvAutoDetectionFindsDelimiterSequenceAndNamedChannels() {
        val detected =
            NumericCsvAutoDetector.detect(
                listOf(
                    "seq;time_ms;Voltage;Moisture",
                    "0;1000;4.12;37.5",
                    "1;1500;4.08;38.0",
                    "2;2000;3.96;39.25",
                ),
            )!!
        assertEquals(';', detected.preset.delimiter)
        assertEquals(0, detected.preset.sequenceColumn)
        assertEquals(1, detected.preset.deviceTimeMillisColumn)
        assertEquals(listOf("Voltage", "Moisture"), detected.preset.channels.map { it.name })
        assertEquals(
            listOf(4.12, 4.08, 3.96),
            NumericCsvPresetEngine.evaluate(detected.preset, detected.exampleLines).decodedRows.map {
                it.channels.first().value
            },
        )
    }

    @Test
    fun csvLineFramerEmitsRawLinesWithoutProtocolOrCrcValidation() {
        val framer = SerialLineFramer(maximumLineBytes = 8)
        val accepted = framer.feed("1,22.5\n".encodeToByteArray())
        assertEquals(SourceUpdate.RawFrame("1,22.5"), accepted.single())
        val oversized = framer.feed("123456789\n".encodeToByteArray())
        assertIs<SourceUpdate.MalformedFrame>(oversized.single())
    }

    @Test
    fun arbitraryDoubleChannelsDriveThresholdAndRunComparisonWithoutDhtFallbacks() {
        val emptyExplicitChannels = SensorSample(0, 0, 22, 45, emptyList())
        assertEquals(null, emptyExplicitChannels.channelValue("Temperature"))
        assertFalse(emptyExplicitChannels.isValid())

        fun sample(
            sequence: Long,
            voltage: Double,
            moisture: Double,
        ) = SensorSample(
            sampleSequence = sequence,
            capturedAtNanos = sequence * 250_000_000L,
            temperatureCelsius = 0,
            humidityPercent = 0,
            channels =
                listOf(
                    TelemetryChannelValue("Voltage", voltage, "V"),
                    TelemetryChannelValue("Soil moisture", moisture, "%"),
                ),
        )
        val session =
            SignalSession(
                sourceLabel = "Named channels",
                timestampOrigin = TimestampOrigin.RECORDING_START,
                sampleIntervalMillis = 250,
                detectorSettings = DetectorSettings(channelName = "Voltage", threshold = 3.0, requiredConsecutiveSamples = 1),
                records =
                    listOf(
                        ReadingRecord(sample(0, 2.8, 30.25)),
                        ReadingRecord(sample(1, 3.1, 31.5)),
                        ReadingRecord(sample(2, 3.4, 33.75)),
                    ),
            )

        val alerts = deriveAlerts(session)
        assertEquals(listOf(1), alerts.map { it.sampleIndex })
        assertEquals(3.1, alerts.single().value)
        assertEquals("V", alerts.single().unit)

        val comparison = ExperimentComparisonEngine.compare(session, session, "Soil moisture")
        assertEquals(listOf(30.25, 31.5, 33.75), comparison.first.points.map { it.value })
        assertEquals(listOf(0, 1, 2), comparison.first.points.map { it.sampleIndex })
        assertEquals("%", comparison.first.unit)
        assertEquals(listOf("Voltage", "Soil moisture"), availableTelemetryChannels(session).map { it.name })
    }

    @Test
    fun legacyV1AndV2ReadingsGainTemperatureAndHumidityChannels() {
        listOf(1, 2).forEach { version ->
            val decoded = SessionCodec.decode(legacyReadingSession(version, 27, 63))
            val sample =
                decoded.session.records
                    .filterIsInstance<ReadingRecord>()
                    .single()
                    .sample
            assertEquals(SessionIntegrity.VERIFIED, decoded.integrity)
            assertEquals(TelemetryChannelValue("Temperature", 27.0, "°C"), sample.channelValue("Temperature"))
            assertEquals(TelemetryChannelValue("Humidity", 63.0, "%"), sample.channelValue("Humidity"))
        }
    }

    @Test
    fun floatThresholdsSupportBothOperatorsOnArbitraryChannels() {
        val values =
            listOf(3.82, 3.5, 3.42, 3.4).mapIndexed { index, voltage ->
                ReadingRecord(
                    SensorSample(
                        index.toLong(),
                        index * 1_000_000_000L,
                        channels = listOf(TelemetryChannelValue("Battery voltage", voltage, "V")),
                    ),
                )
            }
        val session = SignalSession("LiPo", TimestampOrigin.RECORDING_START, 1_000, DetectorSettings(), values)
        val lower =
            deriveAlerts(session.copy(detectorSettings = DetectorSettings("Battery voltage", ThresholdComparison.LESS_OR_EQUAL, 3.5, 2)))
        val upperValues =
            listOf(3.59, 3.6, 3.7, 3.8).mapIndexed { index, voltage ->
                ReadingRecord(
                    SensorSample(
                        index.toLong(),
                        index * 1_000_000_000L,
                        channels = listOf(TelemetryChannelValue("Battery voltage", voltage, "V")),
                    ),
                )
            }
        val upper =
            deriveAlerts(
                session.copy(
                    records = upperValues,
                    detectorSettings = DetectorSettings("Battery voltage", ThresholdComparison.GREATER_OR_EQUAL, 3.6, 2),
                ),
            )
        assertEquals(listOf(2), lower.map { it.sampleIndex })
        assertEquals(listOf(2), upper.map { it.sampleIndex })
        assertEquals(3.42, lower.single().value)
        assertEquals(3.7, upper.single().value)
    }

    @Test
    fun builtInFixturesAndFaultInjectionRemainChannelAgnostic() {
        val fixtures = GeneratedFixture.builtInSessions
        assertEquals(
            listOf("Generated DHT11 fixture", "LiPo battery voltage sag", "Hydroponic pump cycle"),
            fixtures.map { it.sourceLabel },
        )
        assertEquals(listOf(15), deriveAlerts(fixtures[0]).map { it.sampleIndex })
        assertEquals(listOf(10), deriveAlerts(fixtures[1]).map { it.sampleIndex })
        assertEquals(listOf("Soil moisture", "Pump current", "Reservoir level"), availableTelemetryChannels(fixtures[2]).map { it.name })
        assertEquals(listOf(1, 7, 13), deriveAlerts(fixtures[2]).map { it.sampleIndex })

        val dropout =
            FaultInjectionTransform.apply(
                fixtures[2],
                listOf(FaultInjection.Dropout("Pump current", 1, 3)),
            )
        assertEquals(null, (dropout.records.filterIsInstance<ReadingRecord>()[2]).sample.channelValue("Pump current"))
    }

    @Test
    fun truncatedNmbx3ChannelRecordRecoversPrefixWithoutForgingFooter() {
        val encoded = SessionCodec.encode(GeneratedFixture.createHydroponicPumpCycleSession())
        assertEquals("NUMBIEX3", encoded.copyOfRange(0, 8).decodeToString())
        val recovered = SessionCodec.decode(encoded.copyOf(encoded.size - 22))
        assertEquals(SessionIntegrity.RECOVERED, recovered.integrity)
        assertFalse(recovered.session.complete)
        assertTrue(
            recovered.session.records
                .filterIsInstance<ReadingRecord>()
                .size < 18,
        )
        val reexported = SessionCodec.encode(recovered.session)
        assertEquals(SessionIntegrity.RECOVERED, SessionCodec.decode(reexported).integrity)
    }

    @Test
    fun namedChannelThresholdResetsOnGapAndMissingReading() {
        val settings = DetectorSettings(channelName = "Voltage", threshold = 2.0, requiredConsecutiveSamples = 2)
        val session =
            SignalSession(
                "Gapped voltage",
                TimestampOrigin.RECORDING_START,
                100,
                settings,
                listOf(
                    ReadingRecord(SensorSample(0, 0, 0, 0, listOf(TelemetryChannelValue("Voltage", 2.5, "V")))),
                    SequenceGap(1, 1, 2, 10),
                    ReadingRecord(SensorSample(2, 20, 0, 0, listOf(TelemetryChannelValue("Voltage", 2.6, "V")))),
                    ReadingRecord(SensorSample(3, 30, 0, 0, emptyList())),
                    ReadingRecord(SensorSample(4, 40, 0, 0, listOf(TelemetryChannelValue("Voltage", 2.7, "V")))),
                    ReadingRecord(SensorSample(5, 50, 0, 0, listOf(TelemetryChannelValue("Voltage", 2.8, "V")))),
                ),
            )

        assertEquals(listOf(4), deriveAlerts(session).map { it.sampleIndex })
    }

    @Test
    fun numericCsvPresetMapsColumnsAndRoundTripsPortableFixture() {
        val preset =
            NumericCsvPreset(
                name = "CH340 temperature and humidity",
                sequenceColumn = 0,
                deviceTimeMillisColumn = 1,
                channels =
                    listOf(
                        CsvChannelMapping("Temperature", "°C", 2),
                        CsvChannelMapping("Humidity", "%", 3),
                    ),
            )
        val lines = listOf("0,2999,22.3,43.0", "1,6023,22.3,44.0", "2,9046,22.3,44.0")
        val evaluation = NumericCsvPresetEngine.evaluate(preset, lines)
        assertTrue(evaluation.passed)
        assertEquals(0L, evaluation.decodedRows.first().sequence)
        assertEquals(2999L, evaluation.decodedRows.first().deviceTimeMillis)
        assertEquals(
            listOf(22.3, 43.0),
            evaluation.decodedRows
                .first()
                .channels
                .map { it.value },
        )

        val encoded = CsvPresetPackageCodec.encode(CsvPresetPackageCodec.create(preset, lines))
        val imported = CsvPresetPackageCodec.decode(encoded)
        assertEquals(preset, imported.preset)
        assertEquals(evaluation.decodedRows, imported.expectedRows)
        assertEquals(evaluation.decodedRows, NumericCsvPresetEngine.evaluate(imported.preset, imported.exampleLines).decodedRows)
    }

    @Test
    fun numericCsvPresetReportsBadInputLineAndRejectsUnboundedInput() {
        val preset = NumericCsvPreset("Simple", channels = listOf(CsvChannelMapping("Voltage", "V", 1)))
        val result = NumericCsvPresetEngine.evaluate(preset, listOf("0,3.2", "1,nope", "2,5.1"))
        assertFalse(result.passed)
        assertEquals(2, result.failure?.lineIndex)
        assertFailsWith<IllegalArgumentException> {
            NumericCsvPresetEngine.decodeLine(preset, "0," + "1".repeat(NumericCsvPresetEngine.MAX_LINE_LENGTH))
        }
    }

    @Test
    fun csvStreamDecoderRetainsDeviceTimeAndMarksSequenceGapsAndErrors() {
        val preset =
            NumericCsvPreset(
                "Legacy board CSV",
                sequenceColumn = 0,
                deviceTimeMillisColumn = 1,
                channels = listOf(CsvChannelMapping("Temperature", "°C", 2), CsvChannelMapping("Humidity", "%", 3)),
            )
        val decoder = NumericCsvStreamDecoder(preset)
        val first = decoder.decodeLine("0,2999,22.3,43.0", 9_000_000_000L)
        val sample = assertIs<SourceUpdate.Reading>(first.single()).sample
        assertEquals(2_999_000_000L, sample.capturedAtNanos)
        assertEquals(listOf("Temperature", "Humidity"), sample.channels.map { it.name })
        val later = decoder.decodeLine("2,9046,ERR,", 10_000_000_000L)
        assertEquals(1, assertIs<SourceUpdate.Gap>(later[0]).gap.missingSampleCount)
        assertIs<SourceUpdate.SensorFailure>(later[1])
        assertTrue(decoder.decodeLine("3,11000,23.1,45", 11_000_000_000L).any { it is SourceUpdate.Reading })
    }

    @Test
    fun customCsvChannelDoesNotInventTemperatureOrHumidityReadings() {
        val preset =
            NumericCsvPreset(
                name = "Soil probe",
                sequenceColumn = 0,
                channels = listOf(CsvChannelMapping("Soil moisture", "%", 1)),
            )
        val update = NumericCsvStreamDecoder(preset).decodeLine("0,37.25", 5_000_000L).single()
        val sample = assertIs<SourceUpdate.Reading>(update).sample
        val session = SignalSession("Soil probe", TimestampOrigin.RECORDING_START, 1, DetectorSettings(), listOf(ReadingRecord(sample)))

        assertEquals(null, sample.channelValue("Temperature"))
        assertEquals(null, sample.channelValue("Humidity"))
        assertEquals(37.25, sample.channelValue("Soil moisture")?.value)
        assertEquals(listOf("Soil moisture"), availableTelemetryChannels(session).map { it.name })
    }

    @Test
    fun customChannelsUseNewNmbiex3WhileOldNmbiexFilesRemainReadable() {
        val custom =
            SignalSession(
                sourceLabel = "Custom CSV",
                timestampOrigin = TimestampOrigin.DEVICE_UPTIME,
                sampleIntervalMillis = 1_000,
                detectorSettings = DetectorSettings(),
                records =
                    listOf(
                        ReadingRecord(
                            SensorSample(
                                0,
                                1_000_000_000,
                                0,
                                0,
                                listOf(TelemetryChannelValue("Voltage", 3.3, "V"), TelemetryChannelValue("Current", 0.12, "A")),
                            ),
                        ),
                    ),
            )
        val bytes = SessionCodec.encode(custom)
        assertEquals("NUMBIEX3", bytes.copyOfRange(0, 8).decodeToString())
        assertEquals(custom, SessionCodec.decode(bytes).session)
        assertEquals(SessionIntegrity.VERIFIED, SessionCodec.decode(bytes).integrity)
        assertEquals("NUMBIEX2", SessionCodec.encode(GeneratedFixture.createSession()).copyOfRange(0, 8).decodeToString())
        val battery = GeneratedFixture.createLiPoBatteryVoltageSagSession()
        assertEquals(battery.detectorSettings, SessionCodec.decode(SessionCodec.encode(battery)).session.detectorSettings)
        assertEquals(SessionIntegrity.VERIFIED, SessionCodec.decode(legacyEmptySession()).integrity)
    }

    @Test
    fun decoderCarriesASplitFrameAcrossReads() {
        val decoder = SerialFrameDecoder()
        val bytes = frame(7, 4_000, 24, 48).encodeToByteArray()
        val split = bytes.size / 2
        assertTrue(decoder.feed(bytes, 0, split).isEmpty())
        val update = decoder.feed(bytes, split, bytes.size - split).single()
        assertEquals(7L, assertIs<SourceUpdate.Reading>(update).sample.sampleSequence)
    }

    @Test
    fun decoderHandlesSeveralFramesAndReportsSequenceGap() {
        val decoder = SerialFrameDecoder()
        val updates = decoder.feed((frame(2, 0, 21, 40) + frame(3, 2_000, 22, 41) + frame(6, 8_000, 23, 42)).encodeToByteArray())
        assertEquals(4, updates.size)
        assertIs<SourceUpdate.Reading>(updates[0])
        assertIs<SourceUpdate.Reading>(updates[1])
        val gap = assertIs<SourceUpdate.Gap>(updates[2]).gap
        assertEquals(2, gap.missingSampleCount)
        assertEquals(6L, assertIs<SourceUpdate.Reading>(updates[3]).sample.sampleSequence)
    }

    @Test
    fun malformedFrameDoesNotPreventRecoveryAtNextNewline() {
        val valid = frame(4, 0, 24, 46)
        val corrupt = valid.replace(Regex("[0-9A-F]{4}\\n$"), "0000\n")
        val updates = SerialFrameDecoder().feed((corrupt + valid).encodeToByteArray())
        assertIs<SourceUpdate.MalformedFrame>(updates[0])
        assertEquals(4L, assertIs<SourceUpdate.Reading>(updates[1]).sample.sampleSequence)
    }

    @Test
    fun sensorFailureFrameIsPreservedAndNeverAlerts() {
        val decoder = SerialFrameDecoder()
        val errPayload = "NMBX1,2,4000,ERR"
        val failureFrame = "$errPayload*${crc16Ccitt(errPayload).toString(16).uppercase().padStart(4, '0')}\n"
        val updates =
            decoder.feed(
                (frame(0, 0, 31, 45) + frame(1, 2_000, 32, 45) + failureFrame + frame(3, 6_000, 33, 45)).encodeToByteArray(),
            )
        assertIs<SourceUpdate.Reading>(updates[0])
        assertIs<SourceUpdate.Reading>(updates[1])
        val failure = assertIs<SourceUpdate.SensorFailure>(updates[2])
        assertEquals(2L, failure.sampleSequence)
        assertEquals(4_000_000_000L, failure.capturedAtNanos)
        assertEquals(3L, assertIs<SourceUpdate.Reading>(updates[3]).sample.sampleSequence)

        val controller = WorkbenchController()
        controller.beginRecording("serial", TimestampOrigin.DEVICE_UPTIME, 2_000, DetectorSettings(30, 3))
        updates.forEach(controller::accept)
        controller.finishRecording()
        val session = controller.state.value.session!!
        assertEquals(listOf("Sensor failure: ERR"), session.records.filterIsInstance<DataLossMarker>().map { it.reason })
        assertTrue(deriveAlerts(session).isEmpty())
        val imported = SessionCodec.decode(SessionCodec.encode(session)).session
        assertEquals(session.records, imported.records)
        assertTrue(
            controller.state.value.warnings
                .any { it.contains("Sensor reading failed") },
        )

        val rawErr = assertIs<SourceUpdate.MalformedFrame>(SerialFrameDecoder().feed("ERR\n".encodeToByteArray()).single())
        assertTrue(rawErr.reason.contains("Sensor failure"))
    }

    @Test
    fun failedImportPreservesTheCurrentWorkspace() {
        val controller = WorkbenchController()
        controller.openGeneratedFixture()
        val current = controller.state.value.session
        val corruptedHeader = byteArrayOf(0, 1, 2, 3)
        assertFailsWith<SessionFormatException> { controller.openSessionBytes(corruptedHeader) }
        assertEquals(current, controller.state.value.session)
        assertEquals(SessionIntegrity.VERIFIED, controller.state.value.sessionIntegrity)
    }

    @Test
    fun openingAnotherRecordingCreatesANewWorkspaceRevision() {
        val controller = WorkbenchController()
        controller.openGeneratedFixture()
        val firstRevision = controller.state.value.sessionRevision
        controller.openGeneratedFixture()
        assertNotEquals(firstRevision, controller.state.value.sessionRevision)
    }

    @Test
    fun controllerReexportRetainsOriginalIntegrityState() {
        val controller = WorkbenchController()
        val encoded = SessionCodec.encode(GeneratedFixture.createSession())
        val corrupted = encoded.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        controller.openSessionBytes(corrupted)
        assertEquals(SessionIntegrity.CORRUPTED, controller.state.value.sessionIntegrity)

        val reimported = SessionCodec.decode(controller.exportCurrentSession()!!)
        assertEquals(SessionIntegrity.RECOVERED, reimported.integrity)
        assertTrue(reimported.session.integrityHistory.any { it.contains("corrupted", ignoreCase = true) })
    }

    @Test
    fun fixtureHasOneAlertAndGapClearsTheConsecutiveRun() {
        val fixture = GeneratedFixture.createSession()
        val alerts = deriveAlerts(fixture)
        assertEquals(listOf(15), alerts.map { it.sampleIndex })
        assertEquals(listOf(15L), alerts.map { it.sampleSequence })
        assertEquals(33, alerts.single().temperatureCelsius)

        val twoBeforeGap =
            fixture.copy(
                records =
                    fixture.records.map { record ->
                        if (record is ReadingRecord && record.sample.sampleSequence == 14L) {
                            record.copy(sample = record.sample.withChannelValue("Temperature", 31.0, "°C"))
                        } else if (record is ReadingRecord && record.sample.sampleSequence == 15L) {
                            record.copy(sample = record.sample.withChannelValue("Temperature", 27.0, "°C"))
                        } else {
                            record
                        }
                    },
            )
        assertTrue(deriveAlerts(twoBeforeGap).isEmpty())

        val detector = ThresholdDetector(GeneratedFixture.settings)
        assertEquals(null, detector.accept(sample(0, 30), 0))
        assertEquals(null, detector.accept(sample(1, 31), 1))
        detector.reset() // A sequence gap has the same reset effect.
        assertEquals(null, detector.accept(sample(4, 32), 2))

        val uninterrupted = ThresholdDetector(GeneratedFixture.settings)
        uninterrupted.accept(sample(0, 30), 0)
        uninterrupted.accept(sample(1, 31), 1)
        assertEquals(2, uninterrupted.accept(sample(2, 32), 2)?.sampleIndex)
    }

    @Test
    fun sessionRoundTripAndPlaybackSpeedDoNotChangeAlertIndices() {
        val original = GeneratedFixture.createSession()
        val imported = SessionCodec.decode(SessionCodec.encode(original))
        assertTrue(imported.session.complete)
        assertTrue(imported.warnings.isEmpty())
        assertEquals(SessionIntegrity.VERIFIED, imported.integrity)
        assertEquals(original, imported.session)
        assertEquals(deriveAlerts(original), deriveAlerts(imported.session))

        val normalReplay = SessionReplay(imported.session)
        val fastReplay = SessionReplay(imported.session)
        assertEquals(normalReplay.alerts, fastReplay.alerts)
        assertEquals(15, normalReplay.alerts.single().sampleIndex)
    }

    @Test
    fun truncatedFileRecoversWholeRecordsButIsMarkedIncomplete() {
        val encoded = SessionCodec.encode(GeneratedFixture.createSession())
        val result = SessionCodec.decode(encoded.copyOf(encoded.size - 7))
        assertFalse(result.session.complete)
        assertEquals(SessionIntegrity.RECOVERED, result.integrity)
        assertTrue(result.session.records.isNotEmpty())
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun checksumFailureIsCorruptedWhileBadMagicIsRejected() {
        val encoded = SessionCodec.encode(GeneratedFixture.createSession())
        val corrupted = encoded.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        val result = SessionCodec.decode(corrupted)
        assertEquals(SessionIntegrity.CORRUPTED, result.integrity)
        assertFalse(result.session.complete)
        assertTrue(result.warnings.any { it.contains("checksum") })
        assertFailsWith<SessionFormatException> { SessionCodec.decode(byteArrayOf(0, 1, 2, 3)) }

        val fixture = GeneratedFixture.createSession()
        val unknownTag =
            SessionCodec.encode(fixture).copyOf().apply {
                val historyStart = 8 + 2 + 4 * 4 + 2 + fixture.sourceLabel.encodeToByteArray().size
                val historyCount = ((this[historyStart].toInt() and 0xff) shl 8) or (this[historyStart + 1].toInt() and 0xff)
                var firstRecordTag = historyStart + 2
                repeat(historyCount) {
                    val historyLength = ((this[firstRecordTag].toInt() and 0xff) shl 8) or (this[firstRecordTag + 1].toInt() and 0xff)
                    firstRecordTag += 2 + historyLength
                }
                this[firstRecordTag] = 127
            }
        assertEquals(SessionIntegrity.CORRUPTED, SessionCodec.decode(unknownTag).integrity)
    }

    @Test
    fun partialFooterIsRecoveredButNotReportedAsCorruption() {
        val encoded = SessionCodec.encode(GeneratedFixture.createSession())
        val result = SessionCodec.decode(encoded.copyOf(encoded.size - 9))
        assertEquals(SessionIntegrity.RECOVERED, result.integrity)
        assertFalse(result.session.complete)
        assertEquals(
            24,
            result.session.records
                .filterIsInstance<ReadingRecord>()
                .size,
        )
    }

    @Test
    fun legacyNmbx1AndReexportedIntegrityHistoryArePreserved() {
        val decodedLegacy = SessionCodec.decode(legacyEmptySession())
        assertEquals(SessionIntegrity.VERIFIED, decodedLegacy.integrity)
        assertTrue(decodedLegacy.session.integrityHistory.isEmpty())

        val encoded = SessionCodec.encode(GeneratedFixture.createSession())
        val corrupt = encoded.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        val imported = SessionCodec.decode(corrupt)
        val preparedForExport = imported.session.copy(integrityHistory = listOf("Imported source integrity: corrupted"))
        val reimported = SessionCodec.decode(SessionCodec.encode(preparedForExport))
        assertEquals(SessionIntegrity.RECOVERED, reimported.integrity)
        assertEquals(listOf("Imported source integrity: corrupted"), reimported.session.integrityHistory)
    }

    @Test
    fun fixturePipelinePresetsShowIsolatedAndSustainedAlerts() {
        val fixture = GeneratedFixture.createSession()
        val comparison = compareFixture(fixture)
        assertEquals(listOf(6, 13, 16, 19), comparison.first.alerts.map { it.sampleIndex })
        assertEquals(listOf(15), comparison.second.alerts.map { it.sampleIndex })
        assertEquals(30, comparison.first.settings.temperatureThresholdCelsius)
        assertEquals(1, comparison.first.settings.requiredConsecutiveSamples)
        assertEquals(30, comparison.second.settings.temperatureThresholdCelsius)
        assertEquals(3, comparison.second.settings.requiredConsecutiveSamples)

        val isolated = comparison.sampleResults.single { it.sampleIndex == 6 }
        assertEquals(6L, isolated.sample.sampleSequence)
        assertEquals(38, isolated.sample.temperatureCelsius)
        assertTrue(isolated.firstAlert != null && isolated.secondAlert == null)

        val rise = comparison.episodes.single { it.firstSampleIndex == 13 }
        assertTrue(rise.firstCaught && rise.secondCaught)
        assertEquals(listOf(13), rise.firstAlerts.map { it.sampleIndex })
        assertEquals(listOf(15), rise.secondAlerts.map { it.sampleIndex })
        val laterRule = comparison.sampleResults.single { it.sampleIndex == 15 }
        assertEquals(15L, laterRule.sample.sampleSequence)
        assertEquals(30_000_000_000L, laterRule.sample.capturedAtNanos)
        assertTrue(laterRule.firstAlert == null && laterRule.secondAlert != null)
    }

    @Test
    fun comparisonIsStableForImportedCopiesAndCanMarkSameSampleFires() {
        val fixture = GeneratedFixture.createSession()
        val imported = SessionCodec.decode(SessionCodec.encode(fixture)).session
        assertEquals(compareFixture(fixture), compareFixture(imported))

        val sameRule =
            PipelineComparisonEngine.compare(
                fixture,
                "A",
                PipelinePresets.permissive,
                "B",
                PipelinePresets.permissive,
            )
        assertTrue(sameRule.sampleResults.all { it.firedByBothOnThisSample })
        assertEquals(listOf(18L), fixture.records.filterIsInstance<SequenceGap>().map { it.nextSequence })
        val afterGap = sameRule.sampleResults.first { it.sampleIndex == 16 }
        assertEquals(18L, afterGap.sample.sampleSequence)
    }

    @Test
    fun comparisonAcceptsArbitraryThresholdsAndRejectsInvalidSettings() {
        val fixture = GeneratedFixture.createSession()
        val unrestricted =
            PipelineComparisonEngine.compare(
                fixture,
                "A",
                DetectorSettings(threshold = 86.25, requiredConsecutiveSamples = 1),
                "B",
                PipelinePresets.sustained,
            )
        assertTrue(unrestricted.first.alerts.isEmpty())
        assertFailsWith<IllegalArgumentException> {
            PipelineComparisonEngine.compare(fixture, "A", DetectorSettings(threshold = Double.NaN), "B", PipelinePresets.sustained)
        }
        assertFailsWith<IllegalArgumentException> { DetectorSettings(30, 0) }
    }

    @Test
    fun invalidSamplesAndSequenceGapsResetConsecutiveRuns() {
        val detector = ThresholdDetector(DetectorSettings(30, 3))
        assertEquals(null, detector.accept(sample(0, 30), 0))
        assertEquals(null, detector.accept(sample(1, 31), 1))
        assertEquals(
            null,
            detector.accept(
                sample(2, 40).copy(
                    channels =
                        listOf(
                            TelemetryChannelValue("Temperature", 40.0, "°C"),
                            TelemetryChannelValue("Humidity", Double.NaN, "%"),
                        ),
                ),
                2,
            ),
        )
        assertEquals(null, detector.accept(sample(3, 30), 3))
        assertEquals(null, detector.accept(sample(4, 31), 4))
        assertEquals(5, detector.accept(sample(5, 32), 5)?.sampleIndex)

        val afterGap =
            GeneratedFixture.createSession().copy(
                detectorSettings = DetectorSettings(30, 3),
                records =
                    listOf(
                        ReadingRecord(sample(0, 30)),
                        ReadingRecord(sample(1, 31)),
                        SequenceGap(2, 2, 4, 8_000_000_000L),
                        ReadingRecord(sample(4, 32)),
                        ReadingRecord(sample(5, 33)),
                        ReadingRecord(sample(6, 34)),
                    ),
            )
        assertEquals(listOf(4), deriveAlerts(afterGap).map { it.sampleIndex })

        val interruptedRise =
            GeneratedFixture.createSession().copy(
                detectorSettings = DetectorSettings(30, 3),
                records =
                    listOf(
                        ReadingRecord(sample(0, 31)),
                        ReadingRecord(sample(1, 31)),
                        DataLossMarker(1, 2_000_000_000L, "sensor failure"),
                        ReadingRecord(sample(2, 31)),
                        ReadingRecord(sample(3, 31)),
                        ReadingRecord(sample(4, 31)),
                    ),
            )
        assertEquals(listOf(4), deriveAlerts(interruptedRise).map { it.sampleIndex })
    }

    @Test
    fun experimentRunsAlignToTheirOwnStartAndKeepGapAndOriginalSampleIdentity() {
        fun session(
            start: Long,
            temperatures: List<Int>,
            humidities: List<Int>,
            withGap: Boolean,
        ): SignalSession {
            val records = mutableListOf<SessionRecord>()
            temperatures.forEachIndexed { index, value ->
                if (withGap && index == 2) records += SequenceGap(2, 2, 4, start + 8_000_000_000L)
                val sequence = if (withGap && index >= 2) (index + 2).toLong() else index.toLong()
                records += ReadingRecord(SensorSample(sequence, start + sequence * 2_000_000_000L, value, humidities[index]))
            }
            return SignalSession("fixture", TimestampOrigin.RECORDING_START, 2_000, DetectorSettings(), records)
        }

        val first = session(10_000_000_000L, listOf(20, 24, 28, 30), listOf(40, 42, 45, 46), withGap = true)
        val second = session(80_000_000_000L, listOf(18, 20, 25), listOf(30, 34, 37), withGap = false)
        val temperature = ExperimentComparisonEngine.compare(first, second, "Temperature")
        assertEquals(listOf(0L, 2_000_000_000L, 8_000_000_000L, 10_000_000_000L), temperature.first.points.map { it.elapsedNanos })
        assertEquals(
            10_000_000_000L,
            temperature.first.points
                .first()
                .originalTimestampNanos,
        )
        assertEquals(listOf(0L, 2_000_000_000L, 4_000_000_000L), temperature.second.points.map { it.elapsedNanos })
        assertEquals(listOf(0L, 1L, 4L, 5L), temperature.first.points.map { it.sequence })
        assertEquals(listOf(true, false, true, false), temperature.first.points.map { it.breakBefore })
        assertEquals(RunSummary(20.0, 30.0, 10.0), temperature.first.summary)
        assertEquals(RunSummary(18.0, 25.0, 7.0), temperature.second.summary)
        assertEquals("°C", temperature.first.unit)

        val humidity = ExperimentComparisonEngine.compare(first, second, "Humidity")
        assertEquals(RunSummary(40.0, 46.0, 6.0), humidity.first.summary)
        assertEquals("%", humidity.first.unit)
    }

    @Test
    fun experimentNotebookKeepsTwoOriginalRecordingsAndRoundTripsMetadata() {
        val storage = MemoryExperimentNotebookStorage()
        val notebook = ExperimentNotebookController(storage)
        val id = notebook.createExperiment("Window study", "Same room, two conditions")
        val session = SessionCodec.encode(GeneratedFixture.createSession())
        notebook.attachCurrentRecording("Window closed", "", session)
        notebook.attachCurrentRecording("Window open", "After ten minutes", session)
        assertEquals(2, notebook.selectedExperiment()!!.runs.size)
        assertEquals(session.toList(), notebook.recording(notebook.selectedExperiment()!!.runs[0])!!.toList())

        val restored = ExperimentNotebookController(storage)
        assertEquals(
            id,
            restored.state.value.experiments
                .single()
                .id,
        )
        assertEquals(
            listOf("Window closed", "Window open"),
            restored.state.value.experiments
                .single()
                .runs
                .map { it.label },
        )
        assertEquals(
            notebook.state.value.experiments,
            ExperimentNotebookCodec.decode(ExperimentNotebookCodec.encode(notebook.state.value.experiments)),
        )
    }

    @Test
    fun attachingAnImportedVerifiedRecordingUsesItsOriginalPortableBytes() {
        val legacy = legacyEmptySession()
        val controller = WorkbenchController()
        controller.openSessionBytes(legacy)
        assertEquals(legacy.toList(), controller.exportCurrentSession()!!.toList())
        val storage = MemoryExperimentNotebookStorage()
        val notebook = ExperimentNotebookController(storage)
        notebook.createExperiment("Legacy", "")
        val run = notebook.attachCurrentRecording("Original", "", controller.exportCurrentSession()!!)
        assertEquals(legacy.toList(), notebook.recording(run)!!.toList())
    }

    @Test
    fun notebookAttachmentPreservesTheExactImportedCorruptFileWhileExportRetainsProvenance() {
        val original = SessionCodec.encode(GeneratedFixture.createSession())
        val corrupt = original.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        val workbench = WorkbenchController()
        workbench.openSessionBytes(corrupt)
        assertEquals(corrupt.toList(), workbench.recordingBytesForArchive()!!.toList())
        val recoveryExport = workbench.exportCurrentSession()!!
        assertTrue(
            SessionCodec
                .decode(recoveryExport)
                .session.integrityHistory
                .any { it.contains("corrupted", true) },
        )
    }

    @Test
    fun plotRingEvictsOldestSampleInConstantCapacity() {
        val buffer = CircularSignalBuffer(3)
        (0L..3L).forEach { sequence ->
            buffer.append(SensorSample(sequence, sequence * 10, sequence.toInt(), 40))
        }
        assertEquals(listOf(1L, 2L, 3L), buffer.snapshot().map { it.sampleSequence })
        buffer.clear()
        assertTrue(buffer.snapshot().isEmpty())
    }

    private fun frame(
        sequence: Long,
        uptimeMillis: Long,
        temperature: Int,
        humidity: Int,
    ): String {
        val payload = "NMBX1,$sequence,$uptimeMillis,$temperature,$humidity"
        return "$payload*${crc16Ccitt(payload).toString(16).uppercase().padStart(4, '0')}\n"
    }

    private fun legacyEmptySession(): ByteArray {
        val bytes = mutableListOf<Byte>()

        fun writeByte(value: Int) {
            bytes += value.toByte()
        }

        fun writeShort(value: Int) {
            writeByte(value ushr 8)
            writeByte(value)
        }

        fun writeInt(value: Int) {
            for (shift in 24 downTo 0 step 8) writeByte(value ushr shift)
        }

        fun writeBytes(value: ByteArray) {
            value.forEach(bytes::add)
        }

        writeBytes("NUMBIEX1".encodeToByteArray())
        writeByte(TimestampOrigin.RECORDING_START.ordinal)
        writeByte(0)
        writeInt(2_000)
        writeInt(30)
        writeInt(3)
        writeInt(0)
        writeShort(0)
        val body = bytes.toByteArray()
        var crc = -1
        body.forEach { value ->
            crc = crc xor (value.toInt() and 0xff)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xedb88320.toInt() else crc ushr 1 }
        }
        writeBytes("END!".encodeToByteArray())
        writeInt(0)
        writeInt(crc.inv())
        return bytes.toByteArray()
    }

    private fun legacyReadingSession(
        version: Int,
        temperature: Int,
        humidity: Int,
    ): ByteArray {
        val bytes = mutableListOf<Byte>()

        fun writeByte(value: Int) {
            bytes += value.toByte()
        }

        fun writeShort(value: Int) {
            writeByte(value ushr 8)
            writeByte(value)
        }

        fun writeInt(value: Int) {
            for (shift in 24 downTo 0 step 8) writeByte(value ushr shift)
        }

        fun writeLong(value: Long) {
            for (shift in 56 downTo 0 step 8) writeByte((value ushr shift).toInt())
        }

        fun writeBytes(value: ByteArray) {
            value.forEach(bytes::add)
        }

        writeBytes("NUMBIEX$version".encodeToByteArray())
        writeByte(TimestampOrigin.RECORDING_START.ordinal)
        writeByte(0)
        writeInt(1_000)
        writeInt(30)
        writeInt(2)
        writeInt(1)
        val label = "legacy".encodeToByteArray()
        writeShort(label.size)
        writeBytes(label)
        if (version == 2) writeShort(0)
        writeByte(1)
        writeLong(7)
        writeLong(7_000_000_000L)
        writeInt(temperature)
        writeInt(humidity)
        val body = bytes.toByteArray()
        var crc = -1
        body.forEach { value ->
            crc = crc xor (value.toInt() and 0xff)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xedb88320.toInt() else crc ushr 1 }
        }
        writeBytes("END!".encodeToByteArray())
        writeInt(1)
        writeInt(crc.inv())
        return bytes.toByteArray()
    }

    private fun sample(
        sequence: Long,
        temperature: Int,
    ) = SensorSample(sequence, sequence * 2_000_000_000L, temperature, 45)

    private fun compareFixture(session: SignalSession) =
        PipelineComparisonEngine.compare(
            session,
            "Permissive",
            PipelinePresets.permissive,
            "Sustained",
            PipelinePresets.sustained,
        )
}
