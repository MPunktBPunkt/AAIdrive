package me.hufman.androidautoidrive.lab

import io.bimmergestalt.idriveconnectkit.rhmi.RHMIAction
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication

/**
 * Maps RHMI actionId → stable technical key from parsed DESCRIPTION (no label text).
 * Replaced on each [replaceFromApp] (after loadFromXML / rhmi_initialize).
 */
object LabRhmiActionRegistry {
    @Volatile
    var rhmiIdent: String? = null
        private set

    private val actionKeys = HashMap<Int, String>()
    private val actionStartedMs = HashMap<ActionKey, Long>()

    private data class ActionKey(val handle: Int, val actionId: Int)

    fun replaceFromApp(ident: String, app: RHMIApplication) {
        synchronized(this) {
            rhmiIdent = ident
            actionKeys.clear()
            actionStartedMs.clear()
            for ((actionId, action) in app.actions) {
                actionKeys[actionId] = technicalKey(action, actionId)
            }
        }
    }

    fun clear() {
        synchronized(this) {
            rhmiIdent = null
            actionKeys.clear()
            actionStartedMs.clear()
        }
    }

    /** Unit tests only — simulates DESCRIPTION parsing without HU XML fixtures. */
    internal fun replaceKeysForTest(keys: Map<Int, String>) {
        synchronized(this) {
            actionKeys.clear()
            actionKeys.putAll(keys)
        }
    }

    fun lookup(actionId: Int?): String {
        if (actionId == null) {
            return "UNKNOWN"
        }
        synchronized(this) {
            return actionKeys[actionId] ?: "UNKNOWN"
        }
    }

    fun markActionEvent(handle: Int?, actionId: Int?) {
        if (handle == null || actionId == null) {
            return
        }
        synchronized(this) {
            actionStartedMs[ActionKey(handle, actionId)] = System.currentTimeMillis()
        }
    }

    fun elapsedAckMs(handle: Int?, actionId: Int?): Long? {
        if (handle == null || actionId == null) {
            return null
        }
        synchronized(this) {
            val start = actionStartedMs.remove(ActionKey(handle, actionId)) ?: return null
            return (System.currentTimeMillis() - start).coerceAtLeast(0)
        }
    }

    private fun technicalKey(action: RHMIAction, actionId: Int): String {
        if (action is RHMIAction.HMIAction) {
            val parts = ArrayList<String>()
            parts.add("actionId=$actionId")
            action.getTargetState()?.id?.let { parts.add("targetState=$it") }
            action.getTargetModel()?.id?.let { parts.add("targetModel=$it") }
            return parts.joinToString(",")
        }
        return "actionId=$actionId"
    }
}