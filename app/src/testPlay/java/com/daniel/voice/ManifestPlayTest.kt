package com.daniel.voice

import com.daniel.voice.testutil.MergedManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Édition Google Play : le manifeste livré ne demande rien de plus que cette liste. Une autorisation qui revient, même
 * par une bibliothèque, fait échouer le test : il faut la retirer dans src/play/AndroidManifest.xml, ou la justifier.
 */
class ManifestPlayTest {
    private val manifest = MergedManifest()

    private val allowed = setOf(
        "android.permission.RECORD_AUDIO", // écouter la demande
        "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_MICROPHONE", // rester à l'écoute
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.SYSTEM_ALERT_WINDOW", // la bulle
        "android.permission.READ_CONTACTS", "android.permission.CALL_PHONE", // « appelle Maman »
        "android.permission.CAMERA", // les yeux de Daniel, les scans
        "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.ACCESS_WIFI_STATE",
        "android.permission.MODIFY_AUDIO_SETTINGS", "android.permission.ACCESS_NOTIFICATION_POLICY", // volume, Ne pas déranger
        "android.permission.WRITE_SETTINGS", // luminosité
        "android.permission.VIBRATE", "android.permission.WAKE_LOCK",
        "android.permission.RECEIVE_BOOT_COMPLETED", // démarrer avec le téléphone
        "com.android.alarm.permission.SET_ALARM", // réveil, minuteur
        "android.permission.READ_SYNC_SETTINGS", // bilan de santé : état de la synchronisation, en lecture
        "com.daniel.voice.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", // interne à androidx
    )

    @Test
    fun rien_de_plus_que_les_autorisations_prevues() {
        val got = manifest.permissions
        assertEquals("En trop", emptySet<String>(), got - allowed)
        assertEquals("Manquantes", emptySet<String>(), allowed - got)
    }

    /** Les mêmes, nommées une à une : ce sont celles que Google refuse ou soumet à une déclaration. */
    @Test
    fun les_autorisations_reservees_sont_absentes() {
        for (p in listOf(
            "SEND_SMS", "READ_SMS", "RECEIVE_SMS", "READ_CALL_LOG", "REQUEST_INSTALL_PACKAGES", "REQUEST_DELETE_PACKAGES", "QUERY_ALL_PACKAGES",
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "PACKAGE_USAGE_STATS", "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
            "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "CHANGE_WIFI_STATE",
        )) assertFalse(p, "android.permission.$p" in manifest.permissions)
        assertFalse("identifiant publicitaire", manifest.permissions.any { it.endsWith("AD_ID") })
    }

    @Test
    fun les_ecrans_et_recepteurs_retires_ne_sont_pas_declares() {
        for (c in listOf("InstallReceiver", "FileManagerActivity", "MissionsActivity")) assertFalse(c, c in manifest.components)
        for (c in listOf("MainActivity", "TasksHubActivity", "ControlService", "VoiceService", "BootReceiver")) assertTrue(c, c in manifest.components)
        assertFalse("android.hardware.location" in manifest.features)
        assertEquals("", manifest.application("requestLegacyExternalStorage"))
    }

    @Test
    fun la_version_d_android_visee_est_celle_que_google_play_demande() = assertEquals(36, manifest.targetSdk)
}
