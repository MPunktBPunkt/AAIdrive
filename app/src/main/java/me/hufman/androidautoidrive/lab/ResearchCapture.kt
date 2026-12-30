package me.hufman.androidautoidrive.lab

import android.content.Context
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationConcrete
import io.bimmergestalt.idriveconnectkit.rhmi.deserialization.loadFromXML
import me.hufman.androidautoidrive.BuildConfig
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Central research evidence layer for labdbg. Runtime START/STOP gates full wire capture;
 * [BuildConfig.SAS_WIRE_DEBUG] only enables the feature on lab builds.
 */
object ResearchCapture {
    const val SCHEMA_VERSION = 1

    enum class State { STOPPED, RUNNING }

    data class StartConfig(
        val comment: String,
        val captureId: String? = null,
        val missionId: String? = null,
        val experimentId: String? = null,
        val mirrorPolicy: ResearchCaptureMirrorPolicy = ResearchCaptureMirrorPolicy.ALL,
        val captureMode: ResearchCaptureMode = ResearchCaptureMode.RESEARCH_CAPTURE,
    )

    data class StopResult(
        val captureId: String,
        val bundleDir: File,
        val bundleSha256: String,
    )

    @Volatile
    var state: State = State.STOPPED
        private set

    @Volatile
  private var session: ResearchCaptureSession? = null

    fun isRecording(): Boolean = state == State.RUNNING && session != null

    fun currentSession(): ResearchCaptureSession? = session

    fun start(context: Context, config: StartConfig): String {
        return startAt(ResearchCaptureSession.capturesRoot(context), config)
    }

    /** Unit tests — write bundles under a temporary directory. */
    internal fun startAt(capturesRoot: File, config: StartConfig): String {
        check(state == State.STOPPED) { "Capture already running" }
        val id = config.captureId?.takeIf { it.isNotBlank() }
            ?: ResearchCaptureSession.generateCaptureId()
        val root = capturesRoot.resolve(id)
        val started = ResearchCaptureSession.isoUtcNow()
        val mode = config.captureMode
        val mirrorPolicy = when (mode) {
            ResearchCaptureMode.MIRROR_CAPTURE -> ResearchCaptureMirrorPolicy.ALL
            else -> config.mirrorPolicy
        }
        val newSession = ResearchCaptureSession(
            captureId = id,
            bundleRoot = root,
            comment = config.comment,
            missionId = config.missionId,
            experimentId = config.experimentId,
            timestampStart = started,
            mirrorPolicy = mirrorPolicy,
            captureMode = mode,
        )
        session = newSession
        state = State.RUNNING
        ResearchCaptureAckTracker.reset()
        newSession.appendCaptureEvent("CAPTURE_START") { event ->
            event.put("comment", config.comment)
            config.missionId?.let { event.put("missionId", it) }
            config.experimentId?.let { event.put("experimentId", it) }
            event.put("metadata", newSession.buildMetadata(started))
        }
        return id
    }

    fun stop(): StopResult? {
        val active = session ?: return null
        val stopped = ResearchCaptureSession.isoUtcNow()
        active.appendCaptureEvent("CAPTURE_STOP") { event ->
            event.put("timestampStop", stopped)
        }
        val integrity = ResearchCaptureIntegrity.audit(active.bundleRoot)
        active.bundleRoot.resolve("integrity.json").writeText(integrity.toString(2))
        val frameStats = ResearchCaptureFrameStats.summarize(active.bundleRoot.resolve("capture.jsonl"))
        active.bundleRoot.resolve("frame-stats.json").writeText(frameStats.toString(2))
        val metadata = active.buildMetadata(stopped)
        metadata.put("integrityStatus", integrity.optString("status"))
        metadata.put("frameStats", frameStats)
        active.bundleRoot.resolve("metadata.json").writeText(metadata.toString(2))
        val summary = active.buildSummary()
        val bundleSha = sha256Directory(active.bundleRoot)
        summary.put("bundleSha256", bundleSha)
        summary.put("integrityStatus", integrity.optString("status"))
        summary.put("frameStats", frameStats)
        active.bundleRoot.resolve("summary.json").writeText(summary.toString(2))
        val hash = summary.optString("bundleSha256", bundleSha)
        session = null
        state = State.STOPPED
        return StopResult(active.captureId, active.bundleRoot, hash)
    }

