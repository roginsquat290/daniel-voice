package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import com.daniel.voice.testutil.FakeContext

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

    /** De la 1.18 : ce que l'utilisateur a montré reste, ce qu'une IA avait appris seule disparaît. */
    @Test
    fun onlyWhatTheUserShowedIsTakenOver() {
        val old = JSONArray().put(JSONObject().put("phrase", "envoyer la photo").put("actions", TaskStep.json(tap("Envoyer"))).put("pending", false))
            .put(JSONObject().put("phrase", "prévenir la famille").put("actions", TaskStep.json(tap("Famille"))).put("taught", true))
        ctx.getSharedPreferences("shortcuts", 0).edit().putString("learned", old.toString()).apply()
        assertEquals(listOf("prévenir la famille"), k.all().map { it.name })
    }

    @Test
    fun aDamagedFileDoesNotCrash() {
        ctx.getSharedPreferences("shortcuts", 0).edit().putString("learned", "{pas du json").apply()
        assertTrue(k.all().isEmpty())
    }
}
