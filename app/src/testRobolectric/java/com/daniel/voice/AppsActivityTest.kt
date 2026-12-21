package com.daniel.voice

import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

/** « Mes applications » : tout ce que Daniel sait faire des applis à la voix se fait aussi au doigt. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppsActivityTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var phone: FakeApps

    @Before
    fun setUp() {
        phone = FakeApps(app)
        phone.chrome(); phone.leboncoin(); phone.facebook(); phone.deezer(); phone.spotify()
        phone.install("Calculatrice", "com.exemple.calculatrice")
    }

    private fun intent(family: String? = null, filter: String? = null): Intent {
        AppsActivity.open(app, family, filter)
        return shadowOf(app).nextStartedActivity
    }

    /** Laisse la liste et les icônes se charger en arrière-plan. */
    private fun settle() = repeat(4) { Thread.sleep(60); ShadowLooper.idleMainLooper() }

    private fun start(i: Intent = intent()): ActivityController<AppsActivity> = Robolectric.buildActivity(AppsActivity::class.java, i).setup().also { settle() }

    private fun AppsActivity.root(): View = window.decorView
    private fun <T : View> View.tagged(tag: String): T? = findViewWithTag(tag)
    private fun AppsActivity.list() = root().tagged<ListView>("applis_liste")!!
    private fun AppsActivity.names(): List<String> = list().adapter.let { a -> (0 until a.count).map { (a.getItem(it) as InstalledApp).label } }
    private fun AppsActivity.count() = root().tagged<TextView>("applis_nombre")!!.text.toString()

    private fun launched(): Intent? = shadowOf(app).nextStartedActivity

    @Test
    fun everythingIsListedAndATouchOpens() {
        val a = start().get()
        assertTrue(a.names().toString(), a.names().containsAll(listOf("Calculatrice", "Chrome", "Deezer", "Facebook", "leboncoin", "Spotify")))
        val n = InstalledApps.of(app).all().distinctBy { it.pkg }.size
        assertEquals("$n applis installées", a.count())
        val row = a.root().tagged<View>("appli:$LEBONCOIN")!!
        assertEquals("Ouvrir leboncoin", row.contentDescription)
        row.performClick()
        assertEquals(LEBONCOIN, launched()?.target)
    }

    @Test
    fun typingFindsAnAppByNameOrNickname() {
        val a = start().get()
        val f = a.root().tagged<EditText>("applis_filtre")!!
        val clear = a.root().tagged<View>("applis_effacer")!!
        assertEquals(View.GONE, clear.visibility)
        f.setText("bon coin"); ShadowLooper.idleMainLooper()
        assertEquals(listOf("leboncoin"), a.names()); assertEquals("1 appli", a.count())
        f.setText("fb"); assertEquals(listOf("Facebook"), a.names())
        f.setText("zorglub"); assertEquals(emptyList<String>(), a.names())
        assertEquals("Aucune appli installée ne correspond à « zorglub ».", a.count())
        clear.performClick(); ShadowLooper.idleMainLooper()
        assertTrue(a.names().size >= 6)
        assertEquals("", f.text.toString())
    }

    @Test
    fun searchInsideOpensTheAppOnItsResults() {
        val a = start(intent(filter = "leboncoin")).get()
        a.root().tagged<View>("chercher:$LEBONCOIN")!!.performClick()
        ShadowLooper.idleMainLooper()
        val d = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertEquals("Chercher dans leboncoin", shadowOf(d).title)
        val go = d.getButton(AlertDialog.BUTTON_POSITIVE)
        go.performClick()
        assertTrue("rien d'écrit : la fenêtre reste", d.isShowing); assertNull(launched())
        d.window!!.decorView.findViewWithTag<EditText>("chercher_champ").setText("vélo rouge")
        go.performClick()
        assertFalse(d.isShowing)
        val i = launched()!!
        assertEquals("https://www.leboncoin.fr/recherche?text=v%C3%A9lo%20rouge", i.dataString); assertEquals(LEBONCOIN, i.target)
    }

    @Test
    fun withoutALinkDanielExplainsTheScreenControl() {
        val a = start(intent(filter = "Facebook")).get()
        a.root().tagged<View>("chercher:$FACEBOOK")!!.performClick()
        ShadowLooper.idleMainLooper()
        val d = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertTrue(shadowOf(d).message.toString(), shadowOf(d).message.contains("contrôle de l'écran"))
        d.getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); ShadowLooper.idleMainLooper()
        assertEquals(FACEBOOK, launched()?.target)
    }

    @Test
    fun noSearchButtonWhereDanielCannotSearch() {
        val a = start(intent(filter = "Calculatrice")).get()
        assertEquals(View.GONE, a.root().tagged<View>("chercher:com.exemple.calculatrice")!!.visibility)
    }

    @Test
    fun oneFamilyThenEverything() {
        val c = start(intent(family = "musique"))
        val a = c.get()
        assertEquals(listOf("Deezer", "Spotify"), a.names()); assertEquals("2 applis de musique", a.count())
        val all = a.root().tagged<View>("applis_toutes")!!
        assertEquals(View.VISIBLE, all.visibility)
        all.performClick(); ShadowLooper.idleMainLooper()
        assertTrue(a.names().size >= 6); assertEquals(View.GONE, all.visibility)
        // Une nouvelle question posée pendant que l'écran est ouvert
        c.newIntent(intent(filter = "Facebook")); settle()
        assertEquals(listOf("Facebook"), a.names())
    }

    @Test
    fun aNewAppAppearsWhenComingBack() {
        val c = start(); val a = c.get()
        assertFalse("YouTube" in a.names())
        c.pause().stop()
        phone.youtube()
        c.start().resume(); settle()
        assertTrue("YouTube" in a.names())
        c.pause().stop().destroy(); settle()
    }

    @Test
    fun hundredsOfAppsOnlyBuildVisibleRows() {
        repeat(300) { phone.install("Appli numéro $it", "com.exemple.numero$it", quiet = true) }
        val a = start().get()
        assertTrue(a.names().size >= 300)
        val rows = (a.list() as ViewGroup).childCount
        assertTrue("lignes construites : $rows", rows in 5..20)
        a.list().setSelection(200); settle()
        assertTrue((a.list() as ViewGroup).childCount in 5..20)
    }

    @Test
    fun survivesRecreationAndRotation() {
        val c = start(intent(family = "musique"))
        c.recreate(); settle()
        assertEquals(listOf("Deezer", "Spotify"), c.get().names())
        assertFalse(c.get().isFinishing)
        c.pause().stop().destroy(); settle()
    }

    @Test
    fun reachableFromMaintenance() {
        val m = Robolectric.buildActivity(MaintenanceActivity::class.java, Intent(app, MaintenanceActivity::class.java)).setup().get()
        ShadowLooper.idleMainLooper()
        m.window.decorView.findViewWithTag<View>("entretien_applis").performClick()
        assertEquals(AppsActivity::class.java.name, launched()?.component?.className)
    }
}
