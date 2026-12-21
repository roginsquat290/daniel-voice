package com.daniel.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

/** Commandes écrites sans micro, et champ « Nouvelle mission » pendant une mission en cours. */
@RunWith(RobolectricTestRunner::class)
class TypedCommandsUiTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        Prefs(ctx).resetTours()
        Missions.clear(ctx)
        shadowOf(ctx as android.app.Application).denyPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @Test
    fun typedCommandWaitingForMicIsNeitherLostNorOverwritten() {
        val a = Robolectric.buildActivity(TasksHubActivity::class.java, Intent(ctx, TasksHubActivity::class.java)).setup().get()
        TutorialBubbles.current(a)?.close()
        val field = a.window.decorView.findViewWithTag<EditText>("taches_montre:champ")
        val send = a.window.decorView.findViewWithTag<View>("taches_montre:envoyer")

        field.setText("envoyer une photo")
        send.performClick()
        // Pas encore envoyée : le texte reste dans le champ
        assertEquals("envoyer une photo", field.text.toString())

        // Une seconde demande ne remplace pas la première : elle est refusée avec un message
        field.setText("mettre un réveil")
        send.performClick()
        assertTrue(ShadowToast.getTextOfLatestToast().contains("attend déjà"))
        assertEquals("mettre un réveil", field.text.toString())

        // Micro refusé : l'utilisateur est prévenu, rien n'est vidé
        a.onRequestPermissionsResult(DanielScreen.REQ_MIC, arrayOf(Manifest.permission.RECORD_AUDIO), intArrayOf(PackageManager.PERMISSION_DENIED))
        assertTrue(ShadowToast.getTextOfLatestToast().contains("n'est pas partie"))
        assertEquals("mettre un réveil", field.text.toString())

    }

    @Test
    fun newMissionFieldKeepsFocusWhileAMissionRuns() {
        // Bulles d'aide déjà vues : elles prendraient le focus en s'ouvrant
        Prefs(ctx).setTourSeen(Tours.MISSIONS.key, true)
        Missions.save(ctx, Missions.Mission(System.currentTimeMillis(), "trier mes photos de vacances", true, System.currentTimeMillis()))
        val a = Robolectric.buildActivity(MissionsActivity::class.java, Intent(ctx, MissionsActivity::class.java)).setup().get()
        val field = a.window.decorView.findViewWithTag<EditText>("missions_nouvelle:champ")
        field.requestFocus()
        field.setText("retrouve mes factures")
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
        // Le journal s'est rafraîchi deux fois, mais le champ est le même, toujours à l'écran, avec le focus
        assertSame(field, a.window.decorView.findViewWithTag<EditText>("missions_nouvelle:champ"))
        assertTrue(field.isAttachedToWindow)
        assertTrue(field.hasFocus())
        assertEquals("retrouve mes factures", field.text.toString())
    }
}
