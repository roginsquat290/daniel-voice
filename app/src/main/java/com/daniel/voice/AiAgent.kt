package com.daniel.voice

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Mode IA : envoie à Gemini (clé gratuite Google AI Studio) la demande + le contenu de l'écran,
 * reçoit des actions (appuyer, écrire, défiler…), les exécute, et recommence jusqu'à ce que la tâche soit finie.
 */
class AiAgent(private val context: Context, private val prefs: Prefs) {

    interface Callback {
        fun onProgress(text: String)
        fun onSay(text: String)
        fun onDone(summary: String)
        /** Tâche réussie retenue « à valider » (appelé juste avant [onDone]) : on peut demander oui ou non. */
        fun onLearnCandidate(goal: String) {}
        /** Mission : question posée à l'utilisateur (accord avant un envoi, choix). [answer] reçoit null sans réponse. */
        fun onAsk(question: String, answer: (String?) -> Unit) = answer(null)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val phone = PhoneActions(context)
    private val launcher = AppLauncher(context)
    private val shortcuts = Shortcuts(context)

    /** Le modèle Gemini accepte-t-il le réglage « réflexion minimale » (plus rapide) ? */
    @Volatile
    private var thinkingParamOk = true

    @Volatile
    var running = false
        private set

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    /** « Montre-moi comment » : l'IA trouve chaque geste, mais c'est l'utilisateur qui le fait (Daniel montre où). */
    @Volatile
    private var guide = false
    private var guideSay: String? = null

    /** Tâche en cours, inscrite au journal (null en guidage). */
    @Volatile
    var current: Missions.Mission? = null
        private set

    /** Mode mission : plus d'étapes, plan, notes, accord demandé avant les actions sensibles, relecture finale. */
    @Volatile
    private var missionMode = false

    @Volatile
    private var succeeded = false

    private fun log(text: String, ok: Boolean = true) {
        val m = current ?: return
        synchronized(m) {
            m.steps.add(Missions.Step(System.currentTimeMillis(), text.take(160), ok))
            while (m.steps.size > Missions.MAX_STEPS_KEPT) m.steps.removeAt(0)
        }
        Missions.save(context, m)
    }

    fun run(goal: String, cb: Callback, guideMode: Boolean = false, mission: Boolean = false) {
        if (running) {
            cb.onSay("Je suis déjà occupé. Dis « stop » pour annuler, ou « où en es-tu ».")
            return
        }
        running = true
        cancelled = false
        succeeded = false
        guide = guideMode
        missionMode = mission && !guideMode
        val record = if (guideMode) null else Missions.Mission(System.currentTimeMillis(), goal, missionMode, System.currentTimeMillis())
        current = record
        record?.let { Missions.closeStale(context, it.id); Missions.save(context, it) }
        // Le journal se ferme quoi qu'il arrive (réussite, arrêt, erreur, annulation)
        val cbx = object : Callback by cb {
            override fun onDone(summary: String) {
                record?.let { m ->
                    m.ended = System.currentTimeMillis()
                    m.status = when {
                        cancelled -> Missions.Status.CANCELLED
                        succeeded -> Missions.Status.DONE
                        else -> Missions.Status.STOPPED
                    }
                    if (m.report.isBlank()) m.report = summary
                    Missions.save(context, m)
                    if (m.mission) Missions.notifyDone(context, m)
                }
                current = null
                cb.onDone(summary)
            }
        }
        executor.execute {
            try {
                val learned = if (guideMode || missionMode) null else shortcuts.findLearned(goal)
                if (learned == null || !replay(goal, learned, cbx)) loop(
                    if (guideMode) "$goal (MODE GUIDAGE : l'utilisateur fait lui-même chaque geste pour apprendre. Une seule action par réponse, " +
                        "et dans \"say\", explique en une phrase courte ce qu'il doit toucher et pourquoi.)" else goal, cbx
                )
            } catch (e: Throwable) {
                TaskStatus.finish()
                cbx.onDone("Le mode IA a rencontré une erreur : ${e.message ?: e.javaClass.simpleName}")
            } finally {
                // Drapeaux d'abord, « running = false » en dernier : une nouvelle demande ne peut démarrer
                // (et poser ses propres drapeaux) qu'une fois celle-ci entièrement refermée. Le journal se ferme
                // aussi avant, comme dans le chemin normal où onDone est appelé pendant que running vaut true.
                if (guide) ControlService.instance?.hideHighlight()
                guide = false
                missionMode = false
                if (current === record && record != null) cbx.onDone("Tâche interrompue.")
                running = false
            }
        }
    }

    /** Peut-on rejouer cette tâche sans IA ? (raccourci appris) */
    fun hasShortcut(goal: String) = shortcuts.findLearned(goal) != null

