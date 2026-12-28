package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Daniel sans écoute : ce qui est écrit ou touché dans l'appli se fait même si Daniel est arrêté ou si le micro est refusé
 * (Android interdit alors de démarrer [VoiceService]). Rien n'écoute ici ; les réponses s'affichent ([Replies]) et se disent.
 */
class QuietDaniel private constructor(private val app: Context) : CommandProcessor.Listener {

    companion object {
        @Volatile
        private var instance: QuietDaniel? = null

        private fun get(ctx: Context): QuietDaniel = synchronized(this) {
            instance?.takeIf { it.app === ctx.applicationContext } ?: QuietDaniel(ctx.applicationContext).also { instance = it }
        }

        /** Fait ce qui est écrit, ou répond à la question en attente. */
        fun send(ctx: Context, text: String) = get(ctx).typed(text)

        /** Lit un texte déjà affiché à l'écran. */
        fun read(ctx: Context, text: String) = get(ctx).speaker.speak(text)

        /** Une tâche confiée par écrit est en cours. */
        val busy: Boolean get() = instance?.processor?.agentRunning == true
    }

    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    private val speaker by lazy { Speaker(app, prefs) }
    private val processor = CommandProcessor(app, prefs, this)
    private val card = AskCard(app, onAnswer = { q, text -> Questions.answer(q.id, text) }, onSpeak = { openApp() })
    private var followUp: ((String) -> Unit)? = null

    init {
        Questions.watch { q ->
            if (q == null) main.post {
                card.hide()
                if (!VoiceService.isRunning) { AskNotification.cancel(app); Replies.answered() }
            }
        }
    }

    private fun typed(text: String) {
        VoiceService.remember(text)
        val n = TextUtil.norm(text)
        if (processor.agentRunning && VoiceService.isCancel(n) && followUp == null) {
            processor.cancelAgent(); say("Annulé."); return
        }
        followUp?.let { f ->
            followUp = null
            Replies.answered()
            if (VoiceService.isCancel(n)) say("Annulé.") else f(text)
            return
        }
        processor.handle(text) { say(CommandProcessor.notUnderstood(text)) }
        if (processor.agentRunning && !processor.agent.guiding && !processor.thinking) say("Je m'en occupe.")
    }

    /** Daniel montre un geste : la carte à l'écran porte déjà la consigne. */
    private var showing = false

    override fun guiding(on: Boolean) { showing = on }

    override fun say(text: String) = main.post {
        Replies.say(text)
        if (!Replies.onScreen && !showing) Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        speaker.speak(text)
    }.let { }

    override fun status(text: String) = main.post { Replies.say(text) }.let { }

    override fun stopListening() = say("Je n'écoute pas en ce moment. Touche « Démarrer Daniel » quand tu voudras me parler.")

    override fun needAccessibility() {
        Permissions.notifyMissing(app)
        say("Pour toucher l'écran à ta place, il me faut le contrôle de l'écran. J'ouvre le réglage : active Daniel, puis reviens.")
        main.postDelayed({
            try {
                app.startActivity(Intent(app, MainActivity::class.java).setAction(Permissions.ACTION_FIX).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }, 2000)
    }

    override fun expectFollowUp(prompt: String, handler: (String) -> Unit) = main.post {
        followUp = handler
        Replies.ask(prompt)
        speaker.speak(prompt)
    }.let { }

    /** La question d'une tâche : sur l'écran de Daniel s'il est ouvert, sinon sur une carte par-dessus l'appli en cours. */
    override fun ask(q: Questions.Question) = main.post {
        if (Questions.current?.id != q.id) return@post
        Replies.ask(q)
        AskNotification.show(app, q, onScreen = Replies.onScreen || card.show(q))
        speaker.speak(q.text)
    }.let { }

    private fun openApp() = try {
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}
