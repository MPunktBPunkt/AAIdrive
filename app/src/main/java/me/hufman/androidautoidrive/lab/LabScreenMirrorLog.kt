package me.hufman.androidautoidrive.lab

import org.json.JSONObject

/** VirtualDisplay / map frame pipeline (screen mirroring to the HU). */
object LabScreenMirrorLog {
    private var frameSequence = 0

    fun frameSent(
        width: Int,
        height: Int,
        compressedBytes: Int,
        destination: String,
        jpeg: ByteArray? = null,
        modelId: Int? = null,
    ) {
        val frameId = ++frameSequence
        val correlationId = "MIRROR-$frameId"
        ResearchCaptureCorrelation.runWith(correlationId) {
            if (ResearchCapture.isRecording() && jpeg != null) {
                ResearchCapture.recordMirrorFrame(width, height, jpeg, modelId = modelId, frameId = frameId)
                ResearchCapture.recordBinaryPayload(
                    source = "virtual_display",
                    layer = "frame_updater",
                    valueKind = "jpeg",
                    bytes = jpeg,
                    modelId = modelId,
                    mime = "image/jpeg",
                    width = width,
                    height = height,
                    frameId = frameId,
                    correlationId = correlationId,
                )
            }
        }
        LabRemotingLog.logScreenMirror(
            "frame_sent",
            JSONObject()
                .put("bitmapW", width)
                .put("bitmapH", height)
                .put("compressedBytes", compressedBytes)
                .put("destination", destination)
                .put("frameId", frameId),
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