    /**
     * Rejoue un raccourci appris : mêmes gestes que la dernière fois, sans demander à l'IA.
     * Renvoie false si un geste ne marche plus (l'IA prend alors le relais).
     */
    private fun replay(goal: String, l: Shortcuts.Learned, cb: Callback): Boolean {
        val acc = ControlService.instance ?: return false
        val n = l.actions.length()
        val perStep = if (l.avgMs > 0) l.avgMs / n else 700L
        TaskStatus.start(goal, TaskStatus.Mode.SHORTCUT, perStep * n)
        val t0 = android.os.SystemClock.uptimeMillis()
        for (i in 0 until n) {
            if (cancelled) {
                TaskStatus.finish(); cb.onDone("Tâche annulée."); return true
            }
            val a = l.actions.optJSONObject(i) ?: continue
            TaskStatus.step(describe(a), perStep * (n - i))
            log(describe(a))
            val ok = try {
                when {
                    a.has("label") && a.optString("type") in listOf("tap", "long_press") -> {
                        val e = acc.waitFor(a.optString("label"))
                        e != null && acc.clickElement(e, a.optString("type") == "long_press")
                    }
                    a.has("label") && a.optString("type") == "type" -> {
                        val e = acc.waitFor(a.optString("label"), editableOnly = true)
                        if (e != null) acc.setText(e.node, a.optString("text"), false) else acc.typeText(a.optString("text"), false)
                    }
                    else -> execute(acc, a).let { it == "ok" || !it.contains("échec") && !it.contains("introuvable") }
                }
            } catch (_: Exception) {
                false
            }
            if (!ok) {
                // L'écran a changé depuis la dernière fois : on oublie ce raccourci et l'IA reprend.
                shortcuts.forgetLearned(goal)
                TaskStatus.step("Le raccourci ne marche plus, je réfléchis…", 0)
                cb.onProgress("Le raccourci ne marche plus, je réfléchis…")
                return false
            }
            acc.waitIdle(200, 1200)
        }
        val ms = android.os.SystemClock.uptimeMillis() - t0
        shortcuts.recordUse(goal, ms)
        TaskStatus.finish()
        succeeded = true
        cb.onDone("C'est fait.")
        return true
    }

    fun describe(a: JSONObject, label: String? = null): String = describeStep(a, label)

