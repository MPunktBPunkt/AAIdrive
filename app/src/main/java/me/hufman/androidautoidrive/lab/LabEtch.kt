package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingClient
import de.bmw.idrive.BMWRemotingServer
import io.bimmergestalt.idriveconnectkit.IDriveConnection
import me.hufman.androidautoidrive.BuildConfig

/**
 * Opens an Etch connection; in labdbg wraps the remoting client for HU→phone callbacks.
 */
object LabEtch {
    fun open(host: String, port: Int, client: BMWRemotingClient): BMWRemotingServer {
        val callback = if (BuildConfig.SAS_WIRE_DEBUG) {
            LabConnectionHooks.wrapClient?.invoke(client) ?: client
        } else {
            client
        }
        LabRemotingLog.logConnectionOpen(host, port)
        ResearchCapture.recordConnection(host, port)
        val server = IDriveConnection.getEtchConnection(host, port, callback)
        return LabConnectionHooks.wrapServer?.invoke(server) ?: server
    }

    fun disconnect(server: BMWRemotingServer) {
        IDriveConnection.disconnectEtchConnection(server)
    }
}