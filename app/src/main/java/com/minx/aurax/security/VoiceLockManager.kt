package com.minx.aurax.security

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.minx.aurax.data.AuraPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

data class VoiceFingerprintResult(
    val success: Boolean,
    val message: String,
    val matchScore: Float = 0f
)

class VoiceLockManager(private val prefs: AuraPreferences) {

    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    @SuppressLint("MissingPermission")
    suspend fun recordAndEnrollVoice(durationSeconds: Int = 5): VoiceFingerprintResult =
        withContext(Dispatchers.IO) {
            val features = captureVoiceFeatures(durationSeconds)
                ?: return@withContext VoiceFingerprintResult(
                    success = false,
                    message = "Mic record nahi ho paya. Record Audio permission check karein."
                )

            val serialized = features.joinToString(",") { "%.4f".format(it) }
            prefs.enrolledVoiceFingerprint = serialized
            prefs.voiceLockEnabled = true

            VoiceFingerprintResult(
                success = true,
                message = "Aapki ${durationSeconds}-second voice profile AuraX mein save ho gayi!",
                matchScore = 1.0f
            )
        }

    @SuppressLint("MissingPermission")
    suspend fun verifyVoice(durationSeconds: Int = 3): VoiceFingerprintResult =
        withContext(Dispatchers.IO) {
            val savedRaw = prefs.enrolledVoiceFingerprint
            if (savedRaw.isBlank()) {
                return@withContext VoiceFingerprintResult(
                    success = false,
                    message = "Pehle apni 5-second voice register karein."
                )
            }

            val savedFeatures = savedRaw.split(",").mapNotNull { it.toFloatOrNull() }
            if (savedFeatures.size < 3) {
                return@withContext VoiceFingerprintResult(
                    success = false,
                    message = "Saved voice profile corrupt hai. Dobara register karein."
                )
            }

            val liveFeatures = captureVoiceFeatures(durationSeconds)
                ?: return@withContext VoiceFingerprintResult(
                    success = false,
                    message = "Mic record nahi ho paya. Dubara koshish karein."
                )

            val similarity = computeSimilarity(savedFeatures, liveFeatures)
            val matched = similarity >= 0.72f

            VoiceFingerprintResult(
                success = matched,
                message = if (matched) {
                    "Voice match ho gayi! (${(similarity * 100).toInt()}%)"
                } else {
                    "Voice match nahi hui (${(similarity * 100).toInt()}%). Shor kam jagah par dubara bolein."
                },
                matchScore = similarity
            )
        }

    @SuppressLint("MissingPermission")
    private fun captureVoiceFeatures(durationSeconds: Int): List<Float>? {
        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (minBufferSize <= 0) return null

        val bufferSize = maxOf(minBufferSize * 2, 4096)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )
        } catch (e: Exception) {
            return null
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return null
        }

        val totalSamples = sampleRate * durationSeconds
        val buffer = ShortArray(1024)
        var collected = 0

        var sumSquares = 0.0
        var zeroCrossings = 0L
        var peakAbs = 0
        var lastSample = 0
        var voicedFrames = 0
        var totalFrames = 0

        try {
            recorder.startRecording()
            while (collected < totalSamples) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                var frameEnergy = 0.0
                for (i in 0 until read) {
                    val sample = buffer[i].toInt()
                    val absVal = abs(sample)
                    if (absVal > peakAbs) peakAbs = absVal
                    sumSquares += sample.toDouble() * sample.toDouble()
                    frameEnergy += absVal.toDouble()

                    if ((sample >= 0 && lastSample < 0) || (sample < 0 && lastSample >= 0)) {
                        zeroCrossings++
                    }
                    lastSample = sample
                }

                val avgFrameAmp = frameEnergy / read
                if (avgFrameAmp > 350.0) voicedFrames++
                totalFrames++
                collected += read
            }
        } catch (e: Exception) {
            return null
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
        }

        if (collected == 0 || totalFrames == 0) return null

        val rms = sqrt(sumSquares / collected).toFloat() / 32768f
        val zcr = zeroCrossings.toFloat() / collected.toFloat()
        val peak = peakAbs.toFloat() / 32768f
        val voicedRatio = voicedFrames.toFloat() / totalFrames.toFloat()

        return listOf(rms, zcr, peak, voicedRatio)
    }

    private fun computeSimilarity(a: List<Float>, b: List<Float>): Float {
        val count = minOf(a.size, b.size)
        if (count == 0) return 0f

        var weightedDiff = 0f
        val weights = listOf(0.30f, 0.35f, 0.15f, 0.20f)
        for (i in 0 until count) {
            val denom = maxOf(a[i], b[i], 0.01f)
            val diff = (abs(a[i] - b[i]) / denom).coerceIn(0f, 1f)
            weightedDiff += diff * weights.getOrElse(i) { 0.25f }
        }
        return (1f - weightedDiff).coerceIn(0f, 1f)
    }

    fun clearVoiceProfile() {
        prefs.enrolledVoiceFingerprint = ""
        prefs.voiceLockEnabled = false
    }
}
