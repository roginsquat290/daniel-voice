package com.daniel.voice

import android.content.Context
import android.os.Build
import android.os.PowerManager

/**
 * Le bilan de santé du téléphone : un score sur 100, six sous-scores et des optimisations concrètes,
 * classées par importance. Aucune optimisation n'est appliquée ici : l'écran les propose, l'utilisateur décide.
 */
object HealthAnalyzer {

    data class Sub(val key: String, val label: String, val icon: Int, val score: Int, val detail: String, val partial: Boolean = false, val known: Boolean = true)

    enum class Action {
        PLAN_APK, PLAN_LARGE, PLAN_DUPLICATES, PLAN_SCREENSHOTS, PLAN_MESSAGING, PLAN_DOWNLOADS,
        UNUSED_APPS, APP_CACHE, BATTERY_EXEMPT, BG_LOCATION, SECURITY_UPDATE, SECURITY_PROTECT, STORAGE_SETTINGS,
        RESTART, ANIMATIONS, BATTERY_SETTINGS, GRANT_USAGE, GRANT_MEDIA, GRANT_ALL_FILES, MEMORY_TIPS
    }

    /** [severity] : 2 important, 1 conseillé, 0 bonus. [gain] : place libérable (octets). */
    data class Proposal(
        val action: Action, val icon: Int, val severity: Int, val title: String, val text: String,
        val button: String, val gain: Long = 0
    )

    class Report(
        val storage: DeviceInfo.Storage, val split: DeviceInfo.StorageSplit?, val os: DeviceInfo.Os, val ram: DeviceInfo.Ram,
        val cpu: DeviceInfo.Cpu, val gpu: DeviceInfo.Gpu?, val battery: DeviceInfo.Battery?, val screen: DeviceInfo.Screen?,
        val network: DeviceInfo.Network, val apps: DeviceInfo.Apps, val files: StorageAssistant.FileIndex?,
        val score: Int, val subs: List<Sub>, val proposals: List<Proposal>, val time: Long = System.currentTimeMillis()
    ) {
        val verdict get() = verdict(score, proposals)
    }

    private val WATCHED = mapOf(
        Action.SECURITY_PROTECT to "sécurité", Action.SECURITY_UPDATE to "sécurité", Action.STORAGE_SETTINGS to "stockage",
        Action.BATTERY_SETTINGS to "batterie", Action.MEMORY_TIPS to "température"
    )

    /** « À surveiller : sécurité » tant qu'un point important reste ouvert : « Bonne santé » rassurerait à tort. */
    fun verdict(score: Int, proposals: List<Proposal>): String =
        proposals.firstNotNullOfOrNull { p -> WATCHED[p.action].takeIf { p.severity == 2 } }?.takeIf { score >= 70 }?.let { "À surveiller : $it" } ?: verdictOf(score)

    fun verdictOf(score: Int) = when {
        score >= 85 -> "Excellente santé"
        score >= 70 -> "Bonne santé"
        score >= 50 -> "À surveiller"
        else -> "Besoin de soins"
    }

    @Volatile
    private var cache: Report? = null

    /** Dernier bilan s'il a moins de [maxAgeMs]. */
    fun cached(maxAgeMs: Long = 60_000): Report? = cache?.takeIf { System.currentTimeMillis() - it.time < maxAgeMs }

    private fun lerp(v: Float, v0: Float, s0: Int, v1: Float, s1: Int): Int {
        if (v <= v0) return s0
        if (v >= v1) return s1
        return (s0 + (s1 - s0) * (v - v0) / (v1 - v0)).toInt()
    }

