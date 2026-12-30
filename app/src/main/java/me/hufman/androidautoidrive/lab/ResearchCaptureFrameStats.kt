package me.hufman.androidautoidrive.lab

import org.json.JSONObject
import java.io.File

/** Aggregate frame/binary stats from capture.jsonl (measured only). */
object ResearchCaptureFrameStats {
    fun summarize(captureJsonl: File): JSONObject {
        if (!captureJsonl.isFile) {
            return JSONObject().put("frames", 0)
        }
        val hashes = mutableListOf<String>()
        val sizes = mutableListOf<Int>()
        val formats = mutableMapOf<String, Int>()
        val dimensions = mutableMapOf<String, Int>()
        captureJsonl.forEachLine { line ->
            if (line.isBlank()) {
                return@forEachLine
            }
            val event = runCatching { JSONObject(line) }.getOrNull() ?: return@forEachLine
            when (event.optString("type")) {
                "MIRROR_FRAME" -> ingestMirror(event, hashes, sizes, formats, dimensions)
                "BINARY_PAYLOAD" -> ingestBinary(event, hashes, sizes, formats, dimensions)
            }
        }
        if (hashes.isEmpty()) {
            return JSONObject().put("frames", 0)
        }
        val unique = hashes.toSet()
        val dup = hashes.size - unique.size
        val minB = sizes.minOrNull() ?: 0
        val maxB = sizes.maxOrNull() ?: 0
        val avgB = if (sizes.isEmpty()) 0 else sizes.sum() / sizes.size
        val fmtJson = JSONObject()
        formats.forEach { (k, v) -> fmtJson.put(k, v) }
        val dimJson = JSONObject()
        dimensions.forEach { (k, v) -> dimJson.put(k, v) }
        return JSONObject()
            .put("frames", hashes.size)
            .put("uniqueFrames", unique.size)
            .put("duplicateFrames", dup)
            .put("minBytes", minB)
            .put("maxBytes", maxB)
            .put("avgBytes", avgB)
            .put("formats", fmtJson)
            .put("dimensions", dimJson)
    }

    private fun ingestMirror(
        event: JSONObject,
        hashes: MutableList<String>,
        sizes: MutableList<Int>,
        formats: MutableMap<String, Int>,
        dimensions: MutableMap<String, Int>,
    ) {
        val detail = event.optJSONObject("detail") ?: return
        if (!detail.optBoolean("stored", false)) {
            return
        }
        val sha = detail.optString("sha256", "")
        if (sha.isBlank()) {
            return
        }
        hashes += sha
        val len = detail.optInt("byteLength", 0)
        if (len > 0) {
            sizes += len
        }
        val fmt = detail.optString("format", "image/jpeg")
        formats[fmt] = formats.getOrDefault(fmt, 0) + 1
        val w = detail.optInt("width", 0)
        val h = detail.optInt("height", 0)
        if (w > 0 && h > 0) {
            val key = "${w}x$h"
            dimensions[key] = dimensions.getOrDefault(key, 0) + 1
        }
    }

    private fun ingestBinary(
        event: JSONObject,
        hashes: MutableList<String>,
        sizes: MutableList<Int>,
        formats: MutableMap<String, Int>,
        dimensions: MutableMap<String, Int>,
    ) {
        val sha = event.optString("sha256", "")
        if (sha.isBlank()) {
            return
        }
        val kind = event.optString("payloadKind", "")
        if (kind != "JPEG" && kind != "PNG" && kind != "IMAGE_DATA") {
            return
        }
        hashes += sha
        val len = event.optInt("byteLength", 0)
        if (len > 0) {
            sizes += len
        }
        val mime = event.optString("mime", kind.lowercase())
        formats[mime] = formats.getOrDefault(mime, 0) + 1
        val w = event.optInt("width", 0)
        val h = event.optInt("height", 0)
        if (w > 0 && h > 0) {
            val key = "${w}x$h"
            dimensions[key] = dimensions.getOrDefault(key, 0) + 1
        }
    }
}