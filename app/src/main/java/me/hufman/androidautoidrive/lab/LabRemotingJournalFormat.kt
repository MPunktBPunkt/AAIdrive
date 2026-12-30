package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemoting
import org.json.JSONObject
import java.security.MessageDigest

/** Pure journal field builders (unit-tested; JSON assembly separate from classification). */
object LabRemotingJournalFormat {
    data class ValueSummary(
        val valueKind: String,
        val intValue: Int? = null,
        val boolValue: Boolean? = null,
        val byteLength: Int? = null,
        val stringLength: Int? = null,
        val resourceId: Int? = null,
        val valueType: String? = null,
        val tableFromRow: Int? = null,
        val tableNumRows: Int? = null,
        val tableTotalRows: Int? = null,
        val tableNumColumns: Int? = null,
        val tableTotalColumns: Int? = null,
        val tableVirtual: Boolean? = null,
    )

    data class SetDataSummary(
        val handle: Int,
        val modelId: Int,
        val value: ValueSummary,
        val outcome: String? = null,
    )

    fun md5Prefix8(data: ByteArray?): String {
        if (data == null || data.isEmpty()) {
            return ""
        }
        val digest = MessageDigest.getInstance("MD5").digest(data)
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    fun resourceTypeName(type: BMWRemoting.RHMIResourceType?): String {
        return type?.name ?: type?.toString() ?: "UNKNOWN"
    }

    fun summarizeSetData(handle: Int?, modelId: Int, value: Any?, outcome: String? = null): SetDataSummary {
        return SetDataSummary(
            handle = handle ?: -1,
            modelId = modelId,
            value = classifyRhmiValue(value),
            outcome = outcome,
        )
    }

    fun classifyRhmiValue(value: Any?): ValueSummary {
        return when (value) {
            null -> ValueSummary(valueKind = "other", valueType = "null")
            is Boolean -> ValueSummary(valueKind = "bool", boolValue = value)
            is Int -> ValueSummary(valueKind = "int", intValue = value)
            is Byte -> ValueSummary(valueKind = "int", intValue = value.toInt())
            is Short -> ValueSummary(valueKind = "int", intValue = value.toInt())
            is Long -> ValueSummary(
                valueKind = "int",
                intValue = value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
            )
            is BMWRemoting.RHMIResourceIdentifier -> ValueSummary(valueKind = "resourceId", resourceId = value.id)
            is ByteArray -> ValueSummary(valueKind = "bytes", byteLength = value.size)
            is String -> ValueSummary(valueKind = "string", stringLength = value.length)
            is BMWRemoting.RHMIDataTable -> ValueSummary(
                valueKind = "dataTable",
                tableFromRow = value.fromRow,
                tableNumRows = value.numRows,
                tableTotalRows = value.totalRows,
                tableNumColumns = value.numColumns,
                tableTotalColumns = value.totalColumns,
                tableVirtual = value.virtualTableEnable,
            )
            else -> ValueSummary(valueKind = "other", valueType = value.javaClass.simpleName)
        }
    }

    fun buildRhmiSetDataDetail(handle: Int?, modelId: Int, value: Any?, outcome: String? = null): JSONObject {
        val summary = summarizeSetData(handle, modelId, value, outcome)
        val detail = JSONObject()
            .put("handle", summary.handle)
            .put("modelId", summary.modelId)
        putValueSummary(detail, summary.value)
        summary.outcome?.let { detail.put("outcome", it) }
        detail.put("value", legacyValueSummary(summary.value))
        return detail
    }

    fun putValueSummary(target: JSONObject, value: ValueSummary) {
        target.put("valueKind", value.valueKind)
        value.intValue?.let { target.put("intValue", it) }
        value.boolValue?.let { target.put("boolValue", it) }
        value.byteLength?.let { target.put("byteLength", it) }
        value.stringLength?.let { target.put("stringLength", it) }
        value.resourceId?.let { target.put("resourceId", it) }
        value.valueType?.let { target.put("valueType", it) }
        value.tableFromRow?.let { target.put("tableFromRow", it) }
        value.tableNumRows?.let { target.put("tableNumRows", it) }
        value.tableTotalRows?.let { target.put("tableTotalRows", it) }
        value.tableNumColumns?.let { target.put("tableNumColumns", it) }
        value.tableTotalColumns?.let { target.put("tableTotalColumns", it) }
        value.tableVirtual?.let { target.put("tableVirtual", it) }
    }

    /** Legacy `detail.value` string for backward-compatible analyzers. */
    fun legacyValueSummary(value: ValueSummary): String {
        return when (value.valueKind) {
            "int" -> "int:${value.intValue}"
            "bool" -> "bool:${value.boolValue}"
            "bytes" -> "bytes:${value.byteLength}"
            "resourceId" -> "resourceId:${value.resourceId}"
            "string" -> "string:${value.stringLength}"
            "dataTable" ->
                "table:${value.tableFromRow}/${value.tableNumRows}of${value.tableTotalRows}" +
                    "x${value.tableNumColumns}of${value.tableTotalColumns}"
            else -> value.valueType ?: "other"
        }
    }

    fun truncateExceptionText(text: String?, maxLen: Int = 160): String {
        if (text.isNullOrBlank()) {
            return ""
        }
        val collapsed = text.replace('\n', ' ').trim()
        return if (collapsed.length <= maxLen) collapsed else collapsed.take(maxLen)
    }
}