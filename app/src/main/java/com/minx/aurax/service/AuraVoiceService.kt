package com.minx.aurax.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.minx.aurax.MainActivity
import com.minx.aurax.R
import com.minx.aurax.data.AuraPreferences
import com.minx.aurax.engine.ChunkedTtsEngine
import com.minx.aurax.engine.CommandActionResult
import com.minx.aurax.engine.VoiceCommandProcessor
import java.util.Locale

class AuraVoiceService : Service() {

    private lateinit var prefs: AuraPreferences
    private lateinit var ttsEngine: ChunkedTtsEngine
    private lateinit var commandProcessor: VoiceCommandProcessor
    private lateinit var audioManager: AudioManager

    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isListening = false
    private var isSpeaking = false
    private var isDestroyedFlag = false

    private var savedNotificationVolume: Int = -1
    private var savedSystemVolume: Int = -1

    override fun onCreate() {
        super.onCreate()
        prefs = AuraPreferences(this)
        ttsEngine = ChunkedTtsEngine(this)
        commandProcessor = VoiceCommandProcessor(this, prefs)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        ttsEngine.setSpeakingListener { speaking ->
            isSpeaking = speaking
            if (speaking) {
                stopListening()
            } else if (!isDestroyedFlag && prefs.wakeWordEnabled) {
                scheduleRestartListening(700L)
            }
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("AuraX सुन रहा है..."))
        initSpeechRecognizer()
        startListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PROCESS_TEXT -> {
                val text = intent.getStringExtra(EXTRA_COMMAND_TEXT)
                if (!text.isNullOrBlank()) {
                    handleRecognizedText(text, requireWakeWord = false)
                }
            }
            ACTION_TRIGGER_LISTEN -> {
                startListening(force = true)
            }
        }
        return START_STICKY
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        mainHandler.post {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        isListening = false
                    }

                    override fun onError(error: Int) {
                        isListening = false
                        restoreBeepVolumes()
                        if (!isDestroyedFlag && !isSpeaking && prefs.wakeWordEnabled) {
                            val delayMs = if (error == SpeechRecognizer.ERROR_NO_MATCH) 350L else 1200L
                            scheduleRestartListening(delayMs)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        restoreBeepVolumes()
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = matches?.firstOrNull().orEmpty()
                        if (spoken.isNotBlank()) {
                            handleRecognizedText(spoken, requireWakeWord = true)
                        } else if (!isDestroyedFlag && !isSpeaking && prefs.wakeWordEnabled) {
                            scheduleRestartListening(400L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
    }

    private fun handleRecognizedText(text: String, requireWakeWord: Boolean) {
        if (requireWakeWord && !commandProcessor.containsWakeWord(text)) {
            if (!isDestroyedFlag && !isSpeaking && prefs.wakeWordEnabled) {
                scheduleRestartListening(350L)
            }
            return
        }

        broadcastStatus("Heard: $text")
        val result = commandProcessor.processCommand(text)
        when (result) {
            is CommandActionResult.SilentDone -> {
                broadcastStatus(result.statusText)
                if (prefs.wakeWordEnabled) {
                    scheduleRestartListening(800L)
                }
            }

            is CommandActionResult.SpokenResponse -> {
                broadcastStatus(result.text)
                if (result.shouldSpeak && prefs.speakActionConfirmations) {
                    ttsEngine.speak(result.text, prefs.voicePreset)
                } else if (prefs.wakeWordEnabled) {
                    scheduleRestartListening(800L)
                }
            }

            is CommandActionResult.ReplyLastMessage -> {
                val (ok, msg) = AuraNotificationListener.replyToLastMessage(this, result.customReply)
                broadcastStatus(msg)
                if (!ok && prefs.speakActionConfirmations) {
                    ttsEngine.speak(msg, prefs.voicePreset)
                } else if (prefs.wakeWordEnabled) {
                    scheduleRestartListening(800L)
                }
            }

            is CommandActionResult.NeedsPermission -> {
                broadcastStatus(result.text)
                if (prefs.speakActionConfirmations) {
                    ttsEngine.speak(result.text, prefs.voicePreset)
                }
            }

            is CommandActionResult.CallTriggered -> {
                broadcastStatus("Calling ${result.contactName}...")
                playAssistantMessageOnSpeaker(result.messageToSpeak)
            }
        }
    }

    private fun playAssistantMessageOnSpeaker(message: String) {
        mainHandler.postDelayed({
            try {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = true
            } catch (_: Exception) {
            }
            ttsEngine.speak(message, prefs.voicePreset) {
                mainHandler.postDelayed({
                    try {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = false
                        audioManager.mode = AudioManager.MODE_NORMAL
                    } catch (_: Exception) {
                    }
                }, 800L)
            }
        }, 4500L)
    }

    private fun startListening(force: Boolean = false) {
        if (isDestroyedFlag || isSpeaking || isListening) return
        if (!force && !prefs.wakeWordEnabled) return

        mainHandler.post {
            try {
                muteBeepVolumesIfNeeded()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("hi", "IN").toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
                isListening = true
            } catch (_: Exception) {
                isListening = false
                restoreBeepVolumes()
                if (prefs.wakeWordEnabled) {
                    scheduleRestartListening(1500L)
                }
            }
        }
    }

    private fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            isListening = false
            restoreBeepVolumes()
        }
    }

    private fun scheduleRestartListening(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(RESTART_TOKEN)
        mainHandler.postAtTime({
            startListening()
        }, RESTART_TOKEN, SystemClock.uptimeMillis() + delayMs)
    }

    private fun muteBeepVolumesIfNeeded() {
        if (!prefs.silenceBeepSounds) return
        try {
            if (savedNotificationVolume == -1) {
                savedNotificationVolume = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            }
            if (savedSystemVolume == -1) {
                savedSystemVolume = audioManager.getStreamVolume(AudioManager.STREAM_SYSTEM)
            }
            audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            audioManager.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
        } catch (_: Exception) {
        }
    }

    private fun restoreBeepVolumes() {
        try {
            if (savedNotificationVolume != -1) {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_NOTIFICATION,
                    savedNotificationVolume,
                    0
                )
                savedNotificationVolume = -1
            }
            if (savedSystemVolume != -1) {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_SYSTEM,
                    savedSystemVolume,
                    0
                )
                savedSystemVolume = -1
            }
        } catch (_: Exception) {
        }
    }

    private fun broadcastStatus(message: String) {
        val intent = Intent(ACTION_STATUS_UPDATE).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS_MESSAGE, message)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AuraVoiceService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AuraX AI Assistant")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingOpen)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pendingStop)
            .build()
    }

    override fun onDestroy() {
        isDestroyedFlag = true
        mainHandler.removeCallbacksAndMessages(null)
        restoreBeepVolumes()
        speechRecognizer?.destroy()
        speechRecognizer = null
        ttsEngine.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "aurax_voice_channel"
        const val NOTIFICATION_ID = 1001
        private val RESTART_TOKEN = Any()

        const val ACTION_STOP_SERVICE = "com.minx.aurax.STOP_VOICE_SERVICE"
        const val ACTION_PROCESS_TEXT = "com.minx.aurax.PROCESS_TEXT"
        const val ACTION_TRIGGER_LISTEN = "com.minx.aurax.TRIGGER_LISTEN"
        const val ACTION_STATUS_UPDATE = "com.minx.aurax.STATUS_UPDATE"

        const val EXTRA_COMMAND_TEXT = "extra_command_text"
        const val EXTRA_STATUS_MESSAGE = "extra_status_message"
    }
}
