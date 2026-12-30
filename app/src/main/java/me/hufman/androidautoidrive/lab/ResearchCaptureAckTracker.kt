package me.hufman.androidautoidrive.lab

import org.json.JSONObject

/**
 * Records ACK lifecycle facts without inferring HU visibility from ACK alone.
 * Phases are independent observations, not a success guarantee.
 */
object ResearchCaptureAckTracker {
    enum class Phase {
        ACTION_RECEIVED,
        TARGET_RESOLVED,
        TARGET_DATA_SENT,
        ACK_SENT,
    }

    private data class Key(val handle: Int, val actionId: Int)

    private val phases = HashMap<Key, MutableSet<Phase>>()

    fun reset() {
        synchronized(this) { phases.clear() }
    }

    fun mark(handle: Int?, actionId: Int?, phase: Phase): JSONObject? {
        if (handle == null || actionId == null) {
            return null
        }
        val key = Key(handle, actionId)
        synchronized(this) {
            val set = phases.getOrPut(key) { HashSet() }
            set.add(phase)
            return JSONObject()
                .put("handle", handle)
                .put("actionId", actionId)
                .put("actionKey", LabRhmiActionRegistry.lookup(actionId))
                .put("phase", phase.name)
                .put("phasesSoFar", set.joinToString(",") { it.name })
        }
    }

    fun onActionReceived(handle: Int?, actionId: Int?) {
        mark(handle, actionId, Phase.ACTION_RECEIVED)
    }

    fun onAckSent(handle: Int?, actionId: Int?, success: Boolean?, confirmId: Int?) {
        val detail = mark(handle, actionId, Phase.ACK_SENT) ?: JSONObject()
        detail.put("success", success ?: false)
        detail.put("confirmId", confirmId ?: -1)
        ResearchCapture.recordAckPhase(detail)
    }
}