package me.hufman.androidautoidrive.lab

import android.util.Log
import de.bmw.idrive.BMWRemoting
import me.hufman.androidautoidrive.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest

/**
 * Lab remoting / RHMI / AV / screen-mirror diagnostics (logcat + optional journal on disk).
 */
object LabRemotingLog {
    const val TAG = "AaidriveLabRemoting"

    @Volatile
    var journal: Journal? = null

    interface Journal {
        fun appendRemoting(event: JSONObject)
        fun appendScreenMirror(event: JSONObject)
        fun storeCapabilities(source: String, capabilities: Map<*, *>)
        fun storeRhmiResource(app: String, resourceType: String, bytes: ByteArray)
    }

    fun logConnectionOpen(host: String, port: Int) {
        if (!enabled()) {
            return
        }
        val event = baseEvent("connection_open", "etch")
            .put("host", host)
            .put("port", port)
        emitRemoting(event)
    }

    fun logOutbound(app: String, method: String, detail: JSONObject = JSONObject()) {
        if (!enabled()) {
            return
        }
        val event = baseEvent("rpc_out", app)
            .put("method", method)
            .put("detail", detail)
        emitRemoting(event)
    }

    fun logInbound(app: String, method: String, detail: JSONObject = JSONObject()) {
        if (!enabled()) {
            return
        }
        val event = baseEvent("rpc_in", app)
            .put("method", method)
            .put("detail", detail)
        emitRemoting(event)
    }

    fun logCapabilities(source: String, capabilities: Map<*, *>) {
        if (!enabled()) {
            return
        }
        val keys = capabilities.keys.mapNotNull { it?.toString() }.sorted()
        val event = baseEvent("rhmi_capabilities", source)
            .put("entryCount", keys.size)
            .put(
                "highlights",
                JSONObject().apply {
                    put("vehicle.type", capabilities["vehicle.type"]?.toString() ?: "")
                    put("hmi.type", capabilities["hmi.type"]?.toString() ?: "")
                    put("hmi.display-width", capabilities["hmi.display-width"]?.toString() ?: "")
                    put("hmi.display-height", capabilities["hmi.display-height"]?.toString() ?: "")
                },
            )
        Log.i(TAG, "capabilities source=$source entries=${keys.size} hmi.type=${capabilities["hmi.type"]}")
        emitRemoting(event)
        journal?.storeCapabilities(source, capabilities)
    }

    fun logRhmiResource(app: String, resourceType: String, data: ByteArray?) {
        if (!enabled()) {
            return
        }
        val bytes = data ?: ByteArray(0)
        val detail = JSONObject()
            .put("resourceType", resourceType)
            .put("bytes", bytes.size)
            .put("sha256", sha256Prefix(bytes))
        logOutbound(app, "rhmi_setResourceCached", detail)
        if (bytes.isNotEmpty()) {
            journal?.storeRhmiResource(app, resourceType, bytes)
        }
    }

    fun logRhmiResource(app: String, resourceType: String, stream: InputStream?) {
        if (!enabled() || stream == null) {
            return
        }
        val bytes = stream.readBytes()
        logRhmiResource(app, resourceType, bytes)
    }

    fun logRhmiSetData(source: String, handle: Int?, modelId: Int, value: Any?, outcome: String? = null) {
        if (!enabled()) {
            return
        }
        val detail = LabRemotingJournalFormat.buildRhmiSetDataDetail(handle, modelId, value, outcome)
        logOutbound(source, "rhmi_setData", detail)
    }

    fun logRhmiSetProperty(source: String, componentId: Int, propertyId: Int, value: Any?) {
        if (!enabled()) {
            return
        }
        val valueSummary = LabRemotingJournalFormat.classifyRhmiValue(value)
        val detail = JSONObject()
            .put("componentId", componentId)
            .put("propertyId", propertyId)
        LabRemotingJournalFormat.putValueSummary(detail, valueSummary)
        logOutbound(source, "rhmi_setProperty", detail)
    }

