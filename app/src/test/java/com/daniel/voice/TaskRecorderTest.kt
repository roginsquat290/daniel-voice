package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRecorderTest {

    private fun s(type: String, label: String = "", text: String = "", pkg: String = "app") = TaskRecorder.Step(type, label, text, pkg)

    @Test
    fun recordingIsCleanedUp() {
        val raw = listOf(
            s("open_app", "Uber Eats", pkg = "launcher"),
            s("tap", "Rechercher"), s("tap", "Rechercher"),
            s("type", "Rechercher", "p"), s("type", "Rechercher", "piz"), s("type", "Rechercher", "pizza"),
            s("tap", "Pizza Napoli"),
            s("tap", "Un très long message que l'utilisateur a touché par erreur et qui ne sert pas de bouton du tout"),
            s("type", "Note", ""),
            s("tap", "Commander"),
        )
        val out = TaskRecorder.compact(raw)
        assertEquals(listOf("open_app", "tap", "type", "tap", "tap"), out.map { it.type })
        assertEquals("pizza", out[2].text)
        val a = TaskRecorder.toActions(out)
        assertEquals("Uber Eats", a.getJSONObject(0).getString("name"))
        assertEquals("Rechercher", a.getJSONObject(2).getString("label"))
        assertTrue(Shortcuts.isReplayable(a))
        assertEquals("ouvrir Uber Eats, toucher Rechercher, écrire « pizza », toucher Pizza Napoli, toucher Commander", TaskRecorder.summary(out))
    }
}