    private fun loop(goal: String, cb: Callback) {
        // Mode mixte : la demande est-elle sensible dès le départ ?
        var sensitive = AiRouter.isSensitive(context, goal)
        val failed = mutableSetOf<String>()
        fun pick(): AiRouter.Engine? = AiRouter.order(context, sensitive, needVision = false).firstOrNull { it.id !in failed }
        var engine = pick() ?: run {
            cb.onDone(
                if (sensitive && AiRouter.order(context, false, false).isNotEmpty()) AiRouter.sensitiveBlockedMessage(context)
                else "Aucune IA n'est configurée."
            ); return
        }
        val localVision = LocalAi.installed(context)?.vision == true
        val maxSteps = when {
            missionMode -> if (engine.local) MISSION_STEPS_LOCAL else MISSION_STEPS
            engine.local -> MAX_STEPS_LOCAL
            else -> MAX_STEPS
        }
        var verifications = 0
        var stepMs = shortcuts.avgAiStepMs(engine.statKey)
        if (!TaskStatus.active || TaskStatus.mode != TaskStatus.Mode.SHORTCUT) TaskStatus.start(goal, TaskStatus.Mode.AI, stepMs * 3)
        if (sensitive && engine.local) cb.onProgress("Données sensibles : tout reste sur le téléphone (IA locale)")
        val recorded = JSONArray()   // gestes faits, pour créer un raccourci si la tâche réussit
        var replayable = true
        var lastFailed = false
        var anyFailed = false // une étape a échoué : la tâche n'est pas assez sûre pour être apprise
        val contents = JSONArray()            // historique complet (Gemini)
        val history = mutableListOf<String>() // historique résumé (IA locale et IA payantes)
        var lastResults = "Aucune action encore."
        for (step in 1..maxSteps) {
            if (cancelled) {
                TaskStatus.finish(); cb.onDone("Tâche annulée."); return
            }
            val acc = ControlService.instance ?: run {
                TaskStatus.finish(); cb.onDone("Le service d'accessibilité est désactivé."); return
            }
            val stepStart = android.os.SystemClock.uptimeMillis()
            val screen = acc.describeForAi()

            // L'écran devient sensible (banque, mot de passe…) : on bascule sur l'IA locale, ou on s'arrête.
            if (!sensitive && AiRouter.isSensitive(context, "", acc.currentPackage, screen, acc.lastElements.any { it.password })) {
                sensitive = true
                val next = pick()
                if (next == null) {
                    TaskStatus.finish()
                    cb.onDone("L'écran affiche des données sensibles : je m'arrête ici pour ne rien envoyer sur internet. Tu peux finir à la main, ou installer l'IA intégrée.")
                    return
                }
                if (next != engine) {
                    engine = next
                    contents.put(JSONObject()) // marqueur : on ne renvoie plus rien en ligne
                    while (contents.length() > 0) contents.remove(contents.length() - 1)
                    stepMs = shortcuts.avgAiStepMs(engine.statKey)
                    TaskStatus.step("Données sensibles : je continue avec l'IA locale", -1)
                    cb.onProgress("Données sensibles détectées : je continue avec l'IA locale, rien ne sort du téléphone")
                }
            }

            // La capture d'écran ralentit : on ne l'envoie qu'au début, si l'écran a peu de textes lisibles, ou après un échec.
            val labeled = acc.lastElements.count { it.label.isNotBlank() }
            val wantImage = prefs.aiUseScreenshots && (!engine.local || localVision) && (step == 1 || labeled < 8 || lastFailed)
            val jpeg = if (wantImage) acc.captureJpeg() else null

            TaskStatus.step(if (step == 1) "Je regarde l'écran et je réfléchis" else "Je regarde le nouvel écran", -1)
            cb.onProgress("Réflexion (${engine.label})… étape $step" + (TaskStatus.remainingText()?.let { " · $it" } ?: ""))
            val reply: String
            try {
                reply = when {
                    engine.local -> {
                        val prompt = summaryPrompt(goal, history, lastResults, screen.take(LOCAL_SCREEN_CHARS))
                        LocalAi.generate(context, if (missionMode) LOCAL_SYSTEM_PROMPT + "\n" + LOCAL_MISSION_ADDON else LOCAL_SYSTEM_PROMPT, prompt, jpeg)
                    }
                    engine.paid -> {
                        val prompt = "Étape $step/$maxSteps.\n" + summaryPrompt(goal, history, lastResults, screen)
                        CloudAi.ask(prefs, engine.id, systemPrompt(), prompt, jpeg, json = true)
                    }
                    else -> {
                        // On retire l'image des tours précédents pour économiser le quota.
                        stripOldImages(contents)
                        if (missionMode) trimTurns(contents)
                        val parts = JSONArray()
                        // En mission, la demande, le plan et les notes sont rappelés à chaque tour (les vieux tours sont retirés)
                        val header = if (missionMode) "Mission de l'utilisateur : « $goal »\n${missionContext()}\n"
                        else if (contents.length() == 0) "Demande de l'utilisateur : « $goal »\n\n" else ""
                        parts.put(
                            JSONObject().put(
                                "text",
                                header + "Étape $step/$maxSteps.\nRésultat des actions précédentes : $lastResults\n\n$screen"
                            )
                        )
                        if (jpeg != null) {
                            parts.put(
                                JSONObject().put(
                                    "inline_data", JSONObject()
                                        .put("mime_type", "image/jpeg")
                                        .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                                )
                            )
                        }
                        contents.put(JSONObject().put("role", "user").put("parts", parts))
                        val r = try {
                            callGemini(contents)
                        } catch (e: Exception) {
                            contents.remove(contents.length() - 1); throw e
                        }
                        contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", r))))
                        r
                    }
                }
            } catch (e: Exception) {
                if (cancelled) {
                    TaskStatus.finish(); cb.onDone("Tâche annulée."); return
                }
                // Mixité : si une IA échoue (quota, réseau, crédit…), on passe à la suivante.
                failed += engine.id
                val next = pick() ?: throw e
                cb.onProgress("${engine.label} indisponible (${e.message}) : je passe à ${next.label}")
                TaskStatus.step("Je passe à ${next.label}", -1)
                engine = next
                stepMs = shortcuts.avgAiStepMs(engine.statKey)
                continue
            }
            if (cancelled) {
                TaskStatus.finish(); cb.onDone("Tâche annulée."); return
            }

            val obj = parseJson(reply)
            if (obj == null) {
                lastResults = "Ta réponse n'était pas un JSON valide. Réponds uniquement avec le JSON demandé."
                continue
            }

            // En guidage, l'explication de l'IA remplace la consigne générique, dite au moment d'entourer l'élément
            guideSay = if (guide) obj.optString("say").takeIf { it.isNotBlank() } else null
            if (!guide) obj.optString("say").takeIf { it.isNotBlank() }?.let { cb.onSay(it) }
            current?.takeIf { missionMode && it.plan.isEmpty() }?.let { m ->
                val plan = obj.optJSONArray("plan")
                if (plan != null && plan.length() > 0) {
                    for (i in 0 until minOf(plan.length(), 12)) plan.optString(i).trim().takeIf { it.isNotBlank() }?.let { m.plan.add(it.take(140)) }
                    log("Plan établi en ${m.plan.size} partie${if (m.plan.size > 1) "s" else ""}")
                }
            }
            val thought = obj.optString("thought")
            val remaining = obj.optInt("remaining", -1)
            val remainingMs = if (remaining >= 0) remaining * stepMs else -1L
            if (thought.isNotBlank()) {
                TaskStatus.step(thought.take(90), remainingMs)
                cb.onProgress(thought + (TaskStatus.remainingText()?.let { " · $it" } ?: ""))
            }

            val actions = obj.optJSONArray("actions") ?: JSONArray()
            val results = mutableListOf<String>()
            lastFailed = false
            var asked = false
            for (i in 0 until actions.length()) {
                if (cancelled) break
                val a = actions.optJSONObject(i) ?: continue
                val type = a.optString("type")
                val el = if (a.has("id")) acc.lastElements.firstOrNull { it.id == a.optInt("id") } else null
                TaskStatus.step(describe(a, el?.label), remainingMs)
                val r = try {
                    when {
                        type == "note" -> note(a.optString("text"))
                        type == "ask_user" -> askUser(a.optString("question"), cb)
                        guide -> guideStep(acc, a, el, cb)
                        else -> execute(acc, a)
                    }
                } catch (e: Exception) {
                    "erreur: ${e.message}"
                }
                val bad = r.startsWith("échec") || r.startsWith("erreur") || r.contains("introuvable")
                if (bad) { lastFailed = true; anyFailed = true }
                when (type) {
                    "note" -> {}
                    "ask_user" -> log("Question : ${a.optString("question").take(100)} (${r.substringAfter(": ").take(40)})")
                    else -> log(describe(a, el?.label), !bad)
                }
                // mémorise le geste sous une forme rejouable (par libellé, pas par numéro)
                if (type !in listOf("read_screen", "list_apps", "note", "ask_user")) {
                    val rec = JSONObject(a.toString())
                    if (a.has("id")) {
                        rec.remove("id")
                        if (el == null || el.label.isBlank()) replayable = false else rec.put("label", el.label)
                    }
                    recorded.put(rec)
                }
                results.add("$type → ${r.take(300)}")
                // Après une question, on s'arrête là quelle que soit la réponse : l'IA décide à l'étape suivante,
                // avec la réponse sous les yeux (sinon un « sms » prévu après la question partirait sans accord).
                if (type == "ask_user") {
                    asked = true
                    val skipped = actions.length() - i - 1
                    if (skipped > 0) results.add("$skipped action${if (skipped > 1) "s" else ""} suivante${if (skipped > 1) "s" else ""} non faite${if (skipped > 1) "s" else ""} : décide à nouveau avec la réponse")
                    break
                }
                acc.waitIdle(150, 900)
            }
            lastResults = if (results.isEmpty()) "Aucune action." else results.joinToString("; ")
            history.add("étape $step : ${thought.take(120)} → $lastResults".take(if (missionMode) 600 else 400))
            shortcuts.recordAiStep(engine.statKey, android.os.SystemClock.uptimeMillis() - stepStart)

            if (obj.optBoolean("done", false) && !asked) {
                val summary = obj.optString("summary").ifBlank { "C'est fait." }
                if (missionMode) {
                    // Relecture : la mission est-elle vraiment finie ? Une seule reprise si quelque chose manque.
                    TaskStatus.step("Je relis mon travail", -1)
                    cb.onProgress("Je relis mon travail")
                    val v = verify(goal, history, summary, sensitive)
                    val m = current
                    if (v != null && !v.ok && v.missing.isNotBlank() && verifications == 0 && step < maxSteps && !cancelled) {
                        verifications++
                        log("Relecture : il manque quelque chose, je reprends", false)
                        lastResults = "RELECTURE : la mission n'est pas finie. ${v.missing}. Continue jusqu'au bout."
                        acc.waitIdle(300, 1500)
                        continue
                    }
                    if (m != null) {
                        m.verified = v?.ok
                        m.check = v?.missing.orEmpty()
                        m.report = v?.report?.takeIf { it.isNotBlank() } ?: summary
                        log(when (v?.ok) { true -> "Relecture : mission vérifiée"; false -> "Relecture : mission incomplète"; null -> "Relecture impossible" }, v?.ok != false)
                    }
                    TaskStatus.finish()
                    succeeded = true
                    cb.onDone(summary + (if (v?.ok == false) " Attention, en relisant je vois qu'il manque : ${v.missing}." else "") +
                        " Le compte rendu est dans le journal des missions.")
                    return
                }
                if (!guide && replayable && !anyFailed && !cancelled && recorded.length() > 0 && shortcuts.saveLearned(goal, recorded)) cb.onLearnCandidate(goal)
                TaskStatus.finish()
                succeeded = true
                cb.onDone(summary)
                return
            }
            acc.waitIdle(300, 1500)
        }
        TaskStatus.finish()
        cb.onDone("J'ai atteint la limite de $maxSteps étapes sans terminer.")
    }

