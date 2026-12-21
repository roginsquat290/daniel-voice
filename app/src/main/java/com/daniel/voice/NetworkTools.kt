package com.daniel.voice

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Gestionnaire de réseau : la partie pure (sans Android), testée par des tests unitaires.
 * Bande Wi-Fi, qualité du signal, débit, formats, règles de diagnostic et reconnaissance des commandes vocales.
 */
object NetworkTools {

    enum class Band(val label: String) { B24("2,4 GHz"), B5("5 GHz"), B6("6 GHz") }

    /** Bande Wi-Fi d'après la fréquence en MHz (2,4 GHz : 2400-2500, 5 GHz : 4900-5899, 6 GHz : 5925-7125). */
    fun bandFromFrequency(mhz: Int): Band? = when (mhz) {
        in 2400..2500 -> Band.B24
        in 4900..5899 -> Band.B5
        in 5925..7125 -> Band.B6
        else -> null
    }

    /** Canal Wi-Fi d'après la fréquence (0 si inconnu). */
    fun channel(mhz: Int): Int = when {
        mhz == 2484 -> 14
        mhz in 2412..2472 -> (mhz - 2407) / 5
        mhz == 5935 -> 2
        mhz in 5955..7115 -> (mhz - 5950) / 5
        mhz in 4910..5885 -> (mhz - 5000) / 5
        else -> 0
    }

    /** Qualité du signal Wi-Fi d'après le RSSI en dBm. */
    fun rssiLabel(rssi: Int): String = when {
        rssi >= -55 -> "Excellent"
        rssi >= -67 -> "Bon"
        rssi >= -75 -> "Moyen"
        rssi >= -85 -> "Faible"
        else -> "Très faible"
    }

    /** Niveau 0..4 d'après le RSSI (même échelle que les barres du téléphone). */
    fun rssiLevel(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -75 -> 2
        rssi >= -85 -> 1
        else -> 0
    }

    fun levelLabel(level: Int): String = when (level) {
        4 -> "Excellent"; 3 -> "Bon"; 2 -> "Moyen"; 1 -> "Faible"; else -> "Très faible"
    }

    /** Débit en mégabits par seconde : [bytes] reçus en [nanos] nanosecondes. 0 si la durée est nulle. */
    fun throughputMbps(bytes: Long, nanos: Long): Double =
        if (nanos <= 0 || bytes <= 0) 0.0 else bytes * 8.0 / (nanos / 1e9) / 1e6

    fun formatMbps(mbps: Double): String = when {
        mbps >= 100 -> String.format(Locale.FRANCE, "%.0f Mbit/s", mbps)
        mbps >= 10 -> String.format(Locale.FRANCE, "%.1f Mbit/s", mbps)
        else -> String.format(Locale.FRANCE, "%.2f Mbit/s", mbps)
    }

    fun formatBytes(b: Long): String {
        if (b < 1000) return "$b o"
        val units = arrayOf("ko", "Mo", "Go", "To")
        var v = b.toDouble()
        var i = -1
        while (v >= 1000 && i < units.size - 1) { v /= 1000; i++ }
        return if (v >= 100) String.format(Locale.FRANCE, "%.0f %s", v, units[i])
        else String.format(Locale.FRANCE, "%.1f %s", v, units[i])
    }

    /** Nom de réseau Wi-Fi nettoyé : sans guillemets, null si Android le cache (« <unknown ssid> »). */
    fun cleanSsid(raw: String?): String? {
        val s = raw?.trim()?.removeSurrounding("\"") ?: return null
        return if (s.isBlank() || s == "<unknown ssid>" || s == "0x") null else s
    }

