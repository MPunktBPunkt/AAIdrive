package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemoting
import de.bmw.idrive.BMWRemotingServer
import org.json.JSONObject
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Central Phone→HU Etch capture. When [ResearchCapture] is RUNNING, all wire RPC is recorded;
 * otherwise legacy minimal logging only for non-suppressed methods.
 */
object LabRemotingServerProxy {
    private val proxyDelegates = java.util.WeakHashMap<BMWRemotingServer, BMWRemotingServer>()

    fun unwrap(server: BMWRemotingServer): BMWRemotingServer {
        return proxyDelegates[server] ?: server
    }

    private val legacySuppressedWhenIdle = setOf(
        "rhmi_setData",
        "rhmi_setProperty",
        "rhmi_getData",
        "cds_onPropertyChangedEvent",
        "am_create",
        "am_addAppEventHandler",
        "am_registerApp",
        "rhmi_create",
        "rhmi_initialize",
        "rhmi_ackActionEvent",
        "rhmi_setResourceCached",
        "rhmi_checkResource",
        "rhmi_setResource",
        "rhmi_triggerEvent",
        "av_create",
        "av_requestConnection",
        "av_playerStateChanged",
    )

    fun wrapServer(delegate: BMWRemotingServer): BMWRemotingServer {
        val loader = delegate.javaClass.classLoader ?: BMWRemotingServer::class.java.classLoader
        val proxy = Proxy.newProxyInstance(
            loader,
            arrayOf(BMWRemotingServer::class.java),
            ServerHandler(delegate),
        ) as BMWRemotingServer
        proxyDelegates[proxy] = delegate
        return proxy
    }

