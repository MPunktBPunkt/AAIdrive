package me.hufman.androidautoidrive.lab

import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationWrapper

/**
 * Logs RHMI writes at the application layer when the async Etch background path is unavailable
 * (e.g. sync [RHMIApplicationEtch] behind a journal server proxy).
 */
class LabRhmiApplicationTrace(
    private val delegate: RHMIApplication,
) : RHMIApplication(), RHMIApplicationWrapper {
    override val models = delegate.models
    override val actions = delegate.actions
    override val events = delegate.events
    override val states = delegate.states
    override val components = delegate.components

    override fun setModel(modelId: Int, value: Any?) {
        LabRemotingLog.logRhmiSetData("rhmi_app", null, modelId, value)
        delegate.setModel(modelId, value)
    }

    override fun getModel(modelId: Int): Any? = delegate.getModel(modelId)

    override fun setProperty(componentId: Int, propertyId: Int, value: Any?) {
        LabRemotingLog.logRhmiSetProperty("rhmi_app", componentId, propertyId, value)
        delegate.setProperty(componentId, propertyId, value)
    }

    override fun getProperty(componentId: Int, propertyId: Int): Any? =
        delegate.getProperty(componentId, propertyId)

    override fun triggerHMIEvent(eventId: Int, args: Map<Any, Any?>) {
        LabRemotingLog.logRhmiTriggerEvent("rhmi_app", null, eventId, args)
        delegate.triggerHMIEvent(eventId, args)
    }

    override fun unwrap(): RHMIApplication {
        return (delegate as? RHMIApplicationWrapper)?.unwrap() ?: delegate
    }
}