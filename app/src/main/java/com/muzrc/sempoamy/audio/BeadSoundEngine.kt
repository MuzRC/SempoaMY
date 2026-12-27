package com.muzrc.sempoamy.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class BeadSoundEngine(context: Context) {

    @Volatile
    var isEnabled: Boolean = true

    private val appContext = context.applicationContext
    private val initExecutor = Executors.newSingleThreadExecutor()
    private var soundPool: SoundPool? = null

    @Volatile
    private var clickId: Int = 0

    @Volatile
    private var resetId: Int = 0

    @Volatile
    private var correctId: Int = 0

    @Volatile
    private var wrongId: Int = 0

    @Volatile
    private var released: Boolean = false

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        initExecutor.execute {
            prepareSounds()
        }
    }

    private fun prepareSounds() {
        if (released) return
        val pool = soundPool ?: return
        try {
            val sfxDir = File(appContext.cacheDir, "sempoa_sfx")
            if (!sfxDir.exists()) sfxDir.mkdirs()

            val clickFile = File(sfxDir, "bead_click_v1.wav")
            if (!clickFile.exists() || clickFile.length() < 100L) {
                writeWav(clickFile, synthBeadClick())
            }

            val resetFile = File(sfxDir, "bead_reset_v1.wav")
            if (!resetFile.exists() || resetFile.length() < 100L) {
                writeWav(resetFile, synthResetSweep())
            }

            val correctFile = File(sfxDir, "quiz_correct_v1.wav")
            if (!correctFile.exists() || correctFile.length() < 100L) {
                writeWav(correctFile, synthCorrectChime())
            }

            val wrongFile = File(sfxDir, "quiz_wrong_v1.wav")
            if (!wrongFile.exists() || wrongFile.length() < 100L) {
                writeWav(wrongFile, synthWrongTone())
            }

            if (released) return
            clickId = pool.load(clickFile.absolutePath, 1)
            resetId = pool.load(resetFile.absolutePath, 1)
            correctId = pool.load(correctFile.absolutePath, 1)
            wrongId = pool.load(wrongFile.absolutePath, 1)
        } catch (_: Exception) {
            // Silently ignore audio synthesis/load errors on restricted devices
        }
    }

    fun playBeadClick() {
        if (!isEnabled || released || clickId == 0) return
        try {
            soundPool?.play(clickId, 0.72f, 0.72f, 1, 0, 1.0f)
        } catch (_: Exception) {
        }
    }

    fun playReset() {
        if (!isEnabled || released || resetId == 0) return
        try {
            soundPool?.play(resetId, 0.65f, 0.65f, 1, 0, 1.0f)
        } catch (_: Exception) {
        }
    }

    fun playCorrect() {
        if (!isEnabled || released || correctId == 0) return
        try {
            soundPool?.play(correctId, 0.85f, 0.85f, 2, 0, 1.0f)
        } catch (_: Exception) {
        }
    }

    fun playWrong() {
        if (!isEnabled || released || wrongId == 0) return
        try {
            soundPool?.play(wrongId, 0.55f, 0.55f, 1, 0, 1.0f)
        } catch (_: Exception) {
        }
    }

    fun release() {
        released = true
        initExecutor.shutdownNow()
        try {
            soundPool?.release()
        } catch (_: Exception) {
        }
        soundPool = null
    }

    // Crisp wooden/acrylic abacus clack (~45 ms)
    private fun synthBeadClick(): ShortArray {
        val count = (SAMPLE_RATE * 0.045).toInt()
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 85.0)
            val tone1 = sin(2.0 * PI * 920.0 * t)
            val tone2 = sin(2.0 * PI * 2180.0 * t) * 0.45
            val value = (tone1 * 0.65 + tone2 * 0.35) * env
            samples[i] = (value * 26000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return samples
    }

    // Quick double-clack sweep for reset (~110 ms)
    private fun synthResetSweep(): ShortArray {
        val count = (SAMPLE_RATE * 0.11).toInt()
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 1400.0 - (t * 5500.0).coerceAtMost(700.0)
            val env = exp(-t * 28.0)
            val value = (sin(2.0 * PI * freq * t) * 0.7 + sin(2.0 * PI * freq * 1.5 * t) * 0.3) * env
            samples[i] = (value * 22000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return samples
    }

    // Cheerful ascending two-note chime (C5 -> G5, ~280 ms)
    private fun synthCorrectChime(): ShortArray {
        val count = (SAMPLE_RATE * 0.28).toInt()
        val split = (SAMPLE_RATE * 0.11).toInt()
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val value = if (i < split) {
                val env = exp(-t * 14.0)
                (sin(2.0 * PI * 523.25 * t) * 0.75 + sin(2.0 * PI * 1046.5 * t) * 0.25) * env
            } else {
                val t2 = (i - split).toDouble() / SAMPLE_RATE
                val env = exp(-t2 * 10.0)
                (sin(2.0 * PI * 783.99 * t2) * 0.75 + sin(2.0 * PI * 1567.98 * t2) * 0.25) * env
            }
            samples[i] = (value * 24000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return samples
    }

    // Gentle low soft boop (~150 ms)
    private fun synthWrongTone(): ShortArray {
        val count = (SAMPLE_RATE * 0.15).toInt()
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 18.0)
            val freq = 260.0 - t * 280.0
            val value = sin(2.0 * PI * freq * t) * env
            samples[i] = (value * 20000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return samples
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val byteRate = SAMPLE_RATE * 2
        val out = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) {
            for (ch in s) out.write(ch.code)
        }

        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }

        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16)
        writeShortLE(1) // PCM
        writeShortLE(1) // Mono
        writeIntLE(SAMPLE_RATE)
        writeIntLE(byteRate)
        writeShortLE(2) // Block align
        writeShortLE(16) // Bits per sample
        writeAscii("data")
        writeIntLE(dataSize)

        for (sample in pcm) {
            writeShortLE(sample.toInt())
        }

        FileOutputStream(file).use { fos ->
            fos.write(out.toByteArray())
            fos.flush()
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}
