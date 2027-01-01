package com.pasapasdev.guidage

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Le pas à pas en anglais : l'endroit est mesuré, le bouton est retrouvé dans la phrase, comme en français (GuideTextTest). */
class GuideTextEnglishTest {

    @Before fun english() { Lang.now = Lang.ENGLISH; Lang.phone = Lang.ENGLISH }
    @After fun french() { Lang.now = Lang.FRENCH; Lang.phone = Lang.FRENCH }

    private fun place(l: Int, t: Int, r: Int, b: Int, keyboard: Int = 0) = GuideText.place(Zone(l, t, r, b), GuideScreen("x", emptyList(), 1080, 2400, keyboardTop = keyboard))

    @Test
    fun thePlaceAndTheGestureMakeOneSentence() {
        assertEquals("At the bottom right, hold your finger on the microphone to record.", GuideText.with(place(932, 2110, 1064, 2242), "Hold your finger on the microphone to record."))
        assertEquals("At the top of the screen, tap “Marie”.", GuideText.with(place(0, 400, 1080, 600), "Tap “Marie”."))
        assertEquals("Just above the keyboard, on the right, tap the microphone.", GuideText.with(place(932, 1330, 1064, 1462, keyboard = 1478), "Tap the microphone."))
        assertEquals("In the middle of the screen, choose your photo.", GuideText.with(place(440, 1100, 640, 1300), "Choose your photo."))
        assertEquals("une phrase qui commence autrement garde son ordre", "Your photo is ready, tap Send. It's at the bottom right.", GuideText.with(GuideText.expected("bas droite"), "Your photo is ready, tap Send."))
        assertEquals("Tap here.", GuideText.with("", "Tap here."))
    }

    /** Toutes les consignes écrites d'avance commencent par le geste : l'endroit se met devant. */
    @Test
    fun everyKnownRouteReadsWell() {
        val odd = Sentences.ROUTES.flatMap { it.second }.filter { it.act.target }.map { tr(it.say) }.distinct().filter { GuideText.with("At the top", it).startsWith(it) }
        assertEquals(emptyList<String>(), odd)
    }

    /** Ce que l'IA dit de l'endroit quitte la phrase : le téléphone le mesure et le dit lui-même. */
    @Test
    fun whatTheAiSaysOfThePlaceIsTakenOut() {
        fun split(say: String, vararg on: String) = GuideText.placeless(say, on.toList())
        mapOf(
            "Hold your finger on the microphone at the bottom right to record." to ("Hold your finger on the microphone to record." to "bas droite"),
            "Tap the three dots, at the top right." to ("Tap the three dots." to "haut droite"),
            "At the top right, tap the three dots." to ("Tap the three dots." to "haut droite"),
            "Tap the paperclip located at the bottom of the screen." to ("Tap the paperclip." to "bas"),
            "Tap your profile in the top left corner of the screen." to ("Tap your profile." to "haut gauche"),
            "Tap your picture in the upper right-hand corner." to ("Tap your picture." to "haut droite"),
            "Tap the circle in the middle of the screen to film." to ("Tap the circle to film." to ""),
            "Tap the magnifying glass at the top (it searches everywhere)." to ("Tap the magnifying glass (it searches everywhere)." to "haut"),
            "Tap Send at the bottom, on the right." to ("Tap Send." to "bas droite"),
            "Tap the arrow, right at the bottom." to ("Tap the arrow." to "bas"),
            "Tap + at the bottom right to add." to ("Tap + to add." to "bas droite")
        ).forEach { (say, want) -> assertEquals(say, want, split(say)) }
        assertEquals("rien d'autre que l'endroit : la phrase habituelle", "" to "bas droite", split("Tap at the bottom right."))
        // Par rapport à autre chose, ou le nom d'un bouton : cela aide vraiment, et reste
        listOf("Tap the arrow to the right of the field.", "Tap the button in the middle of the video.", "Tap your name at the top of the list.", "Tap “Keep at the top”.", "Tap on the right arrow.", "Tap the left arrow.")
            .forEach { assertEquals(it, it to "", split(it)) }
        assertEquals("le nom du bouton ne change pas", "Tap Pin at the top." to "", split("Tap Pin at the top.", "Pin at the top"))
    }

    /** L'IA oublie parfois de nommer le bouton à part. */
    @Test
    fun theButtonIsFoundInTheSentence() {
        mapOf(
            "Hold your finger on the microphone to record." to "microphone", "Keep your finger on the mic, then speak." to "mic", "Tap and hold the microphone icon." to "microphone", "Press and hold the green microphone button." to "microphone",
            "Tap the paperclip." to "paperclip", "Tap the three dots to open the menu." to "three dots", "Tap the small magnifying glass." to "magnifying glass", "Tap on the paperclip icon." to "paperclip",
            "Tap “New group” to start." to "New group", "Tap \"Settings\"." to "Settings", "Tap Gallery." to "Gallery", "Tap New chat to write." to "New chat", "Tap the Calls tab." to "Calls", "Tap the green arrow." to "green arrow",
            "Tap the Send button." to "Send",
            // L'utilisateur choisit
            "Hold your finger on the message." to "", "Tap the photo you want." to "", "Tap your chat with Marie." to "", "Tap the contact to call." to "", "Press and hold the photo to delete." to "",
            // Rien de clair
            "Tap the green button." to "", "Tap here." to "", "Here is the rest." to "", "" to ""
        ).forEach { (say, name) -> assertEquals(say, name, GuideText.named(say)) }
        listOf("mic", "paperclip", "magnifying glass", "three dots", "green arrow").zip(listOf("Voice message", "Attach", "Search", "More options", "Send")).forEach { (drawn, read) ->
            assertTrue("« $drawn » est « $read » : ${GuideMatch.name(drawn, read)}", GuideMatch.name(drawn, read) >= GuideMatch.SURE)
        }
    }

    @Test
    fun aStepFromTheAi() {
        val s = GuideStep.of(JSONObject("""{"do":"long","at":"bottom right","say":"Hold your finger on the microphone at the bottom right to record."}"""))!!
        assertEquals(listOf("microphone"), s.on)
        assertEquals("bas droite", s.at)
        assertEquals("Hold your finger on the microphone to record.", s.say)
        assertTrue("un micro : on parle avant de relâcher", s.located && s.talks)
        val r = Route()
        listOf(s, GuideStep.of(JSONObject("""{"do":"tap","on":["Send"],"say":"Release to send."}"""))!!, GuideStep.of(JSONObject("""{"do":"end","say":"Your message is sent."}"""))!!).forEach { r.add(it) }
        assertEquals("« Release to send » est la fin de l'appui", listOf(Act.LONG, Act.END), r.steps().map { it.act })
    }

    /** Guidâge parle une langue, le téléphone une autre : l'IA nomme les boutons tels qu'ils sont écrits. */
    @Test
    fun theAiNamesTheButtonsOfThePhone() {
        fun says(vararg words: String) { val p = GuideAi.PROMPT; words.forEach { assertTrue("$it dans : ${p.take(700)}", it in p) } }
        says("whose apps are in English", """"on":["Attach"],"at":"bottom right","say":"Tap the paper clip."""", "Always answer in English")
        Lang.phone = Lang.FRENCH; says("whose apps are in French", """"on":["Joindre","Attach"]""")
        Lang.now = Lang.FRENCH; says("dont les applications sont en français", """"on":["Joindre","Attach"],"at":"bas droite","say":"Touche le trombone."""")
        Lang.phone = Lang.ENGLISH; says("dont les applications sont en anglais", """"on":["Attach"],"at":"bas droite"""")
    }
}