    /** Analyse complète (1 à 3 secondes). Hors du fil principal. [reuseMs] : réutilise un bilan aussi récent. */
    @Synchronized
    fun analyze(ctx: Context, reuseMs: Long = 5_000): Report {
        cached(reuseMs)?.let { return it }
        val app = ctx.applicationContext
        val storage = DeviceInfo.storage(app)
        val split = DeviceInfo.storageSplit(app)
        val os = DeviceInfo.os()
        val ram = DeviceInfo.ram(app)
        val cpu = DeviceInfo.cpu(app)
        val gpu = DeviceInfo.gpu()
        val battery = DeviceInfo.battery(app)
        val screen = DeviceInfo.screen(app)
        val network = DeviceInfo.network(app)
        val apps = DeviceInfo.apps(app)
        val files = try { StorageAssistant.scan(app) } catch (_: Exception) { null }

        // ---------------- sous-scores
        val sStorage = lerp(storage.usedPct.toFloat(), 60f, 100, 97f, 8)
        val sRam = (if (ram.total > 0) lerp(ram.availPct.toFloat(), 8f, 25, 40f, 100) else 70).let { if (ram.low) minOf(it, 25) else it }
        var sBattery = 100
        battery?.let { b ->
            if (b.health != android.os.BatteryManager.BATTERY_HEALTH_GOOD && b.health != android.os.BatteryManager.BATTERY_HEALTH_UNKNOWN) sBattery -= 45
            b.cycles?.let { c -> sBattery -= lerp(c.toFloat(), 300f, 0, 1000f, 35) }
            if (b.tempC >= 42) sBattery -= 20 else if (b.tempC >= 38) sBattery -= 8
        }
        sBattery = sBattery.coerceIn(5, 100)
        val security = try { SecurityAdvisor.state(app, os) } catch (_: Exception) { null }
        var sSystem = SecurityAdvisor.systemScore(os.patchAgeMonths, security?.unsupported == true, security?.doneCount ?: 0, security?.steps?.size ?: 0)
        if (os.sdk < 29) sSystem -= 15
        if (os.uptimeMs > 14L * 86_400_000) sSystem -= 8
        sSystem = sSystem.coerceIn(5, 100)
        // Sans accès aux données d'utilisation, la note reste sous 90 pour ne rien promettre ; édition play : rien à débloquer, la note est entière
        val sApps = if (!apps.usageAccess) (100 - apps.exempt.size * 3 - apps.bgLocation.size * 2).coerceIn(50, if (Edition.APP_USAGE) 90 else 100)
        else (100 - apps.unused.size * 3 - apps.exempt.size * 3 - apps.bgLocation.size * 2 - (apps.totalCache / (1024L * 1024 * 1024)).toInt() * 3).coerceIn(10, 100)
        val temp = listOfNotNull(battery?.tempC, cpu.tempC?.minus(8)).maxOrNull()
        var sTemp = if (temp == null) 85 else lerp(temp, 34f, 100, 48f, 15)
        when (cpu.thermalStatus) {
            PowerManager.THERMAL_STATUS_MODERATE -> sTemp = minOf(sTemp, 65)
            PowerManager.THERMAL_STATUS_SEVERE -> sTemp = minOf(sTemp, 40)
            PowerManager.THERMAL_STATUS_CRITICAL, PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> sTemp = minOf(sTemp, 15)
        }

        val subs = listOf(
            Sub("storage", "Stockage", R.drawable.ic_storage, sStorage, "${storage.usedPct} % utilisé"),
            Sub("ram", "Mémoire", R.drawable.ic_memory, sRam, "${ram.availPct} % libre"),
            Sub("battery", "Batterie", R.drawable.ic_battery, sBattery, battery?.healthText ?: "Inconnue", known = battery != null && (battery.healthText != "Inconnue" || battery.cycles != null)),
            Sub("system", "Sécurité", R.drawable.ic_shield, sSystem, when {
                security?.unsupported == true && security.allDone -> "Protégé autant que possible"
                security?.unsupported == true -> "Plus mis à jour"
                os.patchAgeMonths >= 0 -> "Correctif : ${os.patchAgeMonths} mois"
                else -> "Correctif inconnu"
            }),
            Sub("apps", "Applis", R.drawable.ic_apps, sApps, when {
                apps.usageAccess -> "${apps.unused.size} inutilisée${if (apps.unused.size > 1) "s" else ""}"
                Edition.APP_USAGE -> "Analyse partielle"
                else -> "${apps.user} installée${if (apps.user > 1) "s" else ""}"
            }, Edition.APP_USAGE && !apps.usageAccess),
            Sub("temp", "Température", R.drawable.ic_thermo, sTemp, temp?.let { String.format(java.util.Locale.FRANCE, "%.0f °C", battery?.tempC ?: it) } ?: "Inconnue", known = temp != null),
        )
        val weights = mapOf("storage" to 22, "ram" to 14, "battery" to 18, "system" to 18, "apps" to 14, "temp" to 14)
        // Ce qu'Android ne mesure pas ne compte pas dans la note
        val counted = subs.filter { it.known }
        val score = (counted.sumOf { it.score * (weights[it.key] ?: 10) } / counted.sumOf { weights[it.key] ?: 10 }.coerceAtLeast(1)).coerceIn(0, 100)

        val proposals = proposals(app, storage, os, ram, cpu, battery, apps, files, security)
        return Report(storage, split, os, ram, cpu, gpu, battery, screen, network, apps, files, score, subs, proposals).also { cache = it }
    }

