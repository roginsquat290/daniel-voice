package com.daniel.voice

import com.daniel.voice.testutil.FakeContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ShortcutsTest {

    private lateinit var ctx: FakeContext
    private lateinit var prefs: Prefs
    private lateinit var sc: Shortcuts

    private fun actions(vararg apps: String) = JSONArray().apply { apps.forEach { put(JSONObject().put("type", "open_app").put("app", it)) } }

    @Before
    fun setUp() {
        ctx = FakeContext()
        prefs = Prefs(ctx)
        sc = Shortcuts(ctx)
    }

    @Test
    fun keyIgnoresPolitenessAccentsAndName() {
        assertEquals(Shortcuts.key("ouvre la météo"), Shortcuts.key("Daniel, ouvre la meteo s'il te plaît !"))
    }

    @Test
    fun learnAndFind() {
        sc.saveLearned("Ouvre la météo", actions("Météo"))
        assertNotNull(sc.findLearned("ouvre la meteo stp"))
        assertEquals("Météo", sc.summary(sc.learned().single()))
    }

    @Test
    fun learnTasksOffDoesNotLearn() {
        prefs.learnTasks = false
        sc.saveLearned("ouvre la météo", actions("Météo"))
        assertTrue(sc.learned().isEmpty())
    }

    @Test
    fun relearningKeepsPin() {
        sc.saveLearned("ouvre la météo", actions("Météo"))
        sc.setLearnedPinned("ouvre la météo", true)
        sc.saveLearned("ouvre la meteo", actions("Météo", "Paris"))
        val l = sc.learned().single()
        assertTrue(l.pinned)
        assertEquals(2, l.actions.length())
    }

    @Test
    fun capAt60KeepsPinned() {
        sc.saveLearned("tache epinglee", actions("A"))
        sc.setLearnedPinned("tache epinglee", true)
        for (i in 1..70) sc.saveLearned("tache numero $i", actions("X$i"))
        val l = sc.learned()
        assertEquals(60, l.size)
        assertTrue(l.any { it.phrase == "tache epinglee" })
        assertTrue(l.any { it.phrase == "tache numero 70" })
    }

    @Test
    fun forgetAllKeepsPinned() {
        sc.saveLearned("a garder", actions("A"))
        sc.saveLearned("a oublier", actions("B"))
        sc.setLearnedPinned("a garder", true)
        sc.forgetLearned()
        assertEquals(listOf("a garder"), sc.learned().map { it.phrase })
        sc.forgetLearned(keepPinned = false)
        assertTrue(sc.learned().isEmpty())
    }

    @Test
    fun pruneStaleForgetsOldUnpinnedOnly() {
        prefs.memoryForgetDays = 30
        val old = System.currentTimeMillis() - 40 * 86_400_000L
        val arr = JSONArray()
            .put(JSONObject().put("phrase", "vieille").put("actions", actions("A")).put("last", old))
            .put(JSONObject().put("phrase", "vieille gardee").put("actions", actions("B")).put("last", old).put("pinned", true))
            .put(JSONObject().put("phrase", "recente").put("actions", actions("C")).put("last", System.currentTimeMillis()))
            .put(JSONObject().put("phrase", "sans date").put("actions", actions("D")))
        ctx.getSharedPreferences("shortcuts", 0).edit().putString("learned", arr.toString()).apply()
        assertEquals(1, sc.pruneStale())
        assertEquals(setOf("vieille gardee", "recente", "sans date"), sc.learned().map { it.phrase }.toSet())
        assertTrue(sc.learned().first { it.phrase == "sans date" }.lastUsed > 0)
    }

    @Test
    fun pruneDisabledByDefault() {
        assertEquals(0, prefs.memoryForgetDays)
        assertEquals(0, sc.pruneStale())
    }

    @Test
    fun aliasesLifecycle() {
        sc.setAlias("Bonne nuit", "mode silencieux puis éteins la lampe")
        assertEquals("mode silencieux puis éteins la lampe", sc.alias("bonne nuit !"))
        sc.setAliasPinned("bonne nuit", true)
        assertTrue(sc.aliasList().single().pinned)
        assertTrue(sc.aliasList().single().lastUsed > 0)
        assertTrue(sc.removeAlias("Bonne nuit"))
        assertFalse(sc.removeAlias("Bonne nuit"))
        assertNull(sc.alias("bonne nuit"))
    }

    @Test
    fun pruneStaleForgetsOldAliases() {
        prefs.memoryForgetDays = 10
        sc.setAlias("vieux", "ouvre la météo")
        sc.setAlias("garde", "ouvre la météo")
        sc.setAliasPinned("garde", true)
        val meta = JSONObject()
            .put("vieux", JSONObject().put("last", System.currentTimeMillis() - 20 * 86_400_000L))
            .put("garde", JSONObject().put("pinned", true).put("last", 1L))
        ctx.getSharedPreferences("shortcuts", 0).edit().putString("alias_meta", meta.toString()).apply()
        assertEquals(1, sc.pruneStale())
        assertEquals(setOf("garde"), sc.aliases().keys)
    }

    @Test
    fun recordUseAveragesDuration() {
        sc.saveLearned("ouvre la météo", actions("Météo"))
        sc.recordUse("ouvre la météo", 3000)
        sc.recordUse("ouvre la météo", 6000)
        val l = sc.learned().single()
        assertEquals(2, l.uses)
        assertEquals(4000L, l.avgMs)
    }

    @Test
    fun corruptedStorageDoesNotCrash() {
        ctx.getSharedPreferences("shortcuts", 0).edit().putString("learned", "{pas du json").putString("aliases", "[").apply()
        assertTrue(sc.learned().isEmpty())
        assertTrue(sc.aliases().isEmpty())
        sc.saveLearned("ouvre la météo", actions("Météo"))
        assertEquals(1, sc.learned().size)
    }
}
