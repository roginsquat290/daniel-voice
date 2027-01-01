package com.pasapasdev.guidage

import com.pasapasdev.guidage.testutil.MergedManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Édition complète : la mise à jour automatique et l'exception de batterie en plus, rien d'autre. */
class ManifestCompletTest {
    private val manifest = MergedManifest()

    @Test
    fun exactPermissions() = assertEquals(
        setOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_NOTIFICATION_POLICY", "REQUEST_INSTALL_PACKAGES", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS").map { "android.permission.$it" }.toSet(),
        manifest.permissions.toSet()
    )

    @Test
    fun theUpdateReceiverIsThere() {
        for (c in listOf("MainActivity", "ControlService", "InstallReceiver")) assertTrue(c, c in manifest.components.map { it.substringAfterLast('.') })
        assertEquals(36, manifest.targetSdk)
    }
}
