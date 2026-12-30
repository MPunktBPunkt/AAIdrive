package me.hufman.androidautoidrive.lab

import android.graphics.BitmapFactory
import de.bmw.idrive.BMWRemoting
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Full wire-value encoding for research captures (includes payloads; no private keys). */
object ResearchCaptureValueCodec {
    fun encodeValue(
        value: Any?,
        artifactWriter: ResearchCaptureArtifactWriter?,
        artifactPrefix: String,
    ): JSONObject {
        val root = JSONObject()
        when (value) {
            null -> root.put("valueKind", "null")
            is Boolean -> {
                root.put("valueKind", "bool")
                root.put("value", value)
            }
            is Int -> {
                root.put("valueKind", "int")
                root.put("value", value)
            }
            is Byte -> {
                root.put("valueKind", "int")
                root.put("value", value.toInt())
            }
            is Short -> {
                root.put("valueKind", "int")
                root.put("value", value.toInt())
            }
            is Long -> {
                root.put("valueKind", "int")
                root.put("value", value)
            }
            is String -> {
                root.put("valueKind", "string")
                root.put("value", value)
                root.put("stringLength", value.length)
            }
            is BMWRemoting.RHMIResourceIdentifier -> {
                root.put("valueKind", "resourceId")
                root.put("imageId", value.id)
                root.put("resourceId", value.id)
            }
            is ByteArray -> return encodeByteArray(value, artifactWriter, artifactPrefix)
            is BMWRemoting.RHMIDataTable -> return encodeDataTable(value, artifactWriter, artifactPrefix)
            is BMWRemoting.RHMIResourceData -> return encodeResourceData(value, artifactWriter, artifactPrefix)
            else -> {
                root.put("valueKind", "other")
                root.put("valueType", value.javaClass.simpleName)
                root.put("value", value.toString().take(2048))
            }
        }
        return root
    }

    private fun encodeResourceData(
        data: BMWRemoting.RHMIResourceData,
        artifactWriter: ResearchCaptureArtifactWriter?,
        prefix: String,
    ): JSONObject {
        val root = JSONObject()
        root.put("valueKind", "resourceData")
        data.type?.name?.let { root.put("resourceDataType", it) }
        val bytes = data.data
        if (bytes != null) {
            ResearchCaptureBinaryClassifier.enrichMetadata(bytes, root)
            artifactWriter?.writeBytes("$prefix-resource-data.bin", bytes)?.let { path ->
                root.put("artifactPath", path)
            }
            logBinaryPayload(bytes, "resourceData", artifactWriter, prefix, root)
        }
        return root
    }

    private fun encodeByteArray(
        bytes: ByteArray,
        artifactWriter: ResearchCaptureArtifactWriter?,
        prefix: String,
    ): JSONObject {
        val root = JSONObject()
        root.put("valueKind", "bytes")
        ResearchCaptureBinaryClassifier.enrichMetadata(bytes, root)
        artifactWriter?.writeBytes("$prefix.bin", bytes)?.let { path ->
            root.put("artifactPath", path)
        }
        logBinaryPayload(bytes, "bytes", artifactWriter, prefix, root)
        return root
    }

    private fun logBinaryPayload(
        bytes: ByteArray,
        valueKind: String,
        artifactWriter: ResearchCaptureArtifactWriter?,
        prefix: String,
        encoded: JSONObject,
    ) {
        if (artifactWriter == null) {
            return
        }
        val handle = parseHandleFromPrefix(prefix)
        val modelId = parseModelFromPrefix(prefix)
        ResearchCapture.recordBinaryPayload(
            source = prefix,
            layer = "value_codec",
            valueKind = valueKind,
            bytes = bytes,
            handle = handle,
            modelId = modelId,
            artifactPath = encoded.optString("artifactPath").takeIf { it.isNotBlank() },
            mime = encoded.optString("mime").takeIf { it.isNotBlank() },
            width = encoded.optInt("width").takeIf { it > 0 },
            height = encoded.optInt("height").takeIf { it > 0 },
        )
    }

    private fun parseModelFromPrefix(prefix: String): Int? {
        val patterns = listOf(
            Regex("""(?:setData|bg)-m(\d+)"""),
            Regex("""m(\d+)"""),
        )
        for (pattern in patterns) {
            val match = pattern.find(prefix) ?: continue
            return match.groupValues.getOrNull(1)?.toIntOrNull()
        }
        return null
    }

    private fun parseHandleFromPrefix(prefix: String): Int? = null

    fun detectImageMeta(bytes: ByteArray, target: JSONObject) {
        if (bytes.size < 4) {
            return
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            target.put("mime", bounds.outMimeType ?: "image/jpeg")
            target.put("width", bounds.outWidth)
            target.put("height", bounds.outHeight)
        }
    }

    private fun encodeDataTable(
        table: BMWRemoting.RHMIDataTable,
        artifactWriter: ResearchCaptureArtifactWriter?,
        prefix: String,
    ): JSONObject {
        val root = JSONObject()
        root.put("valueKind", "dataTable")
        root.put("fromRow", table.fromRow)
        root.put("numRows", table.numRows)
        root.put("totalRows", table.totalRows)
        root.put("numColumns", table.numColumns)
        root.put("totalColumns", table.totalColumns)
        root.put("virtualTable", table.virtualTableEnable)
        val rows = JSONArray()
        val data = table.data
        if (data != null) {
            for (rowIndex in data.indices) {
                val row = data[rowIndex] ?: continue
                val rowJson = JSONArray()
                for (colIndex in row.indices) {
                    val cell = row[colIndex]
                    val cellObj = JSONObject()
                    cellObj.put("row", table.fromRow + rowIndex)
                    cellObj.put("column", colIndex)
                    if (cell == null) {
                        cellObj.put("empty", true)
                    } else {
                        val encoded = encodeValue(
                            cell,
                            artifactWriter,
                            "$prefix-r${table.fromRow + rowIndex}-c$colIndex",
                        )
                        cellObj.put("cell", encoded)
                    }
                    rowJson.put(cellObj)
                }
                rows.put(rowJson)
            }
        }
        root.put("rows", rows)
        return root
    }

    fun sha256Hex(data: ByteArray): String {
        if (data.isEmpty()) {
            return ""
        }
        return MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    }

    fun sha256Prefix8(data: ByteArray): String = sha256Hex(data).take(16)

    fun encodeArgs(method: String, args: Array<out Any?>?): JSONObject {
        val detail = JSONObject().put("method", method)
        if (args == null) {
            return detail
        }
        val arr = JSONArray()
        args.forEachIndexed { index, arg ->
            arr.put(
                JSONObject()
                    .put("index", index)
                    .put(
                        "arg",
                        when (arg) {
                            null -> JSONObject.NULL
                            is ByteArray -> encodeByteArray(arg, null, "arg-$index")
                            is Map<*, *> -> encodeMap(arg)
                            else -> encodeValue(arg, null, "arg-$index")
                        },
                    ),
            )
        }
        detail.put("args", arr)
        return detail
    }

    private fun encodeMap(map: Map<*, *>): JSONObject {
        val json = JSONObject().put("valueKind", "map")
        val entries = JSONArray()
        map.entries.take(64).forEach { (key, value) ->
            entries.put(
                JSONObject()
                    .put("key", key?.toString() ?: "null")
                    .put("value", encodeValue(value, null, "map")),
            )
        }
        json.put("entries", entries)
        return json
    }
}