    /**
     * Mode guidage : Daniel entoure l'élément et attend que l'utilisateur le touche lui-même (ou que l'écran change).
     * Gestes montrés (voir [guideShows]) : tap, tap_xy (zone entourée autour du point), appui long, défilement,
     * glissement, retour, accueil, ouverture d'appli, et « enter » (valider au clavier).
     * Gestes faits par Daniel : écrire et vider un champ (plus simple que de dicter lettre par lettre),
     * attendre (sans danger). Jamais d'envoi de SMS ni d'appel à la place de l'utilisateur. 90 s au plus par geste.
     */
    private fun guideStep(acc: ControlService, a: JSONObject, el: ControlService.UiElement?, cb: Callback): String {
        val type = a.optString("type")
        val label = el?.label?.takeIf { it.isNotBlank() }
        if (!guideShows(type) && type != "sms" && type != "call") {
            // type, clear, wait, liens et recherches : Daniel le fait (voir guideShows)
            guideSay?.let { cb.onSay(it); guideSay = null }
            return execute(acc, a)
        }
        val instruction = when (type) {
            "tap" -> if (label != null) "Touche « $label »." else "Touche l'endroit entouré."
            "tap_xy" -> "Touche l'endroit entouré."
            "enter" -> "Valide avec la touche Entrée ou Envoyer de ton clavier."
            "long_press" -> if (label != null) "Appuie longtemps sur « $label »." else "Appuie longtemps sur l'endroit entouré."
            "scroll" -> if (a.optString("direction") == "up") "Fais défiler vers le haut." else "Fais défiler vers le bas."
            "swipe" -> "Fais glisser l'écran."
            "back" -> "Reviens en arrière, avec le geste ou le bouton retour."
            "home" -> "Va sur l'écran d'accueil."
            "open_app" -> "Ouvre l'application ${a.optString("name")}."
            // En guidage, Daniel n'envoie rien et n'appelle personne à la place de l'utilisateur
            "sms", "call" -> {
                guideSay = null
                val who = a.optString("contact").ifBlank { "la personne" }
                cb.onSay(
                    if (type == "sms") "C'est à toi d'envoyer le message à $who : ouvre tes messages, écris-le, puis touche Envoyer."
                    else "C'est à toi d'appeler $who : ouvre le téléphone et touche son nom."
                )
                return "échec : en guidage, c'est l'utilisateur qui envoie ou appelle lui-même"
            }
            else -> "Fais le geste montré."
        }
        val zone = if (type == "tap_xy") {
            val r = (32 * context.resources.displayMetrics.density).toInt()
            val x = a.optDouble("x").toInt()
            val y = a.optDouble("y").toInt()
            android.graphics.Rect(x - r, y - r, x + r, y + r)
        } else el?.bounds
        zone?.let { acc.showHighlight(it) }
        cb.onSay(guideSay?.also { guideSay = null } ?: instruction)
        val clicked = java.util.concurrent.CountDownLatch(1)
        ControlService.onUserClick = { _, _ -> clicked.countDown() }
        val before = acc.currentPackage
        val until = android.os.SystemClock.uptimeMillis() + 90_000
        var done = false
        try {
            while (!cancelled && android.os.SystemClock.uptimeMillis() < until) {
                if (clicked.await(300, java.util.concurrent.TimeUnit.MILLISECONDS)) { done = true; break }
                // Défilement, retour, nouvelle appli : l'écran a changé
                if (type != "tap" && type != "tap_xy" && type != "long_press" && (acc.currentPackage != before || android.os.SystemClock.uptimeMillis() - acc.lastEventTime < 300)) {
                    Thread.sleep(600); done = true; break
                }
            }
        } finally {
            ControlService.onUserClick = null
            acc.hideHighlight()
        }
        return if (done) "ok (l'utilisateur l'a fait)" else "échec : l'utilisateur ne l'a pas fait"
    }

