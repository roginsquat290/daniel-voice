package com.daniel.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * Comprend une phrase en français et l'exécute.
 * Les commandes fixes marchent sans internet. Ce qui n'est pas reconnu part au mode IA (si une clé est configurée).
 */
class CommandProcessor(
    private val context: Context,
    private val prefs: Prefs,
    private val listener: Listener
) {
    interface Listener {
        /** Message à dire / afficher. */
        fun say(text: String)
        /** Affiche une info sans la dire (bulle, notification). */
        fun status(text: String)
        /** Demande l'arrêt de l'écoute. */
        fun stopListening()
        /** Le contrôle de l'écran est désactivé : prévenir et proposer de le réactiver. */
        fun needAccessibility()
        /** Prochain énoncé = suite de la commande en cours (ex. le texte d'un SMS). */
        fun expectFollowUp(prompt: String, handler: (String) -> Unit)
        /** Question posée pendant une tâche : à dire, et à garder ouverte (écran, notification) jusqu'à la réponse. */
        fun ask(q: Questions.Question) = expectFollowUp(q.text) { Questions.answer(q.id, it) }
    }

    private val phone = PhoneActions(context)
    private val launcher = AppLauncher(context).also { it.prepare() }
    private val main = Handler(Looper.getMainLooper())
    val agent = AiAgent(context, prefs)
    private val shortcuts = Shortcuts(context)
    private val helpdesk by lazy { Helpdesk(context, phone, launcher, listener) { findSetting(it) } }
    /** Applis installées d'abord : ouvrir, chercher dedans, musique, sites, questions. */
    private val apps by lazy {
        AppCommands(
            context, phone, launcher, listener,
            aiReady = { aiReady() && acc != null }, aiBusy = { agent.running }, askAi = { fallback(it, null) }, again = { handle(it) }
        )
    }

    private val acc: ControlService? get() = ControlService.instance

    /** L'IA, ou une recherche par la loupe d'une appli, est en train de toucher l'écran. */
    val agentRunning: Boolean get() = agent.running || apps.searching

    fun cancelAgent() {
        agent.cancel()
        apps.cancel()
    }

    private fun aiReady() = AiRouter.anyReady(context)

    /** Exécute une commande. [raw] est la phrase telle que reconnue. */
    fun handle(raw: String, onNotUnderstood: (() -> Unit)? = null) {
        val text = raw.trim().trimEnd('.', '!', '?')
        if (text.isEmpty()) return
        // Une tâche attend une réponse : « Daniel, oui » y répond, même longtemps après la question
        Questions.current?.let { q -> if (q.accepts(text) && Questions.answer(q.id, q.choice(text) ?: text)) return }
        apps.cancel()   // une nouvelle demande remplace la recherche en cours dans une appli
        val n = norm(text)
        try {
            // « refais » : répète la dernière commande
            if (Regex("^(refais( le| la| ca| cela)?|recommence|encore une fois|une nouvelle fois|refais la meme chose|repete l action)$").containsMatchIn(n)) {
                val last = shortcuts.lastCommand
                if (last.isBlank()) listener.say("Je n'ai encore rien fait.") else handle(last)
                return
            }
            if (manageShortcuts(text, n)) return
            // « Quand… alors… » : avant le découpage en étapes (« puis »), car l'action peut en contenir
            Automations.parse(n)?.let { createAutomation(it); return }
            // Mission longue : « occupe-toi de… », « mission : … » (avant le découpage, la tâche peut contenir « puis »)
            Missions.request(text)?.let { startMission(it); return }
            shortcuts.lastCommand = text
            // raccourci personnel : « bonne nuit » → « mode silencieux puis éteins la lampe »
            shortcuts.alias(text)?.let { target ->
                if (Shortcuts.key(target) != Shortcuts.key(text)) {
                    runChain(text, splitChain(target), onNotUnderstood); return
                }
            }
            val parts = splitChain(text)
            if (parts.size > 1 && aiReady() && acc != null && Missions.looksLikeMission(n)) {
                startMission(text); return
            }
            if (parts.size > 1) {
                runChain(text, parts, onNotUnderstood); return
            }
            single(text, onNotUnderstood)
        } catch (e: Exception) {
            TaskStatus.finish()
            listener.say("Erreur : ${e.message ?: "inconnue"}")
        }
    }

    private fun norm(text: String) =
        TextUtil.wordsToDigits(TextUtil.norm(text).replace("'", " ").replace("\\s+".toRegex(), " ").trim())

    /** Une seule commande : règle fixe (instantanée), sinon IA. */
    private fun single(text: String, onNotUnderstood: (() -> Unit)?) {
        val t0 = android.os.SystemClock.uptimeMillis()
        if (runRules(text, norm(text))) {
            // Commande directe : faite tout de suite, sans internet
            if (!TaskStatus.active || TaskStatus.mode == TaskStatus.Mode.DIRECT) {
                if (!TaskStatus.active) TaskStatus.start(text, TaskStatus.Mode.DIRECT, 300)
                TaskStatus.step("Fait sans internet en ${TaskStatus.seconds(android.os.SystemClock.uptimeMillis() - t0 + 50)}", 0)
                if (!chainRunning) TaskStatus.finish()
            }
        } else fallback(text, onNotUnderstood)
    }

    /** « ouvre WhatsApp puis descends » → deux commandes enchaînées. */
    private fun splitChain(text: String): List<String> {
        val n = TextUtil.norm(text)
        // Pas de découpe dans un message dicté (« envoie un SMS à Paul disant j'arrive puis je mange »)
        if (Regex("\\b(sms|message|texto|disant|ecris|ecrit|dicte|note)\\b").containsMatchIn(n)) return listOf(text)
        return text.split(Regex("\\s*(?:,\\s*)?\\b(?:puis|et ensuite|ensuite|et apr[eè]s|apr[eè]s [çc]a)\\b\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim().trim(',') }.filter { it.isNotBlank() }
    }

    @Volatile
    private var chainRunning = false

    private fun runChain(goal: String, parts: List<String>, onNotUnderstood: (() -> Unit)?) {
        if (parts.size == 1) {
            single(parts[0], onNotUnderstood); return
        }
        chainRunning = true
        TaskStatus.start(goal, TaskStatus.Mode.DIRECT, parts.size * 1200L)
        fun next(i: Int) {
            if (i >= parts.size) {
                chainRunning = false
                if (TaskStatus.mode == TaskStatus.Mode.DIRECT) TaskStatus.finish()
                return
            }
            if (TaskStatus.mode == TaskStatus.Mode.DIRECT) TaskStatus.step("« ${parts[i]} »", (parts.size - i) * 1200L)
            single(parts[i], null)
            // on attend que l'appli s'ouvre (ou que l'IA ait fini) avant la suite
            val waitStep = object : Runnable {
                override fun run() {
                    if (agentRunning) main.postDelayed(this, 400) else next(i + 1)
                }
            }
            main.postDelayed(waitStep, 1100)
        }
        next(0)
    }

    /** Créer, lister ou supprimer des raccourcis à la voix. */
    private fun manageShortcuts(raw: String, n: String): Boolean {
        // « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe »
        Regex("^\\s*(?:quand je dis|si je dis|lorsque je dis)\\s+[«\"]?(.+?)[»\"]?\\s*,?\\s+(?:fais|tu fais|lance|alors)\\s+(.+)$", RegexOption.IGNORE_CASE).find(raw)?.let {
            return createAlias(it.groupValues[1], it.groupValues[2])
        }
        // « crée un raccourci bonne nuit qui fait … » / « crée un raccourci bonne nuit : … »
        Regex("^\\s*(?:cr[ée]e|ajoute|nouveau)\\s+(?:un\\s+)?raccourci\\s+[«\"]?(.+?)[»\"]?\\s*(?::|qui fait|pour faire|pour)\\s+(.+)$", RegexOption.IGNORE_CASE).find(raw)?.let {
            return createAlias(it.groupValues[1], it.groupValues[2])
        }
        Regex("^(?:supprime|efface|oublie|enleve) (?:le )?raccourci (.+)$").find(n)?.let {
            val name = it.groupValues[1]
            val removed = shortcuts.removeAlias(name)
            if (!removed) shortcuts.forgetLearned(name)
            listener.say(if (removed) "Raccourci « $name » supprimé." else "D'accord, j'ai oublié « $name ».")
            return true
        }
        if (Regex("^(?:oublie|efface|supprime) (?:tous )?(?:les |mes )?raccourcis( appris)?$").containsMatchIn(n)) {
            shortcuts.forgetLearned()
            listener.say("J'ai oublié les raccourcis appris, sauf ceux que tu as choisi de garder.")
            return true
        }
        if (Regex("^(?:liste|montre|quels sont|dis moi)( moi)? (?:les |mes )?raccourcis$").containsMatchIn(n)) {
            val a = shortcuts.aliases()
            val l = shortcuts.learned()
            listener.say(
                if (a.isEmpty() && l.isEmpty()) "Tu n'as pas encore de raccourci. Dis par exemple : quand je dis bonne nuit, fais mode silencieux puis éteins la lampe."
                else buildString {
                    if (a.isNotEmpty()) append("Tes raccourcis : ").append(a.keys.joinToString(", ")).append(". ")
                    if (l.isNotEmpty()) append("J'ai aussi appris ${l.size} tâche${if (l.size > 1) "s" else ""} que je refais sans réfléchir.")
                }
            )
            return true
        }
        return false
    }

    private fun createAlias(trigger: String, command: String): Boolean {
        val t = trigger.trim().trim(',', ' ')
        val c = command.trim().trimEnd('.')
        if (t.isBlank() || c.isBlank()) return false
        shortcuts.setAlias(t, c)
        listener.say("C'est noté : quand tu diras « $t », je ferai « $c ».")
        return true
    }

    private fun needAcc(): ControlService? {
        val a = acc
        if (a == null) listener.needAccessibility()
        return a
    }

    private fun ok(msg: String = "") {
        if (msg.isNotEmpty()) listener.say(msg) else listener.status("Fait")
    }

    /** Partie de la phrase d'origine (avec accents et majuscules) située après le mot-clé. */
    private fun rawAfter(raw: String, keywords: String): String? {
        val r = Regex("^\\s*(?:$keywords)\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
        return r.find(raw)?.groupValues?.get(1)?.trim()
    }

    private fun dirOf(w: String): ControlService.Dir? = when {
        w.contains("bas") || w.contains("descend") || w.contains("suivant") -> ControlService.Dir.DOWN
        w.contains("haut") || w.contains("monte") || w.contains("precedent") -> ControlService.Dir.UP
        w.contains("gauche") -> ControlService.Dir.LEFT
        w.contains("droite") -> ControlService.Dir.RIGHT
        else -> null
    }

    private fun runRules(raw: String, n: String): Boolean {
        fun m(p: String) = Regex("^(?:$p)$").find(n)
        fun has(p: String) = Regex(p).containsMatchIn(n)

        // ---------------- aide
        if (m("aide|au secours|qu est ce que tu (sais|peux) faire|que sais tu faire|liste des commandes|(ouvre|montre|affiche)( moi)? (le guide|les fonctionnalites|tes fonctionnalites|l aide)|guide|fonctionnalites") != null) {
            GuideActivity.open(context)
            listener.say("Voici tout ce que je sais faire."); return true
        }

        // ---------------- « Montre-moi comment » : Daniel montre où toucher, l'utilisateur fait les gestes
        // (un réglage connu s'ouvre directement : « comment je fais pour activer le partage de connexion »)
        Regex("^(?:montre moi comment|explique moi comment|apprends moi a|apprends moi comment|guide moi pour|comment on fait pour|comment je fais pour) (.+)$").find(n)
            ?.takeIf { SettingsGuide.find(n) == null }?.let { m ->
                if (!aiReady()) { listener.say("Pour te guider à l'écran, il me faut une IA : Gemini gratuit ou l'IA intégrée."); return true }
                if (acc == null) { listener.needAccessibility(); return true }
                guide(m.groupValues[1]); return true
            }

        // ---------------- « Regarde-moi faire » : apprendre une tâche en observant l'utilisateur
        if (ControlService.recorder != null && has("^(c est fini|c est termine|j ai fini|j ai termine|termine|fini|c est bon j ai fini|arrete de regarder|stop|tu peux arreter)$")) {
            finishWatching(); return true
        }
        if (has("^(regarde moi faire|regarde comment je fais|observe moi|apprends en me regardant|je vais te montrer( comment (faire|on fait))?|je te montre( comment (faire|on fait))?|apprends cette tache|apprends ca)$")) {
            startWatching(); return true
        }

        // ---------------- bulles d'aide : revoir les visites guidées
        if (has("^(re)?(voir|montre|affiche|lance)( moi)? (encore )?(l aide|les bulles( d aide)?|le tutoriel|la visite( guidee)?)$|^(tutoriel|visite guidee)$")) {
            prefs.resetTours()
            PhoneActions(context).start(
                android.content.Intent(context, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(TutorialBubbles.EXTRA_SHOW_TOUR, true)
            )
            listener.say("Je te remontre l'aide. Les bulles reviendront aussi sur chaque écran.")
            return true
        }

        // ---------------- missions longues : journal et avancement
        if (Missions.isStatusRequest(n)) {
            listener.say(Missions.statusSpeech(agent.current?.takeIf { it.mission } ?: agent.current)); return true
        }
        if (Missions.isJournalRequest(n)) {
            val count = Missions.all(context).size
            MissionsActivity.open(context)
            listener.say(if (count == 0) "Le journal est vide. Confie-moi une mission, par exemple : occupe-toi de retrouver mes factures du mois et fais-m'en un récapitulatif."
            else "Voici le journal : ce que j'ai fait, étape par étape.")
            return true
        }

        // ---------------- automatisations « Quand… alors… »
        if (has("^((liste|montre|affiche|ouvre|quelles sont)( moi)? )?(mes |les )?automatisations$|^(supprime|efface|arrete|desactive)( moi)? (une |l |mes |les |toutes les |toutes mes )?automatisations?")) {
            val n0 = Automations.all(context).size
            AutomationsActivity.open(context)
            listener.say(if (n0 == 0) "Tu n'as pas encore d'automatisation. Dis par exemple : quand la batterie est pleine, préviens-moi."
            else "Tu as $n0 automatisation${if (n0 > 1) "s" else ""}. Tu peux les mettre en pause ou les supprimer à l'écran.")
            return true
        }

        // ---------------- applis installées : « cherche … sur … », « est-ce que j'ai … ? »
        // (tôt, car l'endroit est nommé : « trouve des chaussures sur Vinted » n'est pas une recherche avec la caméra)
        if (apps.search(raw) || apps.question(raw)) return true

        // ---------------- anti-arnaque : Daniel lit l'écran et dit si ça ressemble à une arnaque
        if (has("\\barnaque\\b|\\b(arnaqu|escroqu|phishing|hameconnage)") ||
            has("^(est ce que )?(ce|cet|cette) (message|sms|mail|e mail|lien|site|page|appel|annonce) (est )?(il |elle )?(fiable|sur|serieux|serieuse|vrai|legitime|dangereux|dangereuse)$") ||
            has("^verifie (ce|cet|cette) (message|sms|mail|e mail|lien|site|page|annonce)$")
        ) {
            checkScam(n); return true
        }

        // ---------------- dépannage et réglages à la voix (Helpdesk) : constat dit, correction seulement après un « oui »
        if (helpdesk.handle(n)) return true

        // ================= SANTÉ DU TÉLÉPHONE (HealthActivity, DeviceInfo, StorageAssistant) — début
        // Historique des rangements : l'annulation est toujours confirmée à l'écran, jamais faite en silence.
        if (has("^(annule|annuler|defais|defaire)\\b.*\\b(rangement|tri)\\b|^remets? (mes fichiers|tout|les fichiers) (en place|comme avant)$")) {
            FileManagerActivity.openHistory(context, undoLast = true)
            listener.say("Voici ton dernier rangement. Confirme à l'écran pour remettre les fichiers à leur place."); return true
        }
        if (has("historique (des |de mes |du |de |de mon )?(rangements?|stockage)|^qu est ce que tu as range|^qu as tu range")) {
            FileManagerActivity.openHistory(context)
            listener.say("Voici l'historique de tes rangements."); return true
        }
        if (has("^((ouvre|affiche|montre|lance)( moi)? )?(mes fichiers|le gestionnaire de fichiers|gestionnaire de fichiers|l explorateur de fichiers|explorateur de fichiers)$|^ou sont (mes fichiers|mes fichiers ranges|les fichiers ranges)$")) {
            FileManagerActivity.open(context)
            listener.say("Voici tes fichiers."); return true
        }
        // Optimisation du système et du matériel : ouvre la liste à l'écran, Daniel ne change jamais un réglage seul.
        if (has("^(optimise|optimiser|accelere|accelerer|booste|booster|ameliore|ameliorer)( moi)? (mon |le |ton |l |la )?(telephone|smartphone|portable|appareil|mobile|systeme|materiel|performances?|autonomie)$") ||
            has("^((ouvre|affiche|montre|lance|fais)( moi)? )?(l )?optimisation( (du|de mon|de l|de la|des))? ?(telephone|smartphone|portable|systeme|materiel|batterie|appareil)?$") ||
            has("^optimiser? (le )?systeme et (le )?materiel$")
        ) {
            HealthActivity.open(context, section = HealthActivity.SECTION_OPTIMIZE)
            listener.say("Voici les optimisations du système et du matériel. Chaque point est mesuré ; touche un bouton pour ouvrir le bon réglage, je ne change rien à ta place."); return true
        }
        // Rangement du stockage : ouvre l'assistant avec la demande. Rien n'est fait sans confirmation à l'écran.
        val storageWords = "stockage|fichiers?|photos?|images?|captures?|telechargements?|documents?|videos?|doublons?|apk|musiques?|audios?|espace|place|memoire|pdf"
        if (has("^(range|ranger|organise|organiser|trie|trier|classe|classer|nettoie|nettoyer|fais (le|du) menage|libere|liberer|deplace|regroupe)( moi)?\\b.*\\b($storageWords)\\b") ||
            has("^(supprime|efface|vire|enleve)( moi)? (les |mes |tous les |toutes les )?(doublons|fichiers en double|photos en double|captures|vieilles captures|apk|vieux apk|gros fichiers|vieux fichiers|vieux telechargements|telechargements)") ||
            has("^(trouve|montre|cherche|liste|affiche|quels sont)( moi)? (les |mes )?(plus )?(gros fichiers|fichiers (volumineux|lourds|en double)|doublons|apk|fichiers apk)|ce qui prend (le plus de |de la )?place")
        ) {
            HealthActivity.open(context, raw)
            listener.say("Je prépare un plan de rangement. Vérifie-le à l'écran : rien ne bouge sans ton accord."); return true
        }
        if (has("^((montre|affiche|ouvre|fais|donne|lance)( moi)? )?(la |le |l |un |une )?(sante|etat|bilan|diagnostic|analyse|check ?up|point)( de sante)?( global| globale| complet| complete)?( (de|du|sur|d))?( (mon|ma|le|la|l|ton))? ?(telephone|smartphone|portable|appareil|mobile|tel)$") ||
            has("^(optimise|optimiser|nettoie|nettoyer|accelere|accelerer|analyse|analyser|ausculte|soigne)( moi)? (mon |le |ton )?(telephone|smartphone|portable|appareil|mobile)$") ||
            has("^(ouvre |affiche |montre )?(le )?(tableau de bord|dashboard) (sante|du telephone)$")
        ) {
            HealthActivity.open(context)
            listener.status("J'analyse ton téléphone…")
            Thread {
                val msg = try { HealthAnalyzer.sentence(HealthAnalyzer.analyze(context)) } catch (_: Exception) { "Je n'ai pas pu terminer l'analyse." }
                main.post { listener.say(msg) }
            }.start()
            return true
        }
        if (has("(carte graphique|\\bgpu\\b|processeur graphique|puce graphique)")) {
            Thread { val msg = DeviceInfo.gpuSentence(); main.post { listener.say(msg) } }.start(); return true
        }
        if (has("(processeur|\\bcpu\\b|chipset|\\bsoc\\b)") && has("quel|quelle|c est quoi|nom|mon|dis|combien|puissant") || has("combien (de|j ai de|y a t il de|il y a de) coeurs")) {
            listener.say(DeviceInfo.cpuSentence(context)); return true
        }
        if (has("\\b(ram|memoire vive)\\b") && has("^(combien|quel|quelle|ma |la |il me reste|reste|etat|dis|j ai|ai je)|^(ram|memoire vive)$")) {
            listener.say(DeviceInfo.ramSentence(context)); return true
        }
        if (has("^(combien|quelle|il me reste|reste)\\b.*\\bmemoire$")) {
            listener.say(DeviceInfo.storageSentence(context) + " " + DeviceInfo.ramSentence(context)); return true
        }
        if (has("^(combien|quel|quelle|il me reste|il reste|reste|j ai|ai je|etat)\\b.*\\b(stockage|espace (libre|disponible|de stockage)|place (libre|disponible|sur (mon|le) telephone)|memoire (interne|de stockage)|gigas?)\\b") ||
            has("^((mon|le) )?(stockage|espace) (libre|disponible|restant)$")
        ) {
            listener.say(DeviceInfo.storageSentence(context)); return true
        }
        if (has("(quelle|quel|c est quoi|dis moi)\\b.*\\b(version (d |de l )?android|version du systeme|version de mon telephone|android)\\b") ||
            has("^version (d )?android$|(correctif|patch|mise a jour) de securite") || has("^(quel|c est quoi) (est )?(mon|ce) (modele|telephone)$")
        ) {
            listener.say(DeviceInfo.androidSentence()); return true
        }
        // ================= SANTÉ DU TÉLÉPHONE — fin

        // ================= RÉSEAU (NetworkActivity, NetworkInfo, NetworkTools) — début
        NetworkTools.voiceIntent(n)?.let { v ->
            when (v) {
                NetworkTools.Voice.OPEN -> { NetworkActivity.open(context); listener.say("Voici le gestionnaire de réseau.") }
                NetworkTools.Voice.STATUS -> { NetworkActivity.open(context); listener.say(NetworkInfo.sentence(context)) }
                NetworkTools.Voice.WIFI -> {
                    val c = NetworkInfo.read(context)
                    NetworkActivity.open(context)
                    listener.say(when {
                        c.kind != NetworkTools.Kind.WIFI -> "Tu n'es pas connecté en Wi-Fi. " + NetworkInfo.sentence(context, c)
                        c.ssid == null -> "Tu es en Wi-Fi, mais Android cache son nom sans l'autorisation de localisation. Touche « Afficher le nom du Wi-Fi » à l'écran."
                        else -> NetworkInfo.sentence(context, c)
                    })
                }
                NetworkTools.Voice.TEST -> {
                    NetworkActivity.open(context, "test")
                    listener.status("Je teste ta connexion…")
                    Thread {
                        val lat = listOfNotNull(NetworkInfo.tcpLatency("1.1.1.1"), NetworkInfo.tcpLatency("8.8.8.8")).minOrNull()
                        val dns = NetworkInfo.dnsTime(context, "example.com")
                        val msg = if (lat == null) "Les serveurs de test ne répondent pas : ta connexion semble coupée."
                        else "Latence $lat millisecondes" + (dns?.let { ", résolution DNS $it millisecondes" } ?: "") +
                            (if (lat > NetworkTools.SLOW_LATENCY_MS) ". C'est lent, regarde les conseils à l'écran." else ". La connexion répond bien.")
                        main.post { listener.say(msg) }
                    }.start()
                }
                NetworkTools.Voice.SPEED -> {
                    NetworkActivity.open(context, "speed")
                    listener.say("Je lance le test de débit à l'écran. Sur données mobiles, je te demande d'abord confirmation.")
                }
                NetworkTools.Voice.DATA -> {
                    NetworkActivity.open(context, "data")
                    Thread {
                        val u = try { NetworkInfo.monthUsage(context) } catch (_: Exception) { null }
                        val msg = u?.let { NetworkInfo.usageSentence(it) }
                            ?: "Pour compter les données, autorise l'accès aux données d'utilisation : touche « Autoriser l'accès » à l'écran."
                        main.post { listener.say(msg) }
                    }.start()
                }
            }
            return true
        }
        // ================= RÉSEAU — fin

        // ---------------- arrêt de l'écoute
        if (m("(arrete|stop|cesse|desactive toi|tais toi)( d| de)? ecouter|(arrete|desactive|ferme) daniel|au revoir|bonne nuit") != null) {
            listener.say("D'accord, j'arrête d'écouter.")
            listener.stopListening(); return true
        }

        // ---------------- numéros à l'écran
        if (has("^(montre|affiche|mets|active)( moi)? (les )?(numeros|chiffres)$|^numeros?$|^numerote")) {
            val a = needAcc() ?: return true
            val c = a.showLabels()
            listener.say(if (c == 0) "Je ne vois rien de cliquable." else "Dis le numéro de l'élément.")
            return true
        }
        if (has("^(cache|enleve|masque|retire)( les)? (numeros|chiffres)$")) {
            acc?.hideLabels(); ok(); return true
        }
        m("(?:(?:appuie|appuyer|clique|cliquer|touche|toucher|tape|taper|selectionne|choisis|ouvre|numero) )?(?:sur |le |la )?(?:numero |n )?(\\d{1,3})")?.let {
            val a = needAcc() ?: return true
            val id = it.groupValues[1].toInt()
            if (a.lastElements.isEmpty()) a.collectElements()
            val done = a.clickById(id)
            a.hideLabels()
            if (!done) listener.say("Je ne trouve pas le numéro $id.") else ok()
            return true
        }
        m("(?:appui long|appuie longtemps|reste appuye|maintiens|clic long)(?: sur)? (?:le |la |l )?(?:numero )?(\\d{1,3})")?.let {
            val a = needAcc() ?: return true
            if (!a.clickById(it.groupValues[1].toInt(), long = true)) listener.say("Numéro introuvable.") else ok()
            a.hideLabels(); return true
        }

        // ---------------- navigation système
        if (m("(retour|reviens|revenir|retourne|precedent|page precedente|en arriere)( en arriere)?") != null) {
            needAcc()?.back(); return true
        }
        if (m("(accueil|ecran d accueil|maison|bureau|home|va a l accueil|va sur (l |mon )?ecran d accueil|va sur la page d accueil|retourne a l accueil|menu principal)") != null) {
            needAcc()?.home(); return true
        }
        if (has("^(applications|applis|apps) recentes$|^multi ?taches?$|^recents?$|^(montre|affiche|ouvre) les (applications|applis|apps) (recentes|ouvertes)$")) {
            needAcc()?.recents(); return true
        }
        if (has("^(ferme|cache|referme|masque) (les )?notifications?$|^ferme le volet$")) {
            needAcc()?.closeNotifications(); return true
        }
        if (has("^((ouvre|affiche|montre|lis)( moi)? )?(les )?notifications?$|^volet( de notifications?)?$")) {
            if (n.startsWith("lis")) {
                val a = needAcc() ?: return true
                a.notifications()
                main.postDelayed({ listener.say(a.readScreenText().take(1200)) }, 1200)
            } else needAcc()?.notifications()
            return true
        }
        if (has("^((ouvre|affiche) )?(les )?(reglages|parametres) rapides$|^raccourcis$")) {
            needAcc()?.quickSettings(); return true
        }
        if (has("^(verrouille|bloque|eteins)( l| le)? (ecran|telephone|portable)$|^verrouille$|^mets en veille$")) {
            val a = needAcc() ?: return true
            if (!a.lockScreen()) listener.say("Le verrouillage demande Android 9 ou plus.")
            return true
        }
        if (has("^(fais |prends )?(une )?capture( d ecran)?$|^screenshot$")) {
            val a = needAcc() ?: return true
            if (!a.screenshot()) listener.say("La capture demande Android 9 ou plus.")
            return true
        }
        if (has("^(menu (d )?alimentation|eteindre le telephone|eteins le telephone|redemarre( le telephone)?)$")) {
            needAcc()?.powerDialog(); return true
        }
        if (has("^ecran (partage|divise)$|^partage d ecran$")) {
            needAcc()?.splitScreen(); return true
        }
        if (has("^(lis|lire|qu est ce qu il y a sur|que dit|decris)( moi)?( l| le| la)? ?(ecran|page)$")) {
            val a = needAcc() ?: return true
            val t = a.readScreenText()
            listener.say(if (t.isBlank()) "L'écran ne contient pas de texte lisible." else t.take(1500))
            return true
        }

        // ---------------- visage et caméras
        if (has("^(traduis|traduire|traduction)( moi)?( (ce texte|ca|ce que je vois|ce panneau|ce menu|cette notice|cette etiquette|ce document|en direct|avec la camera|en photo))?$|^(ouvre |lance )?(la )?(traduction en direct|camera de traduction|traduction)$")) {
            EyesActivity.open(context, EyesActivity.ACT_TRANSLATE); return true
        }
        if (has("^(explique|resume|lis et explique)( moi)? (ce|cette|le|la|mon|ma) (courrier|lettre|document|papier|facture|avis|releve|contrat)|^(c est quoi|qu est ce que c est que) (ce|cette) (courrier|lettre|papier|facture|avis)")) {
            EyesActivity.open(context, EyesActivity.ACT_LETTER); return true
        }
        if (has("^(ouvre |lance )?(la )?visionneuse$")) {
            ViewerActivity.open(context, "qr"); return true
        }
        if (has("^(scanne|scanner|numerise|fais un pdf|cree un pdf|transforme en pdf|mets en pdf)( (ce|le|la|ces|les) (tableau|cours|document|page|pages|feuille|feuilles|texte))?( en pdf)?$")) {
            ViewerActivity.open(context, "pdf"); return true
        }
        if (has("^(scanne|lis|lire|ouvre)( le| un| ce)? (qr ?code|code qr|code barre|code-barre)$")) {
            ViewerActivity.open(context, "qr"); return true
        }
        if (has("^(lecture|mode|lis|lire) (en )?mains libres$|^(active|lance) (la )?lecture mains libres$|^(ouvre |affiche |montre )?(le )?clavier (des yeux|avec les yeux|de la tete|discret)$|^(contacteurs? camera|commande (par|avec) (le visage|les yeux|la tete))$")) {
            listener.say("Pour piloter le téléphone sans parler ni toucher, active les contacteurs caméra d'Android : sourire, hausser les sourcils ou ouvrir la bouche. Je t'ouvre les réglages d'accessibilité.")
            PhoneActions(context).start(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        if (has("^(qu est ce que tu vois|que vois tu|tu vois quoi|decris (ce que tu vois|l environnement|autour de toi|la scene|ce qu il y a devant (toi|moi))|regarde autour( de toi)?|qu est ce qu il y a devant (toi|moi))$")) {
            EyesActivity.open(context, EyesActivity.ACT_DESCRIBE); return true
        }
        if (has("^(agis|voir puis agir|ajoute (ca|cet evenement|ce rendez vous) (a|dans) (mon|l) agenda|enregistre (ce contact|cette carte( de visite)?)|cree (ce|le) contact|rappelle moi (cette facture|ce paiement|de payer ca)|qu est ce que je peux faire avec (ca|ceci))$")) {
            EyesActivity.open(context, EyesActivity.ACT_ACT); return true
        }
        if (has("^(lis|lire|lis moi) (ce texte|ca|le texte|ce document|cette page|ce papier|cette lettre|ce panneau|cette etiquette|ce qui est ecrit)$")) {
            EyesActivity.open(context, EyesActivity.ACT_READ); return true
        }
        Regex("^(?:aide moi a trouver|trouve moi|trouve|cherche autour de toi|ou sont mes|ou est mon|ou est ma|ou sont les|ou est le|ou est la) (.+)$").find(n)?.let {
            val what = it.groupValues[1]
            val raw2 = rawAfter(raw, "aide-moi à trouver|aide moi à trouver|aide moi a trouver|trouve-moi|trouve moi|trouve|cherche autour de toi|où sont|ou sont|où est|ou est") ?: what
            // « où est la tour Eiffel » reste une recherche sur la carte
            if (!Regex("^(ou est|ou sont) (le|la|les) ").containsMatchIn(n) || Regex("(cle|cles|lunettes|telephone|portefeuille|sac|telecommande|chat|chien|stylo|carte)").containsMatchIn(what)) {
                EyesActivity.open(context, EyesActivity.ACT_FIND, raw2.trimEnd('?', ' '))
                return true
            }
        }

        // ---------------- défilement et glissements
        m("(?:glisse|balaie|swipe)(?: vers)?(?: la| le)? (gauche|droite|haut|bas)")?.let {
            val a = needAcc() ?: return true
            dirOf(it.groupValues[1])?.let { d -> a.swipeDir(d) }
            return true
        }
        m("(?:fais defiler|defile|defiler|scroll|descends|descend|monte|remonte|va)(?: vers)?(?: le| la| en)? ?(bas|haut|gauche|droite)?(?: encore)?")?.let {
            val word = it.groupValues[1].ifEmpty { if (n.startsWith("monte") || n.startsWith("remonte")) "haut" else "bas" }
            val a = needAcc() ?: return true
            a.scroll(dirOf(word) ?: ControlService.Dir.DOWN); return true
        }
        if (has("^page suivante$|^plus bas$|^encore$|^suite$")) {
            needAcc()?.scroll(ControlService.Dir.DOWN); return true
        }
        if (has("^plus haut$|^tout en haut$")) {
            needAcc()?.scroll(ControlService.Dir.UP); return true
        }

        // ---------------- texte
        if (!Regex("^\\s*(écris|ecris) (à|a) ", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            rawAfter(raw, "écris|ecris|écrit|ecrit|écrire|ecrire|tape le texte|saisis|dicte|marque")?.let { t ->
                val a = needAcc() ?: return true
                if (!a.typeText(t, append = true)) listener.say("Aucun champ de texte n'est sélectionné.") else ok()
                return true
            }
        }
        if (has("^(efface|supprime|vide)( tout| le texte| le champ| tout le texte)?$")) {
            needAcc()?.clearText(); return true
        }
        if (has("^(valide|valider|entree|ok valide|confirme|envoie|envoyer|envoie le message|lance la recherche)$")) {
            val a = needAcc() ?: return true
            if (!a.pressEnter()) listener.say("Je ne trouve pas de bouton pour valider.")
            return true
        }

        // ---------------- appels et SMS
        rawAfter(raw, "envoie un (?:sms|message|texto) à|envoie un (?:sms|message|texto) a|envoyer un (?:sms|message|texto) à|envoyer un (?:sms|message|texto) a|(?:sms|texto|message) (?:à|a)|écris à|ecris à|ecris a")?.let { rest ->
            val split = Regex("\\s+(?:disant|pour dire|qui dit|en disant|que|:)\\s+", RegexOption.IGNORE_CASE).split(rest, 2)
            val who = split[0]
            val body = split.getOrNull(1)
            val number = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
            if (number == null) {
                listener.say("Je ne trouve pas $who dans tes contacts."); return true
            }
            val sendIt = { msg: String ->
                if (phone.sendSms(number, msg)) listener.say("Message envoyé à $who.")
                else listener.say("Je n'ai pas pu envoyer le message.")
            }
            if (body.isNullOrBlank()) {
                listener.expectFollowUp("Que dois-je écrire à $who ?") { sendIt(it) }
            } else sendIt(body)
            return true
        }
        m("(?:appelle|appeler|telephone a|telephoner a|passe un appel a|compose le|compose) (.+)")?.let {
            val who = rawAfter(raw, "appelle|appeler|téléphone à|telephone a|téléphoner à|passe un appel à|compose le|compose") ?: it.groupValues[1]
            val number = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
            if (number == null) listener.say("Je ne trouve pas $who dans tes contacts.")
            else {
                listener.say("J'appelle $who."); main.postDelayed({ phone.call(number) }, 900)
            }
            return true
        }
        if (has("^(decroche|reponds|repondre|accepte)( l| a l)?( appel)?$")) {
            if (acc?.clickByText("répondre") != true) phone.answerCall()
            return true
        }
        if (has("^(raccroche|raccrocher|termine l appel|fin d appel|refuse l appel)$")) {
            val a = acc
            if (a == null || !(a.clickByText("raccrocher") || a.clickByText("terminer l'appel") || a.clickByText("refuser")))
                listener.say("Je ne trouve pas le bouton pour raccrocher.")
            return true
        }

        // ---------------- son
        if (has("^(monte|augmente|hausse) (le son|le volume|la musique)$|^plus fort$|^volume plus$")) {
            phone.volume(true); return true
        }
        if (has("^(baisse|diminue|descends) (le son|le volume|la musique)$|^moins fort$|^volume moins$")) {
            phone.volume(false); return true
        }
        m("(?:mets |regle )?(?:le )?volume (?:a|au) (\\d{1,3})(?: pour ?cents?| %)?")?.let {
            phone.setVolumePercent(it.groupValues[1].toInt()); return true
        }
        if (has("^(mets le )?volume (au )?max(imum)?$")) { phone.setVolumePercent(100); return true }
        if (has("^(coupe le son|mets en sourdine|sourdine|silence|mute)$")) { phone.mute(true); return true }
        if (has("^(remets|reactive|retablis) le son$")) { phone.mute(false); return true }
        if (has("^(mode |mets en |active le mode )?(silencieux|silence total)$")) {
            phone.ringerMode(AudioManager.RINGER_MODE_SILENT); return true
        }
        if (has("^(mode |mets en |active le mode )?vibreur$")) { phone.ringerMode(AudioManager.RINGER_MODE_VIBRATE); return true }
        if (has("^(mode normal|mode sonnerie|active la sonnerie|remets la sonnerie)$")) {
            phone.ringerMode(AudioManager.RINGER_MODE_NORMAL); return true
        }
        if (has("ne pas deranger")) {
            phone.doNotDisturb(!has("desactive|enleve|coupe|arrete")); return true
        }

        // ---------------- médias
        if (has("^(pause|mets (tout |la musique |la chanson |la video |le film )?(en|sur) pause( sur [a-z0-9 ]{1,20})?|stop la musique|arrete la musique)$")) { phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE); return true }
        if (has("^(lecture|reprends|reprendre|play|relance la musique|continue la musique)$")) {
            phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY); return true
        }
        if (has("^((chanson|morceau|piste|titre|musique|video) suivante?|suivant|next|passe)$")) {
            phone.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); return true
        }
        if (has("^((chanson|morceau|piste|titre|musique|video) precedente?)$")) {
            phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); return true
        }
        // « youtube chats drôles » (« YouTube Music » est le nom d'une autre appli)
        if (AppCatalog.byName(raw) == null) rawAfter(raw, "youtube|you tube")?.let {
            apps.searchOn(AppCatalog.byKey("youtube"), it); return true
        }
        if (apps.music(raw)) return true

        // ---------------- lampe, luminosité, connexions
        if (has("\\b(lampe|torche)\\b|^(allume|eteins|active|desactive|coupe) (le )?flash$")) {
            val off = has("eteins|eteindre|desactive|coupe|arrete|ferme")
            if (!phone.torch(!off)) listener.say("Je n'ai pas pu contrôler la lampe.")
            return true
        }
        if (has("luminosite")) {
            val num = Regex("(\\d{1,3})").find(n)?.groupValues?.get(1)?.toInt()
            val okb = when {
                has("auto") -> phone.autoBrightness()
                num != null -> phone.brightness(num)
                has("max|fond|plus forte") -> phone.brightness(100)
                has("min|plus faible") -> phone.brightness(5)
                has("augmente|monte|plus") -> phone.brightness(80)
                has("baisse|diminue|moins") -> phone.brightness(25)
                else -> phone.openSettings("affichage")
            }
            if (!okb) listener.say("Autorise Daniel à modifier les paramètres système, puis redis la commande.")
            return true
        }
        if (has("^(active|desactive|coupe|allume|eteins|ouvre|mets|enleve)? ?(le )?(wifi|wi fi)$")) { phone.wifiPanel(); return true }
        if (has("^(active|desactive|coupe|allume|eteins|ouvre)? ?(le )?bluetooth$")) { phone.bluetoothSettings(); return true }
        if (has("^(active|desactive|coupe|allume|eteins|ouvre|mets)? ?(le )?(mode )?avion$")) { phone.openSettings("avion"); return true }
        if (has("^(active|desactive|coupe|ouvre)? ?(les )?donnees( mobiles)?$|^internet$")) { phone.internetPanel(); return true }
        if (has("^(ouvre |affiche )?(le )?(panneau )?volume$")) { phone.volumePanel(); return true }

        // ---------------- horloge, infos
        if (has("quelle heure|l heure qu il est|donne moi l heure")) { listener.say(phone.timeText()); return true }
        if (has("quel jour|quelle date|on est le combien|date d aujourd hui")) { listener.say(phone.dateText()); return true }
        if (has("batterie") && !has("parametres|reglages")) { listener.say(phone.batteryText()); return true }

        Regex("(?:reveil|alarme|reveille moi)(?: pour| a| demain a| demain matin a)? (\\d{1,2}) ?(?:h|heures?)? ?(\\d{1,2})?").find(n)?.let {
            val h = it.groupValues[1].toInt()
            val mn = it.groupValues[2].toIntOrNull() ?: 0
            if (phone.setAlarm(h, mn)) listener.say("Réveil réglé à $h heures ${if (mn > 0) mn.toString() else ""}.")
            else listener.say("Aucune application de réveil disponible.")
            return true
        }
        if (has("^(montre|affiche|ouvre) (les |mes )?(alarmes|reveils)$")) { phone.showAlarms(); return true }
        Regex("(?:minuteur|minuterie|chrono|compte a rebours|timer)(?: de| pour)? (\\S+(?: \\S+)?) (secondes?|minutes?|heures?)").find(n)?.let {
            val num = TextUtil.parseNumber(it.groupValues[1]) ?: return@let
            val mult = when {
                it.groupValues[2].startsWith("sec") -> 1
                it.groupValues[2].startsWith("min") -> 60
                else -> 3600
            }
            if (phone.setTimer(num * mult)) listener.say("Minuteur de $num ${it.groupValues[2]} lancé.")
            else listener.say("Aucune application de minuteur disponible.")
            return true
        }

        // ---------------- web, cartes, photos
        if (has("^(prends|prendre|fais) (une )?(photo|selfie)$|^(ouvre )?(l )?appareil photo$|^camera$")) {
            phone.camera(); return true
        }
        if (has("^(filme|fais une video|enregistre une video)$")) { phone.camera(video = true); return true }
        rawAfter(raw, "itinéraire vers|itineraire vers|itinéraire pour|emmène-moi à|emmène moi à|emmene moi a|guide-moi vers|guide moi vers|navigue vers|aller à|aller a|comment aller à|comment aller a")?.let {
            phone.navigate(it); return true
        }
        rawAfter(raw, "où est|ou est|où se trouve|ou se trouve|montre-moi sur la carte|montre moi sur la carte|cherche sur la carte|carte de")?.let {
            phone.showOnMap(it); return true
        }
        if (apps.site(raw)) return true
        // Recherche internet seulement si elle est demandée ; une question est répondue à voix haute ;
        // « cherche le DNS privé » ou « cherche dans mes photos » reste une action sur le téléphone (IA ou réglages).
        SearchIntent.classify(n)?.let { r ->
            when (r.kind) {
                SearchIntent.Kind.WEB -> {
                    val q = if (Regex("^(?:recherche|cherche)(?: moi)? ", RegexOption.IGNORE_CASE).containsMatchIn(raw) &&
                        !Regex("internet|google|le web|le net", RegexOption.IGNORE_CASE).containsMatchIn(raw)
                    ) rawAfter(raw, "recherche-moi|cherche-moi|recherche moi|cherche moi|recherche|cherche") ?: r.query else r.query
                    // « ouvre Leboncoin puis cherche un vélo » : dans l'appli qui vient de s'ouvrir
                    if (chainRunning && apps.searchInOpened(AppCatalog.clean(q, AppCatalog.Kind.OTHER))) return true
                    phone.webSearch(q); return true
                }
                SearchIntent.Kind.QUESTION -> { answerQuestion(raw); return true }
                SearchIntent.Kind.PHONE -> return apps.openBare(raw)
                SearchIntent.Kind.CAMERA -> {
                    EyesActivity.open(context, EyesActivity.ACT_DESCRIBE); listener.say("Je regarde."); return true
                }
            }
        }

        // ---------------- réglages
        m("(?:ouvre |va dans |affiche )?(?:les )?(?:parametres|reglages)(?: du| de la| des| de l| de)? ?(.*)")?.let {
            phone.openSettings(it.groupValues[1]); return true
        }

        // ---------------- ouvrir une application (sinon le site du service, sinon une adresse)
        if (apps.open(raw)) return true
        m("(?:ouvre|ouvrir|lance|lancer|demarre|demarrer|va sur|va dans|affiche|montre moi|ouvre moi|ouvre l application|lance l application)(?: l application| l appli)? (.+)")?.let {
            val name = it.groupValues[1].removePrefix("l ").removePrefix("le ").removePrefix("la ").removePrefix("les ")
            // Peut-être un bouton à l'écran ("ouvre Paramètres du compte")
            return acc?.clickByText(name) == true || apps.notFound(raw)
        }

        // ---------------- cliquer sur un élément par son nom
        m("(?:appuie|appuyer|clique|cliquer|touche|toucher|tape|taper|selectionne|choisis|active|desactive|coche|decoche)(?: sur| le bouton| sur le bouton)? (.+)")?.let {
            val target = rawAfter(raw, "appuie sur le bouton|appuie sur|appuyer sur|clique sur le bouton|clique sur|cliquer sur|touche|toucher|tape sur|tape|sélectionne|selectionne|choisis|active|désactive|desactive|coche|décoche|decoche|appuie|clique") ?: it.groupValues[1]
            val a = needAcc() ?: return true
            if (!a.clickByText(target)) {
                if (aiReady()) return false
                listener.say("Je ne trouve pas « $target » à l'écran. Dis « montre les numéros ».")
            }
            return true
        }
        m("(?:appui long|appuie longtemps|reste appuye|maintiens|clic long)(?: sur)? (.+)")?.let {
            val a = needAcc() ?: return true
            if (!a.clickByText(it.groupValues[1], long = true)) listener.say("Je ne trouve pas cet élément.")
            return true
        }

        // ---------------- le nom d'une appli dit tout seul ; sans IA, l'appli dont parle la phrase
        return apps.openBare(raw)
    }

    /** Réponses de l'agent IA : il parle, demande ton accord (missions) et propose de retenir une tâche réussie. */
    internal fun agentCallback() = object : AiAgent.Callback {
        @Volatile
        var candidate: String? = null
        // l'avancement s'affiche via TaskStatus (bulle + visage)
        override fun onProgress(text: String) {}
        override fun onSay(text: String) = main.post { listener.say(text) }.let { }
        override fun onLearnCandidate(goal: String) {
            candidate = goal
        }
        override fun onAsk(q: Questions.Question) = main.post { listener.ask(q) }.let { }
        override fun onRemind(q: Questions.Question) = main.post { if (Questions.current?.id == q.id) listener.ask(q) }.let { }
        override fun onDone(summary: String) = main.post {
            val goal = candidate
            if (goal == null) listener.say(summary) else askToLearn(summary, goal)
        }.let { }
    }

    /** Mission longue : plan, gestes en autonomie, accord avant tout envoi ou suppression, relecture, compte rendu. */
    private fun startMission(goal: String) {
        if (!aiReady()) {
            listener.say("Pour mener une mission, il me faut une IA : Gemini gratuit ou l'IA intégrée. Tu peux l'activer dans les réglages."); return
        }
        if (acc == null) { listener.needAccessibility(); return }
        if (agent.running) { listener.say("Je suis déjà sur une tâche. Dis « où en es-tu », ou « stop » pour l'annuler."); return }
        listener.say("D'accord, je m'en occupe. Je fais un plan, je te demande ton accord avant tout envoi ou suppression, et je te fais un compte rendu. Dis « où en es-tu » quand tu veux.")
        agent.run(goal, agentCallback(), mission = true)
    }

    private fun guide(what: String) {
        listener.say("D'accord, je te montre. Fais chaque geste toi-même, j'entoure l'endroit à toucher.")
        agent.run(what, object : AiAgent.Callback {
            override fun onProgress(text: String) {}
            override fun onSay(text: String) = main.post { listener.say(text) }.let { }
            override fun onDone(summary: String) = main.post { listener.say(summary) }.let { }
        }, guideMode = true)
    }

    private fun startWatching() {
        needAcc() ?: return
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        val launchers = context.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
        val rec = TaskRecorder(context.packageName, launchers)
        ControlService.recorder = rec
        listener.say("D'accord, je regarde. Fais la tâche normalement, puis dis : Daniel, c'est fini.")
        // Sécurité : l'observation s'arrête seule au bout de 5 minutes
        main.postDelayed({ if (ControlService.recorder === rec) finishWatching() }, 5 * 60_000L)
    }

    private fun finishWatching() {
        val rec = ControlService.recorder ?: return
        ControlService.recorder = null
        val steps = rec.steps()
        if (steps.isEmpty()) {
            listener.say("Je n'ai vu aucun geste. Dis « regarde-moi faire » et recommence."); return
        }
        val pwd = if (rec.sawPassword) " Je n'ai pas retenu le mot de passe que tu as tapé." else ""
        fun askName(prompt: String) {
            listener.expectFollowUp(prompt) { name ->
                if (!Shortcuts.isClearGoal(name)) {
                    askName("Donne-lui un nom d'au moins deux mots, par exemple : commande ma pizza."); return@expectFollowUp
                }
                shortcuts.saveLearned(name, TaskRecorder.toActions(steps), taught = true)
                if (!shortcuts.validateLearned(name) && shortcuts.findLearned(name) == null) {
                    listener.say("Je n'ai pas pu retenir cette tâche : certains gestes n'avaient pas de nom à l'écran."); return@expectFollowUp
                }
                listener.say("C'est appris. Dis « ${Shortcuts.cleanPhrase(name)} » et je le refais. Tu la retrouves dans la mémoire.")
            }
        }
        askName("J'ai retenu ${steps.size} étape${if (steps.size > 1) "s" else ""} : ${TaskRecorder.summary(steps)}.$pwd Comment j'appelle cette tâche ?")
    }

    /** Nouvelle automatisation : Daniel la redit et ne l'enregistre qu'après un « oui ». */
    private fun createAutomation(r: Automations.Rule) {
        val needsScreen = r.kind == Automations.Kind.MESSAGE_FROM || r.kind == Automations.Kind.APP_NOTIFICATION
        val warn = if (needsScreen && acc == null) " Il faudra activer le contrôle de l'écran pour que je voie les messages." else ""
        listener.expectFollowUp("Je retiens : ${Automations.describe(r)}$warn C'est bon ?") { ans ->
            if (SeeAndAct.isYes(ans) || Regex("^(c est bon|parfait|enregistre|valide)").containsMatchIn(norm(ans))) {
                Automations.add(context, r)
                listener.say("C'est enregistré. Ça fonctionne tant que Daniel est démarré. Dis « mes automatisations » pour les voir.")
            } else listener.say("D'accord, je n'enregistre rien.")
        }
    }

    /** Anti-arnaque à la demande : règles sur le téléphone, puis avis de l'IA (locale si le texte est sensible). */
    private fun checkScam(n: String) {
        if (Regex("\\b(appel|telephone|au bout du fil|conseiller)\\b").containsMatchIn(n) && !Regex("\\b(message|sms|mail|lien|page)\\b").containsMatchIn(n)) {
            listener.say(
                "Je n'entends pas les appels. Raccroche si on te demande un code, un virement, tes identifiants ou d'installer une application. " +
                    "Puis rappelle toi-même ta banque ou l'organisme avec le numéro de son site officiel ou au dos de ta carte."
            ); return
        }
        val a = needAcc() ?: return
        val text = a.readScreenText()
        if (text.isBlank()) { listener.say("Je ne vois pas de texte à l'écran. Ouvre le message ou la page, puis redemande-moi."); return }
        val rules = ScamDetector.analyze(text)
        if (!aiReady()) { listener.say(ScamDetector.speech(rules, asked = true)); return }
        listener.status("Je vérifie ce message…")
        Thread {
            val ai = try { ScamDetector.parseAi(AiText.ask(context, ScamDetector.AI_SYSTEM, text.take(3000), json = true)) } catch (_: Exception) { null }
            val v = ScamDetector.merge(rules, ai)
            main.post { listener.say(ScamDetector.speech(v, asked = true)) }
        }.start()
    }

    /** Question de culture générale : réponse courte à voix haute par l'IA ; sans IA, recherche internet. */
    private fun answerQuestion(raw: String) {
        if (!AiText.ready(context, "chat")) { phone.webSearch(raw); return }
        listener.status("Je réfléchis…")
        Thread {
            val answer = try {
                AiText.ask(
                    context,
                    "Tu es Daniel, un assistant vocal français. Réponds à la question en deux ou trois phrases courtes, " +
                        "faciles à écouter, sans liste ni mise en forme. Si tu ne sais pas, dis-le simplement.",
                    raw
                ).trim()
            } catch (_: Exception) {
                ""
            }
            main.post {
                if (answer.isBlank()) { phone.webSearch(raw); listener.say("Je n'ai pas de réponse sûre. Voici une recherche internet.") }
                else listener.say(answer)
            }
        }.start()
    }

    /** Réglage inconnu : l'IA va le chercher dans les Paramètres ; sans IA, Daniel ouvre les Paramètres et explique. */
    private fun findSetting(what: String) {
        phone.start(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
        if (aiReady() && acc != null) {
            listener.status("Je cherche « $what » dans les Paramètres")
            main.postDelayed({
                fallback(
                    "Dans les Paramètres d'Android déjà ouverts, va jusqu'au réglage « $what ». Utilise la loupe de recherche des Paramètres si besoin. " +
                        "Arrête-toi sur l'écran de ce réglage sans rien modifier, puis dis où il se trouve.", null
                )
            }, 700)
        } else {
            listener.say("Je ne connais pas encore ce réglage. Touche la loupe en haut des Paramètres et tape « $what ».")
        }
    }

    /** Mémoire : une tâche réussie n'est rejouée qu'après un « oui » clair (sinon elle reste à valider dans Mémoire). */
    private fun askToLearn(summary: String, goal: String) {
        listener.expectFollowUp("$summary Je retiens cette tâche pour la refaire plus vite ? Dis oui ou non.") { ans ->
            val a = TextUtil.norm(ans)
            when {
                Regex("^(oui|ouais|ok|d accord|vas y|retiens|garde|bien sur|volontiers)\\b").containsMatchIn(a) -> {
                    shortcuts.validateLearned(goal); listener.say("C'est retenu.")
                }
                Regex("^(non|pas la peine|oublie|laisse|surtout pas)\\b").containsMatchIn(a) -> {
                    shortcuts.rejectPending(goal); listener.say("D'accord, je ne la retiens pas.")
                }
                else -> listener.say("Je la laisse à valider dans Mémoire.")
            }
        }
    }

    private fun fallback(raw: String, onNotUnderstood: (() -> Unit)?) {
        // 1) Mode IA : il voit l'écran et enchaîne les actions tout seul.
        if (aiReady()) {
            if (acc == null) {
                listener.needAccessibility(); return
            }
            agent.run(raw, agentCallback(), mission = Missions.looksLikeMission(norm(raw)))
            return
        }
        // 2) Sans IA : peut-être le nom d'un bouton dit tout seul ("Paramètres", "Suivant")
        if (acc?.clickByText(raw) == true) return
        // 3) ou le nom d'une application
        launcher.find(raw)?.let { if (launcher.launch(it)) return }
        if (onNotUnderstood != null) {
            onNotUnderstood(); return
        }
        listener.say("Je n'ai pas compris « $raw ». Dis « aide » pour la liste des commandes.")
    }

    companion object {
        const val HELP_SHORT =
            "Tu peux dire par exemple : ouvre WhatsApp, appelle Marie, envoie un SMS à Paul disant j'arrive, " +
                "retour, accueil, notifications, descends, clique sur Envoyer, montre les numéros, " +
                "écris bonjour, monte le son, allume la lampe, réveil à 7 heures, quelle heure est-il, " +
                "lis l'écran, ou arrête d'écouter."
    }
}
