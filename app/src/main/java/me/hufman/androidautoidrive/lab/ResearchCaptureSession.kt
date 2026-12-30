package me.hufman.androidautoidrive.lab

import android.content.Context
import me.hufman.androidautoidrive.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong

class ResearchCaptureSession(
    val captureId: String,
    val bundleRoot: File,
    val comment: String,
    val missionId: String?,
    val experimentId: String?,
    val timestampStart: String,
    private val mirrorPolicy: ResearchCaptureMirrorPolicy,
    private val captureMode: ResearchCaptureMode,
) {
    val artifacts: ResearchCaptureArtifactWriter = ResearchCaptureArtifactWriter(bundleRoot)
    val mirrorSampler = ResearchCaptureMirrorSampler(mirrorPolicy)
    private val lock = Any()
    private val sequence = AtomicLong(0)
    private val correlationCounter = AtomicLong(0)

    private val captureFile: File = bundleRoot.resolve("capture.jsonl")
    private val observationsFile: File = bundleRoot.resolve("observations.jsonl")
    private val cdsFile: File = bundleRoot.resolve("cds/events.jsonl")
    private val audioFile: File = bundleRoot.resolve("audio/relevant-events.jsonl")

    init {
        bundleRoot.mkdirs()
        captureFile.parentFile?.mkdirs()
    }

    fun nextSequenceId(): Long = sequence.incrementAndGet()

    fun newCorrelation(prefix: String): String =
        "$prefix-${correlationCounter.incrementAndGet()}"

    fun appendCaptureEvent(type: String, builder: (JSONObject) -> Unit) {
        synchronized(lock) {
            val event = baseEvent(type)
            builder(event)
            captureFile.appendText("$event\n")
        }
    }

    fun appendObservation(text: String) {
        synchronized(lock) {
            val event = baseEvent("HUMAN_OBSERVATION")
            event.put("text", text)
            event.put("classification", "HUMAN_OBSERVED")
            observationsFile.parentFile?.mkdirs()
            observationsFile.appendText("$event\n")
            captureFile.appendText("$event\n")
        }
    }

    fun appendCdsEvent(event: JSONObject) {
        synchronized(lock) {
            cdsFile.parentFile?.mkdirs()
            cdsFile.appendText("$event\n")
        }
    }

    fun appendAudioEvent(event: JSONObject) {
        synchronized(lock) {
            audioFile.parentFile?.mkdirs()
            audioFile.appendText("$event\n")
        }
    }

    private fun baseEvent(type: String): JSONObject {
        val event = JSONObject()
        event.put("type", type)
        event.put("captureId", captureId)
        event.put("sequenceId", nextSequenceId())
        event.put("ts", isoUtcNow())
        event.put("schemaVersion", ResearchCapture.SCHEMA_VERSION)
        return event
    }

    fun buildMetadata(timestampStop: String): JSONObject {
        val json = JSONObject()
        json.put("captureId", captureId)
        json.put("schemaVersion", ResearchCapture.SCHEMA_VERSION)
        json.put("comment", comment)
        json.put("missionId", missionId ?: JSONObject.NULL)
        json.put("experimentId", experimentId ?: JSONObject.NULL)
        json.put("timestampStart", timestampStart)
        json.put("timestampStop", timestampStop)
        json.put("applicationId", BuildConfig.APPLICATION_ID)
        json.put("versionName", BuildConfig.VERSION_NAME)
        json.put("versionCode", BuildConfig.VERSION_CODE)
        json.put("buildVariant", BuildConfig.BUILD_TYPE)
        json.put("flavor", BuildConfig.FLAVOR ?: "")
        json.put("gitCommit", ResearchCapture.readGitCommit())
        json.put("mirrorPolicy", mirrorPolicy.id)
        json.put("captureMode", captureMode.id)
        json.put("eventCount", sequence.get())
        return json
    }

    fun buildSummary(): JSONObject {
        val json = JSONObject()
        json.put("captureId", captureId)
        json.put("captureJsonl", captureFile.name)
        json.put("observationsJsonl", if (observationsFile.isFile) observationsFile.name else JSONObject.NULL)
        json.put("bundleRoot", bundleRoot.name)
        return json
    }

    companion object {
        fun capturesRoot(context: Context): File =
            context.filesDir.resolve("lab/captures")

        fun isoUtcNow(): String {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date())
        }

        fun generateCaptureId(): String {
            val format = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return "CAP-${format.format(Date())}"
        }
    }
}