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
        for (s in listOf("every day at 25, turn off the sound", "every day at 10 20 30, turn off the sound")) assertNull(s, rule(s))
        // Sans heure, le réflexe existe : l'écran la demandera
        assertEquals(Kind.TIME to "", rule("every day, turn off the sound")?.let { it.kind to it.param })
    }

    /** L'action est gardée en français, telle que [RuleActions] la comprend, mais ce qui s'affiche reste ce que la personne a écrit. */
    @Test
    fun theActionKeepsItsWords() {
        assertEquals("ouvre Spotify", rule("When I plug in my headphones, open Spotify")?.command)
        assertEquals("open Spotify", rule("When I plug in my headphones, open Spotify")?.shown)
        assertEquals("ce qu'il faut dire n'est pas traduit", RuleActions.SAY + "take your pills", rule("Every day at 8 am, say take your pills")?.command)
        assertEquals("un rappel reste à l'écran", RuleActions.SHOW + "Take my pills", rule("Every day at 8 am, remind me to take my pills")?.command)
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
    fun theOtherTriggers() {
        for ((s, want) in listOf(
            "When the battery reaches 80 percent, let me know" to "BATTERY_ABOVE 80 NOTIFY", "When I unplug my headphones, stop the music" to "HEADPHONES_OFF COMMAND coupe la musique",
            "When I get out of the car, turn the sound on" to "BLUETOOTH_OFF voiture COMMAND remets le son", "When I miss a call from Paul, let me know" to "MISSED_CALL Paul NOTIFY", "Let me know when I miss a call" to "MISSED_CALL NOTIFY",
            "When a stranger sends me a link, let me know" to "UNKNOWN_LINK NOTIFY", "When a message contains urgent, read it to me" to "KEYWORD urgent READ", "When I open WhatsApp, set the volume to 80" to "APP_OPENED WhatsApp COMMAND mets le volume a 80",
            "Set the volume to 80 when I open WhatsApp" to "APP_OPENED WhatsApp COMMAND mets le volume a 80", "When my phone goes silent, let me know" to "SILENT NOTIFY", "When I unlock my phone in the morning, tell me the date" to "UNLOCK COMMAND dis moi la date",
            "Every Sunday at 6 pm, show me how to call Paul on video" to "TIME 18:00 COMMAND montre:call Paul on video", "When I plug in my phone, set the ringer to full" to "CHARGER_ON COMMAND mets la sonnerie a 100",
            "When a message mentions a parcel, tell me not to tap the link" to "KEYWORD parcel COMMAND dis:don't tap the link", "When a text is about my delivery, let me know" to "KEYWORD delivery NOTIFY", "When the battery is full, tell me to unplug the charger" to "BATTERY_FULL COMMAND dis:unplug the charger",
            "When the ringer is off, let me know" to "SILENT NOTIFY", "If my phone doesn't ring anymore, let me know" to "SILENT NOTIFY", "When the sound is turned off, let me know" to "SILENT NOTIFY"
        )) assertEquals(s, want, said(s))
    }

    /** Plusieurs actions se suivent, mais un texte à rappeler ne se coupe pas. */
    @Test
    fun severalActions() {
        rule("When I plug in my headphones, play music and set the volume to 40")!!.let { assertEquals(listOf("mets de la musique", "mets le volume a 40"), it.actions) }
        rule("Every evening at 10, turn on silent mode then turn off the flashlight")!!.let { assertEquals(listOf("mets le silencieux", "eteins la lampe"), it.actions) }
        rule("Every day at 8 am, remind me to take my keys and open the windows")!!.let { assertEquals(listOf(RuleActions.SHOW + "Take my keys and open the windows"), it.actions) }
    }

    @Test
    fun whatIsNotAReflexIsNot() {
        for (s in listOf("", "send a photo", "when", "When the battery is full", "every day at 8 am", "Every 5 minutes, turn off the sound", "What is the capital of France?", "When the sky is blue, let me know")) assertNull(s, rule(s))
    }

    @Test
    fun itIsDescribedInEnglish() {
        for (s in Automations.EXAMPLES) { val r = rule(s); assertTrue(s, r != null); Automations.describe(r!!).let { assertFalse("$s : $it", Regex("\\b(quand|alors|dis|le|la|les|je)\\b").containsMatchIn(it.lowercase())) } }
    }
}
