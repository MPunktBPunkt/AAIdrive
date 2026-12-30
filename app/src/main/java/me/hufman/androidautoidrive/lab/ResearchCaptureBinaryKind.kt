package me.hufman.androidautoidrive.lab

import org.json.JSONObject

/** Transport-oriented payload classification (model-agnostic). */
enum class ResearchCaptureBinaryKind(val id: String) {
    EMPTY("EMPTY"),
    TEXT("TEXT"),
    INTEGER("INTEGER"),
    BOOLEAN("BOOLEAN"),
    DATA_TABLE("DATA_TABLE"),
    IMAGE_ID("IMAGE_ID"),
    IMAGE_DATA("IMAGE_DATA"),
    JPEG("JPEG"),
    PNG("PNG"),
    BINARY_UNKNOWN("BINARY_UNKNOWN"),
}

object ResearchCaptureBinaryClassifier {
    fun classify(bytes: ByteArray): ResearchCaptureBinaryKind {
        if (bytes.isEmpty()) {
            return ResearchCaptureBinaryKind.EMPTY
        }
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return ResearchCaptureBinaryKind.JPEG
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return ResearchCaptureBinaryKind.PNG
        }
        if (isMostlyText(bytes)) {
            return ResearchCaptureBinaryKind.TEXT
        }
        return ResearchCaptureBinaryKind.BINARY_UNKNOWN
    }

    fun classifyValueKind(valueKind: String?, bytes: ByteArray?): ResearchCaptureBinaryKind {
        if (bytes == null || bytes.isEmpty()) {
            return ResearchCaptureBinaryKind.EMPTY
        }
        val magic = classify(bytes)
        if (magic == ResearchCaptureBinaryKind.JPEG || magic == ResearchCaptureBinaryKind.PNG) {
            return magic
        }
        return when (valueKind) {
            "resourceData" -> ResearchCaptureBinaryKind.IMAGE_DATA
            "resourceId" -> ResearchCaptureBinaryKind.IMAGE_ID
            "dataTable" -> ResearchCaptureBinaryKind.DATA_TABLE
            "int", "bool" -> ResearchCaptureBinaryKind.INTEGER
            "string" -> ResearchCaptureBinaryKind.TEXT
            "bytes" -> magic
            else -> magic
        }
    }

    fun enrichMetadata(bytes: ByteArray, target: JSONObject) {
        val kind = classify(bytes)
        target.put("payloadKind", kind.id)
        target.put("byteLength", bytes.size)
        target.put("sha256", ResearchCaptureValueCodec.sha256Hex(bytes))
        when (kind) {
            ResearchCaptureBinaryKind.JPEG -> target.put("mime", "image/jpeg")
            ResearchCaptureBinaryKind.PNG -> target.put("mime", "image/png")
            else -> Unit
        }
        ResearchCaptureValueCodec.detectImageMeta(bytes, target)
    }

    private fun isMostlyText(bytes: ByteArray): Boolean {
        if (bytes.size > 4096) {
            return false
        }
        var printable = 0
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c == 9 || c == 10 || c == 13 || (c in 32..126)) {
                printable++
            }
        }
        return printable * 100 / bytes.size >= 92
    }
}