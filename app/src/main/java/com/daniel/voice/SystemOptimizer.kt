package com.daniel.voice

import android.app.UiModeManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ContentResolver
import android.content.Context
import android.content.res.Configuration
import android.location.LocationManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings

/**
 * Logique pure de la liste « Optimiser le système et le matériel » : à partir de mesures ([Snapshot]),
 * chaque point reçoit un état (Bon, À améliorer, Non mesurable), un gain estimé et un bouton.
 * Aucun réglage n'est jamais modifié ici : le bouton ouvre l'écran exact d'Android ou une liste dans Daniel,
 * et c'est l'utilisateur qui change le réglage. Sans dépendance Android : testable sur la JVM.
 */
object OptimizerLogic {

    enum class Status(val label: String) { GOOD("Bon"), IMPROVE("À améliorer"), UNKNOWN("Non mesurable") }

    enum class Gain(val label: String, val points: Int) { LOW("faible", 1), MEDIUM("moyen", 3), HIGH("fort", 6) }

    enum class Group(val label: String) {
        BATTERY("Batterie et écran"), PERFORMANCE("Performances"), STORAGE("Stockage"), THERMAL("Température et charge"),
        RADIOS("Réseau et capteurs"), NOTIFS("Notifications"), MAKER("Outils du fabricant"), UPDATES("Mises à jour et synchronisation")
    }

    /** Une appli vue par les statistiques d'utilisation (24 dernières heures). */
    data class AppUse(val pkg: String, val label: String, val foregroundMs: Long = 0, val batteryExempt: Boolean = false)

    /** Les mesures. null = illisible sur ce téléphone (le point devient « Non mesurable », jamais deviné). */
    data class Snapshot(
        val sdk: Int = 34,
        val maker: String = "",
        val usageAccess: Boolean = false,
        val batterySaverOn: Boolean? = null,
        val saverSchedule: Boolean? = null,
        val adaptiveBattery: Boolean? = null,
        val exemptApps: List<String>? = null,
        val topApps: List<AppUse>? = null,
        val screenTimeoutMs: Long? = null,
        val brightnessAuto: Boolean? = null,
        val refreshHz: Float? = null,
        val maxRefreshHz: Float? = null,
        val darkMode: Boolean? = null,
        val alwaysOn: Boolean? = null,
        val haptics: Boolean? = null,
        val devOptions: Boolean? = null,
        val animScales: List<Float>? = null,
        val bgServiceApps: List<AppUse>? = null,
        val ramAvailPct: Int? = null,
        val ramLow: Boolean? = null,
        val uptimeDays: Int? = null,
        val storageFreePct: Int? = null,
        val cacheBytes: Long? = null,
        val trashBytes: Long? = null,
        val trashCount: Int? = null,
        val largeFiles: Int? = null,
        val largeBytes: Long? = null,
        val thermalStatus: Int? = null,
        val batteryTempC: Float? = null,
        val charging: Boolean? = null,
        val wifiScan: Boolean? = null,
        val btScan: Boolean? = null,
        val nfcPresent: Boolean? = null,
        val nfcOn: Boolean? = null,
        val locationOn: Boolean? = null,
        val patchAgeMonths: Int? = null,
        val masterSync: Boolean? = null
    )

    data class Item(
        val key: String, val group: Group, val title: String, val explain: String, val measure: String,
        val status: Status, val gain: Gain, val button: String, val risk: String = "aucun"
    ) {
        val measurable get() = status != Status.UNKNOWN
        /** « Avancé » : demande les options pour les développeurs ou touche au fonctionnement interne d'Android. */
        val advanced get() = key in ADVANCED_KEYS
        /** On ne revient pas en arrière : à faire en le sachant. */
        val final get() = key == "system_update"
        val safety get() = if (advanced) "Avancé" else if (final) "Sans retour" else "Sans risque"
    }

    /** Points qui passent par les options pour les développeurs (animations, limite des processus). */
    val ADVANCED_KEYS = setOf("animations", "bg_limit")

