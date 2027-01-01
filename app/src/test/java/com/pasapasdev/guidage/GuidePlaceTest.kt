package com.pasapasdev.guidage

import com.pasapasdev.guidage.GuidePlace.At
import com.pasapasdev.guidage.GuidePlace.Kind
import com.pasapasdev.guidage.GuidePlace.Thing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La carte de « Montre-moi comment » ne cache ni l'endroit à toucher, ni, tant qu'il est inconnu, un bouton qui pourrait être le bon. */
class GuidePlaceTest {

    /** Un téléphone de 393 dp de large (Xiaomi, 1080 x 2400), avec les trois boutons d'Android. */
    private val dp = 2.75f
    private val width = 1080
    private val height = 2400
    private val room = Zone(33, 110, 1047, 2246)
    private val w = 1014
    private val h = 420

    private fun card(zone: Zone? = null, at: String = "", next: Zone? = null, free: Boolean = false, long: Boolean = false) = GuideCard("Touche.", zone = zone, at = at, next = next, free = free, long = long)
    private fun place(c: GuideCard, things: List<Thing> = emptyList(), now: At? = null, stay: Float = GuidePlace.STAY, room: Zone = this.room) = GuidePlace.of(c, things, w, h, room, dp, now, stay)
    private fun At.zone() = Zone(x, y, x + w, y + h)
    private fun covers(a: At, z: Zone) = a.zone().overlap(z) > 0f
    private fun inside(a: At, room: Zone = this.room) = a.x >= room.left && a.y >= room.top && a.x + w <= room.right && a.y + h <= room.bottom

    private fun button(label: String, l: Int, t: Int, r: Int, b: Int) = Spot(label, Zone(l, t, r, b), clickable = true)
    private fun screen(vararg s: Spot, keyboard: Int = 0) = GuideScreen("com.exemple", s.toList(), width, height, keyboardTop = keyboard)

    /** Une conversation : des boutons en haut, des messages, et en bas de quoi écrire. */
    private val mic = button("Message vocal", 932, 2110, 1064, 2242)
    private fun chat(messages: Int = 7) = screen(
        button("Retour", 0, 90, 110, 240), button("Appel vidéo", 640, 90, 780, 240), button("Appel vocal", 780, 90, 920, 240), button("Plus d'options", 920, 90, 1060, 240),
        *Array(messages) { k -> Spot("Message $k", Zone(30, 1960 - 250 * k, 800, 2160 - 250 * k), long = true) },
        button("Émoji", 20, 2110, 130, 2242), Spot("Message", Zone(130, 2110, 640, 2242), clickable = true, editable = true), button("Joindre", 640, 2110, 770, 2242), button("Appareil photo", 770, 2110, 900, 2242), mic
    )

    // ------------------------------------------------------------------ l'endroit est connu

    @Test
    fun closeToThePlaceAndNeverOverIt() {
        for (y in 110..2110 step 35) for (x in listOf(0, 450, 940)) {
            val z = Zone(x, y, x + 130, y + 130)
            val a = place(card(z))
            assertTrue("$z : $a", !covers(a, z) && inside(a))
            assertTrue("tout près : $z, $a", GuidePlace.far(a.zone(), z) in 24 * dp - 1..24 * dp + 9 * dp)
        }
        assertTrue("en haut de l'écran, dessous", place(card(Zone(0, 120, 130, 250))).y > 250)
        assertTrue("en bas, au-dessus : la main ne la cache pas", place(card(Zone(0, 2000, 130, 2130))).y < 2000)
    }

    @Test
    fun aboveTheKeyboard() {
        val room = Zone(33, 110, 1047, 1478)
        val field = Zone(20, 1300, 900, 1430)
        val a = place(card(field), room = room)
        assertTrue("$a", inside(a, room) && !covers(a, field) && a.y < field.top)
    }

    @Test
    fun aPlaceAsBigAsThePage() {
        val page = Zone(0, 200, 1080, 2300)
        assertTrue(inside(place(card(page))))
        // Paysage : la carte se met à côté
        val wide = GuidePlace.of(card(Zone(100, 200, 400, 900)), emptyList(), 1000, 600, Zone(33, 60, 2367, 1000), dp)
        assertTrue("$wide", wide.x >= 400)
    }

    @Test
    fun theNextButtonStaysVisibleToo() {
        val album = Zone(40, 1500, 340, 1800)
        val near = place(card(album))
        val next = Zone(700, near.y + 40, 900, near.y + 200)
        assertTrue("elle serait dessus", covers(near, next))
        val a = place(card(album, next = next))
        assertTrue("$a", !covers(a, next) && !covers(a, album))
    }

