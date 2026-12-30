package me.hufman.androidautoidrive.lab

import io.bimmergestalt.idriveconnectkit.rhmi.RHMIAction
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIEvent
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIModel
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Exports machine-readable DESCRIPTION structure from a loaded [RHMIApplication]. */
object ResearchCaptureDescriptionExport {
    fun exportParsed(app: RHMIApplication, ident: String, descriptionXml: ByteArray?, outDir: File): String? {
        outDir.mkdirs()
        val parsed = JSONObject()
        parsed.put("ident", ident)
        parsed.put("states", exportStates(app))
        parsed.put("models", exportModels(app))
        parsed.put("events", exportEvents(app))
        parsed.put("actions", exportActions(app))
        parsed.put("components", exportComponents(app))
        val file = outDir.resolve("parsed-$ident.json")
        file.writeText(parsed.toString(2))
        if (descriptionXml != null && descriptionXml.isNotEmpty()) {
            file.parentFile?.resolve("raw-$ident.xml.sha256")?.writeText(
                ResearchCaptureValueCodec.sha256Hex(descriptionXml),
            )
        }
        return file.name
    }

    private fun exportStates(app: RHMIApplication): JSONArray {
        val arr = JSONArray()
        for ((id, state) in app.states) {
            arr.put(
                JSONObject()
                    .put("stateId", id)
                    .put("type", state.javaClass.simpleName),
            )
        }
        return arr
    }

    private fun exportModels(app: RHMIApplication): JSONArray {
        val arr = JSONArray()
        for ((id, model) in app.models) {
            val obj = JSONObject()
                .put("modelId", id)
                .put("type", model.javaClass.simpleName)
            model.asRaDataModel()?.let { obj.put("dataModelType", it.javaClass.simpleName) }
            model.asImageIdModel()?.let { obj.put("imageModel", true) }
            model.asRaListModel()?.let { obj.put("listModel", true) }
            arr.put(obj)
        }
        return arr
    }

    private fun exportEvents(app: RHMIApplication): JSONArray {
        val arr = JSONArray()
        for ((id, event) in app.events) {
            val obj = JSONObject().put("eventId", id).put("type", event.javaClass.simpleName)
            if (event is RHMIEvent.FocusEvent) {
                obj.put("eventKind", "focusEvent")
            }
            if (event is RHMIEvent.PopupEvent) {
                obj.put("eventKind", "popupEvent")
            }
            arr.put(obj)
        }
        return arr
    }

    private fun exportActions(app: RHMIApplication): JSONArray {
        val arr = JSONArray()
        for ((id, action) in app.actions) {
            val obj = JSONObject()
                .put("actionId", id)
                .put("type", action.javaClass.simpleName)
            if (action is RHMIAction.HMIAction) {
                action.getTargetState()?.id?.let { obj.put("targetStateId", it) }
                action.getTargetModel()?.id?.let { obj.put("targetModelId", it) }
            }
            if (action is RHMIAction.CombinedAction) {
                obj.put("combinedAction", true)
            }
            arr.put(obj)
        }
        return arr
    }

    private fun exportComponents(app: RHMIApplication): JSONArray {
        val arr = JSONArray()
        for ((id, component) in app.components) {
            arr.put(
                JSONObject()
                    .put("componentId", id)
                    .put("type", component.javaClass.simpleName),
            )
        }
        return arr
    }
}