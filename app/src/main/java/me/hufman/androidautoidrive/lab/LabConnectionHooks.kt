package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingClient

/** Registered from labdbg [me.hufman.androidautoidrive.lab.LabFeaturesBootstrap]. */
object LabConnectionHooks {
    var wrapClient: ((BMWRemotingClient) -> BMWRemotingClient)? = null
}