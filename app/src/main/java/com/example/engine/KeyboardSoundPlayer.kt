package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.SoundProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class SoundKeyKind(val keySuffix: String) {
    NORMAL("normal"),
    SPACE("space"),
    DELETE("delete")
}

class KeyboardSoundPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val soundIds = ConcurrentHashMap<Pair<SoundProfile, SoundKeyKind>, Int>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        scope.launch {
            prepareAllSounds()
        }
    }

    private fun prepareAllSounds() {
        val dir = File(appContext.cacheDir, "mr_sounds")
        if (!dir.exists()) dir.mkdirs()

        SoundProfile.entries.forEach { profile ->
            SoundKeyKind.entries.forEach { kind ->
                val wavFile = File(dir, "${profile.code}_${kind.keySuffix}.wav")
                if (!wavFile.exists() || wavFile.length() < 100) {
                    val pcm = synthesizePcm(profile, kind)
                    writeWavFile(wavFile, pcm, SAMPLE_RATE)
                }
                val id = soundPool.load(wavFile.absolutePath, 1)
                soundIds[profile to kind] = id
            }
        }
    }

    fun playKeySound(
        kind: SoundKeyKind,
        settings: KeyboardSettings,
        forcePreview: Boolean = false
    ) {
        if (!forcePreview && !settings.soundEnabled) return
        val resolvedKind = if (settings.distinctSpaceDeleteSound) kind else SoundKeyKind.NORMAL
        val id = soundIds[settings.soundProfile to resolvedKind] ?: return
        val vol = settings.soundVolume.coerceIn(0.05f, 1.0f)
        soundPool.play(id, vol, vol, 1, 0, 1.0f)
    }

    fun previewProfile(
        profile: SoundProfile,
        volume: Float,
        kind: SoundKeyKind = SoundKeyKind.NORMAL
    ) {
        val id = soundIds[profile to kind] ?: return
        val vol = volume.coerceIn(0.05f, 1.0f)
        soundPool.play(id, vol, vol, 1, 0, 1.0f)
    }

    fun release() {
        scope.cancel()
        soundPool.release()
    }

    private fun synthesizePcm(profile: SoundProfile, kind: SoundKeyKind): ShortArray {
        val durationMs = when (kind) {
            SoundKeyKind.SPACE -> 36
            SoundKeyKind.DELETE -> 26
            SoundKeyKind.NORMAL -> 28
        }
        val numSamples = (SAMPLE_RATE * durationMs) / 1000
        val samples = ShortArray(numSamples)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / numSamples

            val sampleValue = when (profile) {
                SoundProfile.SOFT_CLICK -> {
                    val baseFreq = when (kind) {
                        SoundKeyKind.SPACE -> 310.0
                        SoundKeyKind.DELETE -> 980.0
                        SoundKeyKind.NORMAL -> 760.0
                    }
                    val freq = baseFreq * (1.0 - 0.45 * progress)
                    val env = exp(-progress * 8.5)
                    sin(2.0 * PI * freq * t) * env * 0.65
                }

                SoundProfile.MECHANICAL -> {
                    val thockFreq = when (kind) {
                        SoundKeyKind.SPACE -> 210.0
                        SoundKeyKind.DELETE -> 520.0
                        SoundKeyKind.NORMAL -> 360.0
                    }
                    val clickFreq = when (kind) {
                        SoundKeyKind.SPACE -> 1350.0
                        SoundKeyKind.DELETE -> 2400.0
                        SoundKeyKind.NORMAL -> 2050.0
                    }
                    val clickEnv = exp(-progress * 18.0)
                    val thockEnv = exp(-progress * 6.5)
                    (sin(2.0 * PI * clickFreq * t) * clickEnv * 0.45 +
                        sin(2.0 * PI * thockFreq * t) * thockEnv * 0.55)
                }

                SoundProfile.CRYSTAL -> {
                    val freq = when (kind) {
                        SoundKeyKind.SPACE -> 1320.0
                        SoundKeyKind.DELETE -> 2850.0
                        SoundKeyKind.NORMAL -> 2200.0
                    }
                    val env = exp(-progress * 9.0)
                    (sin(2.0 * PI * freq * t) * 0.55 +
                        sin(2.0 * PI * (freq * 1.5) * t) * 0.25) * env
                }

                SoundProfile.WOODEN -> {
                    val freq = when (kind) {
                        SoundKeyKind.SPACE -> 390.0
                        SoundKeyKind.DELETE -> 860.0
                        SoundKeyKind.NORMAL -> 640.0
                    }
                    val env = exp(-progress * 11.0)
                    (sin(2.0 * PI * freq * t) * 0.65 +
                        sin(2.0 * PI * (freq * 2.02) * t) * 0.2) * env
                }

                SoundProfile.BUBBLE -> {
                    val startFreq = when (kind) {
                        SoundKeyKind.SPACE -> 340.0
                        SoundKeyKind.DELETE -> 920.0
                        SoundKeyKind.NORMAL -> 520.0
                    }
                    val endFreq = when (kind) {
                        SoundKeyKind.SPACE -> 720.0
                        SoundKeyKind.DELETE -> 440.0
                        SoundKeyKind.NORMAL -> 1120.0
                    }
                    val freq = startFreq + (endFreq - startFreq) * progress
                    val env = sin(PI * progress) * exp(-progress * 3.5)
                    sin(2.0 * PI * freq * t) * env * 0.72
                }
            }

            samples[i] = (sampleValue.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return samples
    }

    private fun writeWavFile(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // AudioFormat PCM
            putShort(1) // Channels: Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // ByteRate
            putShort(2) // BlockAlign
            putShort(16) // BitsPerSample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val out = ByteArrayOutputStream(44 + dataSize)
        out.write(header)
        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { pcmBytes.putShort(it) }
        out.write(pcmBytes.array())

        FileOutputStream(file).use { fos ->
            fos.write(out.toByteArray())
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}
