package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemoting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabRemotingJournalFormatTest {
    @Test
    fun byteArraySetDataHasLengthNotContent() {
        val jpeg = ByteArray(4096) { 0xFF.toByte() }
        val summary = LabRemotingJournalFormat.summarizeSetData(24, 515, jpeg)
        assertEquals("bytes", summary.value.valueKind)
        assertEquals(4096, summary.value.byteLength)
        assertFalse(summary.toString().contains("ff"))
    }

    @Test
    fun stringSetDataHasLengthOnly() {
        val title = "Track Title - Artist"
        val summary = LabRemotingJournalFormat.summarizeSetData(1, 35, title)
        assertEquals("string", summary.value.valueKind)
        assertEquals(title.length, summary.value.stringLength)
        assertFalse(summary.toString().contains("Track"))
    }

    @Test
    fun md5PrefixIsEightHexChars() {
        val prefix = LabRemotingJournalFormat.md5Prefix8(byteArrayOf(1, 2, 3, 4))
        assertEquals(8, prefix.length)
        assertTrue(prefix.matches(Regex("[0-9a-f]{8}")))
    }

    @Test
    fun dataTableSummaryHasDimensionsNotCells() {
        val table = BMWRemoting.RHMIDataTable()
        table.fromRow = 4
        table.numRows = 8
        table.totalRows = 120
        table.numColumns = 3
        table.totalColumns = 3
        table.virtualTableEnable = true
        val summary = LabRemotingJournalFormat.classifyRhmiValue(table)
        assertEquals("dataTable", summary.valueKind)
        assertEquals(8, summary.tableNumRows)
        assertEquals(120, summary.tableTotalRows)
        assertEquals(true, summary.tableVirtual)
    }

    @Test
    fun resourceIdKind() {
        val id = BMWRemoting.RHMIResourceIdentifier()
        id.id = 159
        val value = LabRemotingJournalFormat.classifyRhmiValue(id)
        assertEquals("resourceId", value.valueKind)
        assertEquals(159, value.resourceId)
    }
}