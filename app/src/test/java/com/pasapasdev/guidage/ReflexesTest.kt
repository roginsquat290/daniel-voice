package com.pasapasdev.guidage

import com.pasapasdev.guidage.Automations.Act
import com.pasapasdev.guidage.Automations.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Un réflexe écrit en anglais : la condition et l'action dans l'ordre que l'on veut, et l'heure comme on la dit. */
class ReflexesTest {

    @Before fun english() { Lang.now = Lang.ENGLISH; Lang.phone = Lang.ENGLISH }
    @After fun french() { Lang.now = Lang.FRENCH; Lang.phone = Lang.FRENCH }

    private fun rule(s: String) = Automations.read(s)
    private fun said(s: String) = rule(s)?.let { "${it.kind} ${it.param} ${it.act} ${it.command}".trim().replace(Regex(" +"), " ") }

    @Test
    fun theTwoHalvesComeInAnyOrder() {
        for (s in listOf("When the battery is full, let me know", "let me know when the battery is full", "Tell me when my phone is fully charged")) rule(s).let { assertEquals(s, Kind.BATTERY_FULL to Act.NOTIFY, it?.kind to it?.act) }
        assertEquals("MESSAGE_FROM Paul READ", said("When Paul texts me, read me his message"))
        assertEquals("MESSAGE_FROM Paul READ", said("read me the message when Paul writes to me"))
    }

    @Test
    fun theHourIsReadAsItIsSaid() {
        mapOf(
            "every day at 10 pm, turn on do not disturb" to "22:00", "every evening at 8, turn on do not disturb" to "20:00", "every morning at 7:30, turn the sound on" to "07:30", "every day at 10pm, turn off the sound" to "22:00",
            "every day at 12 am, turn off the sound" to "00:00", "every day at noon, tell me the time" to "12:00", "every day at midnight, turn off the sound" to "00:00", "every night at 9:15, turn on silent mode" to "21:15", "every day at 20:45, tell me the date" to "20:45",
            "every day at 2 pm, tell me the time" to "14:00", "every day at 2 p.m., tell me the time" to "14:00", "every night at 1, turn off the sound" to "01:00", "every day at 8 in the evening, turn off the sound" to "20:00", "every day at 8 in the morning say hello" to "08:00"
        ).forEach { (s, hour) -> assertEquals(s, Kind.TIME to hour, rule(s)?.let { it.kind to it.param }) }
        for (s in listOf("every day at 25, turn off the sound", "every day, turn off the sound", "every day at 10 20 30, turn off the sound")) assertNull(s, rule(s))
    }

    /** L'action est gardée en français, telle que [RuleActions] la comprend, mais ce qui s'affiche reste ce que la personne a écrit. */
    @Test
    fun theActionKeepsItsWords() {
        assertEquals("ouvre Spotify", rule("When I plug in my headphones, open Spotify")?.command)
        assertEquals("open Spotify", rule("When I plug in my headphones, open Spotify")?.shown)
        assertEquals("ce qu'il faut dire n'est pas traduit", RuleActions.SAY + "take your pills", rule("Every day at 8 am, say take your pills")?.command)
        assertEquals(RuleActions.SAY + "take my pills", rule("Every day at 8 am, remind me to take my pills")?.command)
        assertEquals("mets le volume a 40", rule("When I get home, set the volume to 40")?.command)
        assertEquals("mets le silencieux", rule("when the battery is low, put the phone on silent")?.command)
    }

    @Test
    fun aRelativeWithoutANameIsAsked() {
        val r = rule("When my daughter texts me, read me her message")!!
        assertEquals(Kind.MESSAGE_FROM to Act.READ, r.kind to r.act)
        assertTrue(Automations.unnamed(r))
        assertFalse(Automations.unnamed(rule("When Paul texts me, read me his message")!!))
    }

    @Test
    fun whatIsNotAReflexIsNot() {
        for (s in listOf("", "send a photo", "when", "When the battery is full", "every day at 8 am", "What is the capital of France?", "When the sky is blue, let me know")) assertNull(s, rule(s))
    }

    @Test
    fun itIsDescribedInEnglish() {
        for (s in Automations.EXAMPLES) { val r = rule(s); assertTrue(s, r != null); Automations.describe(r!!).let { assertFalse("$s : $it", Regex("\\b(quand|alors|dis|le|la|les|je)\\b").containsMatchIn(it.lowercase())) } }
    }
}
