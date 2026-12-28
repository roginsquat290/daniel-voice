package com.daniel.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Service d'écoute permanent (notification visible). Il écoute le mot d'activation (« Daniel »),
 * puis transmet la commande au [CommandProcessor].
 */
class VoiceService : Service(), CommandProcessor.Listener {

    companion object {
        /** La connexion à l'IA reste ouverte au moins ce temps. */
        private const val WARM_MS = 60_000L
        const val ACTION_START = "com.daniel.voice.START"
        const val ACTION_STOP = "com.daniel.voice.STOP"
        const val ACTION_LISTEN_NOW = "com.daniel.voice.LISTEN_NOW"
        const val ACTION_TOGGLE_PAUSE = "com.daniel.voice.PAUSE"
        const val ACTION_REFRESH = "com.daniel.voice.REFRESH"
        /** Commande écrite à l'écran (même effet qu'une phrase dite après « Daniel »). */
        const val ACTION_TYPED = "com.daniel.voice.TYPED"
        const val EXTRA_COMMAND = "command"

        /**
         * Une demande écrite ou touchée. Daniel l'exécute s'il tourne ; sinon [QuietDaniel] s'en charge, sans allumer le micro :
         * écrire à Daniel ne le met jamais à l'écoute.
         */
        fun typed(ctx: Context, command: String) {
            if (!isRunning) { QuietDaniel.send(ctx, command); return }
            ctx.startService(Intent(ctx, VoiceService::class.java).setAction(ACTION_TYPED).putExtra(EXTRA_COMMAND, command))
        }

        /** « Stop », « annule » : arrête ce qui est en cours. [n] : la phrase, sans accents ni majuscules. */
        fun isCancel(n: String) = Regex("^(stop|arrete|annule|annuler|laisse tomber|stoppe|arrete tout)( tout| ca)?$").matches(n)

        fun remember(command: String) = synchronized(history) {
            history.addFirst(command)
            while (history.size > 30) history.removeLast()
        }

        /** Temps laissé pour répondre à voix haute à une question, une fois qu'elle est dite. */
        private const val ANSWER_MS = 15_000L
        private const val CHANNEL = "daniel_listen"
        private const val NOTIF_ID = 42

        @Volatile
        var instance: VoiceService? = null
            private set

        val isRunning: Boolean get() = instance != null


        /** Dernières phrases entendues, affichées dans l'appli. */
        val history = ArrayDeque<String>()

        fun start(ctx: Context, action: String = ACTION_START) {
            // Édition Google Play : pas d'écoute avant l'accord donné dans l'appli
            if (action != ACTION_REFRESH && !ConsentActivity.given(ctx, ConsentActivity.MIC)) { ConsentActivity.open(ctx, ConsentActivity.MIC, action); return }
            val i = Intent(ctx, VoiceService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, VoiceService::class.java).setAction(ACTION_STOP))
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var speaker: Speaker
    private lateinit var processor: CommandProcessor
    private lateinit var automations: AutomationEngine
    private lateinit var bubble: Bubble
    private lateinit var askCard: AskCard
    private lateinit var audio: AudioManager
    private lateinit var wake: WakeWordEngine
    private lateinit var bargeIn: BargeIn
    private var offlineBroken = false
    private val main = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var paused = false
    private var stopping = false

    /** true = la prochaine phrase est une commande (pas besoin de redire « Daniel »). */
    private var commandMode = false
    private var followUp: ((String) -> Unit)? = null
    /** La même suite, pour une réponse écrite : elle reste possible tant que la question est affichée ([Replies]), même quand l'écoute est finie. */
    private var writtenFollowUp: ((String) -> Unit)? = null
    private var errorCount = 0

    /** Nouvelles tentatives après « Pardon ? » (pour ne pas boucler). */
    private var retryCount = 0

    /** Commandes non comprises d'affilée. */
    private var notUnderstoodCount = 0
    private val endCommandMode = Runnable {
        commandMode = false
        followUp = null
        bubble.setState(Bubble.State.WAITING)
        if (useOffline() && !speaker.speaking) {
            stopRecognizer(); restartLater(100)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        audio = getSystemService(AUDIO_SERVICE) as AudioManager
        speaker = Speaker(this, prefs)
        processor = CommandProcessor(this, prefs, this)
        ControlService.onNotification = { pkg, text -> main.post { onNotificationSeen(pkg, text) } }
        automations = AutomationEngine(this) { r, text -> runAutomation(r, text) }
        automations.start()
        bubble = Bubble(this, onTap = { listenNow() }, onLongPress = { openApp() }).apply { whileQuiet = { processor.agent.guideListens(it) } }
        askCard = AskCard(this, onAnswer = { q, text -> Questions.answer(q.id, text) }, onSpeak = { listenNow() })
        Questions.watch(questionWatcher)
        wake = WakeWordEngine(
            this,
            onPhrase = { main.post { onOfflinePhrase(it) } },
            onPartial = { t -> main.post { onOfflinePartial(t) } },
            onFailure = { msg ->
                main.post {
                    offlineBroken = true
                    status(msg)
                    if (!commandMode && !paused) restartLater(500)
                }
            }
        )
        wake.load()
        bargeIn = BargeIn({ wake.loaded }) { onInterrupted(it) }
        // Reconnaissance Google préparée d'avance : la première commande démarre sans attente
        main.post { ensureRecognizer(); checkOfflineSupport() }
        createChannel()
        // La bulle écrit ce que fait Daniel pendant une tâche (étape + temps restant)
        TaskStatus.onChange = { line ->
            if (TaskStatus.active && (TaskStatus.mode == TaskStatus.Mode.AI || TaskStatus.mode == TaskStatus.Mode.SHORTCUT || TaskStatus.mode == TaskStatus.Mode.GUIDE)) {
                bubble.message(line, 6000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.wasRunning = false
                shutdown(); return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                goForeground()
                if (!started) startup()   // « Démarrer Daniel » : démarre ET écoute tout de suite
                listenNow()
            }
            ACTION_TYPED -> {
                goForeground()
                if (!started) startup()
                intent.getStringExtra(EXTRA_COMMAND)?.trim()?.takeIf { it.isNotEmpty() }?.let { onTyped(it) }
            }
            ACTION_TOGGLE_PAUSE -> {
                goForeground(); togglePause()
            }
            ACTION_REFRESH -> {
                goForeground()
                if (prefs.showBubble) {
                    bubble.refresh()
                    if (!bubble.shown) bubble.show()
                } else bubble.hide()
            }
            else -> {
                goForeground()
                startup()
                if (!listening && !paused) startListening()
            }
        }
        return START_STICKY
    }

    private var started = false

    private fun startup() {
        started = true
        prefs.wasRunning = true
        if (!Permissions.allGood(this)) Permissions.notifyMissing(this)
        if (prefs.showBubble) bubble.show()
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIF_ID, n)
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        PhoneActions(this).start(i)
    }

    // ---------------------------------------------------------------- notification

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Écoute de Daniel", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun pi(action: String, code: Int): PendingIntent {
        val i = Intent(this, VoiceService::class.java).setAction(action)
        return if (Build.VERSION.SDK_INT >= 26)
            PendingIntent.getForegroundService(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        else PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = when {
            paused -> "En pause. Touche « Reprendre »."
            prefs.wakeWordEnabled -> "Dis « ${prefs.wakeWord} », attends la vibration, puis ta demande."
            else -> "J'écoute tes demandes."
        }
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else
            @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Daniel")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Parler", pi(ACTION_LISTEN_NOW, 1)).build())
            .addAction(Notification.Action.Builder(null, if (paused) "Reprendre" else "Pause", pi(ACTION_TOGGLE_PAUSE, 2)).build())
            .addAction(Notification.Action.Builder(null, "Arrêter", pi(ACTION_STOP, 3)).build())
            .build()
    }

