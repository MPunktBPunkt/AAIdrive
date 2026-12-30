package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingClient
import de.bmw.idrive.BMWRemotingServer

/** Registered from labdbg [me.hufman.androidautoidrive.lab.LabFeaturesBootstrap]. */
object LabConnectionHooks {
    var wrapClient: ((BMWRemotingClient) -> BMWRemotingClient)? = null
    var wrapServer: ((BMWRemotingServer) -> BMWRemotingServer)? = null
    /** Inverts [wrapServer] so RHMI can use [RemoteBMWRemotingServer] async Etch again. */
    var unwrapServer: ((BMWRemotingServer) -> BMWRemotingServer)? = null
}