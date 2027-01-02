package com.pasapasdev.guidage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pour Google Play, une appli qui propose un rappel de médicament est une appli de santé, réservée aux comptes d'entreprise (docs/play/DECLARATIONS.md). */
class IdeasPlayTest {
    @Test
    fun noIdeaIsAboutHealth() {
        val all = ReflexIdeas.ALL.flatMap { t -> listOf(t.name) + t.ideas.flatMap { listOf(it.name) + it.rule.actions } }
        assertTrue("la documentation en annonce plus de vingt", ReflexIdeas.ALL.sumOf { it.ideas.size } > 20)
        for (s in all) assertFalse(s, ReflexAi.health(s) || Regex("sant[ée]|boire|marcher|sport|poids|sommeil", RegexOption.IGNORE_CASE).containsMatchIn(s))
    }
}
