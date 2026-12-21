package com.daniel.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowLooper

/** Écrans ajoutés en 1.8.2 : création, reprise, recréation et fermeture sans plantage. */
@RunWith(RobolectricTestRunner::class)
class NewScreensSmokeTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    /** Robolectric n'a pas de stockage partagé par défaut : Environment.isExternalStorageManager() planterait. */
    @Before fun storage() {
        ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_MOUNTED)
        ShadowEnvironment.addExternalDir(java.io.File(ctx.cacheDir, "sdcard").apply { mkdirs() }.absolutePath)
    }

    private fun <T : Activity> cycle(cls: Class<T>, intent: Intent? = null) {
        val i = intent ?: Intent(ctx, cls)
        val c = Robolectric.buildActivity(cls, i).setup()
        ShadowLooper.idleMainLooper()
        Thread.sleep(150)
        ShadowLooper.idleMainLooper()
        c.pause().resume()
        c.recreate()
        ShadowLooper.idleMainLooper()
        Thread.sleep(150)
        ShadowLooper.idleMainLooper()
        assertFalse(c.get().isFinishing)
        c.pause().stop().destroy()
        Thread.sleep(100)
        ShadowLooper.idleMainLooper()
    }

    @Test fun fileManagerHome() = cycle(FileManagerActivity::class.java)

    @Test fun fileManagerFolder() = cycle(
        FileManagerActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), FileManagerActivity::class.java).putExtra("path", "Pictures/Rangé par Daniel")
    )

    @Test fun fileManagerHistoryEmpty() = cycle(
        FileManagerActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), FileManagerActivity::class.java).putExtra("history", true).putExtra("undo_last", true)
    )

    @Test
    fun fileManagerHistoryWithEntries() {
        val move = StorageHistory.Entry(
            "e1", System.currentTimeMillis() - 60_000, "range les captures", "Captures", "move",
            listOf(StorageHistory.FileRecord(null, "capture.png", "DCIM/Screenshots/", "Pictures/Rangé par Daniel/", null, 1234, "image/png", true, StorageHistory.OK))
        )
        val del = StorageHistory.Entry(
            "e2", System.currentTimeMillis() - 120_000, "supprime les vieux apk", "APK", "delete",
            listOf(StorageHistory.FileRecord("content://media/external/file/1", "vieux.apk", "Download/", null, null, 999, "application/vnd.android.package-archive", false, StorageHistory.TRASHED))
        )
        StorageHistory.add(ctx, del)
        StorageHistory.add(ctx, move)
        assertTrue(StorageHistory.load(ctx).size == 2)
        cycle(
            FileManagerActivity::class.java,
            Intent(ctx, FileManagerActivity::class.java).putExtra("history", true).putExtra("entry", "e1").putExtra("undo_last", true)
        )
    }

    @Test fun networkActivity() = cycle(NetworkActivity::class.java)

    @Test fun networkActivityDataSection() = cycle(
        NetworkActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), NetworkActivity::class.java).putExtra(NetworkActivity.EXTRA_ACTION, "data")
    )

    @Test fun healthOptimizerSection() = cycle(
        HealthActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), HealthActivity::class.java).putExtra(HealthActivity.EXTRA_SECTION, HealthActivity.SECTION_OPTIMIZE)
    )

    @Test
    fun fileManagerOpenFromBackgroundAddsNewTask() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        FileManagerActivity.openHistory(app)
        val i = shadowOf(app).nextStartedActivity
        assertTrue(i != null && i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun networkOpenFromBackgroundAddsNewTask() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        NetworkActivity.open(app)
        val i = shadowOf(app).nextStartedActivity
        assertTrue(i != null && i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
