package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingClient
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

object LabRemotingProxy {
    private val loggedCallbacks = setOf(
        "rhmi_onActionEvent",
        "rhmi_onHmiEvent",
        "rhmi_onCapabilitiesChanged",
        "av_connectionGranted",
        "av_connectionDeactivated",
        "av_connectionDenied",
        "av_requestPlayerState",
        "av_multimediaButtonEvent",
        "av_requestContext",
        "am_onAppEvent",
    )

    fun wrapClient(delegate: BMWRemotingClient): BMWRemotingClient {
        val loader = delegate.javaClass.classLoader ?: BMWRemotingClient::class.java.classLoader
        return Proxy.newProxyInstance(
            loader,
            arrayOf(BMWRemotingClient::class.java),
            ClientHandler(delegate),
        ) as BMWRemotingClient
    }

    private class ClientHandler(
        private val delegate: BMWRemotingClient,
    ) : InvocationHandler {
        override fun invoke(proxy: Any?, method: Method, args: Array<out Any?>?): Any? {
            val name = method.name
            when (name) {
                "rhmi_onActionEvent" -> logActionEvent(args)
                "rhmi_onHmiEvent" -> logHmiEvent(args)
                "cds_onPropertyChangedEvent" -> maybeLogCds(args)
                else -> if (name in loggedCallbacks) {
                    LabRemotingLog.logInbound(
                        "hu_callback",
                        name,
                        LabRemotingLog.detailFromArgs(name, args),
                    )
                }
            }
            return method.invoke(delegate, *(args ?: emptyArray()))
        }

        private fun logActionEvent(args: Array<out Any?>?) {
            val handle = args?.getOrNull(0) as? Int
            val ident = args?.getOrNull(1) as? String
            val actionId = args?.getOrNull(2) as? Int
            @Suppress("UNCHECKED_CAST")
            val mapArgs = args?.getOrNull(3) as? MutableMap<*, *>
            var componentId: Int? = null
            var eventId: Int? = null
            mapArgs?.forEach { (key, value) ->
                when (key) {
                    "componentId", "component" -> if (value is Number) componentId = value.toInt()
                    "eventId", "event" -> if (value is Number) eventId = value.toInt()
                }
            }
            LabRemotingLog.logRhmiOnActionEvent(handle, ident, actionId, componentId, eventId, mapArgs)
        }

        private fun logHmiEvent(args: Array<out Any?>?) {
            val handle = args?.getOrNull(0) as? Int
            val ident = args?.getOrNull(1) as? String
            val componentId = args?.getOrNull(2) as? Int
            val propertyId = args?.getOrNull(3) as? Int
            @Suppress("UNCHECKED_CAST")
            val mapArgs = args?.getOrNull(4) as? MutableMap<*, *>
            LabRemotingLog.logRhmiOnHmiEvent(handle, ident, componentId, propertyId, mapArgs)
        }

        private fun maybeLogCds(args: Array<out Any?>?) {
            val propertyId = args?.getOrNull(2)?.toString()
            if (!LabRemotingCdsFilter.shouldLogProperty(propertyId)) {
                return
            }
            LabRemotingLog.logInbound(
                "hu_callback",
                "cds_onPropertyChangedEvent",
                LabRemotingLog.detailFromArgs("cds_onPropertyChangedEvent", args),
            )
        }
    }
}