    /**
     * Ordre d'affichage : d'abord ce qui est à améliorer, puis à vérifier, puis ce qui est déjà bon ;
     * dans chaque état, du plus gros gain au plus petit, et « Sans risque » avant « Avancé » à gain égal.
     */
    fun byGain(items: List<Item>): List<Item> = items.sortedWith(
        compareBy<Item>({ when (it.status) { Status.IMPROVE -> 0; Status.UNKNOWN -> 1; Status.GOOD -> 2 } },
            { -it.gain.points }, { it.advanced })
    )

    data class Summary(val good: Int, val improve: Int, val unknown: Int, val checkedByUser: Int, val index: Int, val potential: Int)

    // Valeurs de PowerManager.THERMAL_STATUS_* (copiées pour rester sans Android)
    const val THERMAL_NONE = 0
    const val THERMAL_LIGHT = 1
    const val THERMAL_MODERATE = 2

    /** Une marque « fait » posée à la main n'est crue que 90 jours, puis le point redevient à revoir. */
    const val MARK_VALID_MS = 90L * 86_400_000

    private fun st(v: Boolean?, goodWhen: Boolean) = when (v) { null -> Status.UNKNOWN; goodWhen -> Status.GOOD; else -> Status.IMPROVE }
    private fun onOff(v: Boolean?) = when (v) { null -> "Illisible sur ce téléphone"; true -> "Activé"; false -> "Désactivé" }
    private fun mb(b: Long) = if (b >= 1L shl 30) String.format(java.util.Locale.FRANCE, "%.1f Go", b / 1073741824.0) else "${b shr 20} Mo"
    private fun dur(ms: Long): String = when {
        ms < 60_000 -> "${ms / 1000} s"
        ms < 3_600_000 -> "${ms / 60_000} min"
        else -> "${ms / 3_600_000} h ${(ms / 60_000) % 60} min"
    }
    private fun pl(n: Int) = if (n > 1) "s" else ""
    private fun fmtHz(v: Float) = "${Math.round(v)} Hz"

