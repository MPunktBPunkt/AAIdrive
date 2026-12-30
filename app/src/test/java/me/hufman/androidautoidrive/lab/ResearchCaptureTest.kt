package me.hufman.androidautoidrive.lab

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

class ResearchCaptureTest {
    @After
    fun tearDown() {
        if (ResearchCapture.state == ResearchCapture.State.RUNNING) {
            ResearchCapture.stop()
        }
    }

    @Ignore("JVM unit stubs mock android.org.json; bundle I/O verified on device")
    @Test
    fun startStopCreatesBundleWithCaptureJsonl() {
        val base = createTempDir(prefix = "research-capture")
        val id = ResearchCapture.startAt(
            base,
            ResearchCapture.StartConfig(comment = "unit test", captureId = "CAP-TEST-001"),
        )
        assertEquals("CAP-TEST-001", id)
        ResearchCapture.recordObservation("State visible on HU")
        val stopped = ResearchCapture.stop()
        requireNotNull(stopped)
        assertTrue(stopped.bundleDir.resolve("capture.jsonl").isFile)
        assertTrue(stopped.bundleDir.resolve("metadata.json").isFile)
        assertTrue(stopped.bundleDir.resolve("observations.jsonl").isFile)
        val lines = stopped.bundleDir.resolve("capture.jsonl").readLines().filter { it.isNotBlank() }
        assertTrue(lines.any { it.contains("CAPTURE_START") })
        assertTrue(lines.any { it.contains("CAPTURE_STOP") })
        assertTrue(lines.any { it.contains("HUMAN_OBSERVATION") })
        base.deleteRecursively()
    }

    @Test
    fun correlationThreadLocalClears() {
        ResearchCaptureCorrelation.runWith("RHMI-1") {
            assertEquals("RHMI-1", ResearchCaptureCorrelation.get())
        }
        ResearchCaptureCorrelation.clear()
    }
}