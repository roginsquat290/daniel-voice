package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiscPureTest {

    @Test
    fun updaterVersionCompare() {
        assertTrue(Updater.isNewer("1.10", "1.9"))
        assertTrue(Updater.isNewer("v1.8.1", "1.8"))
        assertFalse(Updater.isNewer("1.8", "1.8"))
        assertFalse(Updater.isNewer("1.7", "1.8"))
        assertFalse(Updater.isNewer("", "1.8"))
    }

    @Test
    fun updaterInstallErrorMessages() {
        val space = Updater.installErrorMessage(java.io.IOException("write failed: ENOSPC (No space left on device)"))
        assertTrue(space.startsWith("Pas assez de place"))
        assertTrue(Updater.installErrorMessage(RuntimeException("x", java.io.IOException("No space left on device")))
            .startsWith("Pas assez de place"))
        assertTrue(Updater.installErrorMessage(SecurityException("denied")).startsWith("Android a refusé"))
        assertTrue(Updater.installErrorMessage(java.io.FileNotFoundException("/x.apk")).contains("introuvable"))
        assertTrue(Updater.installErrorMessage(java.io.IOException("broken pipe")).startsWith("Impossible de préparer"))
        assertTrue(Updater.installErrorMessage(IllegalStateException()).startsWith("La mise à jour n'a pas pu"))
    }

}