    fun logRhmiTriggerEvent(source: String, handle: Int?, eventId: Int, args: Map<*, *>) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("eventId", eventId)
            .put("argKeys", args.keys.take(32).joinToString(","))
        logOutbound(source, "rhmi_triggerEvent", detail)
    }

    fun logRhmiOnHmiEvent(
        handle: Int?,
        ident: String?,
        componentId: Int?,
        propertyId: Int?,
        args: Map<*, *>?,
    ) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("ident", ident ?: "")
            .put("componentId", componentId ?: -1)
            .put("propertyId", propertyId ?: -1)
        if (args != null) {
            detail.put("argKeys", args.keys.take(24).joinToString(","))
        }
        logInbound("hu_callback", "rhmi_onHmiEvent", detail)
    }

    fun logRhmiCheckResourceRequest(
        source: String,
        handle: Int?,
        resourceType: String,
        byteLength: Int,
        md5Prefix: String,
        name: String?,
    ) {
        if (!enabled()) {
            return
        }
        logOutbound(
            source,
            "rhmi_checkResource",
            JSONObject()
                .put("handle", handle ?: -1)
                .put("resourceType", resourceType)
                .put("byteLength", byteLength)
                .put("md5Prefix", md5Prefix)
                .put("name", name ?: ""),
        )
    }

    fun logRhmiCheckResourceResult(
        source: String,
        handle: Int?,
        resourceType: String,
        result: String,
        elapsedMs: Long,
        exceptionText: String? = null,
    ) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("resourceType", resourceType)
            .put("result", result)
            .put("elapsedMs", elapsedMs)
        if (!exceptionText.isNullOrBlank()) {
            detail.put("exceptionText", LabRemotingJournalFormat.truncateExceptionText(exceptionText))
        }
        logInbound(source, "rhmi_checkResource", detail)
    }

    fun logRhmiSetResource(
        source: String,
        handle: Int?,
        resourceType: String,
        byteLength: Int,
        md5Prefix: String,
        extra: JSONObject = JSONObject(),
    ) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("resourceType", resourceType)
            .put("byteLength", byteLength)
            .put("md5Prefix", md5Prefix)
        extra.keys().forEach { key -> detail.put(key, extra.get(key)) }
        logOutbound(source, "rhmi_setResource", detail)
    }

    fun logRhmiSetResourceOutcome(
        source: String,
        handle: Int?,
        resourceType: String,
        outcome: String,
        elapsedMs: Long,
        exceptionText: String? = null,
    ) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("resourceType", resourceType)
            .put("outcome", outcome)
            .put("elapsedMs", elapsedMs)
        if (!exceptionText.isNullOrBlank()) {
            detail.put("exceptionText", LabRemotingJournalFormat.truncateExceptionText(exceptionText))
        }
        logInbound(source, "rhmi_setResource", detail)
    }

    fun logRhmiOnActionEvent(
        handle: Int?,
        ident: String?,
        actionId: Int?,
        componentId: Int?,
        eventId: Int?,
        args: Map<*, *>?,
    ) {
        if (!enabled()) {
            return
        }
        LabRhmiActionRegistry.markActionEvent(handle, actionId)
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("ident", ident ?: "")
            .put("actionId", actionId ?: -1)
            .put("actionKey", LabRhmiActionRegistry.lookup(actionId))
        componentId?.let { detail.put("componentId", it) }
        eventId?.let { detail.put("eventId", it) }
        if (args != null) {
            detail.put("argKeys", args.keys.take(24).joinToString(","))
        }
        logInbound("hu_callback", "rhmi_onActionEvent", detail)
    }

    fun logScreenMirror(phase: String, detail: JSONObject = JSONObject()) {
        if (!enabled()) {
            return
        }
        val event = baseEvent(phase, "screen_mirror").put("detail", detail)
        Log.i(TAG, "screen_mirror phase=$phase $detail")
        journal?.appendScreenMirror(event)
    }

    fun logMusicDiscovery(event: String, detail: JSONObject = JSONObject()) {
        if (!enabled()) {
            return
        }
        val payload = baseEvent("music_discovery", "music")
            .put("event", event)
            .put("detail", detail)
        Log.i(TAG, "music_discovery $event $detail")
        emitRemoting(payload)
    }

    fun logRhmiAck(app: String, handle: Int?, actionId: Int?, success: Boolean) {
        if (!enabled()) {
            return
        }
        val detail = JSONObject()
            .put("handle", handle ?: -1)
            .put("actionId", actionId ?: -1)
            .put("actionKey", LabRhmiActionRegistry.lookup(actionId))
            .put("success", success)
        LabRhmiActionRegistry.elapsedAckMs(handle, actionId)?.let { detail.put("elapsedMs", it) }
        logOutbound(app, "rhmi_ackActionEvent", detail)
    }

    fun logAvOutbound(method: String, detail: JSONObject = JSONObject()) {
        if (!enabled()) {
            return
        }
        logOutbound("av", method, detail)
    }

    fun detailFromArgs(method: String, args: Array<out Any?>?): JSONObject {
        val detail = JSONObject().put("method", method)
        if (args == null) {
            return detail
        }
        val arr = JSONArray()
        args.forEach { arg ->
            arr.put(summarizeArg(arg))
        }
        detail.put("args", arr)
        return detail
    }

    private fun emitRemoting(event: JSONObject) {
        if (!enabled()) {
            return
        }
        Log.i(TAG, event.toString())
        if (ResearchCapture.isRecording()) {
            ResearchCapture.ingestRemotingEvent(event)
        }
        if (!ResearchCapture.isRecording()) {
            journal?.appendRemoting(event)
        }
    }

    private fun baseEvent(type: String, source: String): JSONObject {
        return JSONObject()
            .put("type", type)
            .put("source", source)
            .put("ts", isoUtcNow())
    }

    private fun enabled(): Boolean = BuildConfig.SAS_WIRE_DEBUG

    private fun summarizeArg(arg: Any?): Any {
        return when (arg) {
            null -> JSONObject.NULL
            is ByteArray -> JSONObject()
                .put("kind", "bytes")
                .put("len", arg.size)
                .put("sha256", sha256Prefix(arg))
            is Map<*, *> -> JSONObject()
                .put("kind", "map")
                .put("keys", arg.keys.take(24).joinToString(","))
            is Array<*> -> JSONObject().put("kind", "array").put("len", arg.size)
            is String -> JSONObject().put("kind", "string").put("len", arg.length)
            else -> arg.toString().take(320)
        }
    }

    private fun sha256Prefix(data: ByteArray): String {
        if (data.isEmpty()) {
            return ""
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun isoUtcNow(): String {
        return java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(java.util.Date())
    }
}