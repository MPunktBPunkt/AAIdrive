package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingServer
import de.bmw.idrive.RemoteBMWRemotingServer
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationIdempotent
import me.hufman.androidautoidrive.BuildConfig
import me.hufman.androidautoidrive.carapp.RHMIApplicationEtchBackground

/**
 * Labdbg RHMI stack selection. The journal [LabRemotingServerProxy] wraps [BMWRemotingServer] in a
 * JDK proxy, which breaks `server is RemoteBMWRemotingServer` and forced sync [RHMIApplicationEtch]
 * without reliable [rhmi_setData] traces.
 */
object LabRhmiEtch {
    fun unwrapServer(server: BMWRemotingServer): BMWRemotingServer {
        return LabConnectionHooks.unwrapServer?.invoke(server) ?: server
    }

    fun createApplication(server: BMWRemotingServer, handle: Int): RHMIApplication {
        val etch = unwrapServer(server)
        val core: RHMIApplication =
            if (BuildConfig.ASYNC_RHMI_APPLICATION && etch is RemoteBMWRemotingServer) {
                RHMIApplicationEtchBackground(etch, handle)
            } else {
                val sync = io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationEtch(server, handle)
                if (BuildConfig.SAS_WIRE_DEBUG) {
                    LabRhmiApplicationTrace(sync)
                } else {
                    sync
                }
            }
        return RHMIApplicationIdempotent(core)
    }
}