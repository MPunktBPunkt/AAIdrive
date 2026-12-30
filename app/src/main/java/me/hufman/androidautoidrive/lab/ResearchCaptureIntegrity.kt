package me.hufman.androidautoidrive.lab

import org.json.JSONObject
import java.io.File

/** Post-stop artifact reference audit for research capture bundles. */
object ResearchCaptureIntegrity {
    data class Issue(
        val code: String,
        val message: String,
        val path: String? = null,
    )

    data class AuditResult(
        val issues: List<Issue>,
        val artifactRefsChecked: Int,
    )

    fun auditIssues(bundleRoot: File): AuditResult {
        val capture = bundleRoot.resolve("capture.jsonl")
        val issues = mutableListOf<Issue>()
        val shaToPaths = mutableMapOf<String, MutableList<String>>()
        var binaryRefs = 0
        if (!capture.isFile) {
            issues += Issue("CAPTURE_MISSING", "capture.jsonl not found")
            return AuditResult(issues, 0)
        }
        capture.forEachLine { line ->
            if (line.isBlank()) {
                return@forEachLine
            }
            val event = runCatching { JSONObject(line) }.getOrNull() ?: return@forEachLine
            binaryRefs += collectArtifactRefs(event, bundleRoot, issues, shaToPaths)
            binaryRefs += collectNestedDetail(event.optJSONObject("detail"), bundleRoot, issues, shaToPaths)
        }
        shaToPaths.filter { it.value.size > 1 }.forEach { (_, paths) ->
            issues += Issue(
                "ARTIFACT_REFERENCE_WARNING",
                "Same sha256 under ${paths.size} paths: ${paths.joinToString()}",
                paths.firstOrNull(),
            )
        }
        return AuditResult(issues, binaryRefs)
    }

    fun audit(bundleRoot: File): JSONObject {
        val result = auditIssues(bundleRoot)
        val issues = result.issues
        val binaryRefs = result.artifactRefsChecked
        val okRefs = binaryRefs - issues.count {
            it.code == "ARTIFACT_MISSING" || it.code == "SHA_MISMATCH" || it.code == "BYTE_LENGTH_MISMATCH"
        }
        val status = when {
            issues.any { it.code == "CAPTURE_MISSING" } -> "CAPTURE_PARTIAL"
            issues.any { it.code == "ARTIFACT_MISSING" || it.code == "SHA_MISMATCH" } -> "CAPTURE_ARTIFACT_REFERENCE_BUG"
            issues.isNotEmpty() -> "CAPTURE_COMPLETE_WITH_WARNINGS"
            else -> "CAPTURE_COMPLETE"
        }
        return report(issues, binaryRefs, okRefs, status)
    }

    private fun collectNestedDetail(
        detail: JSONObject?,
        bundleRoot: File,
        issues: MutableList<Issue>,
        shaToPaths: MutableMap<String, MutableList<String>>,
    ): Int {
        detail ?: return 0
        val value = detail.optJSONObject("value") ?: return 0
        return verifyValueArtifact(value, bundleRoot, issues, shaToPaths)
    }

    private fun collectArtifactRefs(
        event: JSONObject,
        bundleRoot: File,
        issues: MutableList<Issue>,
        shaToPaths: MutableMap<String, MutableList<String>>,
    ): Int {
        var refs = 0
        val path = event.optString("artifactPath").orEmpty()
        val sha = event.optString("sha256").orEmpty()
        if (path.isNotBlank()) {
            refs++
            verifyFile(bundleRoot, path, sha, event.optInt("byteLength", -1), issues, shaToPaths)
        }
        val detail = event.optJSONObject("detail") ?: return refs
        val nestedPath = detail.optString("artifactPath").orEmpty()
        val nestedSha = detail.optString("sha256").orEmpty().ifBlank { sha }
        if (nestedPath.isNotBlank()) {
            refs++
            verifyFile(bundleRoot, nestedPath, nestedSha, detail.optInt("byteLength", -1), issues, shaToPaths)
        }
        return refs
    }

    private fun verifyValueArtifact(
        value: JSONObject,
        bundleRoot: File,
        issues: MutableList<Issue>,
        shaToPaths: MutableMap<String, MutableList<String>>,
    ): Int {
        val path = value.optString("artifactPath").orEmpty()
        if (path.isBlank()) {
            return 0
        }
        verifyFile(
            bundleRoot,
            path,
            value.optString("sha256").orEmpty(),
            value.optInt("byteLength", -1),
            issues,
            shaToPaths,
        )
        return 1
    }

    private fun verifyFile(
        bundleRoot: File,
        relativePath: String,
        expectedSha: String,
        expectedLen: Int,
        issues: MutableList<Issue>,
        shaToPaths: MutableMap<String, MutableList<String>>,
    ) {
        val file = bundleRoot.resolve(relativePath)
        if (!file.isFile) {
            issues += Issue("ARTIFACT_MISSING", "Referenced file missing", relativePath)
            return
        }
        val bytes = file.readBytes()
        if (expectedLen >= 0 && bytes.size != expectedLen) {
            issues += Issue(
                "BYTE_LENGTH_MISMATCH",
                "Expected $expectedLen bytes, file has ${bytes.size}",
                relativePath,
            )
        }
        if (expectedSha.isNotBlank()) {
            val actual = ResearchCaptureValueCodec.sha256Hex(bytes)
            if (actual != expectedSha) {
                issues += Issue("SHA_MISMATCH", "Hash mismatch", relativePath)
            } else {
                shaToPaths.getOrPut(expectedSha) { mutableListOf() }.add(relativePath)
            }
        }
    }

    private fun report(
        issues: List<Issue>,
        binaryRefs: Int,
        okRefs: Int,
        status: String,
    ): JSONObject {
        val arr = org.json.JSONArray()
        issues.forEach { issue ->
            val row = JSONObject()
            row.put("code", issue.code)
            row.put("message", issue.message)
            row.put("path", issue.path ?: JSONObject.NULL)
            arr.put(row)
        }
        val out = JSONObject()
        out.put("status", status)
        out.put("artifactRefsChecked", binaryRefs)
        out.put("artifactRefsOk", okRefs)
        out.put("issueCount", issues.size)
        out.put("issues", arr)
        return out
    }
}