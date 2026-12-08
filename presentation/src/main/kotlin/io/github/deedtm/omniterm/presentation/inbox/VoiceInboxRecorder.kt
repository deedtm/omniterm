package io.github.deedtm.omniterm.presentation.inbox

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

internal object WavHeaderUtil {
    fun buildHeader(
        pcmDataSizeBytes: Int,
        sampleRateHz: Int = 16_000,
        channels: Int = 1,
        bitsPerSample: Int = 16,
    ): ByteArray {
        val byteRate = sampleRateHz * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val chunkSize = 36 + pcmDataSizeBytes
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRateHz)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataSizeBytes)
        }.array()
    }
}

/**
 * Lightweight 16kHz mono 16-bit PCM WAV voice recorder for in-app Voice Inbox
 * (used when system Speech-to-Text isn't available or direct voice recording is desired).
 */
class VoiceInboxRecorder(
    private val context: Context,
) {
    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var pcmBuffer: ByteArrayOutputStream? = null

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun start(): Result<Unit> {
        if (recording.get()) return Result.success(Unit)
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.failure(SecurityException("Нет разрешения на микрофон"))
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            return Result.failure(IllegalStateException("Микрофон недоступен на этом устройстве"))
        }

        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf.coerceAtLeast(4096) * 2,
            )
        } catch (ex: SecurityException) {
            return Result.failure(ex)
        } catch (ex: Exception) {
            return Result.failure(ex)
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            return Result.failure(IllegalStateException("Не удалось инициализировать микрофон"))
        }

        val out = ByteArrayOutputStream(64 * 1024)
        pcmBuffer = out
        recording.set(true)

        val thread = Thread {
            val chunk = ByteArray(4096)
            try {
                audioRecord.startRecording()
                while (recording.get() && out.size() < MAX_PCM_BYTES) {
                    val read = audioRecord.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        synchronized(out) { out.write(chunk, 0, read) }
                    }
                }
            } catch (_: Throwable) {
                // Stop safely on audio device error
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
            }
        }.apply {
            name = "OmniTermVoiceRecorder"
            isDaemon = true
            start()
        }
        workerThread = thread
        return Result.success(Unit)
    }

    fun stopAndSaveWav(): File? {
        if (!recording.getAndSet(false)) return null
        runCatching { workerThread?.join(800) }
        workerThread = null
        val out = pcmBuffer
        pcmBuffer = null
        val pcmBytes = out?.let { synchronized(it) { it.toByteArray() } } ?: return null
        if (pcmBytes.size < 3_200) return null

        val file = File(context.cacheDir, "voice_inbox_${System.currentTimeMillis()}.wav")
        return runCatching {
            FileOutputStream(file).use { fos ->
                fos.write(WavHeaderUtil.buildHeader(pcmBytes.size, SAMPLE_RATE_HZ, 1, 16))
                fos.write(pcmBytes)
            }
            file
        }.getOrNull()
    }

    fun cancel() {
        recording.set(false)
        runCatching { workerThread?.join(500) }
        workerThread = null
        pcmBuffer = null
    }

    companion object {
        private const val SAMPLE_RATE_HZ = 16_000
        private const val MAX_PCM_BYTES = SAMPLE_RATE_HZ * 2 * 90
    }
}
