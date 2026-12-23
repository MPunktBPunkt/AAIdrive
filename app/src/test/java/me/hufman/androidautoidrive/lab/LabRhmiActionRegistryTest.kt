package me.hufman.androidautoidrive.lab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LabRhmiActionRegistryTest {
    @Before
    fun reset() {
        LabRhmiActionRegistry.clear()
    }

    @Test
    fun unknownActionIdReturnsUnknown() {
        assertEquals("UNKNOWN", LabRhmiActionRegistry.lookup(336))
    }

    @Test
    fun ackElapsedMsAfterMarkActionEvent() {
        LabRhmiActionRegistry.markActionEvent(24, 336)
        Thread.sleep(5)
        val elapsed = LabRhmiActionRegistry.elapsedAckMs(24, 336)
        assertNotNull(elapsed)
        assertTrue(elapsed!! >= 0)
    }

    @Test
    fun customKeysForTestReplaceLookup() {
        LabRhmiActionRegistry.replaceKeysForTest(mapOf(336 to "actionId=336,targetState=42"))
        assertEquals("actionId=336,targetState=42", LabRhmiActionRegistry.lookup(336))
        assertEquals("UNKNOWN", LabRhmiActionRegistry.lookup(999))
    }
}