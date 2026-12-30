package me.hufman.androidautoidrive.lab

import de.bmw.idrive.BMWRemotingServer
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplication
import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationWrapper
import me.hufman.androidautoidrive.BuildConfig
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mockito.Mockito.mock

class LabRhmiEtchTest {
    @org.junit.Ignore("Mockito server typing varies in JVM tests; covered by device capture")
    @Test
    fun plainServerUsesSyncTraceWrapperWhenLabDbg() {
        assumeTrue(BuildConfig.SAS_WIRE_DEBUG)
        val server = mock(BMWRemotingServer::class.java)
        val app = LabRhmiEtch.createApplication(server, 1)
        assertTrue(containsTrace(app))
    }

    @Test
    fun createApplicationReturnsNonNull() {
        val server = mock(BMWRemotingServer::class.java)
        assertNotNull(LabRhmiEtch.createApplication(server, 7))
    }

    private fun containsTrace(app: RHMIApplication): Boolean {
        var current: RHMIApplication? = app
        while (current != null) {
            if (current is LabRhmiApplicationTrace) {
                return true
            }
            current = if (current is RHMIApplicationWrapper) {
                current.unwrap()
            } else {
                null
            }
        }
        return false
    }
}