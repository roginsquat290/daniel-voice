package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageHistoryTest {

    private val day = 86_400_000L

    private fun moveEntry(time: Long = 1_000L) = StorageHistory.Entry(
        "op1", time, "range mes captures par mois", "Ranger les captures d'écran", "move",
        listOf(
            StorageHistory.FileRecord("content://media/external/images/media/1", "Screenshot_1.png", "DCIM/Screenshots/",
                "Pictures/Rangé par Daniel/Captures 2026-12/", null, 1234, "image/png", true, StorageHistory.OK),
            StorageHistory.FileRecord("content://media/external/images/media/2", "Screenshot_2.png", "DCIM/Screenshots/",
                "Pictures/Rangé par Daniel/Captures 2026-12/", "Screenshot_2 (1).png", 99, "image/png", true, StorageHistory.OK),
            StorageHistory.FileRecord("content://media/external/images/media/3", "Screenshot_3.png", "DCIM/Screenshots/",
                "Pictures/Rangé par Daniel/Captures 2026-12/", null, 10, "image/png", true, StorageHistory.FAILED)
        )
    )

    @Test
    fun jsonRoundTrip() {
        val del = StorageHistory.Entry(
            "op2", 2_000L, "", "Supprimer « a.pdf »", "delete",
            listOf(StorageHistory.FileRecord(null, "a.pdf", "Download/", null, null, 5, "application/pdf", false, StorageHistory.DELETED)),
            undoneAt = 0, restoredAt = 7
        )
        val list = listOf(moveEntry(), del)
        val back = StorageHistory.fromJson(StorageHistory.toJson(list))
        assertEquals(list, back)
        assertTrue(StorageHistory.fromJson("pas du json").isEmpty())
        assertTrue(StorageHistory.fromJson(null).isEmpty())
    }

    @Test
    fun undoPlanMovesOnlySuccessfulFilesBack() {
        val plan = StorageHistory.undoPlan(moveEntry())
        assertEquals(listOf(0, 1), plan.map { it.index })
        assertEquals("DCIM/Screenshots/", plan[0].to)
        assertEquals("Pictures/Rangé par Daniel/Captures 2026-12/", plan[0].from)
        // le fichier renommé par Android est retrouvé sous son nouveau nom
        assertEquals("Screenshot_2 (1).png", plan[1].name)
    }

    @Test
    fun applyUndoMarksFilesAndEmptiesPlan() {
        val e = StorageHistory.applyUndo(moveEntry(), mapOf(0 to true, 1 to false), now = 5_000L)
        assertEquals(StorageHistory.UNDONE, e.files[0].result)
        assertEquals(StorageHistory.UNDO_FAILED, e.files[1].result)
        assertEquals(5_000L, e.undoneAt)
        assertTrue(StorageHistory.undoPlan(e).isEmpty())
        // le fichier remis en place n'est plus signalé comme rangé ; celui qui a échoué l'est toujours
        val touched = StorageHistory.touchedIndex(listOf(e))
        assertEquals(setOf(StorageHistory.key("Pictures/Rangé par Daniel/Captures 2026-12/", "Screenshot_2 (1).png")), touched.keys)
    }

    /** Un document supprimé garde le numéro sous lequel la Corbeille de Daniel le connaît, une photo l'adresse qu'Android lui donne. */
    @Test
    fun aDeletedFileIsFoundInTheRightTrash() {
        fun rec(uri: String, media: Boolean) = StorageHistory.FileRecord(uri, "a", "Download/", null, null, 1, "", media, StorageHistory.TRASHED)
        val e = StorageHistory.Entry("op4", 0L, "", "Supprimer", "delete", listOf(rec("corbeille:t12_3", false), rec("content://media/external/images/media/9", true)))
        val back = StorageHistory.fromJson(StorageHistory.toJson(listOf(e))).single()
        assertEquals(listOf("t12_3", null), back.files.map { StorageHistory.binId(it) })
        assertEquals("les deux peuvent revenir", listOf(0, 1), StorageHistory.restorePlan(back, now = day))
    }

    @Test
    fun restorePlanOnlyWithin30Days() {
        val e = StorageHistory.Entry(
            "op3", 0L, "", "Supprimer", "delete",
            listOf(
                StorageHistory.FileRecord("content://media/external/images/media/9", "a.jpg", "DCIM/Camera/", null, null, 1, "image/jpeg", true, StorageHistory.TRASHED),
                StorageHistory.FileRecord(null, "b.pdf", "Download/", null, null, 1, "application/pdf", false, StorageHistory.DELETED)
            )
        )
        assertEquals(listOf(0), StorageHistory.restorePlan(e, now = 10 * day))
        assertTrue(StorageHistory.restorePlan(e, now = 31 * day).isEmpty())
        assertTrue(StorageHistory.undoPlan(e).isEmpty())
        val r = StorageHistory.applyRestore(e, listOf(0), true, now = 3L)
        assertEquals(StorageHistory.RESTORED, r.files[0].result)
        assertTrue(StorageHistory.restorePlan(r, now = 10 * day).isEmpty())
    }

    @Test
    fun securityScoreReflectsProtection() {
        assertEquals(22, SecurityAdvisor.systemScore(36, false, 0, 7))
        assertEquals(80, SecurityAdvisor.systemScore(36, true, 7, 7))
        assertTrue(SecurityAdvisor.systemScore(36, true, 3, 7) in 31..79)
        assertEquals(100, SecurityAdvisor.systemScore(1, false, 7, 7))
    }
}
