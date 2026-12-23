package com.minx.aurax.security

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.minx.aurax.data.AuraPreferences
import com.minx.aurax.data.SavedVoiceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

data class VoiceCaptureResult(
    val success: Boolean,
    val message: String,
    val fingerprint: String = ""
)

data class VoiceVerifyResult(
    val success: Boolean,
    val message: String,
    val matchedProfile: SavedVoiceProfile? = null,
    val matchScore: Float = 0f
)

class VoiceLockManager(private val prefs: AuraPreferences) {

    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    /**
     * 5-second voice sample record karta hai aur live waveform/progress callbacks bhejta hai.
     * Profile save tabhi hoga jab Done par PIN verification/setup complete ho jaye.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordVoiceSample(
        durationSeconds: Int = 5,
        onAmplitude: (Float) -> Unit = {},
        onProgress: (Float) -> Unit = {}
    ): VoiceCaptureResult = withContext(Dispatchers.IO) {
        val features = captureVoiceFeatures(durationSeconds, onAmplitude, onProgress)
            ?: return@withContext VoiceCaptureResult(
                success = false,
                message = "Mic record nahi ho paya. Record Audio permission check karein."
            )

        val serialized = features.joinToString(",") { "%.4f".format(it) }
        VoiceCaptureResult(
            success = true,
            message = "${durationSeconds}-second voice record ho gayi! Ab Done dabayein.",
            fingerprint = serialized
        )
    }

    /**
     * PIN setup/check pass hone ke baad recorded voice ko naam ke saath save karta hai.
     */
    fun saveVoiceProfile(
        name: String,
        fingerprint: String,
        isOwner: Boolean
    ): SavedVoiceProfile {
        return prefs.addVoiceProfile(name = name, fingerprint = fingerprint, isOwner = isOwner)
    }

    /**
     * Live awaaz ko sabhi saved profiles (Owner + Friends) se match karta hai.
     */
    @SuppressLint("MissingPermission")
    suspend fun verifyVoice(
        durationSeconds: Int = 3,
        onAmplitude: (Float) -> Unit = {},
        onProgress: (Float) -> Unit = {}
    ): VoiceVerifyResult = withContext(Dispatchers.IO) {
        val profiles = prefs.getVoiceProfiles()
        if (profiles.isEmpty()) {
            return@withContext VoiceVerifyResult(
                success = false,
                message = "Abhi koi voice profile save nahi hai."
            )
        }

        val liveFeatures = captureVoiceFeatures(durationSeconds, onAmplitude, onProgress)
            ?: return@withContext VoiceVerifyResult(
                success = false,
                message = "Mic record nahi ho paya. Dobara koshish karein."
            )

        var bestProfile: SavedVoiceProfile? = null
        var bestScore = 0f

        for (profile in profiles) {
            val savedFeatures = profile.fingerprint.split(",").mapNotNull { it.toFloatOrNull() }
            if (savedFeatures.size < 3) continue
            val score = computeSimilarity(savedFeatures, liveFeatures)
            if (score > bestScore) {
                bestScore = score
                bestProfile = profile
            }
        }

        val matched = bestProfile != null && bestScore >= 0.72f
        val percent = (bestScore * 100).toInt()

        if (matched && bestProfile != null) {
            val role = if (bestProfile.isOwner) "Owner" else "Friend"
            VoiceVerifyResult(
                success = true,
                message = "Success! ${bestProfile.name} ($role) match ho gaye ($percent%).",
                matchedProfile = bestProfile,
                matchScore = bestScore
            )
        } else {
            VoiceVerifyResult(
                success = false,
                message = "Voice match nahi hui ($percent%). Shor kam jagah par dobara bolein.",
                matchScore = bestScore
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun captureVoiceFeatures(
        durationSeconds: Int,
        onAmplitude: (Float) -> Unit,
        onProgress: (Float) -> Unit
    ): List<Float>? {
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
        } catch (_: Exception) {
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

                val normalizedAmp = (avgFrameAmp / 6000.0).toFloat().coerceIn(0.05f, 1f)
                val progress = (collected.toFloat() / totalSamples.toFloat()).coerceIn(0f, 1f)
                onAmplitude(normalizedAmp)
                onProgress(progress)
            }
        } catch (_: Exception) {
            return null
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
            onAmplitude(0f)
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

    fun deleteProfile(profileId: String) {
        prefs.removeVoiceProfile(profileId)
    }

    fun clearAllProfiles() {
        for (p in prefs.getVoiceProfiles()) {
            prefs.removeVoiceProfile(p.id)
        }
        prefs.enrolledVoiceFingerprint = ""
        prefs.voiceLockEnabled = false
    }
}
