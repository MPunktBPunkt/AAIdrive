package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingServer
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Logs Phone→HU Etch RPC that is not covered by manual [LabRemotingLog.logOutbound] calls
 * (e.g. library [io.bimmergestalt.idriveconnectkit] helpers).
 */
object LabRemotingServerProxy {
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
        "av_create",
        "av_requestConnection",
        "av_playerStateChanged",
    )

    fun wrapServer(delegate: BMWRemotingServer): BMWRemotingServer {
        val loader = delegate.javaClass.classLoader ?: BMWRemotingServer::class.java.classLoader
        return Proxy.newProxyInstance(
            loader,
            arrayOf(BMWRemotingServer::class.java),
            ServerHandler(delegate),
        ) as BMWRemotingServer
    }

    private class ServerHandler(
        private val delegate: BMWRemotingServer,
    ) : InvocationHandler {
        override fun invoke(proxy: Any?, method: Method, args: Array<out Any?>?): Any? {
            val name = method.name
            if (name !in noisyOutbound && name !in manualOutbound && shouldLogRpc(name)) {
                val source = rpcSource(name)
                LabRemotingLog.logOutbound(
                    source,
                    name,
                    LabRemotingLog.detailFromArgs(name, args),
                )
            }
            return method.invoke(delegate, *(args ?: emptyArray()))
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