package com.minx.aurax.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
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
    private var currentPreset: VoicePreset = VoicePreset.SWEET_ARIA_HI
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

        // सबसे अच्छी इंसानी जैसी (Neural / Network) आवाज़ खुद चुनें
        val bestVoice = pickBestNaturalVoice(engine, preset)
        if (bestVoice != null) {
            engine.voice = bestVoice
        }

        // Pitch और Speed को नेचुरल रेंज में रखें ताकि आवाज़ रोबोटिक न लगे
        engine.setPitch(preset.pitch.coerceIn(0.80f, 1.30f))
        engine.setSpeechRate(preset.speechRate.coerceIn(0.88f, 1.12f))
    }

    private fun pickBestNaturalVoice(engine: TextToSpeech, preset: VoicePreset): Voice? {
        val available = engine.voices ?: return null
        if (available.isEmpty()) return null

        val targetLang = preset.languageTag.substringBefore("-").lowercase(Locale.ROOT)
        val wantsFemale = preset.isFemale

        val matchingLang = available.filter { voice ->
            voice.locale.language.lowercase(Locale.ROOT) == targetLang
        }
        val pool = if (matchingLang.isNotEmpty()) matchingLang else available.toList()

        // High quality + Network (Neural) + Gender preference के आधार पर स्कोरिंग
        return pool.maxByOrNull { voice ->
            var score = 0
            val name = voice.name.lowercase(Locale.ROOT)

            score += voice.quality

            if (voice.isNetworkConnectionRequired) score += 250
            if (name.contains("network")) score += 200
            if (name.contains("wavenet") || name.contains("neural")) score += 300
            if (name.contains("in-") || voice.locale.country.equals("IN", ignoreCase = true)) {
                score += 120
            }

            val looksFemale = name.contains("female") || name.contains("hia") ||
                name.contains("hic") || name.contains("hie") || name.contains("ena") ||
                name.contains("enc") || name.contains("bna") || name.contains("bnb")
            val looksMale = name.contains("male") || name.contains("hid") ||
                name.contains("hib") || name.contains("end") || name.contains("enb")

            if (wantsFemale && looksFemale) score += 180
            if (!wantsFemale && looksMale) score += 180

            if (voice.latency <= Voice.LATENCY_VERY_LOW && !voice.isNetworkConnectionRequired) {
                score -= 40
            }
            score
        }
    }

    fun getInstalledVoicesSummary(): List<String> {
        val engine = tts ?: return emptyList()
        return engine.voices
            ?.filter {
                val l = it.locale.language.lowercase(Locale.ROOT)
                l == "hi" || l == "en" || l == "bn"
            }
            ?.sortedByDescending { it.quality }
            ?.map { v ->
                val mode = if (v.isNetworkConnectionRequired) "HD Online" else "Offline"
                "${v.locale.displayLanguage} • ${v.name} ($mode)"
            }
            ?: emptyList()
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
