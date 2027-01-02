package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import android.media.AudioManager
import com.pasapasdev.guidage.RuleActions.Do

/** Une action est comprise à la création, ou refusée : jamais devinée. */
class RuleActionsTest {

    /** « Mes gouttes » est à rappeler, « envoie un message » est un ordre que Guidâge ne sait pas suivre. */
    @Test
    fun anOrderIsNotSomethingToRemember() {
        for (s in listOf("envoie un message à Paul", "ferme WhatsApp", "ouvre la porte du garage", "reply to Paul", "don't ring")) assertTrue(s, RuleActions.orders(s))
        for (s in listOf("mes gouttes", "prendre le pain", "anniversaire de Léa", "water the plants")) assertFalse(s, RuleActions.orders(s))
    }

    private fun p(s: String) = RuleActions.parse(TextUtil.norm(s).replace(Regex("['-]"), " "), { n -> "voir mes commandes".takeIf { n == it } }, { n -> "Spotify".takeIf { n == "spotify" } })

    @Test
    fun knownActions() {
        assertTrue(p("mets de la musique") is Do.Play); assertTrue(p("lance ma playlist") is Do.Play); assertTrue(p("coupe la musique") is Do.Pause)
        for ((t, m) in listOf("mets le silencieux" to AudioManager.RINGER_MODE_SILENT, "mets le téléphone en silencieux" to AudioManager.RINGER_MODE_SILENT, "passe en mode silencieux" to AudioManager.RINGER_MODE_SILENT,
            "mets le vibreur" to AudioManager.RINGER_MODE_VIBRATE, "remets le son" to AudioManager.RINGER_MODE_NORMAL, "désactive le silencieux" to AudioManager.RINGER_MODE_NORMAL)) assertEquals(t, m, (p(t) as? Do.Ring)?.mode)
        assertEquals(true, (p("active ne pas déranger") as Do.Quiet).on); assertEquals(false, (p("désactive le mode ne pas déranger") as Do.Quiet).on)
        assertEquals(30, (p("mets le volume à 30") as Do.Volume).percent); assertEquals(50, (p("baisse le son à 50 pour cent") as Do.Volume).percent)
        assertEquals(true, (p("allume la lampe torche") as Do.Torch).on); assertEquals(false, (p("éteins la lampe") as Do.Torch).on)
        assertEquals(RuleActions.What.TIME, (p("dis-moi l'heure") as Do.Tell).what); assertEquals(RuleActions.What.DATE, (p("dis-moi la date") as Do.Tell).what)
        assertEquals(RuleActions.What.BATTERY, (p("dis-moi le niveau de la batterie") as Do.Tell).what)
        assertEquals("Spotify", (p("ouvre Spotify") as Do.Open).app)
        assertEquals("voir mes commandes", (p("fais voir mes commandes") as Do.Redo).knack); assertEquals("voir mes commandes", (p("voir mes commandes") as Do.Redo).knack)
        assertEquals("prendre mon parapluie", (p("dis-moi de prendre mon parapluie") as Do.Speak).text)
    }

    @Test
    fun whatIsNotUnderstoodIsRefused() {
        for (t in listOf("réponds-lui que j'arrive", "envoie un message à Marie", "mets le volume à 300", "ouvre Inconnue", "appelle maman", "supprime ses messages", "fais le ménage")) assertNull(t, p(t))
    }

    /** Ce que l'écran promet est compris. */
    @Test
    fun whatIsPromisedWorks() {
        for (t in listOf("coupe la musique", "remets le son", "désactive ne pas déranger", "éteins la lampe", "dis-moi la batterie")) assertTrue(t, p(t) != null)
        Automations.EXAMPLES.forEach { e -> Automations.parse(TextUtil.norm(e))!!.let { r -> assertTrue(e, r.act != Automations.Act.COMMAND || p(r.command) != null) } }
    }
}
