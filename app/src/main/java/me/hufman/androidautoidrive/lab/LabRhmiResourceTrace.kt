package me.hufman.androidautoidrive.lab

import org.json.JSONObject

/** Correlates rhmi_checkResource → rhmi_setResource for journal analysis. */
object LabRhmiResourceTrace {
    data class LastCheck(
        val resourceType: String,
        val byteLength: Int,
        val md5Prefix: String,
        val result: String,
    )

    private val lastCheckByHandle = HashMap<Int, LastCheck>()

    fun recordCheck(
        handle: Int,
        resourceType: String,
        byteLength: Int,
        md5Prefix: String,
        result: String,
    ) {
        synchronized(this) {
            lastCheckByHandle[handle] = LastCheck(resourceType, byteLength, md5Prefix, result)
        }
    }

    fun followUpSetResource(handle: Int?, resourceType: String): JSONObject {
        val extra = JSONObject().put("afterCheck", false)
        if (handle == null) {
            return extra
        }
        synchronized(this) {
            val last = lastCheckByHandle[handle]
            if (last != null && last.resourceType == resourceType) {
                extra.put("afterCheck", true)
                    .put("priorCheckResult", last.result)
                    .put("priorCheckMd5Prefix", last.md5Prefix)
                    .put("priorCheckByteLength", last.byteLength)
                lastCheckByHandle.remove(handle)
            }
        }
        return extra
    }
}