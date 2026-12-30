package me.hufman.androidautoidrive.lab

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabRemotingCdsFilterTest {
    @Test
    fun suppressesGpsButKeepsHmiContext() {
        assertFalse(LabRemotingCdsFilter.shouldLogProperty("navigation.GPSPosition"))
        assertTrue(LabRemotingCdsFilter.shouldLogProperty("hmi.graphicalContext"))
        assertTrue(LabRemotingCdsFilter.shouldLogProperty("entertainment.multimedia"))
    }
}