    fun recordObservation(text: String) {
        session?.appendObservation(text) ?: return
    }

    fun recordAckPhase(detail: JSONObject) {
        if (!isRecording()) {
            return
        }
        recordRhmiEvent("RHMI_ACK_PHASE", detail)
    }

    fun recordConnection(host: String, port: Int) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent("CONNECTION") { event ->
            event.put("host", host)
            event.put("port", port)
        }
    }

    fun recordHumanFromLegacy(event: JSONObject) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent(event.optString("type", "LEGACY")) { out ->
            event.keys().forEach { key -> out.put(key, event.get(key)) }
        }
    }

    fun recordRhmiCall(
        direction: String,
        layer: String,
        method: String,
        source: String,
        detail: JSONObject,
        correlationId: String? = ResearchCaptureCorrelation.get(),
        result: String? = null,
        exception: String? = null,
        elapsedMs: Long? = null,
    ) {
        if (!isRecording()) {
            return
        }
        val type = when {
            method == "rhmi_setData" -> "RHMI_DATA"
            method.startsWith("rhmi_on") -> "RHMI_EVENT"
            method.startsWith("rhmi_") -> "RHMI_CALL"
            else -> "RHMI_CALL"
        }
        session?.appendCaptureEvent(type) { event ->
            event.put("direction", direction)
            event.put("layer", layer)
            event.put("method", method)
            event.put("source", source)
            event.put("detail", detail)
            correlationId?.let { event.put("correlationId", it) }
            result?.let { event.put("result", it) }
            exception?.let { event.put("exception", LabRemotingJournalFormat.truncateExceptionText(it)) }
            elapsedMs?.let { event.put("elapsedMs", it) }
        }
    }

    fun recordRhmiEvent(type: String, detail: JSONObject) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent(type) { event ->
            event.put("detail", detail)
        }
    }

    fun recordAmCall(method: String, detail: JSONObject, result: Any? = null, exception: String? = null) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent("AM_CALL") { event ->
            event.put("method", method)
            event.put("detail", detail)
            result?.let { event.put("return", it.toString()) }
            exception?.let { event.put("exception", LabRemotingJournalFormat.truncateExceptionText(it)) }
        }
    }

    fun recordAvCall(method: String, detail: JSONObject) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent("AV_CALL") { event ->
            event.put("method", method)
            event.put("detail", detail)
        }
        session?.appendAudioEvent(
            JSONObject()
                .put("ts", ResearchCaptureSession.isoUtcNow())
                .put("method", method)
                .put("detail", detail),
        )
    }

    fun recordCds(propertyId: String?, detail: JSONObject) {
        if (!isRecording()) {
            return
        }
        val event = JSONObject()
            .put("ts", ResearchCaptureSession.isoUtcNow())
            .put("propertyId", propertyId ?: "")
            .put("detail", detail)
        session?.appendCdsEvent(event)
        session?.appendCaptureEvent("CDS_EVENT") { out ->
            out.put("propertyId", propertyId ?: "")
            out.put("detail", detail)
        }
    }

    fun recordResource(
        ident: String,
        resourceType: String,
        bytes: ByteArray,
        handle: Int? = null,
        md5Prefix: String = LabRemotingJournalFormat.md5Prefix8(bytes),
    ) {
        if (!isRecording()) {
            return
        }
        val sha = ResearchCaptureValueCodec.sha256Hex(bytes)
        val artifactPath = session?.artifacts?.writeBytes(
            "resource-$ident-$resourceType.bin",
            bytes,
        )
        if (resourceType == "DESCRIPTION") {
            session?.artifacts?.writeDescriptionXml(ident, bytes)
            runCatching {
                val app = RHMIApplicationConcrete()
                app.loadFromXML(bytes)
                ResearchCaptureDescriptionExport.exportParsed(
                    app,
                    ident,
                    bytes,
                    session!!.bundleRoot.resolve("descriptions"),
                )
                LabRhmiActionRegistry.replaceFromApp(ident, app)
            }
        }
        session?.appendCaptureEvent("RESOURCE") { event ->
            event.put("ident", ident)
            event.put("resourceType", resourceType)
            event.put("byteLength", bytes.size)
            event.put("sha256", sha)
            event.put("md5Prefix", md5Prefix)
            handle?.let { event.put("handle", it) }
            artifactPath?.let { event.put("artifactPath", it) }
        }
    }

    fun recordMirrorFrame(
        width: Int,
        height: Int,
        bytes: ByteArray,
        modelId: Int? = null,
        frameId: Int,
    ) {
        if (!isRecording()) {
            return
        }
        val active = session ?: return
        if (!active.mirrorSampler.shouldStoreFrame()) {
            active.appendCaptureEvent("MIRROR_FRAME") { event ->
                event.put("stored", false)
                event.put("frameId", frameId)
                event.put("width", width)
                event.put("height", height)
                event.put("byteLength", bytes.size)
            }
            return
        }
        val path = active.artifacts.writeMirrorFrame(bytes)
        val detail = JSONObject()
            .put("stored", true)
            .put("frameId", frameId)
            .put("width", width)
            .put("height", height)
            .put("byteLength", bytes.size)
            .put("sha256", ResearchCaptureValueCodec.sha256Hex(bytes))
            .put("format", "jpeg")
        modelId?.let { detail.put("modelId", it) }
        path?.let { detail.put("artifactPath", it) }
        session?.appendCaptureEvent("MIRROR_FRAME") { event ->
            event.put("detail", detail)
        }
    }

    fun recordMirrorPhase(phase: String, detail: JSONObject = JSONObject()) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent("MIRROR_FRAME") { event ->
            event.put("phase", phase)
            event.put("detail", detail)
        }
    }

    /**
     * Transport-oriented binary event (model-agnostic). Complements semantic RHMI_DATA rows.
     */
    fun recordBinaryPayload(
        source: String,
        layer: String,
        valueKind: String,
        bytes: ByteArray,
        handle: Int? = null,
        modelId: Int? = null,
        artifactPath: String? = null,
        mime: String? = null,
        width: Int? = null,
        height: Int? = null,
        frameId: Int? = null,
        correlationId: String? = ResearchCaptureCorrelation.get(),
    ) {
        if (!isRecording() || bytes.isEmpty()) {
            return
        }
        val kind = ResearchCaptureBinaryClassifier.classifyValueKind(valueKind, bytes)
        session?.appendCaptureEvent("BINARY_PAYLOAD") { event ->
            event.put("source", source)
            event.put("layer", layer)
            event.put("valueKind", valueKind)
            event.put("payloadKind", kind.id)
            event.put("byteLength", bytes.size)
            event.put("sha256", ResearchCaptureValueCodec.sha256Hex(bytes))
            handle?.let { event.put("handle", it) }
            modelId?.let { event.put("modelId", it) }
            artifactPath?.let { event.put("artifactPath", it) }
            mime?.let { event.put("mime", it) }
            width?.let { event.put("width", it) }
            height?.let { event.put("height", it) }
            frameId?.let { event.put("frameId", it) }
            correlationId?.let { event.put("correlationId", it) }
        }
    }

    fun recordError(source: String, message: String, detail: JSONObject = JSONObject()) {
        if (!isRecording()) {
            return
        }
        session?.appendCaptureEvent("ERROR") { event ->
            event.put("source", source)
            event.put("message", message)
            event.put("detail", detail)
        }
    }

    fun ingestRemotingEvent(legacy: JSONObject) {
        if (!isRecording()) {
            return
        }
        val type = legacy.optString("type", "LEGACY")
        session?.appendCaptureEvent(type.uppercase()) { out ->
            legacy.keys().forEach { key -> out.put(key, legacy.get(key)) }
        }
    }

    fun exportDescriptionFromApp(ident: String, app: RHMIApplication, xml: ByteArray?) {
        if (!isRecording()) {
            return
        }
        val dir = session!!.bundleRoot.resolve("descriptions")
        ResearchCaptureDescriptionExport.exportParsed(app, ident, xml, dir)
    }

    fun readGitCommit(): String = BuildConfig.LAB_GIT_COMMIT

    private fun sha256Directory(root: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        root.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(root).path }.forEach { file ->
            digest.update(file.relativeTo(root).path.toByteArray())
            digest.update(file.readBytes())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}