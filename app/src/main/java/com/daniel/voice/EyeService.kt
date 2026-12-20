package com.daniel.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.util.Size
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Executors

/**
 * Lecture mains libres : pendant la lecture dans n'importe quelle application (recette, livre, page web),
 * la caméra frontale suit les yeux en arrière-plan.
 *  - clin d'œil droit : descendre ;
 *  - clin d'œil gauche : remonter ;
 *  - deux clignements longs : arrêter.
 * Le défilement passe par [ControlService] (service d'accessibilité).
 * Arrêt automatique après 30 minutes, ou après 3 minutes sans visage.
 */
class EyeService : LifecycleService() {

    companion object {
        private const val TAG = "EyeService"
        private const val CHANNEL = "daniel_eyes"
        private const val NOTIF_ID = 4207
        const val ACTION_STOP = "com.daniel.voice.EYES_STOP"

        private const val MAX_DURATION_MS = 30 * 60 * 1000L
        private const val NO_FACE_MS = 3 * 60 * 1000L
        private const val FRAME_INTERVAL_MS = 66L // environ 15 images par seconde
        private const val WATCHDOG_MS = 30 * 1000L

        @Volatile
        var isRunning = false
            private set

        /**
         * Démarre la lecture mains libres (service au premier plan de type caméra).
         *
         * Important : depuis Android 14, un service au premier plan qui utilise la caméra ne peut être
         * démarré que lorsque l'application est visible (activité au premier plan, par exemple l'écran
         * Visage ou MainActivity). L'appeler depuis l'arrière-plan échoue : ne pas le lancer depuis
         * VoiceService ou un récepteur sans activité visible.
         * La permission CAMERA doit déjà être accordée ; sinon un message s'affiche et rien ne démarre.
         * Le service s'arrête de lui-même si le contrôle de l'écran (ControlService) n'est pas actif.
         *
         * @return true si la demande de démarrage a été envoyée.
         */
        fun start(ctx: Context): Boolean {
            val app = ctx.applicationContext
            if (ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(app, "Autorise la caméra pour la lecture mains libres.", Toast.LENGTH_LONG).show()
                return false
            }
            return try {
                ContextCompat.startForegroundService(app, Intent(app, EyeService::class.java))
                true
            } catch (e: Exception) {
                // Par exemple ForegroundServiceStartNotAllowedException si l'application n'est pas visible
                Log.w(TAG, "start failed", e)
                false
            }
        }

        /** Arrête la lecture mains libres (sans effet si elle ne tourne pas). */
        fun stop(ctx: Context) {
            val app = ctx.applicationContext
            try {
                app.startService(Intent(app, EyeService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                // Démarrage interdit en arrière-plan : on arrête directement
                app.stopService(Intent(app, EyeService::class.java))
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val actionExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var detector: FaceDetector? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var started = false
    @Volatile private var stopping = false

    // Les résultats ML Kit peuvent arriver après l'arrêt : on ignore alors les tâches refusées
    private val safeAnalysis = Executor { r ->
        try { analysisExecutor.execute(r) } catch (_: RejectedExecutionException) {}
    }

    // Utilisés uniquement depuis analysisExecutor
    private var lastFrameAt = 0L
    private var failures = 0
    @Volatile private var lastFaceAt = 0L

    private val gestures = EyeGestures { g ->
        when (g) {
            EyeGestures.Gesture.WINK_RIGHT -> doScroll(ControlService.Dir.DOWN)
            EyeGestures.Gesture.WINK_LEFT -> doScroll(ControlService.Dir.UP)
            EyeGestures.Gesture.DOUBLE_LONG_BLINK -> {
                vibrate(120)
                main.post { stopSelf() }
            }
            else -> {}
        }
    }

    private val maxDuration = Runnable { stopSelf() }
    private val watchdog = object : Runnable {
        override fun run() {
            if (System.currentTimeMillis() - lastFaceAt > NO_FACE_MS) {
                stopSelf(); return
            }
            main.postDelayed(this, WATCHDOG_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        if (!goForeground()) {
            stopSelf(); return START_NOT_STICKY
        }
        started = true

        if (ControlService.instance == null) {
            failAndStop("Active le contrôle de l'écran pour la lecture mains libres.")
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            failAndStop("Autorise la caméra pour la lecture mains libres.")
            return START_NOT_STICKY
        }

        lastFaceAt = System.currentTimeMillis()
        main.postDelayed(maxDuration, MAX_DURATION_MS)
        main.postDelayed(watchdog, WATCHDOG_MS)
        startCamera()
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean = try {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= 30) {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        true
    } catch (e: Exception) {
        // Android 14+ : refusé si l'application n'est pas visible ou si la caméra n'est pas autorisée
        Log.w(TAG, "startForeground failed", e)
        false
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Lecture mains libres", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, EyeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = "Clin d'œil droit : descendre · gauche : remonter · deux clignements longs : arrêter"
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_eye)
            .setContentTitle("Lecture mains libres")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stop), "Arrêter", stopPi
                ).build()
            )
            .build()
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun startCamera() {
        detector = try {
            FaceDetection.getClient(
                FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                    .enableTracking()
                    .build()
            )
        } catch (e: Exception) {
            Log.w(TAG, "detector", e)
            failAndStop("La détection des yeux n'est pas disponible sur ce téléphone.")
            return
        }

        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (stopping) return@addListener
            try {
                val provider = future.get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                            )
                            .build()
                    )
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy) }
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (e: Exception) {
                Log.w(TAG, "camera", e)
                failAndStop("Impossible d'utiliser la caméra frontale pour la lecture mains libres.")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @ExperimentalGetImage
    private fun analyze(proxy: ImageProxy) {
        val now = System.currentTimeMillis()
        val det = detector
        val img = proxy.image
        if (stopping || det == null || img == null || now - lastFrameAt < FRAME_INTERVAL_MS) {
            gestures.tick(now)
            proxy.close(); return
        }
        lastFrameAt = now
        val input = InputImage.fromMediaImage(img, proxy.imageInfo.rotationDegrees)
        det.process(input)
            .addOnSuccessListener(safeAnalysis) { faces ->
                failures = 0
                // Le plus grand visage : la personne qui lit
                val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                val t = System.currentTimeMillis()
                if (face != null) {
                    lastFaceAt = t
                    gestures.feed(face.leftEyeOpenProbability, face.rightEyeOpenProbability, t)
                } else {
                    gestures.feed(null, null, t)
                }
            }
            .addOnFailureListener(safeAnalysis) { e ->
                Log.w(TAG, "process", e)
                failures++
                val unavailable = e is MlKitException && e.errorCode == MlKitException.UNAVAILABLE
                if (unavailable || failures >= 10) {
                    failAndStop("La détection des yeux n'est pas disponible sur ce téléphone.")
                }
            }
            .addOnCompleteListener(safeAnalysis) { proxy.close() }
    }

    private fun doScroll(dir: ControlService.Dir) {
        val ctrl = ControlService.instance
        if (ctrl == null) {
            failAndStop("Active le contrôle de l'écran pour la lecture mains libres.")
            return
        }
        vibrate(30)
        try {
            actionExecutor.execute {
                try {
                    ctrl.scroll(dir)
                } catch (e: Exception) {
                    Log.w(TAG, "scroll", e)
                }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Affiche un message une seule fois puis arrête le service. */
    private fun failAndStop(msg: String) {
        main.post {
            if (stopping) return@post
            stopping = true
            Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun vibrate(ms: Long) {
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            if (v?.hasVibrator() == true) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        isRunning = false
        stopping = true
        main.removeCallbacks(maxDuration)
        main.removeCallbacks(watchdog)
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        try {
            detector?.close()
        } catch (_: Exception) {
        }
        detector = null
        analysisExecutor.shutdown()
        actionExecutor.shutdown()
        super.onDestroy()
    }
}
