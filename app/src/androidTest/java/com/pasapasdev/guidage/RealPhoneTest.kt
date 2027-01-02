package com.pasapasdev.guidage

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Les pas à pas les plus demandés, le bouton « Arrêter », les pages de réglages et chaque écran de Guidâge. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RealPhoneTest : RealPhone() {

    @Test
    fun a_le_controle_de_l_ecran_demarre_et_lit_les_parametres() {
        ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var names = emptyList<String>()
        until(15_000) {
            names = spots().map { it.label }.filter { it.isNotBlank() }
            names.size >= 6
        }
        log("lu dans les Paramètres : ${names.take(20)}")
        assertTrue("Presque rien n'est lu dans les Paramètres : $names", names.size >= 6)
    }

    @Test
    fun b_guide_pour_mettre_une_alarme() = follow("mettre une alarme", "com.google.android.deskclock")

    @Test
    fun c_guide_pour_la_navigation_privee() {
        welcomeScreens("com.android.chrome")
        follow("ouvrir un onglet de navigation privée dans Chrome", "com.android.chrome")
    }

    /** Le contact inventé reste sur le téléphone de Google, effacé après chaque essai. */
    @Test
    fun d_guide_pour_ajouter_un_contact() {
        welcomeScreens("com.google.android.contacts")
        follow("ajouter un contact", "com.google.android.contacts", write = listOf("Essai", "0100000000"))
    }

    /** S'arrête devant « Envoyer », sans y toucher : aucun message ne part. */
    @Test
    fun e_guide_pour_ecrire_un_sms() {
        welcomeScreens("com.google.android.apps.messaging")
        follow("envoyer un SMS", "com.google.android.apps.messaging", write = listOf("0100000000", "Bonjour"), stopAt = "Envoyer") { it.label.filter(Char::isDigit).endsWith("100000000") }
    }

    /** S'arrête devant « Démarrer » : le téléphone ne dit pas forcément où il est. */
    @Test
    fun f_guide_pour_faire_un_itineraire() {
        welcomeScreens("com.google.android.apps.maps")
        follow("faire un itinéraire", "com.google.android.apps.maps", write = listOf("Tour Eiffel"), stopAt = "Démarrer") { it.clickable && it.label.contains("Tour Eiffel", true) && it.label.contains("Paris") }
    }

    @Test
    fun g_guide_pour_modifier_un_contact() { addContact(); follow("modifier un contact", "com.google.android.contacts") { it.label.contains("Essai") } }

    @Test
    fun h_guide_pour_supprimer_un_contact() { addContact(); follow("supprimer un contact", "com.google.android.contacts") { it.label.contains("Essai") } }

    @Test
    fun i_guide_pour_effacer_l_historique() {
        welcomeScreens("com.android.chrome")
        // Sans page visitée, Chrome n'a rien à effacer et ne montre pas le bouton
        ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.example.com/")).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        SystemClock.sleep(6000)
        follow("effacer l'historique dans Chrome", "com.android.chrome")
    }

    @Test
    fun j_guide_pour_chercher_une_video() {
        welcomeScreens("com.google.android.youtube")
        follow("chercher une vidéo sur YouTube", "com.google.android.youtube", write = listOf("jardin"))
    }

    @Test
    fun k_guide_pour_partager_une_photo() {
        addPicture()
        welcomeScreens("com.google.android.apps.photos")
        follow("partager une photo dans Google Photos", "com.google.android.apps.photos") { it.clickable && it.label.startsWith("Photo") && it.label.any(Char::isDigit) }
    }

    @Test
    fun l_guide_pour_supprimer_une_photo() {
        addPicture()
        welcomeScreens("com.google.android.apps.photos")
        follow("supprimer une photo dans Google Photos", "com.google.android.apps.photos") { it.clickable && it.label.startsWith("Photo") && it.label.any(Char::isDigit) }
    }

    /** Sans compte, le Play Store ne va pas plus loin que sa page de connexion : on regarde seulement ce que Guidâge y entoure ou y dit. */
    @Test
    fun m_guide_pour_installer_une_application() = follow("installer une application", STORE, write = listOf("meteo"), stopAt = "Installer") { it.clickable && it.label.contains("météo", true) }

    /** La personne part ailleurs au milieu du guidage : la carte la ramène, et le guidage va au bout. */
    @Test
    fun n_la_personne_se_perd_et_revient() = follow("mettre une alarme", "com.google.android.deskclock", stray = true)

    /** « Arrêter » arrête tout de suite, et la carte disparaît. */
    @Test
    fun o_le_bouton_arreter() {
        val pkg = "com.google.android.deskclock"
        assumeTrue("$pkg n'est pas sur ce téléphone", ctx.packageManager.getLaunchIntentForPackage(pkg) != null)
        val worker = Executors.newSingleThreadExecutor()
        val answer = worker.submit<String> { Hand.guide(ctx, "mettre une alarme") }
        try {
            assertTrue("La carte n'apparaît pas. À l'écran : ${seenNow()}", until(20_000) { onCard("Arrêter") != null })
            SystemClock.sleep(1500)
            val b = onCard("Arrêter")!!
            touch(b.exactCenterX(), b.exactCenterY())
            val end = try { answer.get(5, TimeUnit.SECONDS) } catch (e: Exception) { "rien en 5 secondes : $e" }
            assertTrue("« Arrêter » n'arrête pas : $end", end == GuideText.STOPPED)
            assertTrue("La carte reste à l'écran", until(3000) { onCard("Arrêter") == null })
        } finally { Hand.stop(); worker.shutdownNow() }
    }

    /** Chaque page de réglages promise par l'application existe sur ce téléphone, au lieu de la page générale. */
    @Test
    fun p_les_pages_de_reglages() {
        val missing = ArrayList<String>()
        for (e in SettingsGuide.ENTRIES) {
            if (e.actions.none { Intent(it).resolveActivity(ctx.packageManager) != null }) { missing.add(e.label); continue }
            val opened = Hand.open(ctx, e)
            SystemClock.sleep(1200)
            val here = ui.rootInActiveWindow?.packageName?.toString()
            log("réglage ${e.label} : $here")
            if (!opened || here == null || here == ctx.packageName) missing.add("${e.label} (écran : $here)")
        }
        assertTrue("Pages introuvables sur ${Build.MANUFACTURER} ${Build.MODEL} : $missing", missing.isEmpty())
    }

    @Test
    fun y_chaque_ecran_s_ouvre() = screens(big = false)

    @Test
    fun z_chaque_ecran_s_ouvre_en_grandes_lettres() = screens(big = true)
}
