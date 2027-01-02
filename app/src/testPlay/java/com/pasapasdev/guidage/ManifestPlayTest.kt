package com.pasapasdev.guidage

import com.pasapasdev.guidage.testutil.MergedManifest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Édition Google Play : le manifeste livré ne demande rien de plus. Une autorisation ou un écran qui s'ajoute fait échouer le test. */
class ManifestPlayTest {
    private val manifest = MergedManifest()

    @Test
    fun exactPermissions() = assertEquals(
        setOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_NOTIFICATION_POLICY").map { "android.permission.$it" }.toSet(), manifest.permissions.toSet()
    )

    @Test
    fun exactScreens() {
        assertEquals(
            setOf(
                "MainActivity", "AnswerActivity", "KnacksActivity", "AutomationsActivity", "ReflexActivity", "SettingsActivity", "ConsentActivity", "AiReportActivity",
                "WelcomeActivity", "LanguageActivity", "VoiceActivity", "ScreenSetupActivity", "AiSetupActivity", "RelativeActivity", "HelpActivity", "ControlService", "AutomationAlarmReceiver"
            ),
            manifest.components.map { it.substringAfterLast('.') }.toSet()
        )
        assertEquals("version d'Android demandée par Google Play", 36, manifest.targetSdk)
    }
}
