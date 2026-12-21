package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DanielTrashTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun setup(): Pair<File, File> {
        val trash = tmp.newFolder("trash")
        val docs = tmp.newFolder("docs")
        return trash to File(docs, "lettre.pdf").apply { writeText("contenu") }
    }

    @Test
    fun moveThenRestoreKeepsFile() {
        val (trash, src) = setup()
        val item = DanielTrash.moveToTrash(trash, src, now = 1_000L)
        assertNotNull(item)
        assertFalse(src.exists())
        assertEquals(1, DanielTrash.list(trash).size)
        val back = DanielTrash.restore(trash, item!!.id)
        assertEquals(src.absolutePath, back?.absolutePath)
        assertEquals("contenu", src.readText())
        assertTrue(DanielTrash.list(trash).isEmpty())
    }

    @Test
    fun restoreDoesNotOverwrite() {
        val (trash, src) = setup()
        val item = DanielTrash.moveToTrash(trash, src)!!
        src.writeText("nouveau")
        val back = DanielTrash.restore(trash, item.id)!!
        assertEquals("lettre (restauré).pdf", back.name)
        assertEquals("nouveau", src.readText())
    }

    @Test
    fun purgeOnlyAfterThirtyDays() {
        val (trash, src) = setup()
        val item = DanielTrash.moveToTrash(trash, src, now = 0L)!!
        assertEquals(0, DanielTrash.purgeExpired(trash, now = DanielTrash.KEEP_MS - 1))
        assertEquals(1, DanielTrash.list(trash).size)
        assertEquals(1, DanielTrash.purgeExpired(trash, now = item.expiresAt))
        assertTrue(DanielTrash.list(trash).isEmpty())
    }

    @Test
    fun deleteForeverRemovesOnlyThatItem() {
        val (trash, src) = setup()
        val other = File(src.parentFile, "photo.jpg").apply { writeText("x") }
        val a = DanielTrash.moveToTrash(trash, src)!!
        DanielTrash.moveToTrash(trash, other)!!
        assertTrue(DanielTrash.deleteForever(trash, a.id))
        assertEquals(listOf("photo.jpg"), DanielTrash.list(trash).map { it.name })
        assertNull(DanielTrash.restore(trash, a.id))
    }

    @Test
    fun refusesFolderAndTrashContent() {
        val (trash, _) = setup()
        assertNull(DanielTrash.moveToTrash(trash, tmp.newFolder("dossier")))
        assertNull(DanielTrash.moveToTrash(trash, File(trash, "x.txt").apply { writeText("x") }))
    }
}