    /** Demande + étapes déjà faites + écran, en un seul message (IA locale et IA payantes). */
    private fun summaryPrompt(goal: String, history: List<String>, lastResults: String, screen: String) = buildString {
        append(if (missionMode) "Mission de l'utilisateur : « " else "Demande de l'utilisateur : « ").append(goal).append(" »\n")
        if (missionMode) append(missionContext())
        if (history.isNotEmpty()) {
            append("Étapes déjà faites :\n")
            history.takeLast(if (missionMode) 12 else 6).forEach { append("- ").append(it).append('\n') }
        }
        append("Résultat des dernières actions : ").append(lastResults).append("\n\n")
        append(screen)
        append("\n\nRéponds uniquement avec le JSON.")
    }

    private fun systemPrompt() = if (missionMode) SYSTEM_PROMPT + "\n\n" + MISSION_ADDON else SYSTEM_PROMPT

    /** Plan et informations notées, rappelés à l'IA à chaque étape d'une mission. */
    private fun missionContext(): String {
        val m = current ?: return ""
        return buildString {
            if (m.plan.isNotEmpty()) append("Ton plan :\n").append(m.plan.joinToString("\n") { "- $it" }).append('\n')
            else append("Pas encore de plan : donne-le dans \"plan\" dès cette réponse.\n")
            if (m.notes.isNotEmpty()) append("Ce que tu as noté :\n").append(m.notes.joinToString("\n") { "- $it" }).append('\n')
        }
    }

    private fun note(text: String): String {
        val m = current ?: return "ok"
        val t = text.trim().take(300)
        if (t.isEmpty()) return "note vide"
        synchronized(m) {
            m.notes.add(t)
            while (m.notes.size > Missions.MAX_NOTES) m.notes.removeAt(0)
        }
        Missions.save(context, m)
        return "noté"
    }

    /** Pose une question à voix haute et attend la réponse (2 minutes au plus). Sans réponse : on ne fait pas l'action. */
    private fun askUser(question: String, cb: Callback): String {
        if (question.isBlank()) return "question vide"
        val latch = java.util.concurrent.CountDownLatch(1)
        var answer: String? = null
        TaskStatus.step("J'attends ta réponse", -1)
        cb.onAsk(question) { answer = it; latch.countDown() }
        val until = android.os.SystemClock.uptimeMillis() + 120_000
        while (!cancelled && android.os.SystemClock.uptimeMillis() < until) {
            if (latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS)) break
        }
        return askResult(answer)
    }

    /** Relecture finale par l'IA (locale si des données sensibles ont été vues). null si personne ne peut relire. */
    private fun verify(goal: String, history: List<String>, summary: String, sensitive: Boolean): Missions.Verdict? {
        val m = current ?: return null
        val prompt = Missions.verifyPrompt(goal, m.plan, history, m.notes, summary)
        return try {
            val text = if (sensitive) {
                if (LocalAi.installed(context) == null) return null
                LocalAi.generate(context, Missions.VERIFY_SYSTEM, prompt, null)
            } else AiText.ask(context, Missions.VERIFY_SYSTEM, prompt, usage = "tasks", json = true)
            Missions.parseVerdict(text)
        } catch (_: Exception) {
            null
        }
    }

    /** Mission longue : on garde le premier échange et les 8 derniers, pour rester rapide et dans le quota. */
    private fun trimTurns(contents: JSONArray) {
        while (contents.length() > 2 + 2 * MISSION_TURNS_KEPT) {
            contents.remove(2); contents.remove(2)
        }
    }

