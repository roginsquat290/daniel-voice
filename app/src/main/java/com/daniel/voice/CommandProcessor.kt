package com.daniel.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * Comprend une phrase en français et l'exécute.
 * Les commandes fixes marchent sans internet. Ce qui n'est pas reconnu part au mode IA (si une clé est configurée).
 * Édition play : l'IA répond aux questions et montre où toucher, elle ne fait jamais les gestes (voir [showInstead]).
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
        /** Daniel commence ([on]) ou finit de montrer des gestes : sa carte est à l'écran, à côté de l'endroit à toucher. */
        fun guiding(on: Boolean) {}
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
            aiReady = { Edition.AUTONOMOUS_AI && aiReady() && acc != null }, aiBusy = { agent.running },
            askAi = { if (Edition.AUTONOMOUS_AI) fallback(it, null) else offerGuide(it) }, again = { handle(it) }
        )
    }

    private val acc: ControlService? get() = ControlService.instance

    /** Daniel est occupé : l'IA, ou une recherche par la loupe d'une appli, touche l'écran, ou une IA lui prépare une réponse. */
    val agentRunning: Boolean get() = agent.running || apps.searching || thinking

    fun cancelAgent() {
        agent.cancel()
        apps.cancel()
        forget()
    }

    /** La réponse qu'une IA prépare, et que Daniel dira. [leave] : comment ne plus l'attendre. */
    private inner class Waiting(val leave: () -> Unit = {}) {
        /** Rien depuis un moment : qui ne regarde pas l'écran doit savoir que Daniel est toujours là. */
        val still = Runnable { listener.say(AnswerAi.STILL) }
    }
    private var waiting: Waiting? = null
    val thinking: Boolean get() = waiting != null
    private fun waitFor(w: Waiting) { forget(); waiting = w; main.postDelayed(w.still, STILL_MS) }
    private fun forget() { waiting?.let { waiting = null; main.removeCallbacks(it.still); it.leave() } }

    /** Interroge une IA à part : [then] reçoit ce qu'elle répond, sauf si on a dit « stop » entre-temps. */
    private fun <T> think(status: String, ask: () -> T, then: (Result<T>) -> Unit) {
        val me = Waiting().also { waitFor(it) }
        listener.status(status)
        Thread {
            val r = runCatching(ask)
            main.post { if (waiting === me) { forget(); then(r) } }
        }.start()
    }

    private fun aiReady() = AiRouter.anyReady(context)

    /** Exécute une commande. [raw] est la phrase telle que reconnue. */
    fun handle(raw: String, onNotUnderstood: (() -> Unit)? = null) {
        // « Daniel, ouvre WhatsApp », écrit comme on le dirait
        val text = raw.trim().trimEnd(*END).replace(Regex("^(?:dis |hé |ok )?${Regex.escape(prefs.wakeWord)}\\s*[,:!]\\s*", RegexOption.IGNORE_CASE), "")
        if (text.isEmpty()) return
        // Une tâche attend une réponse : « Daniel, oui » y répond, même longtemps après la question
        Questions.current?.let { q -> if (q.accepts(text) && Questions.answer(q.id, q.choice(text) ?: text)) return }
        var busy = apps.searching
        apps.cancel()   // une nouvelle demande remplace la recherche en cours dans une appli
        val n = norm(text)
        if (agentRunning && VoiceService.isCancel(n)) { cancelAgent(); listener.say("Annulé."); return }
        if (guideWord(n)) return
        // « On y va » accepte ce que Daniel propose ; toute autre demande referme sa question
        if (offer != 0L) { val id = offer; if (GO.matches(n) && Questions.answer(id, text)) return else Questions.close(id); busy = true }
        // « Regarde-moi faire » a son propre « stop »
        if (VoiceService.isCancel(n) && ControlService.recorder == null) { halt(n, busy); return }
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
            if (Edition.AUTONOMOUS_AI && parts.size > 1 && aiReady() && acc != null && Missions.looksLikeMission(n)) {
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

    /** « Stop » : Daniel laisse ce qu'il faisait, sinon il se tait, sinon il coupe la musique (« laisse tomber » n'y touche pas). */
    private fun halt(n: String, busy: Boolean) {
        when {
            busy -> listener.say("Annulé.")
            Speaker.talking -> Speaker.hushAll()
            phone.musicActive && Regex("^(stop|arrete)").containsMatchIn(n) -> phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            else -> listener.say("D'accord.")
        }
    }

    private fun norm(text: String) =
        TextUtil.wordsToDigits(TextUtil.norm(text).replace("'", " ").replace("\\s+".toRegex(), " ").trim())

    /** Une seule commande : règle fixe (instantanée), sinon IA. */
    private fun single(text: String, onNotUnderstood: (() -> Unit)?) {
        val t0 = android.os.SystemClock.uptimeMillis()
        if (runRules(text, norm(text))) {
            // Commande directe : faite tout de suite, sans internet
            if (!thinking && (!TaskStatus.active || TaskStatus.mode == TaskStatus.Mode.DIRECT)) {
                if (!TaskStatus.active) TaskStatus.start(text, TaskStatus.Mode.DIRECT, 300)
                TaskStatus.step("Fait sans internet en ${TaskStatus.seconds(android.os.SystemClock.uptimeMillis() - t0 + 50)}", 0)
                if (!chainRunning) TaskStatus.finish()
            }
        } else fallback(text, onNotUnderstood)
    }

    /** « ouvre WhatsApp puis descends » → deux commandes enchaînées. */
    private fun splitChain(text: String): List<String> {
        val n = TextUtil.norm(text)
        // Pas de découpe dans un message dicté (« envoie un SMS à Paul disant j'arrive puis je mange »), ni dans une question
        if (Regex("\\b(sms|message|texto|disant|ecris|ecrit|dicte|note)\\b|^comment\\b").containsMatchIn(n)) return listOf(text)
        return text.split(Regex("\\s*(?:,\\s*)?\\b(?:puis|et ensuite|ensuite|et apr[eè]s|apr[eè]s [çc]a)\\b\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim().trim(',') }.filter { it.isNotBlank() }
    }

    @Volatile
    private var chainRunning = false
    /** Édition play : ce qui reste à faire après l'étape en cours. Une étape à montrer emporte la suite avec elle, et arrête l'enchaînement. */
    private var chainRest = emptyList<String>()
    private var chainCut = false

    private fun runChain(goal: String, parts: List<String>, onNotUnderstood: (() -> Unit)?) {
        if (parts.size == 1) {
            single(parts[0], onNotUnderstood); return
        }
        chainRunning = true
        TaskStatus.start(goal, TaskStatus.Mode.DIRECT, parts.size * 1200L)
        chainCut = false
        val byRule = automatic
        fun next(i: Int) {
            if (i >= parts.size || chainCut) {
                chainRunning = false
                if (TaskStatus.mode == TaskStatus.Mode.DIRECT) TaskStatus.finish()
                return
            }
            if (TaskStatus.mode == TaskStatus.Mode.DIRECT) TaskStatus.step("« ${parts[i]} »", (parts.size - i) * 1200L)
            chainRest = parts.drop(i + 1); automatic = byRule
            single(parts[i], null)
            chainRest = emptyList(); automatic = false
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

    private fun wanted(n: String): String? = Regex("^(?:$SHOW_ME) (.+)$").find(n)?.groupValues?.get(1)

    /** « Montre-moi comment activer le partage de connexion » : Daniel sait ouvrir cette page, le chemin jusqu'à elle est inutile. */
    private fun settingToSee(n: String): String? = wanted(n)?.let { "comment $it" }?.takeIf { SettingsGuide.find(it) != null }

    /** « Montre-moi comment envoyer une photo » : « envoyer une photo ». */
    private fun showMe(raw: String, n: String): String? = wanted(n)?.takeIf { settingToSee(n) == null }
        ?.let { rawAfter(raw, SHOW_ME.replace(" moi ", "[- ]moi ").replace(" a|", " [àa]|")) ?: it }

    // ---------------- une phrase pas encore finie : seulement ce qui prépare la suite, sans rien faire ni dire

    /** L'utilisateur dit « montre-moi comment… ». */
    fun asksToSee(partial: String): Boolean = Regex("(?:^| )(?:$SHOW_ME)(?: |$)").containsMatchIn(norm(partial))

    /** Il commence une question à laquelle une IA va répondre. */
    fun asks(partial: String): Boolean = FOR_AI.containsMatchIn(norm(partial))

    /** La connexion à l'IA s'ouvre pendant qu'il termine sa phrase. */
    fun warm(partial: String) = agent.warm(if (asksToSee(partial)) "tasks" else "chat")

    /** Il semble avoir fini : le trajet est déjà demandé, sauf si la réponse est écrite d'avance. */
    fun prepare(partial: String) { showMe(partial, norm(partial))?.takeIf { ' ' in it.trim() && ReadyAnswers.key(partial) == null }?.let { agent.prepare(it) } }

    /** Daniel sait déjà montrer exactement cela : il n'a rien de plus à entendre. « … une capture d'écran » peut encore finir par « sur un ordinateur ». */
    fun knowsAll(partial: String): Boolean =
        asksToSee(partial) && ReadyAnswers.key(partial) == null && showMe(partial, norm(partial))?.let { agent.knowsRoute(it) } == true

    // ---------------- une question reçoit une réponse

    /** « Comment faire une capture d'écran ? », « à qui est ce numéro ? » : l'IA répond, et la page donne de quoi agir. */
    private fun knownQuestion(raw: String): Boolean {
        val number = UnknownNumber.asked(raw)
        if (number != null) {
            val v = number.number?.let { UnknownNumber.about(it, phone.nameOf(it)) }
            answer(raw, v?.let { AnswerAi.about(it) }, v?.said ?: ASK_NUMBER)
            return true
        }
        // Un réglage que Daniel connaît : la page s'ouvre, le chemin jusqu'à elle est inutile
        if (ReadyAnswers.key(raw) == ReadyAnswers.HOTSPOT) return helpdesk.openSetting("partage de connexion")
        val a = ReadyAnswers.find(raw, AnswerActivity.brand) ?: return false
        answer(raw, AnswerAi.about(context, raw, a), a.said)
        return true
    }

    /**
     * L'IA répond à [question], à la voix et sur la page. [ask] null : il n'y a rien à lui demander. [written] : la réponse de secours,
     * sans IA ou si elle ne répond pas. [lead] : ce que Daniel dit avant.
     */
    private fun answer(question: String, ask: AnswerAi.Ask?, written: String, lead: String = "") {
        show(question)
        if (ask == null) { listener.say("$lead $written".trim()); return }
        follow(ask) { t ->
            if (!t.missing) listener.say(Replies.fromAi("$lead ${t.text.said}".trim()))
            else listener.say(listOf(lead, if (t.state == AnswerAi.State.FAILED) AnswerAi.FAILED else "", written).filter { it.isNotEmpty() }.joinToString(" "))
        }
    }

    /** Attend la réponse de l'IA : [then] la reçoit dès qu'elle peut se dire, ou quand elle ne viendra pas. */
    private fun follow(ask: AnswerAi.Ask, then: (AnswerAi.Talk) -> Unit) {
        var talk: AnswerAi.Talk? = null
        lateinit var me: Waiting
        val follower = { t: AnswerAi.Talk ->
            talk = t
            if (waiting === me && (t.over || t.sayable)) { forget(); if (t.sayable || t.missing) then(t) }
        }
        me = Waiting { talk?.let { AnswerAi.leave(it, follower = follower) } }
        waitFor(me)
        AnswerAi.follow(context, ask, follower = follower)
        if (waiting === me) listener.status(AnswerAi.THINKING)
    }

    private fun show(question: String) = phone.start(AnswerActivity.intent(context, question).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))

    /** Un trajet connu : entouré à l'écran si Daniel y a accès, sinon écrit, étape par étape. */
    private fun showRoute(goal: String) {
        if (acc != null) guide(goal) else { show("comment $goal"); listener.say(WRITTEN) }
    }

    /**
     * « Comment envoyer une photo sur WhatsApp ? » : l'IA le dit, puis Daniel propose de le montrer. Sans accès à l'écran, sa réponse
     * s'affiche avec les étapes. Sans IA, ou si elle ne répond pas, le trajet connu suffit.
     */
    private fun explainRoute(goal: String) {
        val steps = AnswerActivity.steps(context, goal)
        if (steps == null || automatic) { showRoute(goal); return }
        if (acc == null) { answer("comment $goal", AnswerAi.about(goal, steps, read = true), WRITTEN); return }
        follow(AnswerAi.about(goal, steps, read = false)) { t ->
            if (t.missing) guide(goal)
            else propose("${Replies.fromAi(t.text.said)} $SHOW_YOU") { yes -> if (yes) guide(goal) else listener.say("D'accord.") }
        }
    }

    /** Daniel n'a pas la réponse. Une question peut partir sur Internet si l'utilisateur le veut ; une demande mal entendue se répète. */
    private fun dontKnow(raw: String, onNotUnderstood: (() -> Unit)?) {
        val n = norm(raw)
        when {
            // « Quels sont mes derniers messages ? » : Internet n'en sait rien
            !automatic && A_QUESTION.containsMatchIn(n) && (howTo(raw) != null || !SearchIntent.aboutPhone(n)) ->
                propose("Je n'ai pas cette réponse. Je la cherche sur Internet ?") { yes -> if (yes) phone.webSearch(raw) else listener.say("D'accord.") }
            onNotUnderstood != null -> onNotUnderstood()
            else -> listener.say(notUnderstood(raw))
        }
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
        if (EyesActivity.shootIfAiming(n)) return true

        // ---------------- aide
        if (m("aide|au secours|qu est ce que tu (sais|peux) faire|que sais tu faire|liste des commandes|(ouvre|montre|affiche)( moi)? (le guide|les fonctionnalites|tes fonctionnalites|l aide)|guide|fonctionnalites") != null) {
            GuideActivity.open(context)
            listener.say("Voici tout ce que je sais faire."); return true
        }

        if (m("(?:(?:ouvre|montre|affiche)(?: moi)? )?(?:les |la liste des |des )?questions frequentes") != null) {
            phone.start(AnswerActivity.intent(context)); listener.say("Touche une question, ou pose-moi la tienne."); return true
        }

        // ---------------- bavardage
        if (has("^(comment (vas tu|tu vas|ca va|allez vous|va tu)|(est ce que )?(ca va|tu vas bien))$")) {
            listener.say("Très bien, merci. Dis-moi ce que je peux faire pour toi."); return true
        }
        if (has("^(comment (tu t appelles|t appelles tu|est ce que tu t appelles)|(quel est|c est quoi) ton (nom|prenom)|(qui es tu|tu es qui|t es qui))$")) {
            listener.say("Je m'appelle Daniel. Je t'aide à te servir de ton téléphone, à la voix ou au doigt."); return true
        }

        // ---------------- les questions les plus posées
        if (knownQuestion(raw)) return true

        // ---------------- « Montre-moi comment » : Daniel montre où toucher, l'utilisateur fait les gestes
        settingToSee(n)?.let { return helpdesk.openSetting(it) }
        showMe(raw, n)?.let { goal ->
            // Une demande courante ou un trajet déjà montré ne demandent ni IA ni accès à l'écran
            if (agent.knowsRoute(goal)) { showRoute(goal); return true }
            if (!aiReady()) { listener.say(GuideText.NEEDS_AI); return true }
            if (acc == null) { listener.needAccessibility(); return true }
            guide(goal); return true
        }
        // « Comment envoyer une photo sur WhatsApp ? », sans dire « montre-moi »
        howTo(raw)?.takeIf { SettingsGuide.find(n) == null && agent.knowsRoute(it) }?.let { explainRoute(it); return true }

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
        if (agent.guiding && Missions.isStatusRequest(n)) {
            listener.say("Je te montre où toucher. ${TaskStatus.steps.lastOrNull()?.text.orEmpty()}".trim()); return true
        }
        if (!Edition.AUTONOMOUS_AI && Missions.isStatusRequest(n)) {
            listener.say(if (agent.running) "Je refais « ${TaskStatus.goal} »." else "Je n'ai rien en cours."); return true
        }
        if (!Edition.AUTONOMOUS_AI && Missions.isJournalRequest(n)) {
            listener.say("Dans cette version, c'est toi qui fais les gestes : je n'ai pas de missions, donc pas de journal. Tes dernières demandes sont dans Paramètres, à la page Aide.")
            return true
        }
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
        if (ScamDetector.isVictim(n)) {
            ScamActivity.open(context, victim = true)
            listener.say(ScamDetector.stepsSpeech()); return true
        }
        receivedMessage(raw)?.let { text ->
            // Le message lui-même a été écrit ou collé à Daniel : il est vérifié, jamais exécuté
            ScamActivity.open(context, text)
            listener.say(ScamDetector.speech(ScamDetector.analyze(text), asked = true)); return true
        }
        if (has("\\barnaque\\b|\\b(arnaqu|escroqu|phishing|hameconnage)") ||
            has("^(est ce que )?(ce|cet|cette) (message|sms|mail|e mail|lien|site|page|appel|annonce) (est )?(il |elle )?(fiable|sur|serieux|serieuse|vrai|legitime|dangereux|dangereuse)$") ||
            has("^verifie (ce|cet|cette) (message|sms|mail|e mail|lien|site|page|annonce)$")
        ) {
            checkScam(n); return true
        }

        // ---------------- dépannage et réglages à la voix (Helpdesk) : constat dit, correction seulement après un « oui »
        if (helpdesk.handle(n)) return true

        // ================= SANTÉ DU TÉLÉPHONE (HealthActivity, DeviceInfo, StorageAssistant) — début
        /** Édition play : sans accès aux fichiers, Daniel ne range rien ; l'écran de stockage d'Android montre ce qui prend de la place. */
        fun files(said: String, justLook: Boolean = false, open: () -> Unit): Boolean {
            if (Edition.ALL_FILES) { open(); listener.say(said) }
            else { phone.openSettings("stockage"); listener.say(if (justLook) STORAGE_SCREEN else NO_TIDYING) }
            return true
        }
        // Historique des rangements : l'annulation est toujours confirmée à l'écran, jamais faite en silence.
        if (has("^(annule|annuler|defais|defaire)\\b.*\\b(rangement|tri)\\b|^remets? (mes fichiers|tout|les fichiers) (en place|comme avant)$")) {
            return files("Voici ton dernier rangement. Confirme à l'écran pour remettre les fichiers à leur place.") { FileManagerActivity.openHistory(context, undoLast = true) }
        }
        if (has("historique (des |de mes |du |de |de mon )?(rangements?|stockage)|^qu est ce que tu as range|^qu as tu range")) {
            return files("Voici l'historique de tes rangements.") { FileManagerActivity.openHistory(context) }
        }
        if (has("^((ouvre|affiche|montre|lance)( moi)? )?(mes fichiers|le gestionnaire de fichiers|gestionnaire de fichiers|l explorateur de fichiers|explorateur de fichiers)$|^ou sont (mes fichiers|mes fichiers ranges|les fichiers ranges)$")) {
            if (!Edition.ALL_FILES && phone.openFiles()) { listener.say("Voici tes fichiers."); return true }
            return files("Voici tes fichiers.") { FileManagerActivity.open(context) }
        }
        // Optimisation du système et du matériel : ouvre la liste à l'écran, Daniel ne change jamais un réglage seul.
        if (has("^(optimise|optimiser|accelere|accelerer|booste|booster|ameliore|ameliorer)( moi)? (mon |le |ton |l |la )?(telephone|smartphone|portable|appareil|mobile|systeme|materiel|performances?|autonomie)$") ||
            has("^((ouvre|affiche|montre|lance|fais)( moi)? )?(l )?optimisation( (du|de mon|de l|de la|des))? ?(telephone|smartphone|portable|systeme|materiel|batterie|appareil)?$") ||
            has("^optimiser? (le )?systeme et (le )?materiel$")
        ) {
            HealthActivity.open(context, section = HealthActivity.SECTION_OPTIMIZE)
            listener.say("Voici ce qui peut accélérer ton téléphone, du plus utile au moins utile. Touche un bouton pour ouvrir le bon réglage, je ne change rien à ta place."); return true
        }
        // Rangement du stockage : ouvre l'assistant avec la demande. Rien n'est fait sans confirmation à l'écran.
        val storageWords = "stockage|fichiers?|photos?|images?|captures?|telechargements?|documents?|videos?|doublons?|apk|musiques?|audios?|espace|place|memoire|pdf"
        if (has("^(range|ranger|organise|organiser|trie|trier|classe|classer|nettoie|nettoyer|fais (le|du) menage|libere|liberer|deplace|regroupe)( moi)?\\b.*\\b($storageWords)\\b") ||
            has("^(supprime|efface|vire|enleve)( moi)? (les |mes |tous les |toutes les )?(doublons|fichiers en double|photos en double|captures|vieilles captures|apk|vieux apk|gros fichiers|vieux fichiers|vieux telechargements|telechargements|(dossiers|repertoires) vides)") ||
            has("^(trouve|montre|cherche|liste|affiche|quels sont)( moi)? (les |mes )?(plus )?(gros fichiers|fichiers (volumineux|lourds|en double)|doublons|apk|fichiers apk|(dossiers|repertoires) vides)|ce qui prend (le plus de |de la )?place")
        ) {
            return files(
                "Je prépare un plan de rangement. Vérifie-le à l'écran : rien ne bouge sans ton accord.",
                justLook = has("^(trouve|montre|cherche|liste|affiche|quels sont)\\b|ce qui prend\\b")
            ) { HealthActivity.open(context, raw) }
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
                NetworkTools.Voice.OPEN -> { NetworkActivity.open(context); listener.say("Voici ta connexion. Touche « Tester la connexion » pour la vérifier.") }
                NetworkTools.Voice.STATUS -> { NetworkActivity.open(context); listener.say(NetworkInfo.sentence(context)) }
                NetworkTools.Voice.WIFI -> {
                    val c = NetworkInfo.read(context)
                    if (!Edition.LOCATION && c.kind == NetworkTools.Kind.WIFI) {
                        // Édition play : pas de localisation, donc pas de nom de réseau ; l'écran du Wi-Fi d'Android l'affiche
                        phone.wifiPanel()
                        listener.say("Tu es en Wi-Fi. Le nom du réseau est sur cet écran."); return true
                    }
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
                    if (!Edition.APP_USAGE) {
                        phone.dataUsage()
                        listener.say("Android compte tes données sur cet écran."); return true
                    }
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
                main.postDelayed({ listener.say(TextUtil.upTo(a.readScreenText(), 1500)) }, 1200)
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
        if (ReadyAnswers.order(raw) == ReadyAnswers.CAPTURE) {
            if (acc?.screenshot() == true) return true
            // Daniel ne peut pas la faire : il dit pourquoi, et comment la faire soi-même
            val why = if (acc == null) "Pour la faire à ta place, il me faut le contrôle de l'écran." else "Je ne peux la faire qu'à partir d'Android 9."
            val how = ReadyAnswers.of(ReadyAnswers.CAPTURE, AnswerActivity.brand)
            if (automatic || how == null) { listener.say(why); return true }
            answer(how.question, AnswerAi.about(context, how.question, how), how.said, "$why Toi, tu peux déjà la faire.")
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
            listener.say(if (t.isBlank()) "L'écran ne contient pas de texte lisible." else TextUtil.upTo(t, 6000))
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
        if (ReadyAnswers.order(raw) == ReadyAnswers.QR || has("^(scanne|scanner|lis|lire|ouvre)( le| un| ce)? codes? barres?$")) {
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
        if (!Regex("^\\s*(écris|ecris) (?:un (?:sms|message|texto) )?(à|a|au) ", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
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
        if (m(CALLS) != null) {
            listener.say(if (phone.callHistory()) "Voici tes derniers appels. Un numéro inconnu ? Copie-le, puis demande-moi à qui il est." else "Je n'ai pas pu ouvrir l'appli Téléphone.")
            return true
        }
        rawAfter(raw, "(?:envoie|envoyer|écris|ecris) un (?:sms|message|texto) (?:à|a|au)|(?:sms|texto|message) (?:à|a|au)|écris (?:à|au)|ecris (?:à|a|au)")?.let { rest ->
            val split = Regex("\\s+(?:disant|pour dire|qui dit|en disant|que|:)\\s+", RegexOption.IGNORE_CASE).split(rest, 2)
            val body = split.getOrNull(1)
            withContact(raw, split[0]) { c ->
                if (body.isNullOrBlank()) listener.expectFollowUp("Que dois-je écrire à ${c.name} ?") { sendSms(c, it) } else sendSms(c, body)
            }
            return true
        }
        m("(?:appelle|appeler|(?:telephone|telephoner|passe un appel) (?:a|au|aux)|compose le|compose) (.+)")?.let {
            // « Appelle Marie en masqué »
            val hide = HIDE_ME.find(raw)
            val asked = if (hide == null) raw else raw.removeRange(hide.range)
            val who = rawAfter(asked, "appelle|appeler|téléphone (?:à|au)|telephone (?:a|au)|téléphoner (?:à|au)|passe un appel (?:à|au)|compose le|compose") ?: it.groupValues[1]
            PhoneActions.emergency(norm(who))?.let { number ->
                if (number == "114") {
                    listener.say("Le 114 répond par SMS, pour les personnes qui ne peuvent pas parler ou entendre. J'ouvre un message.")
                    phone.start(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:114"))); return true
                }
                listener.say("Je prépare l'appel au $number, ${PhoneActions.EMERGENCY[number]}. Touche le bouton vert pour appeler.")
                phone.call(number); return true
            }
            withContact(raw, who) { c ->
                listener.say("J'appelle ${c.name}" + if (hide == null) "." else ", sans montrer ton numéro.")
                main.postDelayed({ phone.call(if (hide == null) c.number else ReadyAnswers.HIDE_ME + c.number) }, 900)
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

        // ---------------- sa voix : continuer, répéter, ralentir
        if (has("^(continue|poursuis|(continue|poursuis|reprends) (la lecture|de lire|a lire|ta phrase)|lis la suite|la suite)$")) {
            Speaker.takeRest()?.let { listener.say(it); return true }
            // Une IA peut poursuivre sa réponse ; sans elle, il n'y a rien à continuer
            if (!aiReady()) { listener.say("Je n'ai rien à reprendre."); return true }
        }
        // « Reprends » relance d'habitude la musique : ce n'est la lecture que si elle vient d'être coupée
        if (has("^(reprends|reprendre)$")) Speaker.takeRest(within = 60_000L)?.let { listener.say(it); return true }
        if (has("^((tu peux |peux tu |est ce que tu peux )?(me |le )?(repete|repeter|redis|redire)( moi)?( ca| cela| ta reponse| ce que tu as dit)?|qu est ce que tu (as dit|viens de dire|disais)|tu (as dit|disais) quoi|(je n ai|j ai|je n avais) pas entendu)( s il te plait)?$")) {
            listener.say(Speaker.said ?: "Je n'ai encore rien dit.")
            return true
        }
        if (has("^(parle|lis)( moi)? (plus lentement|moins vite)$|^(plus lentement|moins vite|ralentis)$")) {
            listener.say(if (Speaker.pace(prefs, -1)) "D'accord, je parle plus lentement." else "Je ne peux pas parler plus lentement.")
            return true
        }
        if (has("^(parle|lis)( moi)? (plus vite|moins lentement)$|^plus vite$")) {
            listener.say(if (Speaker.pace(prefs, 1)) "D'accord, je parle plus vite." else "Je ne peux pas parler plus vite.")
            return true
        }
        if (has("^(parle|lis)( moi)? (normalement|a vitesse normale)$")) {
            Speaker.pace(prefs, 0); listener.say("Je reprends ma vitesse habituelle."); return true
        }

        // ---------------- son
        if (has("^(monte|augmente|hausse) (le son|le volume|la musique)$|^(parle )?plus fort$|^volume plus$")) {
            phone.volume(true); return true
        }
        if (has("^(baisse|diminue|descends) (le son|le volume|la musique)$|^(parle )?(moins fort|plus doucement)$|^volume moins$")) {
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
        override fun onReplayFailed(goal: String, missing: String) = main.post { offerRewatch(goal, missing) }.let { }
        override fun onDone(summary: String) = main.post {
            val goal = candidate
            if (goal == null) listener.say(summary) else askToLearn(summary, goal)
        }.let { }
    }

    /** Mission longue : plan, gestes en autonomie, accord avant tout envoi ou suppression, relecture, compte rendu. */
    private fun startMission(goal: String) {
        if (!Edition.AUTONOMOUS_AI) { showInstead(goal, "Dans cette version, je ne mène pas de mission tout seul : c'est toi qui fais les gestes."); return }
        if (!aiReady()) {
            listener.say("Pour mener une mission, il me faut une IA : Gemini gratuit ou l'IA du téléphone. Choisis-la dans Paramètres, Intelligence artificielle."); return
        }
        if (acc == null) { listener.needAccessibility(); return }
        if (agent.running) { listener.say("Je suis déjà sur une tâche. Dis « où en es-tu », ou « stop » pour l'annuler."); return }
        listener.say("D'accord, je m'en occupe. Je fais un plan, je te demande ton accord avant tout envoi ou suppression, et je te fais un compte rendu. Dis « où en es-tu » quand tu veux.")
        agent.run(goal, agentCallback(), mission = true)
    }

    /** Montre comment faire [what]. Une nouvelle demande remplace ce que Daniel est en train de montrer. */
    private fun guide(what: String, lead: String = GuideText.START, tries: Int = 0) {
        if (agent.guiding && tries < 40) { agent.cancel(); main.postDelayed({ guide(what, lead, tries + 1) }, 100); return }
        if (agent.running) { listener.say("Je suis déjà sur une tâche. Dis « stop » pour l'annuler."); return }
        listener.guiding(true)
        agent.run(what, object : AiAgent.Callback {
            override fun onProgress(text: String) {}
            override fun onSay(text: String) = main.post { listener.say(text) }.let { }
            override fun onDone(summary: String) = main.post { listener.guiding(false); if (summary.isNotBlank()) listener.say(summary) }.let { }
        }, guideMode = true, lead = lead)
    }

    /** Pendant que Daniel montre : « suivant », « c'est fait », « répète ». [named] : « Daniel » a été dit, ou la phrase est écrite. */
    fun guideWord(n: String, named: Boolean = true): Boolean {
        if (!agent.guiding) return false
        when {
            (if (named) GUIDE_NEXT else GUIDE_NEXT_ALONE).matches(n) -> agent.guideNext()
            GUIDE_AGAIN.matches(n) -> agent.guideRepeat()
            else -> return false
        }
        return true
    }

    // ------------------------------------------------------------------ questions de Daniel

    /** Question de Daniel en attente (« J'envoie ce SMS à Paul ? »), 0 s'il n'y en a pas. */
    @Volatile
    private var offer = 0L

    /** Action d'une automatisation en cours : l'utilisateur l'a écrite d'avance, et n'est pas forcément devant l'écran. */
    @Volatile
    private var automatic = false

    /** Pose une question, à la voix, au doigt ou à l'écrit. Une autre demande, ou une minute sans réponse, la referme : [onAnswer] reçoit null. */
    private fun question(text: String, detail: String = "", choices: List<String> = Questions.YES_NO, onAnswer: (String?) -> Unit) {
        val q = Questions.open(text, detail, choices) { said -> offer = 0L; main.post { onAnswer(said) } }
        offer = q.id
        listener.ask(q)
        main.postDelayed({ Questions.close(q.id) }, OFFER_MS)
    }

    private fun isYes(said: String): Boolean {
        val a = AiAgent.classifyAnswer(said)
        return a == AiAgent.Companion.Answer.YES || (a != AiAgent.Companion.Answer.NO && GO.matches(norm(said)))
    }

    /** Propose quelque chose par oui ou non. */
    private fun propose(text: String, onAnswer: (Boolean) -> Unit) = question(text) { said -> if (said != null) onAnswer(isYes(said)) }

    // ------------------------------------------------------------------ appeler et écrire à quelqu'un

    /** Le contact nommé, ou le numéro dicté. Deux « Paul » : Daniel demande lequel. Pas d'accès aux contacts : il le demande, puis reprend. */
    private fun withContact(raw: String, who: String, then: (PhoneActions.Contact) -> Unit) {
        phone.asPhoneNumber(who)?.let { then(PhoneActions.Contact(PhoneActions.spaced(it), it)); return }
        if (!phone.canReadContacts) {
            listener.say("Pour trouver $who, il me faut l'accès à tes contacts. Touche « Autoriser » et je continue.")
            phone.start(PermissionActivity.intent(context, android.Manifest.permission.READ_CONTACTS, raw)); return
        }
        val found = phone.findContacts(who)
        when {
            found.isEmpty() -> listener.say("Je ne trouve pas $who dans tes contacts.")
            found.size == 1 -> then(found.first())
            automatic -> listener.say("Plusieurs de tes contacts s'appellent $who. Mets le nom complet dans cette règle.")
            else -> question("Tu as plusieurs $who : ${found.take(4).joinToString(", ") { it.name }}. Lequel ?", choices = found.take(4).map { it.name }) { said ->
                found.firstOrNull { it.name == said }?.let(then) ?: listener.status("D'accord, je n'appelle et n'écris à personne.")
            }
        }
    }

    /** Un SMS dicté se relit avant de partir : un mot ou un nom mal entendu ne se rattrape pas. Celui d'une automatisation a été relu à sa création. */
    private fun sendSms(c: PhoneActions.Contact, text: String) {
        val msg = text.trim().replaceFirstChar { it.uppercaseChar() }
        fun send() = listener.say(when (phone.sendSms(c.number, msg)) {
            PhoneActions.Sms.SENT -> "Message envoyé à ${c.name}."
            PhoneActions.Sms.READY -> AiAgent.SMS_READY_SAID
            PhoneActions.Sms.FAILED -> "Je n'ai pas pu envoyer le message."
        })
        if (automatic || !phone.canSendSms) { send(); return }
        val need = ConsentGuard.check("sms", null, ConsentGuard.Sight("", ""), contact = c.name, text = msg) ?: return
        question(need.question, need.content) { said ->
            when {
                said == null -> listener.status("Le message à ${c.name} n'est pas parti.")
                isYes(said) -> send()
                else -> listener.say("D'accord, je n'envoie rien.")
            }
        }
    }

    // ------------------------------------------------------------------ édition play : montrer au lieu de faire

    /** Daniel ne fait pas la tâche à la place de l'utilisateur, il propose de la montrer. [what] emporte la suite d'un enchaînement. */
    private fun offerGuide(what: String, lead: String = "") {
        val goal = (listOf(what) + chainRest).joinToString(" puis ")
        chainCut = true
        when {
            automatic -> listener.say(notByRule(what))
            acc == null -> listener.needAccessibility()
            else -> propose("$lead Je peux te montrer où toucher. On y va ?".trim()) { yes -> if (yes) guide(goal) else listener.say("D'accord.") }
        }
    }

    /** Ce que Daniel ne fait pas seul : il le dit, puis propose de le montrer s'il a une IA pour cela. */
    private fun showInstead(goal: String, why: String) {
        if (aiReady() || automatic) offerGuide(goal, why) else { chainCut = true; listener.say("$why $NO_AI") }
    }

    private fun notByRule(command: String) = "Je n'ai pas su faire « $command » tout seul. Tu peux changer cette règle dans « Mes automatisations »."

    /** Un geste d'une tâche montrée ne marche plus : la tâche est gardée, et Daniel propose de la regarder à nouveau. */
    private fun offerRewatch(name: String, missing: String) {
        val why = if (missing.isBlank()) "l'écran a changé" else "je ne trouve plus « ${missing.take(40)} »"
        propose("Je n'ai pas pu refaire « $name » : $why. Tu me remontres ?") { yes ->
            if (yes) startWatching(name) else listener.say("D'accord. Tu peux me la remontrer plus tard, ou l'oublier dans Mémoire.")
        }
    }

    /**
     * Demande que les commandes fixes ne connaissent pas. Une tâche que l'utilisateur a montrée se refait à l'identique, sans IA. Une
     * question reçoit la réponse de l'IA. Le reste se montre : Daniel ne touche jamais l'écran de lui-même.
     */
    private fun answerOrShow(raw: String, onNotUnderstood: (() -> Unit)?) {
        if (agent.running) { listener.say("Je suis déjà occupé. Dis « stop » pour arrêter."); return }
        if (shortcuts.findLearned(raw) != null) {
            if (acc == null) listener.needAccessibility() else agent.run(raw, agentCallback())
            return
        }
        // Le nom d'un bouton ou d'une appli dit tout seul (« Suivant », « Paramètres »)
        acc?.let { a -> a.findBest(raw)?.let { if (TextUtil.matchScore(raw, it.label) >= 80 && a.clickElement(it)) return } }
        if (raw.trim().split(Regex("\\s+")).size <= 3) launcher.find(raw)?.let { if (launcher.launch(it)) return }
        // L'enchaînement s'arrête ici : la suite dépend de la réponse
        val goal = (listOf(howTo(raw) ?: raw) + chainRest).joinToString(" puis ")
        chainRest = emptyList()
        chainCut = true
        when {
            automatic -> listener.say(notByRule(raw))
            !aiReady() -> dontKnow(raw, onNotUnderstood)
            !AiText.ready(context) -> offerGuide(goal)
            else -> answerOrGuide(raw, goal)
        }
    }

    /**
     * L'IA répond à la question. Si la réponse est un geste à faire sur le téléphone, Daniel propose de le montrer ; sans accès à l'écran,
     * l'IA dit les étapes.
     */
    private fun answerOrGuide(raw: String, goal: String = raw) {
        val prompt = if (acc == null && howTo(raw) != null) ANSWER_STEPS else ANSWER_OR_ACTION
        think(AnswerAi.THINKING, { AiText.ask(context, prompt, UnknownNumber.hide(raw)).trim() }) { answer ->
            val text = answer.getOrNull()
            when {
                text == null -> listener.say(noAnswer(raw, answer.exceptionOrNull()))
                text.isBlank() || isAction(text) -> offerGuide(goal)
                else -> listener.say(Replies.fromAi(text))
            }
        }
    }

    private fun noAnswer(raw: String, e: Throwable?): String {
        if (AiRouter.isSensitive(context, raw) && AiRouter.order(context, true, false, "chat").isEmpty()) return AiRouter.sensitiveBlockedMessage(context)
        val why = e?.message?.trim()?.trimEnd('.').orEmpty()
        return "L'IA n'a pas répondu" + (if (why.isEmpty()) "" else " : $why") + ". Dis « aide » pour voir ce que je sais faire sans elle."
    }

    /** Fait l'action d'une automatisation (« quand je branche mon casque, mets de la musique »). */
    fun runRule(command: String) {
        automatic = true
        try { handle(command) } finally { automatic = false }
    }

    /** [rewatch] : la tâche déjà nommée que l'utilisateur montre à nouveau. */
    private fun startWatching(rewatch: String? = null) {
        needAcc() ?: return
        watchedName = rewatch
        val rec = TaskRecorder(context.packageName, launcher.homes())
        ControlService.recorder = rec
        listener.say("D'accord, je regarde. Fais la tâche normalement. Quand c'est fini, touche le bouton en haut de l'écran, ou dis : Daniel, c'est fini.")
        ControlService.instance?.showPill("Daniel te regarde. C'est fini ?") {
            finishWatching()
            // Pour donner un nom à la tâche, à la voix ou par écrit
            phone.start(android.content.Intent(context, TasksHubActivity::class.java))
        }
        // Sécurité : l'observation s'arrête seule au bout de 5 minutes
        main.postDelayed({ if (ControlService.recorder === rec) finishWatching() }, 5 * 60_000L)
    }

    private var watchedName: String? = null

    private fun finishWatching() {
        val rec = ControlService.recorder ?: return
        ControlService.recorder = null
        ControlService.instance?.hidePill()
        val known = watchedName.also { watchedName = null }
        val steps = rec.steps()
        if (steps.isEmpty()) {
            listener.say("Je n'ai vu aucun geste. Dis « regarde-moi faire » et recommence."); return
        }
        val pwd = if (rec.sawPassword) " Je n'ai pas retenu le mot de passe que tu as tapé." else ""
        fun learn(name: String) {
            shortcuts.saveLearned(name, TaskRecorder.toActions(steps), taught = true)
            if (!shortcuts.validateLearned(name) && shortcuts.findLearned(name) == null) {
                listener.say("Je n'ai pas pu retenir cette tâche : certains gestes n'avaient pas de nom à l'écran."); return
            }
            listener.say("C'est appris. Dis « ${Shortcuts.cleanPhrase(name)} » et je le refais. Tu la retrouves dans la mémoire.")
        }
        if (known != null) { learn(known); return }
        fun askName(prompt: String) {
            listener.expectFollowUp(prompt) { name ->
                if (!Shortcuts.isClearGoal(name)) {
                    askName("Donne-lui un nom d'au moins deux mots, par exemple : commande ma pizza."); return@expectFollowUp
                }
                learn(name)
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

    /**
     * Message reçu collé dans le champ de Daniel : « c'est une arnaque ? Votre colis… », ou un SMS louche collé tel quel.
     * null si c'est une vraie demande.
     */
    private fun receivedMessage(raw: String): String? {
        Regex("^.{0,70}?\\b(?:arnaque|fiable|vrai message)\\b[^:?\\n]{0,30}[:?\\n]\\s*(.{15,})$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(raw.trim())?.let { return it.groupValues[1].trim() }
        if (raw.length < 60) return null
        val v = ScamDetector.analyze(raw)
        return raw.takeIf { v.level > 0 && ScamDetector.Sign.LINK in v.signs }
    }

    /** Anti-arnaque à la demande : règles sur le téléphone, puis avis de l'IA (locale si le texte est sensible). */
    private fun checkScam(n: String) {
        if (Regex("\\b(appel|telephone|au bout du fil|conseiller)\\b").containsMatchIn(n) && !Regex("\\b(message|sms|mail|lien|page)\\b").containsMatchIn(n)) {
            listener.say(
                "Je n'entends pas les appels. Raccroche si on te demande un code, un virement, tes identifiants ou d'installer une application. " +
                    "Puis rappelle toi-même ta banque ou l'organisme avec le numéro de son site officiel ou au dos de ta carte."
            ); return
        }
        val text = acc?.readScreenText().orEmpty()
        if (text.isBlank() || context.packageName == acc?.rootInActiveWindow?.packageName?.toString()) {
            ScamActivity.open(context)
            listener.say("Colle le message ici. Tu peux aussi le partager : dans l'appli de messages, touche « Partager », puis « Vérifier avec Daniel »."); return
        }
        val rules = ScamDetector.analyze(text)
        if (!aiReady()) { listener.say(ScamDetector.speech(rules, asked = true)); return }
        think("Je vérifie ce message…", { ScamDetector.parseAi(AiText.ask(context, ScamDetector.AI_SYSTEM, text.take(3000), json = true)) }) { ai ->
            listener.say(ScamDetector.speech(ScamDetector.merge(rules, ai.getOrNull()), asked = true))
        }
    }

    /** Question de culture générale : réponse courte à voix haute par l'IA ; sans IA, recherche internet. */
    private fun answerQuestion(raw: String) {
        if (!AiText.ready(context, "chat")) { phone.webSearch(raw); return }
        think(AnswerAi.THINKING, {
            AiText.ask(
                context,
                "Tu es Daniel, un assistant vocal français. Réponds à la question en deux ou trois phrases courtes, " +
                    "faciles à écouter, sans liste ni mise en forme. Si tu ne sais pas, dis-le simplement.",
                UnknownNumber.hide(raw)
            ).trim()
        }) { r ->
            val answer = r.getOrNull().orEmpty()
            if (answer.isBlank()) { phone.webSearch(raw); listener.say("Je n'ai pas de réponse sûre. Voici une recherche internet.") }
            else listener.say(Replies.fromAi(answer))
        }
    }

    /** Réglage inconnu : l'IA va le chercher dans les Paramètres ; sans IA, Daniel ouvre les Paramètres et explique. */
    private fun findSetting(what: String) {
        phone.start(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
        if (!Edition.AUTONOMOUS_AI && aiReady() && acc != null) {
            guide("Trouver le réglage « $what » dans les Paramètres, sans rien changer", "Je te montre où est « $what ».")
        } else if (aiReady() && acc != null) {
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
        if (!Edition.AUTONOMOUS_AI) { answerOrShow(raw, onNotUnderstood); return }
        // 1) Mode IA : il voit l'écran et enchaîne les actions tout seul. « Comment… ? » attend une réponse, pas que Daniel le fasse.
        if (aiReady()) {
            val asked = howTo(raw)
            if (asked != null && !automatic && !agent.running && AiText.ready(context)) { answerOrGuide(raw, asked); return }
            if (acc == null) {
                listener.needAccessibility(); return
            }
            agent.run(raw, agentCallback(), mission = Missions.looksLikeMission(norm(raw)))
            return
        }
        if (!A_QUESTION.containsMatchIn(norm(raw))) {
            // 2) Sans IA : peut-être le nom d'un bouton dit tout seul ("Paramètres", "Suivant")
            if (acc?.clickByText(raw) == true) return
            // 3) ou le nom d'une application
            launcher.find(raw)?.let { if (launcher.launch(it)) return }
        }
        dontKnow(raw, onNotUnderstood)
    }

    companion object {
        /** Demande inconnue, et pas d'IA : Daniel le dit et renvoie au guide. */
        fun notUnderstood(raw: String) =
            if (Edition.AUTONOMOUS_AI) "Je n'ai pas compris « $raw ». Dis « aide » pour la liste des commandes."
            else "Je n'ai pas compris « $raw ». $NO_AI"

        /** Dit quand le trajet demandé s'affiche par écrit. */
        const val WRITTEN = "Voici les étapes."
        /** Le silence au bout duquel Daniel dit qu'il réfléchit encore. */
        private const val STILL_MS = 4_000L
        /** Après la réponse de l'IA, quand Daniel connaît le chemin. */
        private const val SHOW_YOU = "Je te montre où toucher ?"
        const val ASK_NUMBER = "Écris le numéro ici : ses premiers chiffres disent d'où vient l'appel."

        /** « Comment envoyer une photo ? » : « envoyer une photo ». Null si ce n'est pas une question de ce genre. */
        fun howTo(question: String): String? = HOW_TO.find(question.trim().trimEnd(*END))?.groupValues?.get(1)?.trim()
        /** La fin d'une phrase écrite : en français, une espace précède « ? ». */
        private val END = charArrayOf('?', '.', '!', ' ', '\u00A0', '\u202F')
        private val HOW_TO = Regex("^comment\\s+(?:est[- ]ce\\s+qu(?:e\\s+|['’]\\s*))?(.+)$", RegexOption.IGNORE_CASE)
        /** Une question, plutôt qu'une demande mal entendue. */
        private val A_QUESTION = Regex("^(?:(?:dis|dites) moi )?(?:comment|pourquoi|combien|quand|quel|quelle|quels|quelles|qui|qu est ce|est ce|c est quoi|que (?:faire|faut|veut|signifie)|(?:a|de|avec|pour) (?:qui|quoi)|d ou|ou (?:est|sont|se|trouver|acheter|puis|peut)|(?:peut|doit) on|faut il)\\b")
        /** Presque toujours une question pour l'IA. « Quelle heure… », « combien de… » ont souvent leur réponse sans elle. */
        private val FOR_AI = Regex("^(?:(?:dis|dites) moi )?(?:comment|pourquoi|a qui)\\b")
        /** « Qui m'a appelé ? », « mes appels manqués ». « Qui m'appelle ? » n'en est pas : l'écran de l'appel le dit. */
        private const val CALLS =
            "(?:(?:ouvre|montre|affiche|voir)(?: moi)? )?(?:mes|les|la liste (?:des|de mes)|(?:l )?historique (?:des|d|de mes)|(?:le )?journal (?:des|d|de mes)) (?:derniers )?appels(?: (?:manques|recents|recus|en absence|rates|passes))?|" +
                "(?:dis moi )?(?:c est )?qui (?:m a (?:appelee?|telephone)|a (?:appele|telephone|essaye de (?:m appeler|me joindre))|vient de m appeler)(?: (?:hier|aujourd hui|ce matin|cet apres midi|ce soir|tout a l heure|cette nuit|en dernier))?|" +
                "(?:est ce que )?(?:j ai|ai je) (?:(?:eu|rate|recu|manque) )?(?:des |un |de l |d )?appels?(?: (?:manques?|en absence|rates?))?"
        /** « Appelle Marie en masqué », « appelle Marie sans montrer mon numéro ». */
        private val HIDE_ME = Regex(
            "\\s+(?:en (?:(?:num[ée]ro|appel|mode) )?(?:masqu[ée]e?|inconnue?|priv[ée]e?|anonyme|cach[ée]e?|incognito)|(?:en (?:masquant|cachant)|sans (?:montrer|afficher|donner)) mon num[ée]ro|avec (?:mon |un )?num[ée]ro (?:masqu[ée]|cach[ée]))(?!\\p{L})",
            RegexOption.IGNORE_CASE
        )

        /** Réponses naturelles à « On y va ? », en plus de oui. */
        private val GO = Regex("^(?:on y va|allons y|c est parti|montre(?: moi)?|je veux bien)(?: s il te plait| merci)?$")
        /** « Montre-moi comment », et ses façons de le dire. */
        private const val SHOW_ME = "montre moi comment|explique moi comment|apprends moi a|apprends moi comment|guide moi pour|comment on fait pour|comment je fais pour"
        private val GUIDE_NEXT = Regex("^(?:(?:etape |geste )?suivante?|(?:et )?(?:la suite|apres|ensuite|maintenant)|passe(?: a la suite| au suivant| cette etape)?|(?:c est|ca y est c est) (?:fait|bon)|ca y est|fait|voila|continue|ok)$")
        /** Sans « Daniel » devant : seulement ce qui ne se dit guère à quelqu'un d'autre. */
        private val GUIDE_NEXT_ALONE = Regex("^(?:(?:etape )?suivante?|c est fait)$")
        private val GUIDE_AGAIN = Regex("^(?:(?:tu peux |peux tu )?(?:repete|repeter|redis|redire)(?: moi)?(?: ca| l etape| la consigne)?|(?:je n ai|j ai) pas (?:compris|entendu)|(?:c est )?ou(?: ca| ca se trouve| est ce)?|quoi|pardon)(?: s il te plait)?$")
        private const val OFFER_MS = 60_000L

        // ---- édition play
        private const val NO_AI = "Dis « aide » pour voir tout ce que je sais faire. Avec une IA gratuite, je peux aussi te montrer où toucher : tu peux l'ajouter dans les paramètres."
        private const val NO_TIDYING = "Je ne range pas les fichiers dans cette version. Voici l'écran de stockage d'Android : il montre ce qui prend de la place."
        const val STORAGE_SCREEN = "Voici ce qui prend de la place. C'est toi qui choisis quoi supprimer sur cet écran."
        /** Question ou action ? L'IA répond à la question, ou écrit seulement TELEPHONE. */
        private val ANSWER_OR_ACTION = """
Tu es Daniel, un assistant vocal français. Voici une phrase dite par l'utilisateur.
Si c'est une question ou une demande d'information, réponds-y en deux ou trois phrases courtes, faciles à écouter, sans liste ni mise en forme.
Si tu ne sais pas, dis-le simplement.
Si c'est une action à faire sur le téléphone ou dans une application (ouvrir, régler, envoyer, trouver un message…), n'y réponds pas : écris seulement TELEPHONE.
""".trimIndent()

        /** Sans accès à l'écran, Daniel ne peut pas montrer : les étapes se disent. */
        private val ANSWER_STEPS = """
Tu es Daniel, un assistant vocal français, dans un téléphone Android de marque ${android.os.Build.MANUFACTURER}. Réponds à la question en trois ou quatre phrases courtes, faciles à écouter, sans liste ni mise en forme.
Si c'est un geste à faire sur le téléphone, dis les étapes dans l'ordre, avec le nom exact des boutons.
Si tu ne sais pas, dis-le simplement.
""".trimIndent()

        internal fun isAction(answer: String) = Regex("^\\W*T[EÉ]L[EÉ]PHONE\\b").containsMatchIn(answer)

        const val HELP_SHORT =
            "Tu peux dire par exemple : ouvre WhatsApp, appelle Marie, envoie un SMS à Paul disant j'arrive, " +
                "retour, accueil, notifications, descends, clique sur Envoyer, montre les numéros, " +
                "écris bonjour, monte le son, allume la lampe, réveil à 7 heures, quelle heure est-il, " +
                "lis l'écran, ou arrête d'écouter."
    }
}
