package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pasapasdev.guidage.testutil.FakeContext

class KnacksTest {
    private val ctx = FakeContext()
    private val k get() = Knacks(ctx)
    private fun tap(vararg l: String) = l.map { TaskStep(TaskStep.Kind.TAP, it) }

    @Test
    fun keptFoundRenamedForgotten() {
        assertTrue(k.keep("Écrire à Marie", tap("Marie", "Message")))
        assertEquals("Marie › Message", k.find("ecrire a marie")!!.summary)
        assertTrue(k.keep("écrire à Marie", tap("Marie"))); assertEquals("le même nom remplace", 1, k.all().single().steps.size)
        k.forget("Écrire à marie"); assertTrue(k.all().isEmpty())
    }

    @Test
    fun aGestureWithoutANameIsNotKept() {
        assertFalse(k.keep("toucher là", listOf(TaskStep(TaskStep.Kind.TAP, x = 500, y = 300))))
        assertFalse(k.keep("toucher là", emptyList())); assertFalse(k.keep(" ", tap("Marie")))
    }

    @Test
    fun aDamagedFileDoesNotCrash() {
        ctx.getSharedPreferences("tours", 0).edit().putString("liste", "{pas du json").apply()
        assertTrue(k.all().isEmpty())
    }
}
