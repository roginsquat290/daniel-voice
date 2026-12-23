package com.daniel.voice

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

    @Test
    fun healthVerdicts() {
        assertEquals("Excellente santé", HealthAnalyzer.verdictOf(90))
        assertEquals("Bonne santé", HealthAnalyzer.verdictOf(70))
        assertEquals("À surveiller", HealthAnalyzer.verdictOf(50))
        assertEquals("Besoin de soins", HealthAnalyzer.verdictOf(10))
    }

    /** Une bonne note ne cache pas un point important. */
    @Test
    fun anImportantPointShowsInTheVerdict() {
        fun p(a: HealthAnalyzer.Action, severity: Int) = HealthAnalyzer.Proposal(a, 0, severity, "", "", "")
        val old = p(HealthAnalyzer.Action.SECURITY_UPDATE, 2)
        assertEquals("À surveiller : sécurité", HealthAnalyzer.verdict(88, listOf(p(HealthAnalyzer.Action.PLAN_LARGE, 1), old)))
        assertEquals("la note le dit déjà", "Besoin de soins", HealthAnalyzer.verdict(40, listOf(old)))
        assertEquals("Excellente santé", HealthAnalyzer.verdict(88, listOf(p(HealthAnalyzer.Action.SECURITY_UPDATE, 1))))
        assertEquals("Bonne santé", HealthAnalyzer.verdict(75, emptyList()))
    }

    @Test
    fun sizes() {
        assertEquals("0 o", DeviceInfo.size(0))
        assertEquals("512 o", DeviceInfo.size(512))
        assertEquals("1,5 Mo", DeviceInfo.size(1_572_864))
        assertEquals("2,0 Go", DeviceInfo.size(2L shl 30))
    }

    @Test
    fun routerLabels() {
        AiRouter.MODES.forEach { assertTrue(AiRouter.modeLabel(it).isNotBlank()) }
        CloudAi.PAID.forEach {
            assertTrue(CloudAi.defaultModel(it).isNotBlank())
            assertTrue(CloudAi.keyUrl(it).startsWith("https://"))
        }
    }
}
