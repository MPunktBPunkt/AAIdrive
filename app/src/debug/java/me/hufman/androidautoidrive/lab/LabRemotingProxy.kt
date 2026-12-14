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
        "cds_onPropertyChangedEvent",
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
            if (name in loggedCallbacks) {
                LabRemotingLog.logInbound(
                    "hu_callback",
                    name,
                    LabRemotingLog.detailFromArgs(name, args),
                )
            }
            return method.invoke(delegate, *(args ?: emptyArray()))
        }
    }
}