    private fun updateNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
    }

    // ---------------------------------------------------------------- reconnaissance vocale

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (recognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                status("Aucun moteur de reconnaissance vocale. Installe l'application Google.")
                return null
            }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply { setRecognitionListener(listener) }
        }
        return recognizer
    }

    private fun recognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.language)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, prefs.language)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        // Fin de phrase détectée vite (la plupart des moteurs suivent ces valeurs ; sinon, voir [stablePartial])
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
        // Reconnaissance sur le téléphone (plus rapide) quand le pack français hors ligne est installé
        if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    }

    /** Le pack de reconnaissance français hors ligne est installé (Android 13+). */
    @Volatile
    private var preferOffline = false

    private fun checkOfflineSupport() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return
            val probe = SpeechRecognizer.createSpeechRecognizer(this)
            val lang = prefs.language.lowercase()
            probe.checkRecognitionSupport(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.language),
                mainExecutor,
                object : android.speech.RecognitionSupportCallback {
                    override fun onSupportResult(support: android.speech.RecognitionSupport) {
                        preferOffline = support.installedOnDeviceLanguages.any { it.lowercase() == lang }
                        try {
                            probe.destroy()
                        } catch (_: Exception) {
                        }
                    }

                    override fun onError(error: Int) {
                        try {
                            probe.destroy()
                        } catch (_: Exception) {
                        }
                    }
                }
            )
        } catch (_: Throwable) {
        }
    }

    // ---------------------------------------------------------------- fin de phrase plus rapide
    private var lastPartial = ""

    /** Mots après lesquels la phrase n'est sûrement pas finie (« envoie un message à… »). */
    private val danglingEnd = Regex("\\b(a|au|aux|de|du|des|le|la|les|l|un|une|et|puis|pour|sur|dans|que|qui|disant|avec|chez|en|mon|ma|mes|ton|ta|son|sa)$")

    /**
     * Si le texte partiel ne bouge plus, on arrête l'écoute : le moteur rend aussitôt le résultat,
     * au lieu d'attendre plusieurs secondes de silence.
     */
    private val stablePartial = Runnable {
        if (listening && (commandMode || followUp != null) && lastPartial.isNotBlank()) {
            val text = lastPartial
            if (complete) {
                // Compris mot pour mot : le résultat définitif n'apprendrait rien, et se ferait attendre
                stopRecognizer()
                lastPartial = ""
                errorCount = 0
                retryCount = 0
                onHeard(listOf(text))
                if (!speaker.speaking) restartLater(150)
            } else try {
                recognizer?.stopListening()
            } catch (_: Exception) {
            }
        }
    }

    /** La phrase en cours demande à voir un chemin que Daniel connaît par cœur. */
    private var complete = false

    private fun schedulePartialCut(text: String) {
        if (text == lastPartial) return
        lastPartial = text
        main.removeCallbacks(stablePartial)
        val open = danglingEnd.containsMatchIn(TextUtil.norm(text))
        val request = containsWakeWord(text)?.ifEmpty { null } ?: text
        if (followUp == null) getReady(request, open)
        complete = followUp == null && !open && processor.knowsAll(request)
        val delay = when {
            followUp != null -> 1600L   // réponse dictée (message…) : on laisse respirer
            open -> 1700L               // « envoie un message à… »
            complete -> 600L
            else -> 850L
        }
        main.postDelayed(stablePartial, delay)
    }

    // ---------------------------------------------------------------- « Montre-moi comment… », une question : la réponse se prépare pendant la phrase
    private var request = ""
    private var warmedAt = -WARM_MS
    private val prepare = Runnable { processor.prepare(request) }

    /** [open] : la phrase n'est sûrement pas finie. */
    private fun getReady(text: String, open: Boolean) {
        main.removeCallbacks(prepare)
        val toSee = processor.asksToSee(text)
        if (!toSee && !processor.asks(text)) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - warmedAt >= WARM_MS) { warmedAt = now; processor.warm(text) }
        if (!toSee) return
        request = text
        if (!open) main.postDelayed(prepare, 280)
    }

    /** Écoute hors ligne sans bip : seulement en attente du mot d'activation. */
    private fun useOffline() = prefs.wakeWordEnabled && !offlineBroken

    private fun startListening() {
        if (paused || stopping || speaker.speaking) return
        if (!commandMode && followUp == null && useOffline()) {
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            listening = true
            wake.start()
            bubble.setState(Bubble.State.WAITING)
            return
        }
        wake.stop()
        lastPartial = ""
        main.removeCallbacks(stablePartial)
        val r = ensureRecognizer() ?: return
        // Coupe le « bip » de démarrage (seulement si aucune musique ne joue).
        // Le son n'est coupé, puis rétabli, que s'il n'était pas déjà coupé par l'utilisateur.
        if (prefs.muteBeeps && !audio.isMusicActive) {
            beepMute.mute()
            main.removeCallbacks(restoreBeep)
            if (beepMute.active) main.postDelayed(restoreBeep, 450)
        }
        try {
            r.startListening(recognizerIntent())
            listening = true
        } catch (e: Exception) {
            listening = false
            restoreBeepNow()
            restartLater(1000, recreate = true)
        }
        bubble.setState(if (commandMode) Bubble.State.LISTENING else Bubble.State.WAITING)
    }

    private val beepMute by lazy {
        BeepMute(
            isMuted = { audio.isStreamMute(AudioManager.STREAM_MUSIC) },
            setMuted = { m ->
                audio.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    if (m) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0
                )
            }
        )
    }
    private val restoreBeep = Runnable { beepMute.restore() }

    private fun restoreBeepNow() {
        main.removeCallbacks(restoreBeep)
        beepMute.restore()
    }

    private fun stopRecognizer() {
        restoreBeepNow()
        listening = false
        bargeIn.stop()
        wake.stop()
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun restartLater(delay: Long, recreate: Boolean = false) {
        main.removeCallbacks(restartRunnable)
        if (recreate) {
            try {
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
        }
        main.postDelayed(restartRunnable, delay)
    }

    private val restartRunnable = Runnable { if (!listening) startListening() }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            bubble.setLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partial: Bundle?) {
            val list = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
            val t = list.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
            if (commandMode || containsWakeWord(t) != null) bubble.message(t, 2500)
            if (commandMode || followUp != null) schedulePartialCut(t)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            main.removeCallbacks(stablePartial)
            errorCount = 0
            retryCount = 0
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
            onHeard(list)
            if (!speaker.speaking) restartLater(150)
        }

        override fun onError(error: Int) {
            listening = false
            main.removeCallbacks(stablePartial)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    errorCount = 0
                    // Un mot coupé par l'arrêt anticipé : on garde le dernier texte partiel
                    if (error == SpeechRecognizer.ERROR_NO_MATCH && lastPartial.isNotBlank() && (commandMode || followUp != null)) {
                        val t = lastPartial
                        lastPartial = ""
                        onHeard(listOf(t))
                        if (!speaker.speaking) restartLater(120)
                        return
                    }
                    if (commandMode || followUp != null) {
                        // Mal compris : on le dit tout de suite, en deux mots, et on réécoute (une seule fois)
                        if (retryCount < 1) {
                            retryCount++
                            enterCommandMode(if (error == SpeechRecognizer.ERROR_NO_MATCH) "Pardon ?" else "Oui ?")
                            if (followUp != null) {
                                main.removeCallbacks(endCommandMode); main.postDelayed(endCommandMode, 15_000)
                            }
                            return
                        }
                        retryCount = 0
                        if (useOffline()) {
                            bubble.message("Je n'ai rien entendu.", 2000)
                            main.removeCallbacks(endCommandMode)
                            commandMode = false
                            followUp = null
                        }
                    }
                    restartLater(80)
                }
                12, 13 -> {
                    // Langue hors ligne indisponible (ERROR_LANGUAGE_NOT_SUPPORTED / UNAVAILABLE) : on repasse en ligne
                    if (preferOffline) {
                        preferOffline = false
                        restartLater(50)
                    } else {
                        errorCount++
                        restartLater(1000L * errorCount.coerceAtMost(15))
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    say("Daniel n'a pas l'autorisation d'utiliser le micro.")
                    paused = true; updateNotification()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    errorCount++
                    restartLater(400L * errorCount.coerceAtMost(10), recreate = true)
                }
                else -> {
                    // Réseau, serveur, langue… on réessaie de plus en plus lentement.
                    errorCount++
                    if (errorCount == 5) status("La reconnaissance vocale a des difficultés (code $error).")
                    restartLater(1000L * errorCount.coerceAtMost(15), recreate = errorCount % 3 == 0)
                }
            }
        }
    }

    // ---------------------------------------------------------------- mot d'activation

    private fun wakeVariants(): List<String> {
        val w = TextUtil.norm(prefs.wakeWord)
        val extra = if (w == "daniel") listOf("daniel", "danielle", "daniele", "danyel", "dani elle", "da niel") else emptyList()
        return (listOf(w) + extra).distinct()
    }

    /** Si la phrase contient le mot d'activation, renvoie ce qui suit (éventuellement vide). */
    private fun containsWakeWord(text: String): String? {
        val n = TextUtil.norm(text)
        for (v in wakeVariants()) {
            val idx = Regex("(^|\\s)(ok |hey |he |dis )?${Regex.escape(v)}(\\s|$)").find(n) ?: continue
            // Texte d'origine après le mot d'activation
            val words = text.trim().split(Regex("\\s+"))
            val wakeWords = v.split(' ').size
            val pos = words.indexOfFirst { TextUtil.norm(it) == v.split(' ').first() }
            return if (pos >= 0) words.drop(pos + wakeWords).joinToString(" ").trim(' ', ',', '.', '!')
            else n.substring(idx.range.last + 1).trim()
        }
        return null
    }

    private fun onHeard(hypotheses: List<String>) {
        main.removeCallbacks(prepare)
        if (hypotheses.isEmpty()) return
        val best = hypotheses.first()
        val n = TextUtil.norm(best)

        if (isCancel(n) && EyesActivity.stopScanIfRunning()) {
            say("J'arrête."); return
        }
        // « stop » arrête immédiatement l'IA ou la parole, même sans mot d'activation
        if ((processor.agentRunning || speaker.speaking) && (isCancel(n) || containsWakeWord(best)?.let { isCancel(TextUtil.norm(it)) } == true)) {
            processor.cancelAgent(); speaker.stop(); say("Annulé.")
            return
        }

        followUp?.let { f ->
            followUp = null; writtenFollowUp = null
            main.removeCallbacks(endCommandMode)
            commandMode = false
            Replies.answered()
            log("↪ $best")
            if (isCancel(n)) say("Annulé.") else f(best)
            return
        }

        if (commandMode || !prefs.wakeWordEnabled) {
            // Si l'utilisateur répète le mot d'activation, on l'enlève.
            val cmd = containsWakeWord(best)?.takeIf { it.isNotEmpty() } ?: best
            main.removeCallbacks(endCommandMode)
            commandMode = false
            execute(cmd)
            return
        }

        // Mode mot d'activation : on cherche « Daniel » dans toutes les hypothèses
        for (h in hypotheses) {
            val rest = containsWakeWord(h) ?: continue
            if (rest.isEmpty()) {
                enterCommandMode()
            } else execute(rest)
            return
        }
    }

    // ---------------------------------------------------------------- « Daniel » reconnu au plus vite
    private var lastWakePartial = ""

    /**
     * « Daniel » seul, puis un court silence : on répond sans attendre la fin de phrase de l'écoute
     * hors ligne (qui peut prendre près d'une seconde de plus).
     */
    private val wakeOnly = Runnable {
        if (!commandMode && !paused && !stopping && !speaker.speaking) {
            lastWakePartial = ""
            enterCommandMode()
        }
    }

    private fun onOfflinePartial(t: String) {
        if (commandMode || paused || stopping) return
        val rest = containsWakeWord(t)
        if (rest == null) {
            main.removeCallbacks(wakeOnly); lastWakePartial = ""; return
        }
        bubble.message("« $t »", 2000)
        if (t == lastWakePartial) return  // même texte : le silence continue, le minuteur court toujours
        lastWakePartial = t
        main.removeCallbacks(wakeOnly)
        getReady(rest, open = danglingEnd.containsMatchIn(TextUtil.norm(rest)))
        // Une commande suit (« Daniel, ouvre WhatsApp ») : on attend la phrase entière
        if (rest.isEmpty() && !processor.agentRunning) main.postDelayed(wakeOnly, 420)
    }

    /** Phrase transcrite par l'écoute hors ligne. */
    private fun onOfflinePhrase(text: String) {
        main.removeCallbacks(wakeOnly)
        lastWakePartial = ""
        if (commandMode || paused || stopping) return
        val n = TextUtil.norm(text)
        if ((processor.agentRunning || speaker.speaking) && isCancel(n)) {
            processor.cancelAgent(); speaker.stop(); say("Annulé."); return
        }
        if (isCancel(n) && EyesActivity.stopScanIfRunning()) {
            say("J'arrête."); return
        }
        // Les mains sont prises par le téléphone : « suivant » suffit, sans dire « Daniel »
        if (processor.guideWord(n, named = false)) return
        val rest = containsWakeWord(text) ?: return
        if (rest.isEmpty() || (processor.agentRunning && isCancel(TextUtil.norm(rest)))) {
            if (processor.agentRunning && rest.isNotEmpty()) {
                processor.cancelAgent(); say("Annulé."); return
            }
            // « Daniel » seul : on vibre et on écoute la commande avec la reconnaissance Google (plus précise)
            enterCommandMode()
            return
        }
        // « Daniel, fais défiler » d'une traite : on exécute directement
        log(rest)
        bubble.message("« $rest »", 3500)
        bubble.setState(Bubble.State.THINKING)
        processor.handle(rest) {
            // Pas compris avec l'écoute hors ligne : on redemande tout de suite avec la reconnaissance Google
            enterCommandMode("Pardon, répète ?")
        }
        onTaskStarted(rest)
        main.postDelayed({
            if (!commandMode && !speaker.speaking) bubble.setState(if (processor.agentRunning) Bubble.State.THINKING else Bubble.State.WAITING)
        }, 800)
    }

    private fun vibrate() {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31)
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator)
            v.vibrate(android.os.VibrationEffect.createOneShot(60, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    private fun enterCommandMode(prompt: String? = null) {
        commandMode = true
        main.removeCallbacks(wakeOnly)
        bubble.setState(Bubble.State.LISTENING)
        main.removeCallbacks(endCommandMode)
        main.postDelayed(endCommandMode, 10_000)
        if (prompt != null) say(prompt) else {
            retryCount = 0
            // Réponse immédiate : vibration + visage « j'écoute », sans phrase à attendre
            vibrate()
            bubble.message("Je t'écoute…", 3000)
            stopRecognizer()
            restartLater(30) // le micro de l'écoute hors ligne vient d'être libéré
        }
    }

    /** Commande écrite : répond à une question en attente, annule, ou s'exécute comme une phrase dite. */
    private fun onTyped(text: String) {
        val n = TextUtil.norm(text)
        if (processor.agentRunning && isCancel(n) && followUp == null) {
            processor.cancelAgent(); speaker.stop(); say("Annulé."); return
        }
        (followUp ?: writtenFollowUp.takeIf { Replies.current?.waiting == true })?.let { f ->
            followUp = null; writtenFollowUp = null
            main.removeCallbacks(endCommandMode)
            commandMode = false
            Replies.answered()
            log("↪ $text")
            if (isCancel(n)) say("Annulé.") else f(text)
            return
        }
        execute(text)
    }

    fun execute(cmd: String) {
        writtenFollowUp = null
        Replies.answered()
        log(cmd)
        bubble.message("« $cmd »", 3500)
        bubble.setState(Bubble.State.THINKING)
        var missed = false
        processor.handle(cmd) {
            // Pas compris (et pas d'IA) : on le dit en deux mots et on réécoute aussitôt
            missed = true
            notUnderstoodCount++
            if (notUnderstoodCount >= (if (Edition.AUTONOMOUS_AI) 3 else 2)) {
                notUnderstoodCount = 0
                say(if (Edition.AUTONOMOUS_AI) "Je n'ai pas compris. Dis « aide » pour des exemples." else CommandProcessor.notUnderstood(cmd))
            } else enterCommandMode("Pardon, répète ?")
        }
        if (!missed) notUnderstoodCount = 0
        onTaskStarted(cmd)
        main.postDelayed({
            if (!commandMode && !speaker.speaking) bubble.setState(if (processor.agentRunning) Bubble.State.THINKING else Bubble.State.WAITING)
        }, 800)
    }

    /**
     * Juste après le lancement : si la commande part vers l'IA (réseau, plusieurs secondes), on l'affiche
     * aussitôt comme commencée et on dit « Je m'en occupe » pendant que l'IA travaille.
     */
    private fun onTaskStarted(cmd: String) {
        // Pendant un guidage, c'est l'utilisateur qui agit. Une question attend une réponse, pas « je m'en occupe ».
        if (!processor.agentRunning || processor.agent.guiding || processor.thinking) return
        if (!TaskStatus.active) TaskStatus.start(cmd, TaskStatus.Mode.AI, 0)
        if (!speaker.speaking) say("Je m'en occupe.")
    }

    private fun log(t: String) = remember(t)

    /** Appui sur la bulle, la tuile ou « Parler » : écoute une commande tout de suite. */
    fun listenNow() {
        if (paused) {
            paused = false; updateNotification()
        }
        speaker.hush(handBack = false)
        stopRecognizer()
        commandMode = true
        retryCount = 0
        vibrate()
        bubble.setState(Bubble.State.LISTENING)
        bubble.message("Je t'écoute…", 3000)
        main.removeCallbacks(endCommandMode)
        main.postDelayed(endCommandMode, 10_000)
        restartLater(40)
    }

    private fun togglePause() {
        paused = !paused
        if (paused) {
            stopRecognizer(); bubble.setState(Bubble.State.PAUSED); bubble.message("En pause")
        } else {
            bubble.setState(Bubble.State.WAITING); restartLater(100)
        }
        updateNotification()
    }

    /** Parle en coupant le micro (pour ne pas s'entendre soi-même), puis reprend l'écoute. Un long texte peut être interrompu ([BargeIn]). */
    private fun speakThen(text: String) {
        stopRecognizer()
        main.removeCallbacks(restartRunnable)
        bubble.setState(Bubble.State.SPEAKING)
        speaker.speak(text) { spoken() }
        if (speaker.speaking && followUp == null && prefs.bargeIn && useOffline()) bargeIn.start(text, prefs.wakeWord)
    }

    /** Daniel a fini de parler, ou on l'a fait taire : le micro se rouvre. */
    private fun spoken() {
        bubble.setState(if (commandMode) Bubble.State.LISTENING else Bubble.State.WAITING)
        // Le temps de répondre se compte à partir de la fin de la phrase (une question peut lire un message entier)
        if (commandMode) {
            main.removeCallbacks(endCommandMode)
            main.postDelayed(endCommandMode, if (followUp != null) ANSWER_MS else 10_000L)
        }
        bargeIn.stop()
        restartLater(90)
    }

    /** Lit un texte déjà affiché à l'écran. */
    fun read(text: String) { main.post { speakThen(text) } }

    /** On vient de couper la parole à Daniel. */
    private fun onInterrupted(h: BargeIn.Heard) {
        if (stopping) return
        if (h != BargeIn.Heard.NOBODY && h != BargeIn.Heard.CALL) speaker.hush(handBack = false)
        when (h) {
            BargeIn.Heard.NAME -> bubble.setState(Bubble.State.LISTENING)
            BargeIn.Heard.STOP -> {
                EyesActivity.stopScanIfRunning()
                if (processor.agentRunning) { processor.cancelAgent(); say("Annulé."); return }
                bubble.message("Je me tais. Dis « ${prefs.wakeWord}, continue » pour la suite.", 4000)
                spoken()
            }
            BargeIn.Heard.CALL -> enterCommandMode(Speaker.CALLED)
            else -> {
                when (h) {
                    BargeIn.Heard.LOUDER -> PhoneActions(this).volume(true)
                    BargeIn.Heard.SOFTER -> PhoneActions(this).volume(false)
                    BargeIn.Heard.SLOWER -> Speaker.pace(prefs, -1)
                    BargeIn.Heard.FASTER -> Speaker.pace(prefs, 1)
                    else -> {}
                }
                val rest = Speaker.takeRest(back = if (h == BargeIn.Heard.AGAIN) 1 else 0)
                if (rest != null) speakThen(rest) else spoken()
            }
        }
    }

    // ---------------------------------------------------------------- CommandProcessor.Listener

    override fun say(text: String) {
        main.post {
            bubble.message(text, (2500 + text.length * 60L).coerceAtMost(12_000))
            Replies.say(text)
            speakThen(text)
        }
    }

    override fun guiding(on: Boolean) = bubble.setQuiet(on)

    fun setBubbleVisible(v: Boolean) {
        main.post { bubble.setHidden(!v) }
    }

    override fun needAccessibility() {
        main.post {
            Permissions.notifyMissing(this)
            val stopped = Permissions.accessibilityState(this) == Permissions.AccState.ON_BUT_STOPPED
            say(
                if (stopped) "Le contrôle de l'écran est en veille. J'ouvre le réglage : désactive puis réactive Daniel."
                else "Il faut d'abord activer le contrôle de l'écran. J'ouvre le réglage : active Daniel, puis reviens."
            )
            // Ouvre l'écran d'explication de Daniel (autorisé : service au premier plan + notification)
            main.postDelayed({
                val i = Intent(this, MainActivity::class.java)
                    .setAction(Permissions.ACTION_FIX)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(i)
                } catch (_: Exception) {
                }
            }, 2500)
        }
    }

    override fun status(text: String) {
        main.post { bubble.message(text, 3000); Replies.say(text) }
    }

    override fun stopListening() {
        prefs.wasRunning = false
        main.postDelayed({ shutdown() }, 2500)
    }

    override fun expectFollowUp(prompt: String, handler: (String) -> Unit) {
        main.post {
            followUp = handler
            writtenFollowUp = handler
            enterCommandMode(prompt)   // dit la question
            main.post {
                val q = Questions.current
                if (writtenFollowUp === handler) { if (q != null && handler === askFollowUp) Replies.ask(q) else Replies.ask(prompt) }
            }
            main.removeCallbacks(endCommandMode)
            main.postDelayed(endCommandMode, ANSWER_MS + prompt.length * 90L)   // recompté à la fin de la phrase
        }
    }

    // ---------------------------------------------------------------- question posée pendant une tâche

    /** L'écoute ouverte pour la question en cours (pour la refermer si la réponse vient d'un bouton). */
    private var askFollowUp: ((String) -> Unit)? = null

    /** Dite et écoutée un moment, puis laissée à l'écran et en notification jusqu'à la réponse. */
    override fun ask(q: Questions.Question) {
        main.post {
            if (stopping || Questions.current?.id != q.id) return@post
            // L'écran de Daniel, s'il est ouvert, montre la question lui-même
            AskNotification.show(this, q, onScreen = Replies.onScreen || askCard.show(q))
            var repeated = false
            lateinit var heard: (String) -> Unit
            heard = { said ->
                val a = q.choice(said) ?: said
                // Un bruit ou un mot mal entendu n'est ni un oui ni un non : on redemande une fois
                if (q.yesNo && !repeated && !q.accepts(a) && a.trim().split(' ').size <= 2) {
                    repeated = true
                    expectFollowUp("Oui ou non ?", heard)
                } else Questions.answer(q.id, a)
            }
            askFollowUp = heard
            expectFollowUp(q.text, heard)
        }
    }

    private val questionWatcher: (Questions.Question?) -> Unit = { q -> if (q == null) main.post { questionClosed() } }

    /** Réponse reçue (d'où qu'elle vienne) ou plus attendue : la carte et la notification s'effacent, l'écoute revient au mot « Daniel ». */
    private fun questionClosed() {
        askCard.hide()
        Replies.answered()
        AskNotification.cancel(this)
        val mine = askFollowUp != null && followUp === askFollowUp
        askFollowUp = null
        if (!mine) return
        followUp = null; writtenFollowUp = null
        commandMode = false
        main.removeCallbacks(endCommandMode)
        speaker.stop()
        stopRecognizer()
        restartLater(100)
    }

    // ---------------------------------------------------------------- arrêt

    private fun shutdown() {
        stopping = true
        restoreBeepNow()
        main.removeCallbacksAndMessages(null)
        processor.cancelAgent()
        stopRecognizer()
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        wake.destroy()
        askCard.hide()
        AskNotification.cancel(this)
        bubble.hide()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    private val warned = ArrayDeque<Int>()

    /** Anti-arnaque : un message reçu très suspect est signalé à voix haute (une seule fois par message). */
    private fun onNotificationSeen(pkg: String, text: String) {
        if (stopping) return
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { null }
        automations.notification(pkg, text, label)
        if (!prefs.scamGuard || !ScamDetector.isMessageApp(pkg)) return
        val v = ScamDetector.analyze(text)
        if (v.level < 2) return
        val key = text.hashCode()
        if (key in warned) return
        warned.addLast(key); if (warned.size > 30) warned.removeFirst()
        say(ScamDetector.speech(v, asked = false))
    }

    /** Une automatisation « Quand… alors… » se déclenche. */
    private fun runAutomation(r: Automations.Rule, text: String?) {
        if (stopping) return
        when (r.act) {
            Automations.Act.NOTIFY -> say(Automations.notifyText(r))
            Automations.Act.READ -> say(Automations.notifyText(r) + (text?.let { " $it" } ?: ""))
            Automations.Act.COMMAND -> {
                bubble.message(Automations.whenText(r).replaceFirstChar { it.uppercaseChar() }, 3000)
                processor.runRule(r.command)
            }
        }
    }

    override fun onDestroy() {
        Questions.unwatch(questionWatcher)
        askCard.hide()
        AskNotification.cancel(this)
        automations.stop()
        ControlService.onNotification = null
        TaskStatus.onChange = null
        stopping = true
        restoreBeepNow()
        main.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        bargeIn.stop()
        wake.destroy()
        bubble.hide()
        speaker.shutdown()
        Thread { LocalAi.release() }.start()
        instance = null
        super.onDestroy()
    }
}

/**
 * Coupe le flux musique le temps du bip de la reconnaissance Google, sans jamais
 * annuler un « coupe le son » de l'utilisateur : on ne coupe que si le son n'était
 * pas déjà coupé, et on ne rétablit que ce que l'on a coupé soi-même.
 */
internal class BeepMute(
    private val isMuted: () -> Boolean,
    private val setMuted: (Boolean) -> Unit
) {
    /** Vrai tant que c'est Daniel qui tient le son coupé (session d'écoute en cours). */
    var active = false
        private set

    fun mute() {
        if (active) return
        val already = try { isMuted() } catch (_: Exception) { true }
        if (already) return
        try {
            setMuted(true)
            active = true
        } catch (_: Exception) {
        }
    }

    fun restore() {
        if (!active) return
        active = false
        try { setMuted(false) } catch (_: Exception) {}
    }
}
