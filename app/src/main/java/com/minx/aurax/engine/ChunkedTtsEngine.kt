package com.minx.aurax.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.minx.aurax.data.VoicePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

class ChunkedTtsEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isReady = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var queueJob: Job? = null

    private val speechQueue = ConcurrentLinkedQueue<String>()
    private var currentPreset: VoicePreset = VoicePreset.SWEET_FEMALE_HI
    private var onSpeakingStateChanged: ((Boolean) -> Unit)? = null
    private var onAllFinishedCallback: (() -> Unit)? = null

    private val maxChunkLength = 220

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                configureAudioAttributes()
                applyVoicePreset(currentPreset)
                setupListener()
            }
        }
    }

    private fun configureAudioAttributes() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        tts?.setAudioAttributes(attributes)
    }

    private fun setupListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                scope.launch { onSpeakingStateChanged?.invoke(true) }
            }

            override fun onDone(utteranceId: String?) {
                scope.launch {
                    if (speechQueue.isEmpty()) {
                        onSpeakingStateChanged?.invoke(false)
                        onAllFinishedCallback?.invoke()
                        onAllFinishedCallback = null
                    } else {
                        speakNextChunk()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch {
                    if (speechQueue.isEmpty()) {
                        onSpeakingStateChanged?.invoke(false)
                        onAllFinishedCallback?.invoke()
                        onAllFinishedCallback = null
                    } else {
                        speakNextChunk()
                    }
                }
            }
        })
    }

    fun setSpeakingListener(listener: (Boolean) -> Unit) {
        onSpeakingStateChanged = listener
    }

    fun applyVoicePreset(preset: VoicePreset) {
        currentPreset = preset
        val engine = tts ?: return
        if (!isReady) return

        val locale = Locale.forLanguageTag(preset.languageTag)
        val langResult = engine.setLanguage(locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale("hi", "IN"))
        }

        engine.setPitch(preset.pitch)
        engine.setSpeechRate(preset.speechRate)
    }

    fun speak(
        text: String,
        preset: VoicePreset = currentPreset,
        onComplete: (() -> Unit)? = null
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }

        stop()
        currentPreset = preset
        onAllFinishedCallback = onComplete

        val chunks = splitIntoChunks(cleanText)
        speechQueue.clear()
        speechQueue.addAll(chunks)

        if (isReady) {
            applyVoicePreset(preset)
            speakNextChunk()
        } else {
            queueJob?.cancel()
            queueJob = scope.launch {
                var attempts = 0
                while (!isReady && attempts < 20) {
                    delay(150)
                    attempts++
                }
                if (isReady) {
                    applyVoicePreset(preset)
                    speakNextChunk()
                } else {
                    onSpeakingStateChanged?.invoke(false)
                    onAllFinishedCallback?.invoke()
                    onAllFinishedCallback = null
                }
            }
        }
    }

    private fun speakNextChunk() {
        val nextChunk = speechQueue.poll() ?: return
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val utteranceId = "aurax_${UUID.randomUUID()}"
        tts?.speak(nextChunk, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    private fun splitIntoChunks(text: String): List<String> {
        if (text.length <= maxChunkLength) return listOf(text)

        val chunks = mutableListOf<String>()
        val sentences = text.split(Regex("(?<=[।.!?\\n])\\s*"))
        val buffer = StringBuilder()

        for (sentence in sentences) {
            val part = sentence.trim()
            if (part.isEmpty()) continue

            if (part.length > maxChunkLength) {
                if (buffer.isNotEmpty()) {
                    chunks.add(buffer.toString().trim())
                    buffer.clear()
                }
                val words = part.split(Regex("\\s+"))
                for (word in words) {
                    if (buffer.length + word.length + 1 > maxChunkLength && buffer.isNotEmpty()) {
                        chunks.add(buffer.toString().trim())
                        buffer.clear()
                    }
                    if (buffer.isNotEmpty()) buffer.append(" ")
                    buffer.append(word)
                }
            } else if (buffer.length + part.length + 1 > maxChunkLength && buffer.isNotEmpty()) {
                chunks.add(buffer.toString().trim())
                buffer.clear()
                buffer.append(part)
            } else {
                if (buffer.isNotEmpty()) buffer.append(" ")
                buffer.append(part)
            }
        }

        if (buffer.isNotEmpty()) {
            chunks.add(buffer.toString().trim())
        }

        return chunks
    }

    fun stop() {
        queueJob?.cancel()
        speechQueue.clear()
        tts?.stop()
        onSpeakingStateChanged?.invoke(false)
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}
