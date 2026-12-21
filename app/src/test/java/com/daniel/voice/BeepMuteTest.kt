package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeepMuteTest {
    private class FakeAudio(var muted: Boolean) {
        val calls = mutableListOf<Boolean>()
        val beep = BeepMute({ muted }, { m -> calls += m; muted = m })
    }

    @Test fun mutesThenRestoresWhenSoundWasOn() {
        val a = FakeAudio(false)
        a.beep.mute(); assertTrue(a.muted); assertTrue(a.beep.active)
        a.beep.restore(); assertFalse(a.muted); assertEquals(listOf(true, false), a.calls)
    }

    @Test fun keepsUserMuteIntact() {
        val a = FakeAudio(true) // « coupe le son » déjà demandé
        a.beep.mute(); a.beep.restore()
        assertTrue(a.muted); assertTrue(a.calls.isEmpty())
    }

    @Test fun secondMuteInSameSessionDoesNotForgetState() {
        val a = FakeAudio(false)
        a.beep.mute(); a.beep.mute() // relance avant le rétablissement
        a.beep.restore()
        assertFalse(a.muted); assertEquals(listOf(true, false), a.calls)
    }

    @Test fun restoreIsIdempotent() {
        val a = FakeAudio(false)
        a.beep.mute(); a.beep.restore(); a.beep.restore()
        assertEquals(listOf(true, false), a.calls)
    }

    @Test fun errorWhileReadingStateNeverMutes() {
        val calls = mutableListOf<Boolean>()
        val b = BeepMute({ throw SecurityException() }, { calls += it })
        b.mute(); b.restore()
        assertTrue(calls.isEmpty())
    }
}