    /** Début du mois en cours (1er à 0 h) pour [now] dans le fuseau [tz]. */
    fun monthStart(now: Long, tz: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(tz).apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // ------------------------------------------------------------------ diagnostic

    enum class Kind { NONE, WIFI, MOBILE, ETHERNET, OTHER }

    /** Écrans de réglages que le gestionnaire sait ouvrir (aucun ne change rien tout seul). */
    enum class Panel { INTERNET, WIFI, NFC, MOBILE_DATA, PRIVATE_DNS, VPN, HOTSPOT, AIRPLANE, DATA_SAVER, LOCATION }

    /** Mesures connues au moment du diagnostic ; null = pas mesuré. */
    data class Snapshot(
        val kind: Kind,
        val wifiRssi: Int? = null,
        val band: Band? = null,
        val mobileLevel: Int? = null,
        val latencyMs: Long? = null,
        val dnsMs: Long? = null,
        val downMbps: Double? = null,
        val privateDns: Boolean = false,
        val vpn: Boolean = false,
        val dataSaver: Boolean = false,
        val validated: Boolean = true,
    )

    enum class Level { OK, INFO, WARN, BAD }

    data class Tip(val level: Level, val title: String, val text: String, val panel: Panel? = null)

    const val SLOW_LATENCY_MS = 150L
    const val SLOW_DNS_MS = 120L
    const val SLOW_DOWN_MBPS = 5.0

    /** Réponse simple au test « État de la connexion » : un niveau et une phrase sans jargon. */
    data class Verdict(val level: Level, val sentence: String)

    /**
     * [reachable] : au moins un serveur de test a répondu ; [dnsOk] : un nom de site a été trouvé.
     * Le Wi-Fi faible ou une réponse lente donnent « marche, mais lentement ».
     */
    fun verdict(s: Snapshot, reachable: Boolean, dnsOk: Boolean): Verdict {
        val via = when (s.kind) {
            Kind.WIFI -> "Wi-Fi"
            Kind.MOBILE -> "mobile"
            else -> ""
        }
        if (s.kind == Kind.NONE) return Verdict(Level.BAD,
            "Aucune connexion : ni Wi-Fi ni données mobiles. Vérifie le mode avion.")
        if (!reachable) return Verdict(Level.BAD,
            if (s.kind == Kind.WIFI) "Wi-Fi connecté, mais sans accès à internet. Redémarre ta box, puis relance le test."
            else "Pas d'accès à internet. Éteins puis rallume les données mobiles, puis relance le test.")
        if (!dnsOk) return Verdict(Level.BAD,
            "Accès partiel : internet répond, mais les sites ne s'ouvrent pas. Redémarre le téléphone, puis relance le test.")
        val weakWifi = s.kind == Kind.WIFI && s.wifiRssi != null && rssiLevel(s.wifiRssi) <= 1
        val weakMobile = s.kind == Kind.MOBILE && s.mobileLevel != null && s.mobileLevel <= 1
        val slow = (s.latencyMs ?: 0) > SLOW_LATENCY_MS || (s.dnsMs ?: 0) > SLOW_DNS_MS * 3 ||
            (s.downMbps != null && s.downMbps < SLOW_DOWN_MBPS)
        return when {
            weakWifi -> Verdict(Level.WARN, "Connexion lente : le signal Wi-Fi est faible. Rapproche-toi de la box.")
            weakMobile -> Verdict(Level.WARN, "Connexion lente : le réseau mobile capte mal ici.")
            slow -> Verdict(Level.WARN, "Connexion lente : les pages peuvent mettre du temps à s'ouvrir.")
            else -> Verdict(Level.OK, if (via.isEmpty()) "Connexion active : internet fonctionne normalement." else "Connexion $via active : internet fonctionne normalement.")
        }
    }

    /** Règles de diagnostic : du plus grave au simple conseil. */
    fun diagnose(s: Snapshot): List<Tip> {
        val tips = mutableListOf<Tip>()
        if (s.kind == Kind.NONE) {
            tips += Tip(Level.BAD, "Pas de connexion",
                "Ni Wi-Fi ni données mobiles. Vérifie le mode avion, puis active le Wi-Fi ou les données.", Panel.INTERNET)
            return tips
        }
        if (!s.validated) {
            tips += Tip(Level.BAD, "Connecté mais sans accès à internet",
                "Le réseau ne laisse pas passer internet. Sur un Wi-Fi public, une page de connexion est peut-être à valider. Sinon, redémarre la box.",
                Panel.INTERNET)
        }
        if (s.kind == Kind.WIFI && s.wifiRssi != null && s.wifiRssi < -75) {
            tips += Tip(if (s.wifiRssi < -85) Level.BAD else Level.WARN, "Wi-Fi faible",
                "Wi-Fi faible : rapproche-toi de la box ou passe en 5 GHz. Les murs épais et les étages affaiblissent beaucoup le signal.",
                Panel.WIFI)
        } else if (s.kind == Kind.WIFI && s.band == Band.B24 && s.wifiRssi != null && s.wifiRssi >= -65) {
            tips += Tip(Level.INFO, "Tu es en 2,4 GHz",
                "Le signal est bon : si ta box diffuse aussi un réseau 5 GHz, il est en général bien plus rapide à proximité.",
                Panel.WIFI)
        }
        if (s.kind == Kind.MOBILE && s.mobileLevel != null && s.mobileLevel <= 1) {
            tips += Tip(Level.WARN, "Signal mobile faible",
                "Peu de barres : approche-toi d'une fenêtre ou connecte-toi à un Wi-Fi si tu en as un.", Panel.WIFI)
        }
        if (s.latencyMs != null && s.latencyMs > SLOW_LATENCY_MS) {
            tips += Tip(Level.WARN, "Latence élevée (${s.latencyMs} ms)",
                if (s.vpn) "Le VPN actif rallonge le trajet des données : coupe-le pour comparer."
                else "Les appels vidéo et les jeux peuvent saccader. Redémarrer la box ou passer en Wi-Fi 5 GHz aide souvent.",
                if (s.vpn) Panel.VPN else null)
        }
        if (s.dnsMs != null && s.dnsMs > SLOW_DNS_MS && !s.privateDns) {
            tips += Tip(Level.WARN, "DNS lent (${s.dnsMs} ms)",
                "DNS lent : active le DNS privé. Dans Réglages, ouvre DNS privé, choisis « Nom d'hôte du fournisseur » et saisis dns.google ou one.one.one.one, puis enregistre.",
                Panel.PRIVATE_DNS)
        }
        if (s.downMbps != null && s.downMbps < SLOW_DOWN_MBPS) {
            tips += Tip(Level.WARN, "Débit faible (${formatMbps(s.downMbps)})",
                "Ferme les téléchargements en cours, rapproche-toi de la box, ou relance le test à un autre moment.", null)
        }
        if (s.dataSaver) {
            tips += Tip(Level.INFO, "Économiseur de données actif",
                "Les applis en arrière-plan n'utilisent pas les données mobiles : certaines notifications peuvent arriver en retard.",
                Panel.DATA_SAVER)
        }
        if (s.vpn && tips.none { it.panel == Panel.VPN }) {
            tips += Tip(Level.INFO, "VPN actif", "Tes données passent par un VPN : c'est normal si tu l'as choisi.", Panel.VPN)
        }
        if (!s.privateDns && tips.none { it.panel == Panel.PRIVATE_DNS }) {
            tips += Tip(Level.INFO, "DNS privé désactivé",
                "Pour plus de confidentialité, active le DNS privé avec dns.google ou one.one.one.one (Réglages, DNS privé, « Nom d'hôte du fournisseur »).",
                Panel.PRIVATE_DNS)
        }
        if (tips.none { it.level == Level.WARN || it.level == Level.BAD }) {
            tips.add(0, Tip(Level.OK, "Connexion en bonne santé", "Aucun problème détecté sur ce qui a été mesuré."))
        }
        return tips
    }

    // ------------------------------------------------------------------ commandes vocales

    enum class Voice { OPEN, STATUS, TEST, SPEED, WIFI, DATA }

    /** Reconnaît une commande du gestionnaire de réseau dans un texte normalisé (minuscules, sans accents). */
    fun voiceIntent(n: String): Voice? {
        fun has(p: String) = Regex(p).containsMatchIn(n)
        val net = "(reseau|connexion|internet|wifi|wi fi)"
        return when {
            has("(consommation|conso|utilisation|usage)( de| des| en)? (donnees|data|internet)|combien (de donnees|de data|de gigas?|de go) (j ai|ai je) (consomme|utilise)") -> Voice.DATA
            has("(vitesse|debit)( de| d)? (ma |la |mon )?(connexion|internet|wifi|wi fi|reseau)|(test|teste|mesure)( moi)? (de )?(la |ma )?(vitesse|debit)|speed ?test") -> Voice.SPEED
            has("^(teste|tester|test|verifie|verifier|diagnostique|diagnostiquer)( moi)? (de )?(ma |la |le |mon )?$net$|^(test|diagnostic) (de )?(ma |la |du )?$net$|^(ma )?connexion (marche|fonctionne) (t elle|bien)") -> Voice.TEST
            has("(quel|quelle|nom du|nom de mon|a quel) (est )?(mon )?(wifi|wi fi|reseau wifi|reseau wi fi)( suis je connecte| je suis connecte)?$|^(sur )?quel (wifi|wi fi|reseau) (suis je|je suis)") -> Voice.WIFI
            has("^((donne|dis)( moi)? )?(l )?(etat|statut|bilan) (de |du |de la |de ma |de mon )?(reseau|connexion|internet|wifi|wi fi)$|^(est ce que )?(je suis|suis je) connecte") -> Voice.STATUS
            has("^((ouvre|affiche|montre|lance)( moi)? )?(le )?gestionnaire (de |du )?reseaux?$|^(ouvre |affiche )?(le )?(reglages?|tableau de bord) (du |de )?reseau de daniel$") -> Voice.OPEN
            else -> null
        }
    }
}
