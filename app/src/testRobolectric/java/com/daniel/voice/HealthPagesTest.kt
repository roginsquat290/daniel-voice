package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Le bilan de santé : une page par besoin, un retour qui ne perd personne,
 * et des suppressions qui passent toujours par une corbeille dont tout revient.
 */
@RunWith(RobolectricTestRunner::class)
class HealthPagesTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<out Activity>>()

    @Before fun storage() {
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        ShadowEnvironment.addExternalDir(File(ctx.cacheDir, "sdcard").apply { mkdirs() }.absolutePath)
        StorageHistory.clear(ctx)
    }

    @After fun close() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        ShadowLooper.idleMainLooper()
    }

    private fun health(section: String? = null): HealthActivity {
        val i = Intent(ctx, HealthActivity::class.java).apply { section?.let { putExtra(HealthActivity.EXTRA_SECTION, it) } }
        return Robolectric.buildActivity(HealthActivity::class.java, i).also { screens.add(it) }.setup().get().also { a -> until("l'analyse finit") { !a.analyzing() } }
    }

    private fun HealthActivity.analyzing() = HealthActivity::class.java.getDeclaredField("analyzing").apply { isAccessible = true }.getBoolean(this)

    /** Le travail se fait hors du fil principal : on avance jusqu'à ce que [ok] soit vrai (10 s au plus). */
    private fun until(what: String, ok: () -> Boolean) {
        repeat(200) {
            ShadowLooper.idleMainLooper()
            if (ok()) return
            Thread.sleep(50)
        }
        throw AssertionError("Toujours pas : $what")
    }

    private fun texts(v: View): List<TextView> = (if (v is TextView) listOf(v) else emptyList()) +
        if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()
    private fun Activity.sees(start: String) = texts(window.decorView).any { it.text.startsWith(start) }
    private fun Activity.touch(label: String) = texts(window.decorView).first { it.text.toString() == label && it.hasOnClickListeners() }.performClick().also { ShadowLooper.idleMainLooper() }
    private fun Activity.tagged(tag: String): View? = window.decorView.findViewWithTag(tag)
    private fun Activity.back() {
        val found = ArrayList<View>()
        window.decorView.findViewsWithText(found, "Retour", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        found.single().performClick(); ShadowLooper.idleMainLooper()
    }

    @Test
    fun theCheckupLeadsToTheOtherPagesAndBack() {
        val a = health()
        assertTrue(a.sees("Bilan de santé")); assertTrue(a.sees("À améliorer"))
        assertFalse("la fiche technique reste fermée", a.sees("Mémoire vive (RAM)"))
        a.tagged("sante_details")!!.performClick()
        assertTrue(a.sees("Mémoire vive (RAM)"))
        a.tagged("sante_accelerer")!!.performClick()
        until("les réglages sont mesurés") { a.sees("Indice d'optimisation") }
        assertNull("une seule chose à la fois", a.tagged("sante_details"))
        a.back()
        assertFalse("le retour ramène au bilan", a.isFinishing); assertNotNull(a.tagged("sante_details"))
        assertEquals("sans accès aux fichiers, pas de rangement", Edition.ALL_FILES, a.tagged("sante_ranger") != null)
        a.back()
        assertTrue(a.isFinishing)
    }

    @Test
    fun speedOpensOnItsOwnPageAndBackCloses() {
        val a = health(HealthActivity.SECTION_OPTIMIZE)
        assertTrue(a.sees("Accélérer le téléphone")); assertTrue(a.sees("Indice d'optimisation"))
        assertNull(a.tagged("sante_accelerer"))
        a.back()
        assertTrue(a.isFinishing)
    }

    @Test
    fun aDocumentDeletedByTheAssistantComesBack() {
        assumeTrue("l'édition play ne touche pas aux fichiers", Edition.ALL_FILES)
        val f = File(File(Environment.getExternalStorageDirectory(), "Download").apply { mkdirs() }, "facture.pdf").apply { writeText("facture de janvier") }
        val a = health(HealthActivity.SECTION_TIDY)
        a.plan(StorageAssistant.FileItem(1, Uri.parse("content://media/external/file/1"), f.name, f.absolutePath, "Download/", f.length(), "application/pdf", 0, f.lastModified()))
        a.touch("Mettre à la corbeille (1)")
        val d = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertTrue("${shadowOf(d).message}", shadowOf(d).message.contains("remettre en place pendant 30 jours"))
        assertTrue("rien ne bouge avant l'accord", f.exists())
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        until("le fichier quitte son dossier") { !f.exists() }
        until("le bilan s'affiche") { a.sees("C'est fait : 1 fichier à la corbeille") }
        until("le journal le note") { StorageHistory.load(ctx).isNotEmpty() }
        val e = StorageHistory.load(ctx).single()
        assertEquals(StorageHistory.TRASHED, e.files.single().result)
        assertNotNull("il est dans la corbeille de Daniel", StorageHistory.binId(e.files.single()))

        // Depuis l'historique, il retrouve sa place
        val files = Robolectric.buildActivity(FileManagerActivity::class.java, Intent(ctx, FileManagerActivity::class.java).putExtra("history", true)).also { screens.add(it) }.setup().get()
        until("l'historique s'affiche") { files.sees("Restaurer") }
        files.touch("Restaurer")
        (ShadowAlertDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        until("le fichier revient") { f.exists() }
        assertEquals("facture de janvier", f.readText())
        until("le journal le note") { StorageHistory.load(ctx).single().files.single().result == StorageHistory.RESTORED }
    }

    /** Une photo et un document : si Android ne prend pas la photo, le document ne disparaît pas non plus. */
    @Test
    fun nothingLeavesWhenAndroidRefuses() {
        assumeTrue("l'édition play ne touche pas aux fichiers", Edition.ALL_FILES)
        val dir = File(Environment.getExternalStorageDirectory(), "Download").apply { mkdirs() }
        val photo = File(dir, "photo.jpg").apply { writeText("photo") }
        val doc = File(dir, "bail.pdf").apply { writeText("bail") }
        val image = android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val a = health(HealthActivity.SECTION_TIDY)
        a.plan(
            StorageAssistant.FileItem(1, Uri.parse("content://media/external/images/media/1"), photo.name, photo.absolutePath, "Download/", 5, "image/jpeg", image, 0),
            StorageAssistant.FileItem(2, Uri.parse("content://media/external/file/2"), doc.name, doc.absolutePath, "Download/", 4, "application/pdf", 0, 0)
        )
        a.touch("Mettre à la corbeille (2)")
        (ShadowAlertDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        // Le téléphone d'essai n'a pas de galerie : Android refuse la photo
        until("le refus est dit") { a.sees("Android a refusé") }
        Thread.sleep(300); ShadowLooper.idleMainLooper()
        assertTrue(photo.exists()); assertTrue("le document reste aussi", doc.exists())
        assertTrue(StorageHistory.load(ctx).isEmpty())
    }

    /** Affiche le plan « supprimer les téléchargements » comme si la demande venait d'être comprise. */
    private fun HealthActivity.plan(vararg items: StorageAssistant.FileItem) {
        val p = StorageAssistant.build(StorageAssistant.Spec("delete", "downloads"), StorageAssistant.FileIndex(items.toList(), true))
        assertEquals(items.size, p.steps.size)
        HealthActivity::class.java.getDeclaredMethod("showPlan", StorageAssistant.Plan::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(this, p, false)
    }
}
