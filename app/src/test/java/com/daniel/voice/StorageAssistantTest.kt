package com.daniel.voice

import com.daniel.voice.testutil.JvmHacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageAssistantTest {

    private var nextId = 1L
    private val day = 86_400_000L
    private fun file(name: String, rel: String, size: Long, type: Int = 0, ageDays: Int = 1, mime: String = "") =
        StorageAssistant.FileItem(
            nextId++, JvmHacks.fakeUri(), name, null, rel, size, mime, type,
            System.currentTimeMillis() - ageDays * day
        )

    @Test
    fun parseRulesTargetsAndOps() {
        val s1 = StorageAssistant.parseRules("supprime les vieilles captures d'écran")!!
        assertEquals("delete", s1.op); assertEquals("screenshots", s1.target); assertEquals(90, s1.olderThanDays)

        val s2 = StorageAssistant.parseRules("range mes photos par année")!!
        assertEquals("move", s2.op); assertEquals("images", s2.target); assertEquals("year", s2.groupBy)

        val s3 = StorageAssistant.parseRules("trouve les gros fichiers de plus de 500 Mo")!!
        assertEquals("list", s3.op); assertEquals("large", s3.target); assertEquals(500, s3.minSizeMb)

        val s4 = StorageAssistant.parseRules("supprime les téléchargements de plus de 2 mois")!!
        assertEquals("downloads", s4.target); assertEquals(60, s4.olderThanDays)

        val s5 = StorageAssistant.parseRules("range les photos de 2023 dans un dossier Vacances")!!
        assertEquals(2023, s5.year); assertEquals("Vacances", s5.destination)

        assertEquals("duplicates", StorageAssistant.parseRules("supprime les doublons")!!.target)
        assertEquals("apk", StorageAssistant.parseRules("efface les apk")!!.target)
        assertNull(StorageAssistant.parseRules("quel temps fait-il"))
    }

    @Test
    fun duplicatesKeepOldestOriginal() {
        val a = file("IMG_1.jpg", "DCIM/Camera/", 50_000, 1, ageDays = 10)
        val b = file("IMG_1 (1).jpg", "Download/", 50_000, 1, ageDays = 2)
        val c = file("IMG_1-copie.jpg", "Pictures/", 50_000, 1, ageDays = 1)
        val other = file("IMG_2.jpg", "DCIM/Camera/", 50_000, 1)
        val small = file("x.txt", "Download/", 100)
        val smallCopy = file("x (1).txt", "Download/", 100)
        val groups = StorageAssistant.duplicateGroups(listOf(c, b, a, other, small, smallCopy))
        assertEquals(1, groups.size)
        assertEquals(a, groups[0].first())
        assertEquals(3, groups[0].size)
    }

    @Test
    fun deleteAllIsDowngradedToList() {
        val idx = StorageAssistant.FileIndex(listOf(file("a.mp4", "Movies/", 10_000_000, 3)), true)
        val plan = StorageAssistant.build(StorageAssistant.Spec("delete", "all"), idx)
        assertEquals("list", plan.spec.op)
    }

    @Test
    fun moveNeverTouchesAndroidFolder() {
        val idx = StorageAssistant.FileIndex(
            listOf(
                file("a.pdf", "Android/data/com.x/files/", 10_000, mime = "application/pdf"),
                file("b.pdf", "Download/", 10_000, mime = "application/pdf")
            ), true
        )
        val plan = StorageAssistant.build(StorageAssistant.Spec("move", "documents", groupBy = "type"), idx)
        assertEquals(listOf("b.pdf"), plan.steps.map { it.item.name })
        assertEquals("Documents/Rangé par Daniel/PDF/", plan.steps.single().destRelPath)
    }

    @Test
    fun deleteDuplicatesNeverSelectsTheOriginal() {
        val a = file("IMG_1.jpg", "DCIM/Camera/", 50_000, 1, ageDays = 10)
        val b = file("IMG_1 (1).jpg", "Download/", 50_000, 1, ageDays = 2)
        val plan = StorageAssistant.build(StorageAssistant.Spec("delete", "duplicates"), StorageAssistant.FileIndex(listOf(a, b), true))
        assertEquals(listOf(b), plan.steps.map { it.item })
    }

    @Test
    fun olderThanFilter() {
        val idx = StorageAssistant.FileIndex(
            listOf(
                file("Screenshot_1.png", "Pictures/Screenshots/", 1000, 1, ageDays = 200),
                file("Screenshot_2.png", "Pictures/Screenshots/", 1000, 1, ageDays = 5)
            ), true
        )
        val plan = StorageAssistant.build(StorageAssistant.Spec("delete", "screenshots", olderThanDays = 90), idx)
        assertEquals(listOf("Screenshot_1.png"), plan.steps.map { it.item.name })
        assertNotNull(plan.title)
        assertTrue(plan.title.contains("3 mois"))
    }

    @Test
    fun destinationsAreGroupedUnderDanielFolder() {
        val shot = file("Screenshot_1.png", "DCIM/Screenshots/", 1000, 1, ageDays = 1)
        val plan = StorageAssistant.build(StorageAssistant.Spec("move", "screenshots", groupBy = "month"), StorageAssistant.FileIndex(listOf(shot), true))
        val month = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.FRANCE).format(java.util.Date(shot.modified))
        assertEquals("Pictures/Rangé par Daniel/Captures $month/", plan.steps.single().destRelPath)
        assertTrue(plan.explanation.contains("Rangé par Daniel"))

        assertEquals("Movies/Rangé par Daniel/Vidéos 2025/", StorageAssistant.destinationFor("Movies", "Vidéos", "year", "2025", null))
        assertEquals("Pictures/Rangé par Daniel/Vacances 2023-07/", StorageAssistant.destinationFor("Pictures", "Photos", "month", "2023-07", "Vacances"))
        assertEquals("Documents/Rangé par Daniel/APK/", StorageAssistant.destinationFor("Documents", "Documents", "type", "APK", null))

        // déjà rangé : rien à refaire
        val again = file("Screenshot_1.png", "Pictures/Rangé par Daniel/Captures $month/", 1000, 1, ageDays = 1)
        assertTrue(StorageAssistant.build(StorageAssistant.Spec("move", "screenshots", groupBy = "month"), StorageAssistant.FileIndex(listOf(again), true)).steps.isEmpty())
    }

    @Test
    fun sortedByDanielIncludesLegacyFolders() {
        assertTrue(StorageAssistant.isSortedByDaniel("Pictures/Rangé par Daniel/Captures 2026-12/"))
        assertTrue(StorageAssistant.isSortedByDaniel("DCIM/Screenshots/2026-12/"))
        assertTrue(StorageAssistant.isSortedByDaniel("Download/PDF/"))
        assertTrue(!StorageAssistant.isSortedByDaniel("DCIM/Camera/"))
        assertTrue(!StorageAssistant.isSortedByDaniel("Download/"))
    }

    @Test
    fun whereTextNamesFoldersAndAlbums() {
        val t = StorageAssistant.whereText(listOf("Pictures/Rangé par Daniel/Captures 2026-12/", null))
        assertTrue(t.contains("Stockage interne > Pictures > Rangé par Daniel > Captures 2026-12"))
        assertTrue(t.contains("« Captures 2026-12 »"))
    }
}
