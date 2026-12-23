package com.daniel.voice

import android.app.Activity
import android.content.Context
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** « Fichiers et espace libre » : la place qui reste d'abord, et une corbeille dont on sait ce qu'elle garde. */
@RunWith(RobolectricTestRunner::class)
class FilesHomeTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private var screen: ActivityController<FileManagerActivity>? = null
    private val root get() = Environment.getExternalStorageDirectory()

    @Before fun storage() {
        assumeTrue("l'édition play ne montre pas les fichiers", Edition.ALL_FILES)
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        ShadowEnvironment.addExternalDir(File(ctx.cacheDir, "sdcard-fichiers").apply { mkdirs() }.absolutePath)
    }

    @After fun close() {
        screen?.let { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        ShadowLooper.idleMainLooper()
    }

    private fun texts(v: View): List<TextView> = (if (v is TextView) listOf(v) else emptyList()) +
        if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()
    private fun Activity.shown() = texts(window.decorView).filter { it.isShown }.joinToString("\n") { it.text }
    private fun Activity.tagged(tag: String): View? = window.decorView.findViewWithTag(tag)

    private fun open(ready: (Activity) -> Boolean): Activity {
        val a = Robolectric.buildActivity(FileManagerActivity::class.java).also { screen = it }.setup().get()
        repeat(200) { ShadowLooper.idleMainLooper(); if (ready(a)) return a; Thread.sleep(50) }
        throw AssertionError("l'écran ne s'est pas rempli :\n" + a.shown())
    }

    @Test
    fun theTrashSaysWhatItKeepsAndUntilWhen() {
        val doc = File(File(root, "Documents").apply { mkdirs() }, "bail.pdf").apply { writeText("x".repeat(4096)) }
        DanielTrash.moveToTrash(DanielTrash.dir(ctx)!!, doc)!!
        val a = open { it.tagged("fichiers_corbeille") != null }
        assertTrue(a.shown(), a.shown().contains("La corbeille garde 4 Ko"))
        assertTrue("un dossier ordinaire se voit", a.shown().contains("Documents"))
        assertFalse("la corbeille n'est pas un dossier où se perdre", texts(a.window.decorView).any { it.text.toString() == DanielTrash.FOLDER })
        a.tagged("fichiers_corbeille")!!.performClick(); ShadowLooper.idleMainLooper()
        assertTrue(a.shown(), a.shown().contains("4 Ko encore occupés ici. La place se libère toute seule au plus tard le "))
        assertTrue(a.shown().contains("tout de suite si tu vides la corbeille"))
        assertTrue(a.shown().contains("bail.pdf"))
    }

    @Test
    fun anEmptyTrashTakesNoRoomOnTheHome() {
        val a = open { it.tagged("fichiers_espace") != null }
        assertTrue(a.shown(), a.shown().contains("Il reste") || a.shown().contains("Android ne dit pas la place"))
        assertNull(a.tagged("fichiers_corbeille"))
    }
}
