package com.daniel.voice

import com.daniel.voice.testutil.MergedManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Édition complète : ce que l'édition Google Play retire doit rester ici. */
class ManifestCompletTest {
    private val manifest = MergedManifest()

    @Test
    fun toutes_les_fonctions_gardent_leur_autorisation() {
        val needed = listOf(
            "SEND_SMS", "REQUEST_INSTALL_PACKAGES", "REQUEST_DELETE_PACKAGES", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "PACKAGE_USAGE_STATS",
            "MANAGE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
            "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "CHANGE_WIFI_STATE",
        ).map { "android.permission.$it" }
        assertEquals(emptyList<String>(), needed - manifest.permissions)
        assertEquals("true", manifest.application("requestLegacyExternalStorage"))
    }

    @Test
    fun tous_les_ecrans_sont_declares() {
        for (c in listOf("InstallReceiver", "FileManagerActivity", "MissionsActivity", "TasksHubActivity")) assertTrue(c, c in manifest.components)
        assertEquals(36, manifest.targetSdk)
    }
}
