package org.numbiex.project.signal

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class AcceptanceFixtureExportTest {
    @Test
    fun writeFixtureForCrossPlatformAcceptance() {
        val output =
            File("../artifacts/acceptance/generated-fixture.nmbx").apply {
                parentFile.mkdirs()
                writeBytes(SessionCodec.encode(GeneratedFixture.createSession()))
            }
        assertTrue(output.length() > 0L)
    }
}