    /** [appUsage], [files] : l'édition peut demander l'accès aux données d'utilisation des applis, aux fichiers. */
    fun evaluate(s: Snapshot, appUsage: Boolean = Edition.APP_USAGE, files: Boolean = Edition.ALL_FILES): List<Item> {
        val out = ArrayList<Item>()
        val G = Group.BATTERY

        // ---------------- batterie et écran
        out += Item("adaptive_battery", G, "Batterie adaptative",
            "Android apprend tes habitudes et freine les applis que tu utilises peu.",
            onOff(s.adaptiveBattery), st(s.adaptiveBattery, true), Gain.MEDIUM, "Ouvrir")
        out += Item("saver_schedule", G, "Économie d'énergie programmée",
            "L'économiseur se déclenche seul quand la batterie baisse (par exemple à 20 %).",
            when (s.saverSchedule) { null -> "Illisible sur ce téléphone"; true -> "Programmée"; false -> "Pas de programmation" } +
                if (s.batterySaverOn == true) " · actif maintenant" else "",
            st(s.saverSchedule, true), Gain.MEDIUM, "Ouvrir")
        val ex = s.exemptApps
        out += Item("battery_apps", G, "Applis sans économie de batterie",
            "Ces applis tournent sans limite en arrière-plan : laisse-les « Optimisées » sauf besoin réel.",
            if (ex == null) "Illisible" else if (ex.isEmpty()) "Aucune" else "${ex.size} : " + ex.take(3).joinToString(", ") + if (ex.size > 3) "…" else "",
            if (ex == null) Status.UNKNOWN else if (ex.size >= 3) Status.IMPROVE else Status.GOOD, Gain.MEDIUM, "Voir la liste")
        val top = s.topApps
        out += Item("top_consumers", G, "Plus gros consommateurs (24 h)",
            "Les applis les plus utilisées sont celles qui vident la batterie : vérifie qu'elles restent optimisées.",
            when {
                !s.usageAccess || top == null -> "Accès aux données d'utilisation requis"
                top.isEmpty() -> "Aucune utilisation notable"
                else -> top.take(3).joinToString(", ") { "${it.label} ${dur(it.foregroundMs)}" + if (it.batteryExempt) " (non optimisée)" else "" }
            },
            when {
                !s.usageAccess || top == null -> Status.UNKNOWN
                top.take(3).any { it.batteryExempt } -> Status.IMPROVE
                else -> Status.GOOD
            }, Gain.MEDIUM, if (!s.usageAccess) "Autoriser" else "Consommation")
        val to = s.screenTimeoutMs
        out += Item("screen_timeout", G, "Mise en veille de l'écran",
            "L'écran est le premier consommateur : 30 secondes à 1 minute suffisent.",
            to?.let { dur(it) } ?: "Illisible",
            if (to == null) Status.UNKNOWN else if (to > 120_000) Status.IMPROVE else Status.GOOD,
            if ((to ?: 0) >= 600_000) Gain.HIGH else Gain.MEDIUM, "Ouvrir")
        out += Item("brightness_auto", G, "Luminosité automatique",
            "Évite un écran trop lumineux à l'intérieur, sans y penser.",
            onOff(s.brightnessAuto), st(s.brightnessAuto, true), Gain.MEDIUM, "Ouvrir")
        val maxHz = s.maxRefreshHz
        val curHz = s.refreshHz
        out += Item("refresh_rate", G, "Fréquence d'écran (60 / 120 Hz)",
            if (maxHz != null && maxHz > 61) "120 Hz est plus fluide mais use plus : choisis 60 Hz si l'autonomie compte plus, garde 120 Hz sinon."
            else "Ton écran fonctionne à 60 Hz : rien à régler.",
            if (maxHz == null || curHz == null) "Illisible" else "Actuelle ${fmtHz(curHz)} · maximum ${fmtHz(maxHz)}",
            when {
                maxHz == null || curHz == null -> Status.UNKNOWN
                maxHz <= 61 || curHz <= 61 -> Status.GOOD
                else -> Status.IMPROVE
            }, Gain.MEDIUM, "Ouvrir")
        out += Item("dark_mode", G, "Thème sombre",
            "Sur un écran OLED ou AMOLED, les pixels noirs sont éteints : moins de consommation et moins de fatigue le soir.",
            onOff(s.darkMode), st(s.darkMode, true), Gain.MEDIUM, "Ouvrir")
        out += Item("always_on", G, "Écran toujours allumé",
            "Pratique pour l'heure, mais il consomme toute la journée, même dans la poche.",
            onOff(s.alwaysOn), st(s.alwaysOn, false), Gain.LOW, "Ouvrir")
        out += Item("haptics", G, "Vibrations au toucher",
            "Chaque vibration coûte un peu : coupe-les si tu n'y tiens pas, garde-les si elles t'aident.",
            onOff(s.haptics), st(s.haptics, false), Gain.LOW, "Ouvrir")

        // ---------------- performances
        val P = Group.PERFORMANCE
        val sc = s.animScales
        out += Item("animations", P, "Animations à 0,5x",
            "Tout s'ouvre deux fois plus vite. Options pour les développeurs > les trois « Échelle d'animation » sur 0,5x.",
            when {
                sc == null || sc.isEmpty() -> "Illisible"
                else -> sc.joinToString(" / ") { String.format(java.util.Locale.FRANCE, "%.1fx", it) } +
                    if (s.devOptions == false) " · options pour les développeurs inactives" else ""
            },
            when {
                sc == null || sc.isEmpty() -> Status.UNKNOWN
                sc.all { it <= 0.5f } -> Status.GOOD
                else -> Status.IMPROVE
            }, Gain.LOW, if (s.devOptions == true) "Ouvrir" else "Me guider")
        out += Item("bg_limit", P, "Limite des processus en arrière-plan",
            "À laisser sur « Limite standard » : la réduire casse les notifications et ralentit le retour aux applis.",
            "Réglage illisible par une appli", Status.UNKNOWN, Gain.LOW, "Vérifier")
        val bg = s.bgServiceApps
        out += Item("bg_apps", P, "Applis actives en arrière-plan (24 h)",
            "Applis qui ont lancé un service permanent : restreins celles qui n'en ont pas besoin.",
            when {
                !s.usageAccess -> "Accès aux données d'utilisation requis"
                bg == null -> "Illisible sur cette version d'Android"
                bg.isEmpty() -> "Aucune"
                else -> "${bg.size} : " + bg.take(3).joinToString(", ") { it.label } + if (bg.size > 3) "…" else ""
            },
            if (!s.usageAccess || bg == null) Status.UNKNOWN else if (bg.size >= 5) Status.IMPROVE else Status.GOOD,
            Gain.MEDIUM, if (!s.usageAccess) "Autoriser" else "Voir la liste")
        val ram = s.ramAvailPct
        out += Item("ram", P, "Mémoire vive",
            "Sous 15 % libre, Android ferme des applis et tout ralentit.",
            ram?.let { "$it % libre" + if (s.ramLow == true) " · saturée" else "" } ?: "Illisible",
            if (ram == null) Status.UNKNOWN else if (s.ramLow == true || ram < 15) Status.IMPROVE else Status.GOOD, Gain.MEDIUM, "Applis récentes")
        val up = s.uptimeDays
        out += Item("restart", P, "Redémarrage hebdomadaire",
            "Un redémarrage par semaine vide la mémoire et relance les services bloqués.",
            up?.let { if (it == 0) "Allumé depuis moins d'un jour" else "Allumé depuis $it jour${pl(it)}" } ?: "Illisible",
            if (up == null) Status.UNKNOWN else if (up > 7) Status.IMPROVE else Status.GOOD,
            if ((up ?: 0) > 21) Gain.MEDIUM else Gain.LOW, "Redémarrer")

        // ---------------- stockage
        val S = Group.STORAGE
        val free = s.storageFreePct
        out += Item("storage_free", S, "Espace libre",
            "Garde au moins 15 % libre : en dessous, Android ralentit et les mises à jour échouent.",
            free?.let { "$it % libre" } ?: "Illisible",
            if (free == null) Status.UNKNOWN else if (free < 15) Status.IMPROVE else Status.GOOD,
            if ((free ?: 100) < 10) Gain.HIGH else Gain.MEDIUM, "Voir le stockage")
        val cache = s.cacheBytes
        out += Item("app_cache", S, "Cache des applis",
            "Le cache se reconstruit tout seul : le vider appli par appli libère de la place sans perdre de données.",
            if (!s.usageAccess || cache == null) "Accès aux données d'utilisation requis" else mb(cache),
            if (!s.usageAccess || cache == null) Status.UNKNOWN else if (cache > 500L shl 20) Status.IMPROVE else Status.GOOD,
            if ((cache ?: 0) > 1L shl 30) Gain.MEDIUM else Gain.LOW, if (!s.usageAccess) "Autoriser" else "Plus gros caches")
        val tb = s.trashBytes
        out += Item("trash", S, "Corbeille de la galerie",
            "Les photos supprimées restent 30 jours dans la corbeille et prennent encore de la place.",
            if (tb == null) "Illisible (accès aux photos requis, Android 11 ou plus)" else if (tb == 0L) "Vide" else "${s.trashCount ?: 0} élément${pl(s.trashCount ?: 0)} · ${mb(tb)}",
            if (tb == null) Status.UNKNOWN else if (tb > 50L shl 20) Status.IMPROVE else Status.GOOD,
            if ((tb ?: 0) > 500L shl 20) Gain.MEDIUM else Gain.LOW, "Ouvrir la galerie")
        val lf = s.largeFiles
        out += Item("large_files", S, "Gros fichiers (plus de 100 Mo)",
            "Vidéos et archives oubliées : trie-les dans l'explorateur, rien n'est supprimé sans ton accord.",
            if (lf == null) "Accès aux fichiers requis" else if (lf == 0) "Aucun" else "$lf fichier${pl(lf)} · ${mb(s.largeBytes ?: 0)}",
            when {
                lf == null -> Status.UNKNOWN
                lf > 0 && (free ?: 100) < 20 -> Status.IMPROVE
                lf >= 5 -> Status.IMPROVE
                else -> Status.GOOD
            }, if ((s.largeBytes ?: 0) > 2L shl 30) Gain.HIGH else Gain.MEDIUM, "Explorer")

        // ---------------- température et charge
        val T = Group.THERMAL
        val th = s.thermalStatus
        out += Item("thermal", T, "État thermique",
            "Quand il chauffe, Android réduit la puissance : ferme jeux et GPS, retire la coque, évite le soleil.",
            when (th) { null -> "Illisible (Android 10 ou plus)"; THERMAL_NONE -> "Normal"; THERMAL_LIGHT -> "Léger échauffement"; THERMAL_MODERATE -> "Modéré : puissance réduite"; else -> "Élevé : puissance réduite" },
            if (th == null || th < 0) Status.UNKNOWN else if (th >= THERMAL_LIGHT) Status.IMPROVE else Status.GOOD,
            if ((th ?: 0) >= THERMAL_MODERATE) Gain.HIGH else Gain.LOW, "Applis récentes")
        val temp = s.batteryTempC
        out += Item("charge_heat", T, "Chaleur pendant la charge",
            "Jouer ou filmer en chargeant chauffe la batterie et l'use vite : au-delà de 38 °C, débranche ou fais une pause.",
            temp?.let { String.format(java.util.Locale.FRANCE, "%.0f °C", it) + if (s.charging == true) " · en charge" else "" } ?: "Illisible",
            when {
                temp == null -> Status.UNKNOWN
                temp >= 40 || (s.charging == true && temp >= 38) -> Status.IMPROVE
                else -> Status.GOOD
            }, if ((temp ?: 0f) >= 40) Gain.HIGH else Gain.MEDIUM, "Batterie")
        out += Item("optimized_charging", T, "Charge optimisée ou limitée à 80 %",
            "Le meilleur geste pour la durée de vie de la batterie, si ton téléphone le propose.",
            "Réglage illisible par une appli", Status.UNKNOWN, Gain.HIGH, "Ouvrir")

        // ---------------- réseau et capteurs
        val R = Group.RADIOS
        out += Item("wifi_scan", R, "Recherche Wi-Fi permanente",
            "Le téléphone cherche des réseaux Wi-Fi même Wi-Fi coupé, pour la localisation. La couper économise un peu.",
            onOff(s.wifiScan), st(s.wifiScan, false), Gain.LOW, "Ouvrir")
        out += Item("bt_scan", R, "Recherche Bluetooth permanente",
            "Même principe avec le Bluetooth : utile surtout pour la localisation en intérieur.",
            onOff(s.btScan), st(s.btScan, false), Gain.LOW, "Ouvrir")
        out += Item("nfc", R, "NFC",
            "Consommation très faible : garde-le si tu paies avec le téléphone, sinon tu peux le couper.",
            if (s.nfcPresent == false) "Absent sur ce téléphone" else onOff(s.nfcOn),
            if (s.nfcPresent == false) Status.GOOD else st(s.nfcOn, false), Gain.LOW, "Ouvrir")
        out += Item("location", R, "Localisation et précision",
            "Vérifie quelles applis ont la position « toujours » et si la précision améliorée t'est utile.",
            when (s.locationOn) { null -> "Illisible"; true -> "Activée"; false -> "Désactivée" },
            Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")

        // ---------------- notifications
        out += Item("notifications", Group.NOTIFS, "Trop de notifications",
            "Chaque notification réveille l'écran : coupe celles des applis qui t'en envoient trop.",
            "Non lisible sans accès aux notifications", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")

        // ---------------- outils du fabricant (seulement s'ils existent)
        val M = Group.MAKER
        when (s.maker) {
            "xiaomi" -> {
                out += Item("miui_cleaner", M, "Nettoyeur de l'appli Sécurité",
                    "L'outil de Xiaomi vide les fichiers résiduels et le cache en un geste.", "À lancer toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
                out += Item("miui_autostart", M, "Démarrage automatique",
                    "Empêche les applis inutiles de se lancer seules au démarrage. Laisse Daniel et tes messageries.", "À vérifier toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
                out += Item("miui_battery", M, "Économiseur par appli",
                    "Dans Batterie, chaque appli peut être « Sans restriction », « Économie » ou « Restreinte ».", "À vérifier toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
            }
            "samsung" -> out += Item("samsung_care", M, "Entretien de l'appareil",
                "L'outil de Samsung optimise la batterie, le stockage et la mémoire en un geste.", "À lancer toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
            "huawei", "oppo", "vivo" -> out += Item("oem_manager", M, "Gestionnaire du téléphone",
                "L'outil du fabricant gère le nettoyage et le démarrage automatique des applis.", "À lancer toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
        }

        // ---------------- mises à jour et synchronisation
        val U = Group.UPDATES
        val patch = s.patchAgeMonths
        out += Item("system_update", U, "Mise à jour du système",
            "Une mise à jour corrige des failles et des bugs. On ne revient pas en arrière : fais une sauvegarde avant.",
            if (patch == null || patch < 0) "Date du correctif illisible" else "Correctif de sécurité de $patch mois",
            if (patch == null || patch < 0) Status.UNKNOWN else if (patch > 6) Status.IMPROVE else Status.GOOD,
            if ((patch ?: 0) > 12) Gain.HIGH else Gain.MEDIUM, "Chercher")
        out += Item("play_system", U, "Mise à jour système Google Play",
            "Google corrige certaines parties d'Android chaque mois, à part du fabricant.",
            "À vérifier toi-même", Status.UNKNOWN, Gain.MEDIUM, "Ouvrir")
        out += Item("play_autoupdate", U, "Mise à jour automatique des applis",
            "Dans le Play Store : profil > Paramètres > Préférences réseau > Mise à jour auto des applis (de préférence en Wi-Fi).",
            "À vérifier toi-même", Status.UNKNOWN, Gain.LOW, "Ouvrir")
        out += Item("sync", U, "Synchronisation des comptes",
            "À garder pour sauvegarder contacts et photos ; retire seulement les comptes que tu n'utilises plus.",
            when (s.masterSync) { null -> "Illisible"; true -> "Activée"; false -> "Désactivée : rien n'est sauvegardé" },
            st(s.masterSync, true), Gain.LOW, "Ouvrir")
        return out.mapNotNull { withoutAccess(it, appUsage, files) }
    }

    /** Ce que l'édition ne peut pas mesurer : à regarder soi-même sur l'écran d'Android, ou retiré s'il n'y a pas d'écran pour cela. */
    private fun withoutAccess(it: Item, appUsage: Boolean, files: Boolean): Item? = when (it.key) {
        "top_consumers" -> if (appUsage) it else it.copy(measure = "À vérifier toi-même", button = "Consommation")
        "bg_apps", "app_cache" -> it.takeIf { appUsage }
        "trash" -> if (files) it else it.copy(measure = "À vérifier toi-même")
        "large_files" -> it.takeIf { files }
        else -> it
    }

    /** Une marque « fait » ne compte que pour un point non mesurable et pendant [MARK_VALID_MS]. */
    fun markValid(item: Item, doneAt: Long?, now: Long): Boolean =
        !item.measurable && doneAt != null && doneAt > 0 && now - doneAt in 0 until MARK_VALID_MS

    /**
     * Le bilan « Tout vérifier ». [index] : part des gains déjà acquis parmi les points mesurés (sur 100) ;
     * [potential] : points d'indice que rapporteraient les points à améliorer.
     */
    fun summary(items: List<Item>, marks: Map<String, Long> = emptyMap(), now: Long = System.currentTimeMillis()): Summary {
        val measured = items.filter { it.measurable }
        val total = measured.sumOf { it.gain.points }
        val good = measured.filter { it.status == Status.GOOD }.sumOf { it.gain.points }
        val index = if (total == 0) 0 else Math.round(good * 100f / total)
        return Summary(
            items.count { it.status == Status.GOOD }, items.count { it.status == Status.IMPROVE }, items.count { it.status == Status.UNKNOWN },
            items.count { markValid(it, marks[it.key], now) }, index, if (total == 0) 0 else 100 - index
        )
    }

    /** Message après le retour d'un écran de réglages : on remesure au lieu de croire le geste. */
    fun recheckMessage(before: Item, after: Item?): String? {
        if (after == null || !before.measurable) return null
        return when {
            before.status == Status.IMPROVE && after.status == Status.GOOD -> "C'est fait : « ${after.title} » est maintenant bon."
            before.status == Status.IMPROVE && after.status == Status.IMPROVE -> "« ${after.title} » n'a pas changé (${after.measure})."
            else -> null
        }
    }

    /** Points à améliorer d'abord : gros gain en premier. */
    fun priorities(items: List<Item>) = byGain(items.filter { it.status == Status.IMPROVE })

    /** L'essentiel : les points à améliorer, du plus gros gain au plus petit, les « Avancé » à la fin, 8 au maximum. */
    fun essentials(items: List<Item>, max: Int = 8): List<Item> = priorities(items).sortedBy { it.advanced }.take(max)

    fun brandFamily(manufacturer: String, brand: String): String {
        val m = "$manufacturer $brand".lowercase()
        return when {
            Regex("xiaomi|redmi|poco").containsMatchIn(m) -> "xiaomi"
            "samsung" in m -> "samsung"
            "huawei" in m || "honor" in m -> "huawei"
            Regex("oppo|realme|oneplus").containsMatchIn(m) -> "oppo"
            "vivo" in m || "iqoo" in m -> "vivo"
            else -> ""
        }
    }
}

/**
 * Mesures réelles du téléphone pour [OptimizerLogic] et mémoire des points vérifiés à la main.
 * Lectures seules : aucun réglage n'est modifié. Toute lecture impossible donne null (« Non mesurable »).
 */
object SystemOptimizer {

    private const val PREFS = "daniel_optimizer"

    /** Hors du fil principal. Réutilise les mesures du bilan de santé. */
    fun snapshot(ctx: Context, r: HealthAnalyzer.Report): OptimizerLogic.Snapshot {
        val app = ctx.applicationContext
        val cr = app.contentResolver
        val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val byPkg = r.apps.all.associateBy { it.pkg }
        val usage = r.apps.usageAccess
        val now = System.currentTimeMillis()

        var top: List<OptimizerLogic.AppUse>? = null
        var bg: List<OptimizerLogic.AppUse>? = null
        if (usage) try {
            val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val fg = HashMap<String, Long>()
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now)?.forEach {
                fg[it.packageName] = (fg[it.packageName] ?: 0L) + it.totalTimeInForeground
            }
            top = fg.filter { it.value > 5 * 60_000L && it.key != app.packageName }
                .mapNotNull { (p, ms) -> byPkg[p]?.let { OptimizerLogic.AppUse(p, it.label, ms, it.batteryExempt) } }
                .sortedByDescending { it.foregroundMs }.take(5)
            if (Build.VERSION.SDK_INT >= 29) {
                val seen = LinkedHashSet<String>()
                val ev = usm.queryEvents(now - 86_400_000L, now)
                val e = UsageEvents.Event()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    if (e.eventType == UsageEvents.Event.FOREGROUND_SERVICE_START && e.packageName != app.packageName) seen.add(e.packageName)
                }
                bg = seen.mapNotNull { p -> byPkg[p]?.takeIf { !it.system }?.let { OptimizerLogic.AppUse(p, it.label, 0, it.batteryExempt) } }
            }
        } catch (_: Exception) {
        }

        val saverAuto = global(cr, "automatic_power_save_mode")
        val saverLevel = global(cr, "low_power_trigger_level")
        val schedule = if (saverAuto == null && saverLevel == null) null else (saverAuto ?: 0) > 0 || (saverLevel ?: 0) > 0
        val aod = secure(cr, "doze_always_on") ?: system(cr, "aod_mode")
        val ui = app.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val night = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (ui?.nightMode) {
            UiModeManager.MODE_NIGHT_YES, UiModeManager.MODE_NIGHT_AUTO -> true
            null -> night
            else -> night || (Build.VERSION.SDK_INT >= 30 && ui.nightMode == UiModeManager.MODE_NIGHT_CUSTOM)
        }
        val scales = listOf(Settings.Global.WINDOW_ANIMATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.ANIMATOR_DURATION_SCALE)
            .map { k -> try { Settings.Global.getFloat(cr, k, 1f) } catch (_: Exception) { return@map null } }
        val nfc = try { NfcAdapter.getDefaultAdapter(app) } catch (_: Exception) { null }
        val location = try {
            val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
            else @Suppress("DEPRECATION") (Settings.Secure.getInt(cr, Settings.Secure.LOCATION_MODE, 0) != 0)
        } catch (_: Exception) { null }
        val (trashCount, trashBytes) = trash(app, r.files != null) ?: (null to null)

        return OptimizerLogic.Snapshot(
            sdk = Build.VERSION.SDK_INT,
            maker = OptimizerLogic.brandFamily(r.os.manufacturer, r.os.brand),
            usageAccess = usage,
            batterySaverOn = try { power?.isPowerSaveMode } catch (_: Exception) { null },
            saverSchedule = schedule,
            adaptiveBattery = global(cr, "adaptive_battery_management_enabled")?.let { it != 0 },
            exemptApps = r.apps.exempt.map { it.label },
            topApps = top,
            screenTimeoutMs = try { Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT) } catch (_: Exception) { null },
            brightnessAuto = system(cr, Settings.System.SCREEN_BRIGHTNESS_MODE)?.let { it == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC },
            refreshHz = r.screen?.refresh,
            maxRefreshHz = r.screen?.maxRefresh,
            darkMode = dark,
            alwaysOn = aod?.let { it != 0 },
            haptics = system(cr, Settings.System.HAPTIC_FEEDBACK_ENABLED)?.let { it != 0 },
            devOptions = global(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)?.let { it != 0 } ?: false,
            animScales = if (scales.any { it == null }) null else scales.filterNotNull(),
            bgServiceApps = bg,
            ramAvailPct = if (r.ram.total > 0) r.ram.availPct else null,
            ramLow = r.ram.low,
            uptimeDays = (r.os.uptimeMs / 86_400_000L).toInt(),
            storageFreePct = if (r.storage.total > 0) 100 - r.storage.usedPct else null,
            cacheBytes = if (usage) r.apps.totalCache else null,
            trashBytes = trashBytes,
            trashCount = trashCount,
            largeFiles = r.files?.large?.size,
            largeBytes = r.files?.large?.sumOf { it.size },
            thermalStatus = r.cpu.thermalStatus.takeIf { it >= 0 && Build.VERSION.SDK_INT >= 29 },
            batteryTempC = r.battery?.tempC?.takeIf { it > 0 },
            charging = r.battery?.charging,
            wifiScan = global(cr, "wifi_scan_always_enabled")?.let { it != 0 },
            btScan = global(cr, "ble_scan_always_enabled")?.let { it != 0 },
            nfcPresent = nfc != null,
            nfcOn = try { nfc?.isEnabled } catch (_: Exception) { null },
            locationOn = location,
            patchAgeMonths = r.os.patchAgeMonths.takeIf { it >= 0 },
            masterSync = try { ContentResolver.getMasterSyncAutomatically() } catch (_: Exception) { null }
        )
    }

    /** Éléments de la corbeille visibles par Daniel (Android 11+, avec l'accès aux médias). */
    private fun trash(ctx: Context, mediaAccess: Boolean): Pair<Int, Long>? {
        if (Build.VERSION.SDK_INT < 30 || !mediaAccess) return null
        return try {
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
            ctx.contentResolver.query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), arrayOf(MediaStore.MediaColumns.SIZE), args, null)?.use { c ->
                var n = 0; var b = 0L
                while (c.moveToNext()) { n++; b += c.getLong(0) }
                n to b
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun global(cr: ContentResolver, k: String): Int? = try { Settings.Global.getInt(cr, k) } catch (_: Exception) { null }
    private fun secure(cr: ContentResolver, k: String): Int? = try { Settings.Secure.getInt(cr, k) } catch (_: Exception) { null }
    private fun system(cr: ContentResolver, k: String): Int? = try { Settings.System.getInt(cr, k) } catch (_: Exception) { null }

    // ---------------- points vérifiés à la main (seulement les points non mesurables)

    fun marks(ctx: Context): Map<String, Long> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    fun setMark(ctx: Context, key: String, done: Boolean) {
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (done) e.putLong(key, System.currentTimeMillis()) else e.remove(key)
        e.apply()
    }
}
