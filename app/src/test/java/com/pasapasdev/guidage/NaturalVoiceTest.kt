package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Ce que les voix naturelles lisent, comment, et le paquet d'où elles viennent. */
class NaturalVoiceTest {

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun eachSentenceIsSaidOnItsOwn() {
        assertEquals(listOf("Touche « Créer mon adresse »."), NaturalVoice.parts("Touche « Créer mon adresse »."))
        assertEquals(listOf("C'est fini.", "Bravo !", "À demain."), NaturalVoice.parts("C'est fini. Bravo ! À demain."))
        assertEquals("2 sur 4.", NaturalVoice.parts("2 sur 4. Touche la photo.").first())
        assertEquals("une abréviation ne coupe pas", 1, NaturalVoice.parts("Écris l'adresse, la ville, etc. dans ce champ.").size)
        assertEquals("rien que des signes", listOf("…"), NaturalVoice.parts("…"))
    }

    @Test
    fun aLongSentenceStartsSoonAndNothingIsLost() {
        val said = "En haut à droite de l'écran, touche les trois points, puis choisis les paramètres de ton compte pour continuer."
        assertEquals("En haut à droite de l'écran,", NaturalVoice.parts(said).first())
        val long = (1..60).joinToString(" ") { "mot$it" }
        for (t in listOf(said, long, "$long, $long. $said")) {
            assertEquals(t, NaturalVoice.parts(t).joinToString(" "))
            assertTrue(NaturalVoice.parts(t).all { it.length <= 201 })
        }
    }

    @Test
    fun whatIsWrittenBecomesWhatIsSaid() {
        fun fr(t: String) = NaturalVoice.spoken(t, "fr").removePrefix("<fr>").removeSuffix("</fr>").let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC) }
        assertEquals("Il est 10 heures 30.", fr("Il est 10 h 30"))
        assertEquals("Il est 14 heures.", fr("Il est 14h."))
        assertEquals("À 1 heure 15, puis à 21 heures.", fr("À 1h15, puis à 21 h."))
        assertEquals("Ça coûte 1250 euros!", fr("Ça coûte 1\u202F250\u00A0€ !"))
        assertEquals("le 06 39 98 12 34 reste deux par deux", "Appelle le 06 39 98 12 34.", fr("Appelle le 06 39 98 12 34"))
        assertEquals("marie arobase orange.fr.", fr("marie@orange.fr"))
        assertEquals("Bravo!", fr("Bravo 🎉 !"))
        assertFalse("aucune marque ne vient du texte", fr("<en>non</en>").contains('<'))
        assertEquals("<en>Write to marie at orange.fr.</en>", NaturalVoice.spoken("Write to marie@orange.fr", "en"))
    }

    @Test
    fun theSilenceAroundASentenceIsCutAndTheSoundRaised() {
        val wave = FloatArray(NaturalVoice.RATE * 2) { if (it in 20_000..60_000) 0.3f * (if (it % 100 < 50) 1 else -1) else 0.001f }
        val said = NaturalVoice.tidy(wave, 0.5f)
        assertEquals(40_000f + 0.14f * NaturalVoice.RATE + 0.5f * NaturalVoice.RATE, said.size.toFloat(), 10f)
        assertEquals(0.95f, said.max() / 32767f, 0.02f)
        assertEquals("un vrai silence", 0, NaturalVoice.tidy(FloatArray(5000), 0.5f).size)
    }

    // ------------------------------------------------------------------ le paquet

    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()) } } }.toByteArray()
    private fun item(t: String) = VoicePack.Item(t.length.toLong(), MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).joinToString("") { "%02x".format(it) })

    @Test
    fun onlyTheExpectedFilesAreInstalled() {
        val real = VoicePack.files
        val to = File(folder.root, "voix")
        try {
            VoicePack.files = mapOf("a.onnx" to item("bonjour"), "b.bin" to item("voix"))
            fun unpack(vararg files: Pair<String, String>): Boolean {
                val parts = files.toList().chunked(2).mapIndexed { i, f -> File(folder.root, "$i.zip").apply { writeBytes(zip(*f.toTypedArray())) } }
                return VoicePack.unpack(parts, to).also { parts.forEach { it.delete() } }
            }
            assertFalse("un fichier manque", unpack("a.onnx" to "bonjour"))
            assertFalse("un fichier est changé", unpack("a.onnx" to "bonjouR", "b.bin" to "voix"))
            assertFalse("un fichier est trop long", unpack("a.onnx" to "bonjour à tous", "b.bin" to "voix"))
            assertFalse(to.exists())
            assertTrue(unpack("a.onnx" to "bonjour", "../dehors.txt" to "non", "LICENCE.txt" to "licence", "b.bin" to "voix"))
            assertEquals(setOf("a.onnx", "b.bin"), to.list()!!.toSet())
            assertEquals("rien d'autre nulle part", listOf("voix"), folder.root.list()!!.toList())
        } finally { VoicePack.files = real }
    }

    @Test
    fun theVoicesComeFromGuidageItself() {
        assertTrue(VoicePack.URLS.all { it.startsWith("https://raw.githubusercontent.com/roginsquat290/guidage/") })
        assertEquals("dix voix, chacune à sa place", (0..9).toSet(), Reader.entries.map { it.place }.toSet())
        assertNull(Reader.of(""))
    }

    /** Avec le vrai paquet, sur un ordinateur (voir app/build.gradle.kts). Les sons s'écrivent dans le dossier temporaire. */
    @Test
    fun theRealVoicesSpeak() {
        val dir = System.getProperty("guidage.voix")
        assumeTrue("Voix absentes (ajouter -Pvoix et -PvoixMoteur)", dir != null)
        OnnxVoice(File(dir!!)).use { voice ->
            for ((t, r, l) in listOf(Triple("Touche « Créer mon adresse », en haut à droite.", Reader.PAUL, "fr"), Triple("Tap the green button.", Reader.CLAIRE, "en"))) {
                val from = System.nanoTime()
                val pcm = voice.say(t, r, l, 1.1f) { true }!!
                val calc = (System.nanoTime() - from) / 1e9; val sound = pcm.size / NaturalVoice.RATE.toDouble()
                println("$r : %.2f s de voix en %.2f s".format(sound, calc))
                assertTrue("durée : $sound", sound in 1.0..5.0)
                assertTrue("on entend quelque chose", pcm.max() > 20_000)
                File(System.getProperty("java.io.tmpdir"), "voix_${r.name}.raw").outputStream().use { o -> pcm.forEach { s -> o.write(s.toInt()); o.write(s.toInt() shr 8) } }
            }
            assertNull("plus attendue, elle s'arrête", voice.say("Bonjour.", Reader.PAUL, "fr", 1f) { false })
        }
    }
}
