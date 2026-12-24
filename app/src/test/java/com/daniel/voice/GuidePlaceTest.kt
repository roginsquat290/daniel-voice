package com.daniel.voice

import com.daniel.voice.GuidePlace.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La consigne se lit à côté de l'endroit à toucher, sans jamais le cacher. */
class GuidePlaceTest {
    private val w = 1000
    private val h = 420

    private fun at(zone: Zone?, bottom: Int = 2320) = GuidePlace.of(zone, w, h, 1080, 90, bottom, 60, 30)
    private fun covers(a: GuidePlace.At, z: Zone) = Zone(a.x, a.y, a.x + w, a.y + h).overlap(z) > 0f

    @Test
    fun besideThePlaceAndNeverOverIt() {
        for (y in 90..2200 step 35) for (x in listOf(0, 450, 940)) {
            val z = Zone(x, y, x + 130, y + 130)
            val a = at(z)
            assertTrue("$z : $a", !covers(a, z) && a.y >= 90 && a.y + h <= 2320 && a.x >= 30 && a.x + w <= 1050)
            assertTrue("tout près : $z, $a", a.side != Side.EDGE && (if (a.side == Side.BELOW) a.y - z.bottom else z.top - a.y - h) == 60)
        }
        assertEquals("en haut de l'écran, dessous", Side.BELOW, at(Zone(0, 100, 130, 230)).side)
        assertEquals("en bas, au-dessus : la main ne la cache pas", Side.ABOVE, at(Zone(0, 2100, 130, 2230)).side)
    }

    @Test
    fun aboveTheKeyboard() {
        val field = Zone(20, 1300, 900, 1430)
        val a = at(field, bottom = 1480)
        assertTrue("$a", a.side == Side.ABOVE && a.y + h <= 1480 && !covers(a, field))
    }

    @Test
    fun withoutAPlaceOrWithoutRoom() {
        assertEquals("rien à entourer : en bas", GuidePlace.At(40, 1900, Side.EDGE), at(null))
        val page = Zone(0, 200, 1080, 2300) // toute la page
        val a = at(page)
        assertTrue("$a", a.side == Side.EDGE && a.y >= 90 && a.y + h <= 2320)
        assertEquals("paysage : à côté", Side.BESIDE, GuidePlace.of(Zone(100, 200, 400, 900), 900, 700, 2400, 60, 1000, 60, 30).side)
    }
}
