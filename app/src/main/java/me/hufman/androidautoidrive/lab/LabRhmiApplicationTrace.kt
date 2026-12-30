package me.hufman.androidautoidrive.lab

import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationWrapper
import org.json.JSONObject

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
        val correlation = ResearchCapture.currentSession()?.newCorrelation("RHMI") ?: "RHMI-sync"
        ResearchCaptureCorrelation.runWith(correlation) {
            if (ResearchCapture.isRecording()) {
                val writer = ResearchCapture.currentSession()?.artifacts
                val detail = JSONObject()
                    .put("modelId", modelId)
                    .put(
                        "value",
                        ResearchCaptureValueCodec.encodeValue(
                            value,
                            writer,
                            "app-m$modelId",
                        ),
                    )
                ResearchCapture.recordRhmiCall(
                    "outbound",
                    "APP",
                    "rhmi_setData",
                    "rhmi_app",
                    detail,
                    correlation,
                )
            }
            LabRemotingLog.logRhmiSetData("rhmi_app", null, modelId, value)
            delegate.setModel(modelId, value)
        }
    }

    override fun getModel(modelId: Int): Any? = delegate.getModel(modelId)

    override fun setProperty(componentId: Int, propertyId: Int, value: Any?) {
        val correlation = ResearchCaptureCorrelation.get()
            ?: ResearchCapture.currentSession()?.newCorrelation("RHMI")
        ResearchCaptureCorrelation.runWith(correlation ?: "RHMI-prop") {
            if (ResearchCapture.isRecording()) {
                val detail = JSONObject()
                    .put("componentId", componentId)
                    .put("propertyId", propertyId)
                    .put(
                        "value",
                        ResearchCaptureValueCodec.encodeValue(
                            value,
                            ResearchCapture.currentSession()?.artifacts,
                            "app-p$propertyId",
                        ),
                    )
                ResearchCapture.recordRhmiCall(
                    "outbound",
                    "APP",
                    "rhmi_setProperty",
                    "rhmi_app",
                    detail,
                    correlation,
                )
            }
            LabRemotingLog.logRhmiSetProperty("rhmi_app", componentId, propertyId, value)
            delegate.setProperty(componentId, propertyId, value)
        }
    }

    override fun getProperty(componentId: Int, propertyId: Int): Any? =
        delegate.getProperty(componentId, propertyId)

    override fun triggerHMIEvent(eventId: Int, args: Map<Any, Any?>) {
        val correlation = ResearchCapture.currentSession()?.newCorrelation("RHMI")
        ResearchCaptureCorrelation.runWith(correlation ?: "RHMI-ev") {
            if (ResearchCapture.isRecording()) {
                val detail = JSONObject()
                    .put("eventId", eventId)
                    .put("args", ResearchCaptureValueCodec.encodeArgs("trigger", arrayOf(args)))
                ResearchCapture.recordRhmiCall(
                    "outbound",
                    "APP",
                    "rhmi_triggerEvent",
                    "rhmi_app",
                    detail,
                    correlation,
                )
            }
            LabRemotingLog.logRhmiTriggerEvent("rhmi_app", null, eventId, args)
            delegate.triggerHMIEvent(eventId, args)
        }
    }

    override fun unwrap(): RHMIApplication {
        return (delegate as? RHMIApplicationWrapper)?.unwrap() ?: delegate
    }
}