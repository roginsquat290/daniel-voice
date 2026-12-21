package com.daniel.voice

import com.daniel.voice.OverlayGeometry.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OverlayGeometryTest {

    private val rawW = 1280
    private val rawH = 720

    /** Coins d'une ligne horizontale dans l'image redressée (haut-gauche, haut-droit, bas-droit, bas-gauche). */
    private fun quad(l: Float, t: Float, r: Float, b: Float) = floatArrayOf(l, t, r, t, r, b, l, b)

    /** Point redressé -> tampon brut (inverse de rawToUpright), pour simuler des coins rendus en brut. */
    private fun uprightToRaw(x: Float, y: Float, rot: Int): Pair<Float, Float> = when (rot) {
        90 -> y to (rawH - x)
        180 -> (rawW - x) to (rawH - y)
        270 -> (rawW - y) to x
        else -> x to y
    }

    private fun toRaw(q: FloatArray, rot: Int) = FloatArray(8).also { o ->
        for (i in 0 until 4) {
            val (x, y) = uprightToRaw(q[2 * i], q[2 * i + 1], rot); o[2 * i] = x; o[2 * i + 1] = y
        }
    }

    @Test
    fun rawToUprightIsInverseForAllRotations() {
        for (rot in listOf(0, 90, 180, 270)) {
            val (uw, uh) = OverlayGeometry.uprightSize(rawW, rawH, rot)
            val (rx, ry) = uprightToRaw(10f, 20f, rot)
            val (x, y) = OverlayGeometry.rawToUpright(rx, ry, rawW, rawH, rot)
            assertEquals(10f, x, 0.01f); assertEquals(20f, y, 0.01f)
            assertTrue(uw > 0 && uh > 0)
        }
    }

    @Test
    fun topLeftBoxLandsTopLeftWithHorizontalText() {
        for (rot in listOf(0, 90, 180, 270)) {
            val (uw, uh) = OverlayGeometry.uprightSize(rawW, rawH, rot)
            // Écran dans le même sens que l'image redressée (portrait pour 90/270, paysage pour 0/180)
            val (vw, vh) = if (uw < uh) 1080 to 2400 else 2400 to 1080
            val up = quad(20f, 30f, 220f, 60f)
            val box = Box(20f, 30f, 220f, 60f)
            // Coins déjà redressés, ou rendus dans le tampon brut : même résultat
            for (corners in listOf(up, toRaw(up, rot))) {
                val c = OverlayGeometry.uprightCorners(corners, box, rawW, rawH, rot)
                val g = OverlayGeometry.geometry(c, box)!!
                assertEquals("rot $rot angle", 0f, g.angle, 0.5f)
                assertEquals(200f, g.w, 1f); assertEquals(30f, g.h, 1f)
                val m = OverlayGeometry.fillCenter(uw, uh, vw, vh)
                val sx = m.x(g.cx); val sy = m.y(g.cy)
                assertTrue("rot $rot x=$sx", sx < vw * 0.3f)
                assertTrue("rot $rot y=$sy", sy < vh * 0.15f)
            }
        }
    }

    @Test
    fun reproducesScreenshotWhenCornersAreRawAndFixesIt() {
        // Portrait, rotation 90 : coins bruts d'une ligne horizontale -> sans correction, angle -90 (texte de bas en haut)
        val up = quad(40f, 600f, 600f, 640f)
        val raw = toRaw(up, 90)
        val broken = OverlayGeometry.geometry(raw, null)!!
        assertEquals(90f, abs(broken.angle), 0.5f) // vertical (de bas en haut avant normalisation)
        assertTrue(broken.cx > 600f) // poussé à droite : c'était le symptôme
        val fixed = OverlayGeometry.geometry(OverlayGeometry.uprightCorners(raw, Box(40f, 600f, 600f, 640f), rawW, rawH, 90), null)!!
        assertEquals(0f, fixed.angle, 0.5f)
        assertEquals(320f, fixed.cx, 1f); assertEquals(620f, fixed.cy, 1f)
        // Sans cadre englobant : on garde la version qui tient dans l'image redressée (720 x 1280)
        val low = toRaw(quad(40f, 1000f, 600f, 1040f), 90)
        val noBox = OverlayGeometry.geometry(OverlayGeometry.uprightCorners(low, null, rawW, rawH, 90), null)!!
        assertEquals(0f, noBox.angle, 0.5f)
    }

    @Test
    fun frameVoteDetectsRawCoordinates() {
        assertTrue(OverlayGeometry.frameLooksRaw(listOf(-90f, -88f, 89f, -90f), 90))
        assertFalse(OverlayGeometry.frameLooksRaw(listOf(0f, 2f, -1f, 0f), 90))
        assertFalse(OverlayGeometry.frameLooksRaw(listOf(-90f, -90f, -90f), 0))
    }

    @Test
    fun fillCenterMatchesPreviewViewCrop() {
        // Image 720 x 1280 sur écran 1080 x 2400 : échelle 1,875, bords gauche et droit rognés
        val m = OverlayGeometry.fillCenter(720, 1280, 1080, 2400)
        assertEquals(1.875f, m.scale, 0.001f)
        assertEquals((1080 - 720 * 1.875f) / 2f, m.ox, 0.01f)
        assertEquals(0f, m.oy, 0.01f)
        assertEquals(540f, m.x(360f), 0.01f)
        assertEquals(1200f, m.y(640f), 0.01f)
    }

    @Test
    fun angleIsNormalisedAndSmallTiltIgnored() {
        assertEquals(0f, OverlayGeometry.normAngle(180f), 0.01f)
        assertEquals(-10f, OverlayGeometry.normAngle(170f), 0.01f)
        val g = OverlayGeometry.geometry(floatArrayOf(0f, 0f, 100f, 3f, 100f, 23f, 0f, 20f), null)!!
        assertEquals(0f, g.angle, 0.01f)
    }

    @Test
    fun unionCoversAllLinesOfParagraph() {
        val a = OverlayGeometry.Geo(100f, 100f, 200f, 20f, 0f)
        val b = OverlayGeometry.Geo(90f, 125f, 180f, 20f, 0f)
        val u = OverlayGeometry.union(listOf(a, b))!!
        assertEquals(0f, u.angle, 0.01f)
        assertEquals(0f, u.cx - u.w / 2, 0.5f)
        assertEquals(90f, u.cy - u.h / 2, 0.5f)
        assertEquals(135f, u.cy + u.h / 2, 0.5f)
    }

    @Test
    fun cardsNeverOverlapAndStayOnScreen() {
        val cards = listOf(Box(0f, 100f, 300f, 200f), Box(50f, 150f, 350f, 260f), Box(400f, 120f, 600f, 180f), Box(0f, 950f, 300f, 1050f))
        val s = OverlayGeometry.avoidOverlaps(cards, 1000f, 4f)
        val placed = cards.mapIndexed { i, c -> Box(c.left, c.top + s[i], c.right, c.bottom + s[i]) }
        for (i in placed.indices) for (j in placed.indices) if (i < j) {
            val a = placed[i]; val b = placed[j]
            val ov = minOf(a.right, b.right) > maxOf(a.left, b.left) && minOf(a.bottom, b.bottom) > maxOf(a.top, b.top)
            assertFalse("$a / $b", ov)
        }
        assertTrue(placed.all { it.top >= 0f && it.bottom <= 1000f + 0.01f })
        assertEquals(0f, s[2], 0.01f) // carte sans voisine : pas bougée
        assertTrue(abs(s[1]) > 0f)
    }
}