    private fun proposals(
        ctx: Context, storage: DeviceInfo.Storage, os: DeviceInfo.Os, ram: DeviceInfo.Ram, cpu: DeviceInfo.Cpu,
        battery: DeviceInfo.Battery?, apps: DeviceInfo.Apps, files: StorageAssistant.FileIndex?, security: SecurityAdvisor.State?
    ): List<Proposal> {
        val out = ArrayList<Proposal>()
        val sz = DeviceInfo::size
        val now = System.currentTimeMillis()
        val full = storage.usedPct >= 85

        // ---------------- autorisations qui débloquent l'analyse (absentes de l'édition play)
        if (Edition.ALL_FILES && files == null) out.add(
            Proposal(
                Action.GRANT_MEDIA, R.drawable.ic_folder, 1, "Laisse-moi voir tes photos et fichiers",
                "Pour trouver les doublons, les gros fichiers et les vieilles captures, j'ai besoin de lire la liste de tes médias. Rien ne quitte le téléphone.",
                "Autoriser"
            )
        )
        else if (Edition.ALL_FILES && Build.VERSION.SDK_INT >= 30 && files?.complete == false) out.add(
            Proposal(
                Action.GRANT_ALL_FILES, R.drawable.ic_folder, 0, "Analyse aussi les APK et documents",
                "Android cache les téléchargements des autres applis. Avec l'accès à tous les fichiers, je trouve aussi les vieux APK et documents oubliés. " +
                    "Tu peux le retirer quand tu veux.",
                "Autoriser"
            )
        )
        if (Edition.APP_USAGE && !apps.usageAccess) out.add(
            Proposal(
                Action.GRANT_USAGE, R.drawable.ic_apps, 1, "Débloque l'analyse des applications",
                "L'accès aux données d'utilisation me dit quelles applis tu n'ouvres plus, combien elles pèsent et leur cache. Tout reste sur le téléphone.",
                "Autoriser"
            )
        )

        // ---------------- stockage
        if (full) out.add(
            Proposal(
                Action.STORAGE_SETTINGS, R.drawable.ic_storage, 2, "Stockage presque plein (${storage.usedPct} %)",
                "Au-delà de 85 %, Android ralentit (moins de place pour la mémoire virtuelle et les mises à jour). " +
                    if (Edition.ALL_FILES) "Commence par les propositions de nettoyage ci-dessous, puis vérifie le détail du stockage."
                    else "L'écran de stockage d'Android te montre ce qui prend de la place et ce que tu peux supprimer.",
                "Voir le stockage"
            )
        )
        files?.let { f ->
            val apk = f.apks.filter { it.isDownload || it.modified < now - 7 * 86_400_000L }
            if (apk.isNotEmpty()) out.add(
                Proposal(
                    Action.PLAN_APK, R.drawable.ic_delete, if (apk.sumOf { it.size } > 200L shl 20) 2 else 1,
                    "${apk.size} fichier${pl(apk.size)} d'installation APK", "Une fois l'appli installée, l'APK ne sert plus. Je te montre la liste avant de supprimer.",
                    "Voir et nettoyer", apk.sumOf { it.size }
                )
            )
            if (f.duplicateWaste > 20L shl 20) out.add(
                Proposal(
                    Action.PLAN_DUPLICATES, R.drawable.ic_copy, if (f.duplicateWaste > 500L shl 20) 2 else 1,
                    "${f.duplicates.size} fichier${pl(f.duplicates.size)} en double",
                    "Même nom et même taille, souvent reçus deux fois ou copiés. L'original le plus ancien est toujours gardé.",
                    "Voir les doublons", f.duplicateWaste
                )
            )
            val oldShots = f.screenshots.filter { it.modified in 1 until now - 90 * 86_400_000L }
            if (oldShots.size >= 20) out.add(
                Proposal(
                    Action.PLAN_SCREENSHOTS, R.drawable.ic_smartphone, 1, "${oldShots.size} captures d'écran de plus de 3 mois",
                    "Les captures servent souvent une fois. Trie-les : supprime-les ou range-les par mois.",
                    "Trier", oldShots.sumOf { it.size }
                )
            )
            if (f.large.isNotEmpty()) out.add(
                Proposal(
                    Action.PLAN_LARGE, R.drawable.ic_storage, if (full) 2 else 1, "${f.large.size} gros fichier${pl(f.large.size)} (plus de 100 Mo)",
                    "Les fichiers les plus lourds, triés par taille. Rien n'est coché : choisis ce que tu veux supprimer.",
                    "Voir la liste", f.large.sumOf { it.size }
                )
            )
            val msg = f.messaging.filter { it.modified in 1 until now - 180 * 86_400_000L }
            if (msg.sumOf { it.size } > 300L shl 20) out.add(
                Proposal(
                    Action.PLAN_MESSAGING, R.drawable.ic_notifications, 1, "Vieux médias de messageries",
                    "${msg.size} photos, vidéos ou vocaux reçus sur WhatsApp, Telegram ou Signal il y a plus de 6 mois.",
                    "Voir", msg.sumOf { it.size }
                )
            )
            val oldDl = f.downloads.filter { it.modified in 1 until now - 180 * 86_400_000L && !it.isApk }
            if (oldDl.sumOf { it.size } > 200L shl 20) out.add(
                Proposal(
                    Action.PLAN_DOWNLOADS, R.drawable.ic_download, 0, "Téléchargements oubliés",
                    "${oldDl.size} fichiers téléchargés il y a plus de 6 mois dans le dossier Download.",
                    "Voir", oldDl.sumOf { it.size }
                )
            )
        }

        // ---------------- applications
        if (apps.unused.isNotEmpty()) out.add(
            Proposal(
                Action.UNUSED_APPS, R.drawable.ic_apps, if (apps.unused.size >= 8) 2 else 1,
                "${apps.unused.size} appli${pl(apps.unused.size)} pas ouverte${pl(apps.unused.size)} depuis 30 jours",
                "Elles prennent de la place et tournent parfois en arrière-plan. Tu choisis lesquelles désinstaller, une par une.",
                "Choisir", apps.unused.sumOf { it.totalBytes }
            )
        )
        if (apps.totalCache > 500L shl 20) out.add(
            Proposal(
                Action.APP_CACHE, R.drawable.ic_broom, 1, "Cache des applis : ${sz(apps.totalCache)}",
                "Le cache se reconstruit, mais certaines applis le laissent grossir sans limite. Je te montre les plus gourmandes pour le vider.",
                "Voir les applis", apps.totalCache
            )
        )
        if (apps.exempt.size >= 3) out.add(
            Proposal(
                Action.BATTERY_EXEMPT, R.drawable.ic_battery, 1, "${apps.exempt.size} applis échappent à l'économie de batterie",
                "Elles peuvent tourner sans limite en arrière-plan : " + apps.exempt.take(5).joinToString(", ") { it.label } +
                    if (apps.exempt.size > 5) "…" else ". Retire celles qui n'en ont pas besoin.",
                "Vérifier"
            )
        )
        if (apps.bgLocation.isNotEmpty()) out.add(
            Proposal(
                Action.BG_LOCATION, R.drawable.ic_shield, if (apps.bgLocation.size >= 4) 1 else 0,
                "${apps.bgLocation.size} appli${pl(apps.bgLocation.size)} suivent ta position en permanence",
                apps.bgLocation.take(5).joinToString(", ") { it.label } + ". La localisation en arrière-plan use la batterie et touche à ta vie privée.",
                "Vérifier"
            )
        )

        // ---------------- système et sécurité
        if (security?.unsupported == true) {
            val n = security.steps.size
            val d = security.doneCount
            out.add(
                if (security.allDone) Proposal(
                    Action.SECURITY_PROTECT, R.drawable.ic_shield, 0, "Protégé autant que possible",
                    "${os.manufacturer} ne met plus à jour ce modèle, mais toutes les protections possibles sont en place. " +
                        "Refais les vérifications une fois par mois.", "Revoir"
                ) else Proposal(
                    Action.SECURITY_PROTECT, R.drawable.ic_shield, if (d * 2 < n) 2 else 1,
                    "Ton téléphone ne reçoit plus de mises à jour",
                    "${os.manufacturer} ne publie plus de correctif pour ce modèle (le dernier a ${os.patchAgeMonths} mois). " +
                        "Tu ne peux pas l'installer toi-même, mais ces gestes ferment la plupart des failles : $d sur $n faits.",
                    "Me protéger"
                )
            )
        } else if (os.patchAgeMonths > 6) out.add(
            Proposal(
                Action.SECURITY_UPDATE, R.drawable.ic_shield, if (os.patchAgeMonths > 12) 2 else 1,
                "Correctif de sécurité vieux de ${os.patchAgeMonths} mois",
                "Les failles corrigées depuis restent ouvertes. Cherche une mise à jour du système" +
                    (if (os.patchAgeMonths > 24) " : à cet âge, le fabricant ne suit souvent plus le modèle." else ".") +
                    " S'il n'y en a pas, je te montre comment te protéger quand même.",
                "Chercher"
            )
        )
        if (os.uptimeMs > 7L * 86_400_000) out.add(
            Proposal(
                Action.RESTART, R.drawable.ic_refresh, if (os.uptimeMs > 21L * 86_400_000) 1 else 0,
                "Allumé depuis ${os.uptimeMs / 86_400_000} jours",
                "Un redémarrage par semaine vide la mémoire, relance les services bloqués et applique certaines mises à jour.",
                "Redémarrer"
            )
        )

        // ---------------- mémoire et batterie
        if (ram.low || (ram.total > 0 && ram.availPct < 15)) out.add(
            Proposal(
                Action.MEMORY_TIPS, R.drawable.ic_memory, 1, "Mémoire vive saturée (${ram.availPct} % libre)",
                "Ferme les applis récentes que tu n'utilises plus et désactive les widgets animés. Si c'est fréquent, retire les applis qui démarrent seules.",
                "Applis récentes"
            )
        )
        battery?.let { b ->
            if (b.health != android.os.BatteryManager.BATTERY_HEALTH_GOOD && b.health != android.os.BatteryManager.BATTERY_HEALTH_UNKNOWN) out.add(
                Proposal(
                    Action.BATTERY_SETTINGS, R.drawable.ic_battery, 2, "Batterie : ${b.healthText.lowercase()}",
                    "Android signale un problème de batterie. Évite de la laisser chauffer et fais-la contrôler si l'autonomie baisse vite.",
                    "Réglages batterie"
                )
            )
            else if ((b.cycles ?: 0) > 500 || b.tempC >= 40) out.add(
                Proposal(
                    Action.BATTERY_SETTINGS, R.drawable.ic_battery, if (b.tempC >= 42) 2 else 0,
                    if (b.tempC >= 40) "Batterie chaude (${b.tempC.toInt()} °C)" else "${b.cycles} cycles de charge",
                    "Pour la faire durer : active la charge adaptative ou la limite à 80 % si ton téléphone la propose, et évite de jouer en chargeant.",
                    "Réglages batterie"
                )
            )
        }
        if (cpu.thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) out.add(
            Proposal(
                Action.MEMORY_TIPS, R.drawable.ic_thermo, 2, "Le téléphone chauffe",
                "Android réduit déjà la puissance pour se protéger. Ferme les jeux et la navigation GPS, retire la coque et évite le soleil.",
                "Applis récentes"
            )
        )
        return out.sortedWith(compareByDescending<Proposal> { it.severity }.thenByDescending { it.gain })
    }

    private fun pl(n: Int) = if (n > 1) "s" else ""

    /** Une phrase à dire après l'analyse. */
    fun sentence(r: Report): String {
        val worst = r.subs.filter { it.known }.minByOrNull { it.score }
        val top = r.proposals.firstOrNull { it.severity >= 1 && it.action !in setOf(Action.GRANT_MEDIA, Action.GRANT_USAGE, Action.GRANT_ALL_FILES) }
        val gain = r.proposals.sumOf { it.gain }
        return buildString {
            append("Ton téléphone a ${r.score} sur 100 : ${r.verdict.lowercase()}.")
            if (worst != null && worst.score < 70 && ':' !in r.verdict) append(" Point faible : ${worst.label.lowercase()}.")
            if (top != null) append(" Je te conseille d'abord : ${top.title.replaceFirstChar { it.lowercase() }}.")
            if (gain > 200L shl 20) append(" Jusqu'à ${DeviceInfo.size(gain)} libérables, avec ton accord.")
        }
    }
}
