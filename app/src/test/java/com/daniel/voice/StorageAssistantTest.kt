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

    @Test
    fun aiUnderstandsComplexRequests() {
        val raw = """Voici : {"summary":"Ranger les photos de 2024 par mois sauf WhatsApp, puis supprimer les vieux PDF",
            "question":null,"actions":[
            {"op":"delete","target":"documents","olderThanDays":365,"extensions":[".PDF"],"groupBy":null},
            {"op":"move","target":"images","year":2024,"groupBy":"month","exclude":["whatsapp"],"destination":"Photos/2024!"},
            {"op":"list","target":"large"}]}"""
        val u = StorageAssistant.parseAiJson(raw)!!
        assertTrue(u.summary.startsWith("Ranger"))
        assertNull(u.question)
        // On range d'abord, on supprime ensuite ; la simple recherche est écartée
        assertEquals(listOf(listOf("move"), listOf("delete")), u.steps.map { st -> st.map { it.op } })
        val move = u.steps[0][0]
        assertEquals(2024, move.year); assertEquals(listOf("whatsapp"), move.exclude); assertEquals("Photos2024", move.destination)
        val del = u.steps[1][0]
        assertEquals(listOf("pdf"), del.extensions); assertEquals("none", del.groupBy)
    }

    @Test
    fun aiQuestionAndOldFormat() {
        val q = StorageAssistant.parseAiJson("""{"summary":"","question":"Quelles photos veux-tu ranger ?","actions":[]}""")!!
        assertTrue(q.steps.isEmpty()); assertEquals("Quelles photos veux-tu ranger ?", q.question)
        val old = StorageAssistant.parseAiJson("""{"op":"move","target":"screenshots","groupBy":"month"}""")!!
        assertEquals("screenshots", old.steps.single().single().target)
        assertNull(StorageAssistant.parseAiJson("pas de json"))
        assertNull(StorageAssistant.parseAiJson("""{"actions":[]}"""))
    }

    @Test
    fun newFiltersAndMergedPlans() {
        val wa = file("IMG-WA0001.jpg", "Pictures/WhatsApp/", 2000, 1, ageDays = 3)
        val cam = file("IMG_1.jpg", "DCIM/Camera/", 3000, 1, ageDays = 3)
        val old = file("IMG_0.jpg", "DCIM/Camera/", 3000, 1, ageDays = 400)
        val pdf = file("cours.pdf", "Download/", 5000, mime = "application/pdf")
        val doc = file("lettre.docx", "Download/", 5000, mime = "application/msword")
        val idx = StorageAssistant.FileIndex(listOf(wa, cam, old, pdf, doc), true)
        val noWa = StorageAssistant.build(StorageAssistant.Spec("move", "images", newerThanDays = 30, exclude = listOf("WhatsApp")), idx)
        assertEquals(listOf("IMG_1.jpg"), noWa.steps.map { it.item.name })
        assertTrue(noWa.title.contains("sauf"))
        val pdfOnly = StorageAssistant.build(StorageAssistant.Spec("delete", "documents", extensions = listOf("pdf")), idx)
        assertEquals(listOf("cours.pdf"), pdfOnly.steps.map { it.item.name })
        val inCamera = StorageAssistant.build(StorageAssistant.Spec("list", "images", folderContains = "camera", maxSizeMb = 1), idx)
        assertEquals(setOf("IMG_1.jpg", "IMG_0.jpg"), inCamera.steps.map { it.item.name }.toSet())
        // Deux actions du même type : un seul plan, sans fichier en double
        val merged = StorageAssistant.buildAll(listOf(
            StorageAssistant.Spec("delete", "documents", extensions = listOf("pdf")),
            StorageAssistant.Spec("delete", "documents")
        ), idx)
        assertEquals(listOf("cours.pdf", "lettre.docx"), merged.steps.map { it.item.name })
        assertEquals(2, merged.specs.size)
        assertEquals("supprimer les documents", StorageAssistant.describe(merged.spec))
    }

    @Test
    fun emptyFoldersAreFoundSafely() {
        val root = java.nio.file.Files.createTempDirectory("stockage").toFile()
        fun dir(p: String) = java.io.File(root, p).apply { mkdirs() }
        dir("Vide")
        dir("Vide2/sous/encore")
        dir("Plein/vide-dedans")
        java.io.File(dir("Plein"), "photo.jpg").writeText("x")
        dir("Download")                 // dossier standard d'Android : jamais proposé
        dir("Download/Ancien")          // mais son sous-dossier vide l'est
        dir("Android/data/com.x")       // jamais touché
        dir(".cache")                   // caché : jamais touché
        val found = StorageAssistant.emptyFolders(root).map { it.relativeTo(root).path }
        assertEquals(listOf("Download/Ancien", "Plein/vide-dedans", "Vide", "Vide2"), found)
        // Rangement ou suppression : la règle locale reconnaît bien des dossiers, pas des fichiers
        assertEquals("empty_folders", StorageAssistant.parseRules("suppression de tous les dossiers vides")!!.target)
        // Suppression : uniquement si le dossier est toujours vide
        java.io.File(java.io.File(root, "Vide2/sous"), "nouveau.txt").writeText("x")
        assertEquals(false, StorageAssistant.deleteEmptyFolder(java.io.File(root, "Vide2")))
        assertTrue(java.io.File(root, "Vide2/sous/nouveau.txt").exists())
        assertTrue(StorageAssistant.deleteEmptyFolder(java.io.File(root, "Vide")))
        assertTrue(!java.io.File(root, "Vide").exists())
        root.deleteRecursively()
    }
}
