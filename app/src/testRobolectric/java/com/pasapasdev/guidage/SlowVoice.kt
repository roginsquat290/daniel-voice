package com.pasapasdev.guidage

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowTextToSpeech

/** Une voix qui prend son temps, comme en vrai : chaque phrase dure jusqu'à [next]. À déclarer avec @Config(shadows = [SlowVoice::class]). */
@Implements(TextToSpeech::class)
class SlowVoice : ShadowTextToSpeech() {

    @Implementation
    public override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String?): Int {
        val idle = queueMode == TextToSpeech.QUEUE_FLUSH || queue.isEmpty()
        if (queueMode == TextToSpeech.QUEUE_FLUSH) queue.clear()
        queue.add(Phrase(text.toString(), utteranceId, utteranceProgressListener))
        if (idle) queue.first().start()
        return TextToSpeech.SUCCESS
    }

    @Implementation
    public override fun stop(): Int {
        queue.clear()
        return TextToSpeech.SUCCESS
    }

    private class Phrase(val text: String, val id: String?, val listener: UtteranceProgressListener?) {
        fun start() { heard.add(text); listener?.onStart(id) }
    }

    companion object {
        private val queue = ArrayDeque<Phrase>()

        /** Tout ce qui a commencé à être dit, dans l'ordre. */
        val heard = mutableListOf<String>()

        fun reset() { queue.clear(); heard.clear() }

        /** Le moteur vocal du dernier [Speaker] est prêt, ou n'existe pas. */
        fun ready(status: Int = TextToSpeech.SUCCESS) =
            (org.robolectric.shadow.api.Shadow.extract(getLastTextToSpeechInstance()) as SlowVoice).onInitListener.onInit(status)

        /** La phrase en cours est finie : la suivante commence. */
        fun next() {
            val done = queue.removeFirstOrNull() ?: return
            done.listener?.onDone(done.id)
            queue.firstOrNull()?.start()
        }

        fun finish() { while (queue.isNotEmpty()) next() }
    }
}
