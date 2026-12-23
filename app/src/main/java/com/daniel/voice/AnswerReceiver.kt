package com.daniel.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Réponse touchée dans la notification d'une question. Sans démarrer l'écoute : le micro peut être refusé ou Daniel arrêté. */
class AnswerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_ANSWER)
        when {
            !AskNotification.mayAnswer(context, text) -> VoiceService.instance?.say("Déverrouille le téléphone pour répondre.")
            !Questions.answer(intent.getLongExtra(EXTRA_QUESTION, 0), text) -> AskNotification.cancel(context)
        }
    }

    companion object {
        const val EXTRA_QUESTION = "question"
        const val EXTRA_ANSWER = "answer"

        fun intent(ctx: Context, questionId: Long, answer: String): Intent =
            Intent(ctx, AnswerReceiver::class.java).putExtra(EXTRA_QUESTION, questionId).putExtra(EXTRA_ANSWER, answer)
    }
}