    /** Un doigt qui reste sur le micro : WhatsApp montre un cadenas juste au-dessus. */
    @Test
    fun roomIsLeftAboveAFingerThatStays() {
        val a = place(card(mic.zone, long = true), GuidePlace.things(chat()))
        assertTrue("$a", mic.zone.top - (a.y + h) >= 100 * dp)
        assertTrue("sans aller trop loin : $a", mic.zone.top - (a.y + h) <= 170 * dp)
        assertTrue("un simple toucher : tout près", mic.zone.top - (place(card(mic.zone), GuidePlace.things(chat())).y + h) <= 40 * dp)
    }

    // ------------------------------------------------------------------ l'endroit n'est pas encore connu

    /** Le cas signalé : la consigne parle du micro, Guidâge ne l'a pas reconnu, et la carte était posée dessus. */
    @Test
    fun anUnknownPlaceIsNeverUnderTheCard() {
        for (messages in 0..7) {
            val s = chat(messages)
            for (at in listOf("", "bas droite", "haut", "bas")) {
                val a = place(card(at = at), GuidePlace.things(s))
                s.spots.filter { it.clickable }.forEach { assertFalse("« ${it.label} » sous la carte ($messages messages, « $at ») : $a", covers(a, it.zone)) }
            }
        }
    }

    /** Rien de lisible à l'écran (jeu, image) : la carte évite au moins le coin dont parle l'IA. */
    @Test
    fun theExpectedCornerStaysFree() {
        assertFalse(covers(place(card(at = "bas droite")), Zone(940, 2110, 1047, 2242)))
        assertFalse(covers(place(card(at = "haut droite")), Zone(940, 110, 1047, 240)))
        val nowhere = place(card())
        assertTrue("sans rien savoir : loin des barres de boutons, $nowhere", nowhere.y > 500 && nowhere.y + h < 2000)
    }

    @Test
    fun whereTheUserChoosesTheCardHidesTheLeast() {
        val list = screen(*Array(9) { k -> button("Personne $k", 0, 250 + 210 * k, 1080, 460 + 210 * k) })
        assertTrue("une liste commence par le haut", place(card(free = true), GuidePlace.things(list)).y > 1500)
    }

    // ------------------------------------------------------------------ bouger peu

    @Test
    fun itOnlyMovesForAReason() {
        val things = GuidePlace.things(chat())
        val now = At(33, 900)
        assertEquals("rien d'important dessous : elle reste", now, place(card(), things, now))
        assertFalse("sur la barre du message : elle s'écarte", covers(place(card(), things, At(33, 1826)), mic.zone))
        val z = Zone(400, 1000, 600, 1100)
        assertFalse("sur l'endroit à toucher : elle s'écarte", covers(place(card(z), things, now), z))
        // Un endroit vient d'être trouvé tout en haut : elle le rejoint au lieu de rester en bas
        val top = Zone(0, 420, 1080, 580)
        assertTrue(GuidePlace.far(place(card(top), things, At(33, 1500), GuidePlace.JOIN).zone(), top) < 40 * dp)
    }

    /** Déplacée d'un doigt, elle reste là, sauf si elle cache ce qu'il faut toucher. */
    @Test
    fun theUserMayPutItElsewhere() {
        val things = GuidePlace.things(chat())
        val his = At(33, 300)
        assertEquals(his, place(card(mic.zone), things, his, GuidePlace.HELD))
        assertFalse(covers(place(card(Zone(500, 400, 700, 500)), things, his, GuidePlace.HELD), Zone(500, 400, 700, 500)))
    }

    // ------------------------------------------------------------------ ce que l'écran montre

    @Test
    fun buttonsAreToldFromContent() {
        val kinds = GuidePlace.things(chat()).groupBy { it.kind }.mapValues { it.value.size }
        assertEquals(mapOf(Kind.BUTTON to 8, Kind.ITEM to 7, Kind.FIELD to 1), kinds)
        val album = screen(button("Retour", 0, 90, 110, 240), *Array(18) { k -> button("Photo $k", 360 * (k % 3), 300 + 360 * (k / 3), 360 * (k % 3) + 350, 650 + 360 * (k / 3)) })
        assertEquals("les photos d'un album ne sont pas des boutons à part", 1, GuidePlace.things(album).count { it.kind == Kind.BUTTON })
        val talk = GuidePlace.things(chat()).filter { it.kind == Kind.ITEM }
        assertTrue("le dernier message compte plus que les anciens", talk.maxBy { it.zone.cy }.worth > talk.minBy { it.zone.cy }.worth)
        assertTrue("sous le clavier, rien à protéger", GuidePlace.things(screen(button("Bas", 0, 2000, 200, 2200), keyboard = 1500)).isEmpty())
    }
}