    private fun stripOldImages(contents: JSONArray) {
        for (i in 0 until contents.length()) {
            val c = contents.getJSONObject(i)
            val parts = c.optJSONArray("parts") ?: continue
            val keep = JSONArray()
            for (j in 0 until parts.length()) {
                val p = parts.getJSONObject(j)
                if (!p.has("inline_data")) keep.put(p)
            }
            c.put("parts", keep)
        }
    }

    private fun parseJson(text: String): JSONObject? {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            JSONObject(t)
        } catch (_: Exception) {
            val s = t.indexOf('{')
            val e = t.lastIndexOf('}')
            if (s >= 0 && e > s) try {
                JSONObject(t.substring(s, e + 1))
            } catch (_: Exception) {
                null
            } else null
        }
    }

    private fun dir(s: String): ControlService.Dir = when (s.lowercase()) {
        "up", "haut" -> ControlService.Dir.UP
        "left", "gauche" -> ControlService.Dir.LEFT
        "right", "droite" -> ControlService.Dir.RIGHT
        else -> ControlService.Dir.DOWN
    }

    private fun execute(acc: ControlService, a: JSONObject): String {
        fun b(ok: Boolean) = if (ok) "ok" else "échec"
        return when (a.optString("type")) {
            "tap" -> b(acc.clickById(a.optInt("id")))
            "long_press" -> b(acc.clickById(a.optInt("id"), long = true))
            "tap_xy" -> b(acc.tapAt(a.optDouble("x").toFloat(), a.optDouble("y").toFloat()))
            "type" -> {
                val text = a.optString("text")
                if (a.has("id")) b(acc.setTextById(a.optInt("id"), text)) else b(acc.typeText(text, false))
            }
            "clear" -> b(acc.clearText())
            "enter" -> b(acc.pressEnter())
            "scroll" -> {
                val target = if (a.has("id")) acc.lastElements.firstOrNull { it.id == a.optInt("id") } else null
                b(acc.scroll(dir(a.optString("direction", "down")), target))
            }
            "swipe" -> b(acc.swipeDir(dir(a.optString("direction", "left"))))
            "back" -> b(acc.back())
            "home" -> b(acc.home())
            "recents" -> b(acc.recents())
            "notifications" -> b(acc.notifications())
            "quick_settings" -> b(acc.quickSettings())
            "open_app" -> {
                val app = launcher.find(a.optString("name"))
                if (app == null) "application introuvable" else b(launcher.launch(app) || phone.start(
                    context.packageManager.getLaunchIntentForPackage(app.pkg) ?: return "échec"
                ))
            }
            "list_apps" -> launcher.apps().joinToString(", ") { it.label }.take(3000)
            "open_url" -> b(phone.openUrl(a.optString("url")))
            "web_search" -> b(phone.webSearch(a.optString("query")))
            "call" -> {
                val who = a.optString("contact")
                val num = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
                if (num == null) "contact introuvable" else b(phone.call(num))
            }
            "sms" -> {
                val who = a.optString("contact")
                val num = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
                if (num == null) "contact introuvable" else b(phone.sendSms(num, a.optString("text")))
            }
            "set_alarm" -> b(phone.setAlarm(a.optInt("hour"), a.optInt("minute")))
            "set_timer" -> b(phone.setTimer(a.optInt("seconds")))
            "navigate" -> b(phone.navigate(a.optString("place")))
            "wait" -> {
                Thread.sleep(a.optLong("ms", 1000).coerceIn(100, 8000)); "ok"
            }
            "read_screen" -> acc.readScreenText().take(2000)
            else -> "action inconnue"
        }
    }

    private fun callGemini(contents: JSONArray): String = try {
        callGeminiOnce(contents, thinkingParamOk)
    } catch (e: GeminiParamException) {
        thinkingParamOk = false
        callGeminiOnce(contents, false)
    }

    private class GeminiParamException : RuntimeException()

    private fun callGeminiOnce(contents: JSONArray, minimalThinking: Boolean): String {
        val model = prefs.aiModel
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").also {
                // Réflexion minimale = réponse bien plus rapide pour des gestes simples
                if (minimalThinking) it.put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
            })
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", prefs.apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 400 && minimalThinking && text.contains("thinking", ignoreCase = true)) throw GeminiParamException()
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).getJSONObject("error").optString("message")
                } catch (_: Exception) {
                    text.take(200)
                }
                throw RuntimeException(
                    when (code) {
                        400, 403 -> "clé ou modèle refusé ($msg)"
                        404 -> "modèle « $model » introuvable, change-le dans les réglages"
                        429 -> "quota gratuit atteint pour le moment, réessaie plus tard"
                        else -> "erreur $code : $msg"
                    }
                )
            }
            val json = JSONObject(text)
            val cand = json.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw RuntimeException("réponse vide de Gemini")
            val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.optBoolean("thought", false)) continue
                sb.append(p.optString("text"))
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** Réponse à une question de l'IA (ask_user) : oui clair, non, ou autre chose. */
        enum class Answer { YES, NO, OTHER }

        private val YES_START = Regex("^(oui|ouais|ok|okay|d accord|vas y|bien sur|volontiers|fais le|envoie|envoie le|c est bon|parfait|yes|absolument|tout a fait|exactement|go)\\b")
        private val NO_START = Regex("^(non|nan|pas|jamais|surtout pas|annule|stop|arrete|no)\\b")
        private val RESERVE = Regex("\\b(non|nan|pas|ne|n|jamais|attends|attend|stop|arrete|annule|plus tard|mais|sauf|pourquoi|quoi)\\b")

        /**
         * Classe la réponse de l'utilisateur. N'est un oui clair qu'une réponse qui commence par un mot d'accord
         * et ne contient ni négation ni réserve (« oui mais attends », « ok non » ne sont pas des oui).
         */
        fun classifyAnswer(answer: String?): Answer {
            val t = TextUtil.norm(answer).replace("'", " ").replace(Regex("\\s+"), " ").trim()
            if (t.isEmpty()) return Answer.OTHER
            val yesStart = YES_START.containsMatchIn(t)
            return when {
                NO_START.containsMatchIn(t) -> Answer.NO
                yesStart && !RESERVE.containsMatchIn(t) -> Answer.YES
                !yesStart && RESERVE.containsMatchIn(t) -> Answer.NO
                else -> Answer.OTHER
            }
        }

        /** Résultat d'ask_user transmis à l'IA : sans oui clair, il dit explicitement de ne pas faire l'action. */
        fun askResult(answer: String?): String {
            val a = answer?.trim()
            if (a.isNullOrEmpty()) return "pas de réponse : refus, ne fais pas cette action ; continue sans ou termine en l'expliquant"
            return when (classifyAnswer(a)) {
                Answer.YES -> "réponse de l'utilisateur : « $a » (accord)"
                Answer.NO -> "réponse de l'utilisateur : « $a » (refus : ne fais pas cette action)"
                Answer.OTHER -> "réponse de l'utilisateur : « $a » (pas un oui clair, donc refus : ne fais pas cette action ; " +
                    "si la question ne demandait pas d'accord, sers-toi de la réponse)"
            }
        }

        /**
         * En guidage, gestes montrés à l'utilisateur (Daniel entoure et attend qu'il les fasse lui-même).
         * Les autres sont faits par Daniel : écrire (« type ») et vider un champ (« clear ») pour éviter de dicter
         * lettre par lettre, attendre (« wait ») qui est sans danger, et les ouvertures directes (lien, recherche…).
         * « sms » et « call » ne sont jamais faits à la place de l'utilisateur.
         */
        fun guideShows(type: String) = type in setOf("tap", "tap_xy", "long_press", "scroll", "swipe", "back", "home", "open_app", "enter")

        /** Phrase courte et claire pour l'écran : ce que Daniel fait. */
        fun describeStep(a: JSONObject, label: String? = null): String {
            val lb = label ?: a.optString("label")
            return when (a.optString("type")) {
                "tap" -> if (lb.isNotBlank()) "Je touche « ${lb.take(40)} »" else "Je touche l'écran"
                "long_press" -> "Appui long sur « ${lb.take(40)} »"
                "tap_xy" -> "Je touche l'écran"
                "type" -> "J'écris « ${a.optString("text").take(40)} »"
                "clear" -> "J'efface le texte"
                "enter" -> "Je valide"
                "scroll" -> "Je fais défiler"
                "swipe" -> "Je glisse le doigt"
                "back" -> "Retour"
                "home" -> "Écran d'accueil"
                "recents" -> "Applications récentes"
                "notifications" -> "J'ouvre les notifications"
                "quick_settings" -> "J'ouvre les réglages rapides"
                "open_app" -> "J'ouvre ${a.optString("name")}"
                "list_apps" -> "Je regarde les applications installées"
                "open_url" -> "J'ouvre le site"
                "web_search" -> "Je cherche « ${a.optString("query").take(40)} »"
                "call" -> "J'appelle ${a.optString("contact")}"
                "sms" -> "J'envoie un SMS à ${a.optString("contact")}"
                "set_alarm" -> "Je règle le réveil"
                "set_timer" -> "Je lance le minuteur"
                "navigate" -> "Itinéraire vers ${a.optString("place")}"
                "wait" -> "J'attends le chargement"
                "read_screen" -> "Je lis l'écran"
                "note" -> "Je note une information"
                "ask_user" -> "Je te pose une question"
                else -> "Action"
            }
        }

        const val MAX_STEPS = 25
        const val MAX_STEPS_LOCAL = 15
        const val LOCAL_SCREEN_CHARS = 3500
        const val MISSION_STEPS = 60
        const val MISSION_STEPS_LOCAL = 30
        const val MISSION_TURNS_KEPT = 8

        /** Ajouté au prompt en mode mission (tâche longue, en plusieurs parties). */
        val MISSION_ADDON = """
MODE MISSION : c'est une tâche longue que l'utilisateur te confie pendant qu'il fait autre chose. Tu as jusqu'à $MISSION_STEPS étapes.
- Dans ta PREMIÈRE réponse, ajoute "plan": ["partie 1", "partie 2", ...] : 2 à 8 parties courtes et concrètes.
- Note chaque information utile trouvée en chemin, sinon tu l'oublieras : {"type":"note","text":"Facture EDF, 12 décembre, 84,20 euros"}.
- Avant d'envoyer, publier, payer, acheter, supprimer ou modifier quelque chose d'important, demande d'abord l'accord :
  {"type":"ask_user","question":"J'ai préparé le mail pour Paul. Je l'envoie ?"} puis agis selon la réponse reçue à l'étape suivante.
  Sans « oui » clair, ne le fais pas.
  ask_user est toujours la dernière action de l'étape : les actions placées après ne seraient pas faites.
- Ne demande rien d'autre à l'utilisateur sauf si c'est indispensable : avance seul.
- Quand tout est fait : "done": true et dans "summary" le résultat utile en quelques phrases (le récapitulatif demandé, les chiffres).
  Ton travail sera relu ensuite.
""".trimIndent()

        val LOCAL_MISSION_ADDON = """
MISSION longue : dans ta première réponse ajoute "plan":["...","..."]. Note ce que tu trouves avec {"type":"note","text":"..."}.
Avant d'envoyer, payer ou supprimer : {"type":"ask_user","question":"..."} en dernière action, et attends un oui.
""".trimIndent()

        val SYSTEM_PROMPT = """
Tu es Daniel, un assistant qui contrôle un smartphone Android à la place de son utilisateur, qui te parle en français.
À chaque étape tu reçois : la demande, le résultat de tes actions précédentes, la liste numérotée des éléments visibles
à l'écran (id, type, libellé, propriétés, zone en pixels) et parfois une capture d'écran.

Réponds UNIQUEMENT avec un objet JSON de cette forme :
{"thought": "ce que tu fais, en une phrase courte et simple pour l'utilisateur", "actions": [ ... ], "remaining": 2, "say": "", "done": false, "summary": ""}
"remaining" = ton estimation du nombre d'étapes encore nécessaires après celle-ci (0 si c'est la dernière).

Actions possibles (en général 1 à 3 par étape, puis observe le nouvel écran) :
- {"type":"tap","id":N}                  appuyer sur l'élément N
- {"type":"long_press","id":N}           appui long
- {"type":"tap_xy","x":X,"y":Y}          appuyer à des coordonnées (pixels de l'écran) si l'élément n'a pas d'id
- {"type":"type","id":N,"text":"..."}    écrire dans le champ N (remplace son contenu) ; sans id = champ actif
- {"type":"clear"}                       vider le champ actif
- {"type":"enter"}                       valider / envoyer depuis le clavier
- {"type":"scroll","direction":"down|up|left|right","id":N?}   faire défiler (down = voir la suite)
- {"type":"swipe","direction":"left|right|up|down"}           glisser le doigt sur l'écran
- {"type":"back"} {"type":"home"} {"type":"recents"} {"type":"notifications"} {"type":"quick_settings"}
- {"type":"open_app","name":"WhatsApp"}  ouvrir une application par son nom
- {"type":"list_apps"}                   obtenir la liste des applications installées
- {"type":"open_url","url":"..."} {"type":"web_search","query":"..."} {"type":"navigate","place":"..."}
- {"type":"call","contact":"nom ou numéro"} {"type":"sms","contact":"...","text":"..."}
- {"type":"set_alarm","hour":7,"minute":30} {"type":"set_timer","seconds":300}
- {"type":"wait","ms":1500}              attendre un chargement
- {"type":"read_screen"}                 récupérer tout le texte de l'écran

Règles :
- Utilise les id de l'étape en cours uniquement : ils changent à chaque écran.
- Quand la tâche est terminée, mets "done": true et un "summary" court qui sera lu à voix haute
  (ex : la réponse à une question, ou « Message envoyé à Paul »).
- Si la demande est une simple question (météo, calcul, culture générale), réponds dans "summary" avec done=true,
  en cherchant sur le téléphone seulement si nécessaire.
- Utilise "say" seulement pour prévenir l'utilisateur d'une attente ou poser une question indispensable.
- Avant une action irréversible et coûteuse (paiement, achat, suppression définitive, publication publique),
  arrête-toi : done=true et demande confirmation dans "summary".
- Si tu es bloqué (écran de verrouillage avec code, mot de passe demandé), arrête-toi et explique pourquoi.
- Sois rapide : évite les étapes inutiles, enchaîne plusieurs actions sûres dans la même étape.
- Préfère les raccourcis directs quand ils existent : open_app, call, sms, web_search, navigate, set_alarm,
  set_timer, open_url (ex. lien direct vers une recherche) plutôt que de naviguer dans les menus.
""".trimIndent()

        /** Version courte pour l'IA locale (petite mémoire). */
        val LOCAL_SYSTEM_PROMPT = """
Tu contrôles un téléphone Android pour l'utilisateur. Tu reçois sa demande et la liste numérotée des éléments de l'écran.
Réponds UNIQUEMENT en JSON : {"thought":"...","actions":[...],"remaining":1,"done":false,"summary":""}
Actions : {"type":"tap","id":N} {"type":"type","id":N,"text":"..."} {"type":"enter"}
{"type":"scroll","direction":"down"} (ou up) {"type":"back"} {"type":"home"}
{"type":"open_app","name":"..."} {"type":"web_search","query":"..."} {"type":"call","contact":"..."}
{"type":"sms","contact":"...","text":"..."} {"type":"set_alarm","hour":7,"minute":0} {"type":"wait","ms":1500}
Fais 1 ou 2 actions puis regarde le nouvel écran. Quand c'est fini : "done":true et "summary" = phrase courte lue à voix haute.
Pour une simple question, réponds directement dans "summary" avec "done":true.
""".trimIndent()
    }
}
