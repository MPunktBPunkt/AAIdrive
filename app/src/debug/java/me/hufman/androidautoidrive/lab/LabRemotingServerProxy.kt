package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemoting
import de.bmw.idrive.BMWRemotingServer
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Logs Phone→HU Etch RPC that is not covered by manual [LabRemotingLog.logOutbound] calls
 * (e.g. library [io.bimmergestalt.idriveconnectkit] helpers).
 */
object LabRemotingServerProxy {
    private val proxyDelegates = java.util.WeakHashMap<BMWRemotingServer, BMWRemotingServer>()

    fun unwrap(server: BMWRemotingServer): BMWRemotingServer {
        return proxyDelegates[server] ?: server
    }

    private val noisyOutbound = setOf(
        "rhmi_setData",
        "rhmi_setProperty",
        "rhmi_getData",
        "cds_onPropertyChangedEvent",
    )

    /** Already logged with richer detail elsewhere — avoid duplicate journal lines. */
    private val manualOutbound = setOf(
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
            return when (method.name) {
                "rhmi_setData" -> invokeRhmiSetData(method, args)
                "rhmi_checkResource" -> invokeRhmiCheckResource(method, args)
                "rhmi_setResource" -> invokeRhmiSetResource(method, args)
                else -> {
                    maybeLogGeneric(method.name, args)
                    method.invoke(delegate, *(args ?: emptyArray()))
                }
            }
        }

        private fun invokeRhmiSetData(method: Method, args: Array<out Any?>?): Any? {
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

        private fun invokeRhmiCheckResource(method: Method, args: Array<out Any?>?): Any? {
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

        private fun invokeRhmiSetResource(method: Method, args: Array<out Any?>?): Any? {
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

        private fun maybeLogGeneric(name: String, args: Array<out Any?>?) {
            if (name in noisyOutbound || name in manualOutbound || !shouldLogRpc(name)) {
                return
            }
            val source = rpcSource(name)
            LabRemotingLog.logOutbound(
                source,
                name,
                LabRemotingLog.detailFromArgs(name, args),
            )
        }

        private fun shouldLogRpc(name: String): Boolean {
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