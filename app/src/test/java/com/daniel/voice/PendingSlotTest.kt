package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une seule commande écrite attend le micro : la seconde est refusée, jamais écrasante. */
class PendingSlotTest {
    @Test
    fun secondOfferIsRefusedUntilTaken() {
        val slot = PendingSlot<String>()
        assertTrue(slot.offer("mets un réveil à 7 heures"))
        assertFalse(slot.offer("appelle Paul"))
        assertEquals("mets un réveil à 7 heures", slot.take())
        assertNull(slot.take())
        assertTrue(slot.offer("appelle Paul"))
    }
}
