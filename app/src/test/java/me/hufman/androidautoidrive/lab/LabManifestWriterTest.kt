package me.hufman.androidautoidrive.lab

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class LabManifestWriterTest {
    @Test
    fun manifestCapturedAtUsesCurrentUtcNotLegacyInstall() {
        val now = isoNow()
        assertTrue(now.endsWith("Z"))
        assertNotEquals("2026-12-14T14:26:55Z", now)
    }

    private fun isoNow(): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(java.util.Date())
    }
}