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

    private fun actions(vararg apps: String) = JSONArray().apply { apps.forEach { put(JSONObject().put("type", "open_app").put("name", it)) } }

    @Before
    fun setUp() {
        ctx = FakeContext()
        prefs = Prefs(ctx)
        sc = Shortcuts(ctx, onlyTaught = false)
    }

    @Test
    fun keyIgnoresPolitenessAccentsAndName() {
        assertEquals(Shortcuts.key("ouvre la météo"), Shortcuts.key("Daniel, ouvre la meteo s'il te plaît !"))
    }

    /** Apprend une tâche puis la valide (comme un « oui » de l'utilisateur). */
    private fun learnValidated(phrase: String, a: JSONArray) {
        sc.saveLearned(phrase, a)
        sc.validateLearned(phrase)
    }

    @Test
    fun learnAndFind() {
        learnValidated("Ouvre la météo", actions("Météo"))
        assertNotNull(sc.findLearned("ouvre la meteo stp"))
        assertEquals("Météo", sc.summary(sc.learned().single()))
    }

    @Test
    fun summaryNamesAppsAndButtonsNeverTechnicalWords() {
        val steps = actions("Radio").put(JSONObject().put("type", "scroll")).put(JSONObject().put("type", "tap").put("label", "Direct"))
        learnValidated("Ouvre la radio en direct", steps)
        assertEquals("Radio › Je fais défiler › Direct", sc.summary(sc.learned().single()))
    }

    @Test
    fun learnedTaskIsPendingAndNeverReplayedUntilValidated() {
        assertTrue(sc.saveLearned("Ouvre la météo", actions("Météo")))
        assertNull(sc.findLearned("ouvre la météo"))
        assertTrue(sc.learned().isEmpty())
        assertEquals(1, sc.pendingLearned().size)
        assertTrue(sc.validateLearned("ouvre la meteo"))
        assertNotNull(sc.findLearned("ouvre la météo"))
        assertTrue(sc.pendingLearned().isEmpty())
    }

    @Test
    fun rejectPendingOnlyTouchesPending() {
        learnValidated("ouvre la météo", actions("Météo"))
        sc.saveLearned("ouvre les messages", actions("Messages"))
        sc.saveLearned("ouvre la calculatrice", actions("Calculatrice"))
        assertEquals(1, sc.rejectPending("ouvre les messages"))
        assertEquals(listOf("ouvre la calculatrice"), sc.pendingLearned().map { Shortcuts.key(it.phrase) })
        assertEquals(1, sc.rejectPending())
        assertTrue(sc.pendingLearned().isEmpty())
        assertEquals(1, sc.learned().size)
    }

    @Test
    fun pendingExpiresAfterSevenDays() {
        sc.saveLearned("ouvre la météo", actions("Météo"))
        assertEquals(0, sc.expirePending(System.currentTimeMillis() + 6 * 86_400_000L))
        assertEquals(1, sc.expirePending(System.currentTimeMillis() + 8 * 86_400_000L))
        assertTrue(sc.pendingLearned().isEmpty())
    }

    @Test
    fun unclearGoalsAreNotLearned() {
        for (g in listOf(
            "météo", "quelle heure est-il ?", "qu'est-ce que tu vois", "bonjour Daniel ça va", "euh bon",
            "fais ça", "envoie-le", "refais la même chose", "ouvre le", "comment ouvrir WhatsApp", "fais pareil"
        )) {
            assertFalse(g, Shortcuts.isClearGoal(g))
            assertFalse(g, sc.saveLearned(g, actions("X")))
        }
        assertTrue(sc.pendingLearned().isEmpty())
        assertTrue(Shortcuts.isClearGoal("Euh, envoie un message à Paul disant j'arrive"))
        assertEquals("Envoie un message à Paul", Shortcuts.cleanPhrase("euh, envoie un message à Paul."))
    }

    @Test
    fun nonReplayableActionsAreNotLearned() {
        val byId = JSONArray().put(JSONObject().put("type", "tap").put("id", 4))
        val byXy = JSONArray().put(JSONObject().put("type", "tap_xy").put("x", 10).put("y", 10))
        val noLabel = JSONArray().put(JSONObject().put("type", "tap"))
        for (a in listOf(byId, byXy, noLabel)) assertFalse(sc.saveLearned("ouvre les réglages wifi", a))
        assertTrue(sc.saveLearned("ouvre les réglages wifi", JSONArray().put(JSONObject().put("type", "tap").put("label", "Wi-Fi"))))
    }

    @Test
    fun migrationMakesOldTasksPendingExceptPinned() {
        val fresh = FakeContext()
        val arr = JSONArray()
            .put(JSONObject().put("phrase", "ouvre la météo").put("actions", actions("A")).put("last", 5L))
            .put(JSONObject().put("phrase", "appelle maman").put("actions", actions("B")).put("pinned", true))
        fresh.getSharedPreferences("shortcuts", 0).edit().putString("learned", arr.toString()).apply()
        val s = Shortcuts(fresh, onlyTaught = false)
        assertEquals(listOf("appelle maman"), s.learned().map { it.phrase })
        assertEquals(listOf("ouvre la météo"), s.pendingLearned().map { it.phrase })
        assertNull(s.findLearned("ouvre la météo"))
        // La migration n'a lieu qu'une fois : une tâche validée ensuite le reste
        s.validateLearned("ouvre la météo")
        assertNotNull(Shortcuts(fresh, onlyTaught = false).findLearned("ouvre la météo"))
    }

    @Test
    fun learnTasksOffDoesNotLearn() {
        prefs.learnTasks = false
        sc.saveLearned("ouvre la météo", actions("Météo"))
        assertTrue(sc.learned().isEmpty())
    }

    @Test
    fun relearningKeepsPin() {
        learnValidated("ouvre la météo", actions("Météo"))
        sc.setLearnedPinned("ouvre la météo", true)
        sc.saveLearned("ouvre la meteo", actions("Météo", "Paris"))
        val l = sc.learned().single()
        assertTrue(l.pinned)
        assertFalse(l.pending)
        assertEquals(2, l.actions.length())
    }

    @Test
    fun capAt60KeepsPinned() {
        learnValidated("tache epinglee", actions("A"))
        sc.setLearnedPinned("tache epinglee", true)
        for (i in 1..70) learnValidated("tache numero $i", actions("X$i"))
        val l = sc.learned()
        assertEquals(60, l.size)
        assertTrue(l.any { Shortcuts.key(it.phrase) == "tache epinglee" })
        assertTrue(l.any { Shortcuts.key(it.phrase) == "tache numero 70" })
    }

    @Test
    fun forgetAllKeepsPinned() {
        learnValidated("ouvre a garder", actions("A"))
        learnValidated("ouvre a oublier", actions("B"))
        sc.setLearnedPinned("ouvre a garder", true)
        sc.forgetLearned()
        assertEquals(listOf("ouvre a garder"), sc.learned().map { Shortcuts.key(it.phrase) })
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
        learnValidated("ouvre la météo", actions("Météo"))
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
        learnValidated("ouvre la météo", actions("Météo"))
        assertEquals(1, sc.learned().size)
    }
}
