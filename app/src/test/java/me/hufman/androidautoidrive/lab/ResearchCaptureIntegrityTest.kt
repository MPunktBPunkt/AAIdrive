package me.hufman.androidautoidrive.lab

import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

class ResearchCaptureIntegrityTest {
    @Ignore("JVM unit uses Android JSONObject stub; audit runs on device capture STOP")
    @Test
    fun detectsMissingArtifact() {
        val root = createTempDir(prefix = "integrity-test")
        val bytes = "cover".toByteArray()
        val sha = ResearchCaptureValueCodec.sha256Hex(bytes)
        val rel = "resources/rhmi/missing.bin"
        root.resolve("capture.jsonl").writeText(
            """
            {"type":"BINARY_PAYLOAD","artifactPath":"$rel","sha256":"$sha","byteLength":${bytes.size}}
            """.trimIndent(),
        )
        val result = ResearchCaptureIntegrity.auditIssues(root)
        assertTrue(result.issues.any { it.code == "ARTIFACT_MISSING" })
        root.deleteRecursively()
    }

    @Ignore("JVM unit uses Android JSONObject stub; audit runs on device capture STOP")
    @Test
    fun okWhenArtifactMatches() {
        val root = createTempDir(prefix = "integrity-ok")
        val bytes = "hello-jpeg-placeholder".toByteArray()
        val sha = ResearchCaptureValueCodec.sha256Hex(bytes)
        val rel = "resources/rhmi/ok.bin"
        root.resolve(rel).parentFile!!.mkdirs()
        root.resolve(rel).writeBytes(bytes)
        root.resolve("capture.jsonl").writeText(
            """
            {"type":"BINARY_PAYLOAD","artifactPath":"$rel","sha256":"$sha","byteLength":${bytes.size}}
            """.trimIndent(),
        )
        val result = ResearchCaptureIntegrity.auditIssues(root)
        assertTrue(result.issues.isEmpty())
        assertTrue(result.artifactRefsChecked >= 1)
        root.deleteRecursively()
    }
}