package com.daniel.voice

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** « Voir et lire » : aucune photo prise toute seule, et ce qui manque est dit avant la photo. */
@RunWith(RobolectricTestRunner::class)
class CameraScreenUiTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun texts(v: View): List<TextView> = (if (v is TextView && v.isShown) listOf(v) else emptyList()) +
        if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()

    private fun <T> onCamera(i: Intent, check: (EyesActivity) -> T) {
        val c = Robolectric.buildActivity(EyesActivity::class.java, i.setClass(app, EyesActivity::class.java)).setup()
        shadowOf(Looper.getMainLooper()).idle()
        try { check(c.get()) } finally { c.pause().stop().destroy() }
    }

    @Test
    fun theTileWaitsForATouch() {
        EyesActivity.open(app)
        val i = shadowOf(app).nextStartedActivity
        assertFalse("rien n'est demandé d'avance", i.hasExtra(EyesActivity.EXTRA_ACTION))
        onCamera(i) { a ->
            val shown = texts(a.window.decorView).map { it.text.toString() }
            listOf("Lire", "Traduire", "Courrier", "Décrire", "Que faire ?").forEach { assertTrue("$it dans $shown", it in shown) }
            assertFalse(a.busy)
            // Pour qui écoute l'écran au lieu de le voir : ce que fait le bouton, et s'il faut une IA
            val read = texts(a.window.decorView).first { it.text.toString() == "Lire" }
            assertEquals("Lire : je lis à voix haute le texte que tu vises", read.contentDescription)
            assertTrue(texts(a.window.decorView).first { it.text.toString() == "Courrier" }.contentDescription.endsWith("avec une IA"))
        }
    }

    /** Caméra refusée : l'écran noir dit pourquoi, et un bouton la redemande. */
    @Test
    fun aRefusedCameraCanBeAllowedFromHere() = onCamera(Intent()) { a ->
        val camera = android.Manifest.permission.CAMERA
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(camera, true)
        val code = shadowOf(a).lastRequestedPermission.requestCode
        fun refuse() { a.onRequestPermissionsResult(code, arrayOf(camera), intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED)); shadowOf(Looper.getMainLooper()).idle() }
        refuse()
        assertTrue(texts(a.window.decorView).any { it.text.contains("Sans la caméra, je ne peux pas voir") })
        val allow = a.window.decorView.findViewWithTag<View>("camera_autoriser")
        assertTrue(allow.isShown)
        shadowOf(app).clearNextStartedActivities(); shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(camera, false)
        allow.performClick(); refuse()
        assertEquals("Android ne pose plus la question", android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }

    @Test
    fun withoutAnAiTheLimitComesBeforeThePhoto() = listOf(EyesActivity.ACT_LETTER, EyesActivity.ACT_DESCRIBE).forEach { action ->
        onCamera(Intent().putExtra(EyesActivity.EXTRA_ACTION, action)) { a ->
            val shown = texts(a.window.decorView).map { it.text.toString() }
            assertTrue("$action : $shown", shown.any { it.contains("il me faut une IA") && it.contains("lire") })
            val help = a.window.decorView.findViewWithTag<View>("camera_ia")
            assertTrue(help.isShown); assertFalse(a.busy)
            help.performClick()
            val i = shadowOf(app).nextStartedActivity
            assertEquals(SettingsActivity::class.java.name, i.component!!.className)
            assertTrue(i.getBooleanExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, false))
        }
    }
}
