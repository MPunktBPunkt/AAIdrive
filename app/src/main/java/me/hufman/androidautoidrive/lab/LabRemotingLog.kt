package me.hufman.androidautoidrive.lab

import android.util.Log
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

    fun logRhmiSetData(app: String, modelId: Int, valueSummary: String) {
        if (!enabled()) {
            return
        }
        logOutbound(
            app,
            "rhmi_setData",
            JSONObject().put("modelId", modelId).put("value", valueSummary),
        )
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
        logOutbound(
            app,
            "rhmi_ackActionEvent",
            JSONObject()
                .put("handle", handle ?: -1)
                .put("actionId", actionId ?: -1)
                .put("success", success),
        )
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
        Log.i(TAG, event.toString())
        journal?.appendRemoting(event)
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