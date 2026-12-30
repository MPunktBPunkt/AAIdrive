package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingClient
import org.json.JSONObject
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
                    logInbound(name, args)
                }
            }
            if (ResearchCapture.isRecording() && isInboundWire(name) && name !in setOf(
                    "rhmi_onActionEvent",
                    "rhmi_onHmiEvent",
                    "cds_onPropertyChangedEvent",
                )
            ) {
                captureInbound(name, args)
            }
            return method.invoke(delegate, *(args ?: emptyArray()))
        }

        private fun isInboundWire(name: String): Boolean {
            return name.startsWith("rhmi_") ||
                name.startsWith("am_") ||
                name.startsWith("av_") ||
                name.startsWith("cds_")
        }

        private fun captureInbound(name: String, args: Array<out Any?>?) {
            val detail = ResearchCaptureValueCodec.encodeArgs(name, args)
            when {
                name.startsWith("am_") -> ResearchCapture.recordAmCall(name, detail)
                name.startsWith("av_") -> ResearchCapture.recordAvCall(name, detail)
                else -> ResearchCapture.recordRhmiCall(
                    "inbound",
                    "HU_CALLBACK",
                    name,
                    "hu_callback",
                    detail,
                    ResearchCapture.currentSession()?.newCorrelation("HU"),
                )
            }
        }

        private fun logInbound(name: String, args: Array<out Any?>?) {
            if (ResearchCapture.isRecording()) {
                captureInbound(name, args)
            }
            LabRemotingLog.logInbound(
                "hu_callback",
                name,
                LabRemotingLog.detailFromArgs(name, args),
            )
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
            ResearchCaptureAckTracker.onActionReceived(handle, actionId)
            if (ResearchCapture.isRecording()) {
                val detail = JSONObject()
                    .put("handle", handle ?: -1)
                    .put("ident", ident ?: "")
                    .put("actionId", actionId ?: -1)
                    .put("actionKey", LabRhmiActionRegistry.lookup(actionId))
                    .put("args", ResearchCaptureValueCodec.encodeArgs("rhmi_onActionEvent", arrayOf(mapArgs)))
                ResearchCapture.recordRhmiCall(
                    "inbound",
                    "HU_CALLBACK",
                    "rhmi_onActionEvent",
                    "hu_callback",
                    detail,
                    ResearchCapture.currentSession()?.newCorrelation("HU"),
                )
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
            if (ResearchCapture.isRecording()) {
                val detail = JSONObject()
                    .put("handle", handle ?: -1)
                    .put("ident", ident ?: "")
                    .put("componentId", componentId ?: -1)
                    .put("propertyId", propertyId ?: -1)
                    .put("args", ResearchCaptureValueCodec.encodeArgs("rhmi_onHmiEvent", arrayOf(mapArgs)))
                ResearchCapture.recordRhmiCall(
                    "inbound",
                    "HU_CALLBACK",
                    "rhmi_onHmiEvent",
                    "hu_callback",
                    detail,
                    null,
                )
            }
            LabRemotingLog.logRhmiOnHmiEvent(handle, ident, componentId, propertyId, mapArgs)
        }

        private fun maybeLogCds(args: Array<out Any?>?) {
            val propertyId = args?.getOrNull(2)?.toString()
            if (!LabRemotingCdsFilter.shouldLogProperty(propertyId)) {
                return
            }
            val detail = if (ResearchCapture.isRecording()) {
                ResearchCaptureValueCodec.encodeArgs("cds_onPropertyChangedEvent", args)
            } else {
                LabRemotingLog.detailFromArgs("cds_onPropertyChangedEvent", args)
            }
            ResearchCapture.recordCds(propertyId, detail)
            if (!ResearchCapture.isRecording()) {
                LabRemotingLog.logInbound(
                    "hu_callback",
                    "cds_onPropertyChangedEvent",
                    detail,
                )
            }
        }
    }
}