    private class ServerHandler(
        private val delegate: BMWRemotingServer,
    ) : InvocationHandler {
        override fun invoke(proxy: Any?, method: Method, args: Array<out Any?>?): Any? {
            if (ResearchCapture.isRecording()) {
                return invokeCaptured(method, args)
            }
            return when (method.name) {
                "rhmi_setData" -> invokeRhmiSetDataLegacy(method, args)
                "rhmi_checkResource" -> invokeRhmiCheckResourceLegacy(method, args)
                "rhmi_setResource" -> invokeRhmiSetResourceLegacy(method, args)
                else -> {
                    maybeLogGenericIdle(method.name, args)
                    method.invoke(delegate, *(args ?: emptyArray()))
                }
            }
        }

        private fun invokeCaptured(method: Method, args: Array<out Any?>?): Any? {
            val name = method.name
            val started = System.currentTimeMillis()
            val correlation: String = ResearchCaptureCorrelation.get()
                ?: ResearchCapture.currentSession()?.newCorrelation("ETCH")
                ?: "ETCH-unknown"
            return try {
                val result = method.invoke(delegate, *(args ?: emptyArray()))
                val elapsed = System.currentTimeMillis() - started
                recordCapturedCall(name, args, result, null, elapsed, correlation)
                result
            } catch (error: InvocationTargetException) {
                val elapsed = System.currentTimeMillis() - started
                recordCapturedCall(name, args, null, error.targetException?.message, elapsed, correlation)
                throw error
            }
        }

        private fun recordCapturedCall(
            method: String,
            args: Array<out Any?>?,
            result: Any?,
            exception: String?,
            elapsedMs: Long,
            correlationId: String,
        ) {
            val layer = "PROXY_SYNC"
            val detail = buildDetail(method, args, result)
            when {
                method.startsWith("am_") -> {
                    ResearchCapture.recordAmCall(method, detail, result, exception)
                }
                method.startsWith("av_") -> {
                    ResearchCapture.recordAvCall(method, detail)
                    if (exception != null) {
                        detail.put("exception", exception)
                    }
                }
                method == "rhmi_ackActionEvent" -> {
                    val handle = args?.getOrNull(0) as? Int
                    val actionId = args?.getOrNull(1) as? Int
                    val confirmId = args?.getOrNull(2) as? Int
                    val success = args?.getOrNull(3) as? Boolean
                    ResearchCaptureAckTracker.onAckSent(handle, actionId, success, confirmId)
                    ResearchCapture.recordRhmiCall(
                        "outbound",
                        layer,
                        method,
                        "rhmi_sync",
                        detail,
                        correlationId,
                        result = if (exception == null) "ok" else "exception",
                        exception = exception,
                        elapsedMs = elapsedMs,
                    )
                    LabRemotingLog.logRhmiAck("capture", handle, actionId, success ?: false)
                }
                method.startsWith("rhmi_") || method.startsWith("sas_") -> {
                    maybeStoreResourceFromCall(method, args)
                    ResearchCapture.recordRhmiCall(
                        "outbound",
                        layer,
                        method,
                        "rhmi_sync",
                        detail,
                        correlationId,
                        result = if (exception == null) "ok" else "exception",
                        exception = exception,
                        elapsedMs = elapsedMs,
                    )
                    mirrorLegacyRhmi(method, args, exception)
                }
                else -> {
                    ResearchCapture.recordRhmiCall(
                        "outbound",
                        layer,
                        method,
                        "etch",
                        detail,
                        correlationId,
                        exception = exception,
                        elapsedMs = elapsedMs,
                    )
                }
            }
        }

        private fun buildDetail(method: String, args: Array<out Any?>?, result: Any?): JSONObject {
            val detail = ResearchCaptureValueCodec.encodeArgs(method, args)
            if (method == "rhmi_setData" && args != null && args.size >= 3) {
                val handle = args[0] as? Int
                val modelId = (args[1] as? Number)?.toInt()
                val value = args[2]
                detail.put("handle", handle ?: -1)
                detail.put("modelId", modelId ?: -1)
                val prefix = "setData-m${modelId ?: 0}"
                val writer = ResearchCapture.currentSession()?.artifacts
                detail.put(
                    "value",
                    ResearchCaptureValueCodec.encodeValue(value, writer, prefix),
                )
            }
            if (method == "rhmi_setProperty" && args != null && args.size >= 4) {
                detail.put("handle", args[0] as? Int ?: -1)
                detail.put("componentId", args[1] as? Int ?: -1)
                detail.put("propertyId", args[2] as? Int ?: -1)
                @Suppress("UNCHECKED_CAST")
                val values = args[3] as? Map<*, *>
                detail.put("value", ResearchCaptureValueCodec.encodeValue(values?.get(0), null, "prop"))
            }
            if (method == "rhmi_triggerEvent" && args != null && args.size >= 3) {
                detail.put("handle", args[0] as? Int ?: -1)
                detail.put("eventId", args[1] as? Int ?: -1)
                @Suppress("UNCHECKED_CAST")
                val map = args[2] as? Map<*, *>
                detail.put("args", ResearchCaptureValueCodec.encodeArgs("trigger", arrayOf(map)))
            }
            if (method == "rhmi_create" && result is Int) {
                detail.put("returnedHandle", result)
            }
            result?.let { detail.put("returnValue", it.toString()) }
            return detail
        }

        private fun maybeStoreResourceFromCall(method: String, args: Array<out Any?>?) {
            if (method != "rhmi_setResource" || args == null || args.size < 3) {
                return
            }
            val handle = args[0] as? Int
            val data = args[1] as? ByteArray ?: return
            val type = args[2] as? BMWRemoting.RHMIResourceType ?: return
            val resourceType = LabRemotingJournalFormat.resourceTypeName(type)
            ResearchCapture.recordResource(
                ident = "handle-$handle",
                resourceType = resourceType,
                bytes = data,
                handle = handle,
            )
        }

        private fun mirrorLegacyRhmi(method: String, args: Array<out Any?>?, exception: String?) {
            if (method == "rhmi_setData" && args != null && args.size >= 3) {
                val handle = args[0] as? Int
                val modelId = (args[1] as? Number)?.toInt() ?: return
                LabRemotingLog.logRhmiSetData(
                    "rhmi_sync",
                    handle,
                    modelId,
                    args[2],
                    outcome = if (exception != null) "exception" else null,
                )
            }
        }

        private fun invokeRhmiSetDataLegacy(method: Method, args: Array<out Any?>?): Any? {
            if (args == null || args.size < 3) {
                return method.invoke(delegate, *(args ?: emptyArray()))
            }
            val handle = args[0] as? Int
            val modelId = when (val raw = args[1]) {
                is Int -> raw
                is Number -> raw.toInt()
                else -> return method.invoke(delegate, *(args ?: emptyArray()))
            }
            val value = args[2]
            return try {
                val result = method.invoke(delegate, *(args ?: emptyArray()))
                LabRemotingLog.logRhmiSetData("rhmi_sync", handle, modelId, value)
                result
            } catch (error: InvocationTargetException) {
                LabRemotingLog.logRhmiSetData("rhmi_sync", handle, modelId, value, outcome = "exception")
                throw error
            }
        }

        private fun invokeRhmiCheckResourceLegacy(method: Method, args: Array<out Any?>?): Any? {
            val hash = args?.getOrNull(0) as? ByteArray
            val handle = args?.getOrNull(1) as? Int
            val size = args?.getOrNull(2) as? Int
            val name = args?.getOrNull(3) as? String
            val type = args?.getOrNull(4) as? BMWRemoting.RHMIResourceType
            val resourceType = LabRemotingJournalFormat.resourceTypeName(type)
            val byteLength = size ?: (hash?.size ?: 0)
            val md5Prefix = LabRemotingJournalFormat.md5Prefix8(hash)
            val source = "rhmi_sync"
            LabRemotingLog.logRhmiCheckResourceRequest(source, handle, resourceType, byteLength, md5Prefix, name)
            val started = System.currentTimeMillis()
            return try {
                val result = method.invoke(delegate, *(args ?: emptyArray()))
                val bool = result as? Boolean
                val elapsed = System.currentTimeMillis() - started
                val resultLabel = when (bool) {
                    true -> "true"
                    false -> "false"
                    null -> "missing"
                }
                LabRemotingLog.logRhmiCheckResourceResult(source, handle, resourceType, resultLabel, elapsed)
                handle?.let {
                    LabRhmiResourceTrace.recordCheck(it, resourceType, byteLength, md5Prefix, resultLabel)
                }
                result
            } catch (error: InvocationTargetException) {
                val elapsed = System.currentTimeMillis() - started
                val exText = error.targetException?.message
                LabRemotingLog.logRhmiCheckResourceResult(source, handle, resourceType, "missing", elapsed, exText)
                handle?.let {
                    LabRhmiResourceTrace.recordCheck(it, resourceType, byteLength, md5Prefix, "missing")
                }
                throw error
            }
        }

        private fun invokeRhmiSetResourceLegacy(method: Method, args: Array<out Any?>?): Any? {
            val handle = args?.getOrNull(0) as? Int
            val data = args?.getOrNull(1) as? ByteArray
            val type = args?.getOrNull(2) as? BMWRemoting.RHMIResourceType
            val resourceType = LabRemotingJournalFormat.resourceTypeName(type)
            val byteLength = data?.size ?: 0
            val md5Prefix = LabRemotingJournalFormat.md5Prefix8(data)
            val source = "rhmi_sync"
            val followUp = LabRhmiResourceTrace.followUpSetResource(handle, resourceType)
            LabRemotingLog.logRhmiSetResource(source, handle, resourceType, byteLength, md5Prefix, followUp)
            val started = System.currentTimeMillis()
            return try {
                val result = method.invoke(delegate, *(args ?: emptyArray()))
                LabRemotingLog.logRhmiSetResourceOutcome(
                    source,
                    handle,
                    resourceType,
                    "ok",
                    System.currentTimeMillis() - started,
                )
                result
            } catch (error: InvocationTargetException) {
                val exText = error.targetException?.message
                LabRemotingLog.logRhmiSetResourceOutcome(
                    source,
                    handle,
                    resourceType,
                    "HU_EXCEPTION",
                    System.currentTimeMillis() - started,
                    exText,
                )
                throw error
            }
        }

        private fun maybeLogGenericIdle(name: String, args: Array<out Any?>?) {
            if (name in legacySuppressedWhenIdle || !isWireMethod(name)) {
                return
            }
            val source = rpcSource(name)
            LabRemotingLog.logOutbound(
                source,
                name,
                LabRemotingLog.detailFromArgs(name, args),
            )
        }

        private fun isWireMethod(name: String): Boolean {
            return name.startsWith("am_") ||
                name.startsWith("rhmi_") ||
                name.startsWith("av_") ||
                name.startsWith("sas_") ||
                name.startsWith("cds_") ||
                name == "_result_rhmi_checkResource" ||
                name == "_result_rhmi_setResource"
        }

        private fun rpcSource(name: String): String = when {
            name.startsWith("am_") -> "am"
            name.startsWith("av_") -> "av"
            name.startsWith("sas_") -> "sas"
            name.startsWith("cds_") -> "cds"
            else -> "rhmi"
        }
    }
}