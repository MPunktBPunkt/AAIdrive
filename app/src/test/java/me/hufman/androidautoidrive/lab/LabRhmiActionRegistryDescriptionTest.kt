package me.hufman.androidautoidrive.lab

import io.bimmergestalt.idriveconnectkit.rhmi.RHMIApplicationConcrete
import io.bimmergestalt.idriveconnectkit.rhmi.deserialization.loadFromXML
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Loads real multimedia DESCRIPTION when the file is on the test classpath (see buildtools external.gradle).
 */
class LabRhmiActionRegistryDescriptionTest {
    @Before
    fun reset() {
        LabRhmiActionRegistry.clear()
    }

    @Test
    fun loadsActionKeysFromDescriptionWhenFixturePresent() {
        val stream = this.javaClass.classLoader?.getResourceAsStream("ui_description_multimedia_v3.xml")
            ?: return
        val app = RHMIApplicationConcrete()
        app.loadFromXML(stream.readBytes())
        LabRhmiActionRegistry.replaceFromApp("me.hufman.androidautoidrive.music", app)
        val known = app.actions.keys.firstOrNull() ?: return
        val key = LabRhmiActionRegistry.lookup(known)
        assertNotEquals("UNKNOWN", key)
        assertTrue(key.contains("actionId=$known"))
    }
}