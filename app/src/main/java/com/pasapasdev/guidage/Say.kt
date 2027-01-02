package com.pasapasdev.guidage

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.Voice
import android.widget.Toast

/** La voix de Guidâge, la même pour tous les écrans et pour le guidage. */
object Say {
    private val main = Handler(Looper.getMainLooper())
    /** Tests : chacun a son téléphone, et donc sa voix. */
    internal var speaker: Speaker? = null
    /** Tests : entend ce qui est dit. */
    internal var heard: ((String) -> Unit)? = null

    /** Dit [text], si les réponses à voix haute sont permises. */
    fun aloud(ctx: Context, text: String) = main.post { heard?.invoke(text); voice(ctx).speak(text) }.let { }

    /** Lit [text] parce que l'utilisateur le demande, même si la voix est coupée. */
    fun read(ctx: Context, text: String, onDone: () -> Unit) = main.post { heard?.invoke(text); voice(ctx).speak(text, asked = true, onDone = onDone) }.let { }

    /** Ce qui sera sans doute dit ensuite. */
    fun prepare(ctx: Context, text: String) = main.post { voice(ctx).prepare(text) }.let { }

    /** La voix naturelle se charge pendant que la personne lit l'écran. */
    fun warm(ctx: Context) { VoicePack.resume(ctx); val p = Prefs(ctx); if (p.speakReplies && VoicePack.reader(ctx, p) != null) NaturalVoice.warm(ctx.applicationContext) }

    /** Les voix installées dans le téléphone. */
    fun voices(ctx: Context, then: (Collection<Voice>) -> Unit) = main.post { voice(ctx).voices(then) }.let { }

    private fun voice(ctx: Context) = speaker ?: Speaker(ctx.applicationContext, Prefs(ctx)).also { speaker = it }

    /** Dit et affiche [text], par-dessus n'importe quelle appli. */
    fun tell(ctx: Context, text: String) {
        if (text.isBlank()) return
        main.post { Toast.makeText(ctx.applicationContext, text, Toast.LENGTH_LONG).show() }
        aloud(ctx, text)
    }

    fun hush() = main.post { Speaker.hushAll() }.let { }
}
