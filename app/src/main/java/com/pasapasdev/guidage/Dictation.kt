package com.pasapasdev.guidage

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent

/** La dictée du téléphone : c'est elle qui ouvre le micro et qui écoute. Guidâge ne reçoit que le texte, et n'a pas l'autorisation du micro. */
object Dictation {

    /** [hint] : la phrase affichée pendant que le téléphone écoute. */
    fun intent(ctx: Context, hint: String = ""): Intent = Prefs(ctx).language.let { l ->
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, l).putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, l)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, hint)
    }

    /** Ce téléphone a une dictée. */
    fun ready(ctx: Context): Boolean = intent(ctx).resolveActivity(ctx.packageManager) != null

    fun text(data: Intent?): String? = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull { it.isNotBlank() }?.trim()
}
