package me.hufman.androidautoidrive.lab

import org.json.JSONObject

/** VirtualDisplay / map frame pipeline (screen mirroring to the HU). */
object LabScreenMirrorLog {
    fun frameSent(width: Int, height: Int, compressedBytes: Int, destination: String) {
        LabRemotingLog.logScreenMirror(
            "frame_sent",
            JSONObject()
                .put("bitmapW", width)
                .put("bitmapH", height)
                .put("compressedBytes", compressedBytes)
                .put("destination", destination),
        )
    }

    fun pipeline(phase: String, width: Int = 0, height: Int = 0) {
        val detail = JSONObject().put("phase", phase)
        if (width > 0) {
            detail.put("width", width)
        }
        if (height > 0) {
            detail.put("height", height)
        }
        LabRemotingLog.logScreenMirror(phase, detail)
    }
}