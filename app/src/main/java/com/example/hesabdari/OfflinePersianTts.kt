package com.example.hesabdari

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Persian speech synthesis. Audio is generated locally; no network permission is used. */
class OfflinePersianTts(
    context: Context,
    private val onFailure: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestId = AtomicInteger(0)
    private val lock = Any()

    @Volatile private var audioTrack: AudioTrack? = null
    private var engine: OfflineTts? = null
    @Volatile private var closed = false

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        val safeText = text.trim().take(500)
        if (safeText.isBlank() || closed) return
        val request = requestId.incrementAndGet()
        worker.execute {
            if (request != requestId.get() || closed) return@execute
            var output: AudioTrack? = null
            try {
                val tts = getEngine()
                val phonemeResult = piperPhonemizeText(safeText, tts.lang())
                    ?: throw IllegalStateException("تبدیل متن فارسی به آوا انجام نشد")
                val phonemes = try {
                    Array(phonemeResult.numSentences) { index ->
                        phonemeResult.getPhonemes(index)
                    }
                } finally {
                    phonemeResult.close()
                }

                val sampleRate = tts.sampleRate()
                val minBuffer = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT
                )
                if (minBuffer <= 0) throw IllegalStateException("تنظیم خروجی صدا ممکن نشد")

                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setSampleRate(sampleRate)
                    .build()
                val track = AudioTrack(
                    attributes,
                    format,
                    maxOf(minBuffer, 8192),
                    AudioTrack.MODE_STREAM,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                output = track
                audioTrack = track
                track.play()

                val generation = GenerationConfig(
                    sid = 0,
                    speed = 1.0f,
                    phonemeCodepoints = phonemes
                )
                tts.generateWithConfigAndCallback(
                    text = "",
                    config = generation
                ) { samples ->
                    if (request != requestId.get() || closed) {
                        0
                    } else {
                        val written = track.write(
                            samples, 0, samples.size, AudioTrack.WRITE_BLOCKING
                        )
                        if (written < 0) 0 else 1
                    }
                }
            } catch (exception: Exception) {
                if (request == requestId.get() && !closed) {
                    mainHandler.post {
                        if (request == requestId.get() && !closed) {
                            onFailure("پخش پاسخ صوتی ممکن نشد: ${exception.message ?: "خطای نامشخص"}")
                        }
                    }
                }
            } finally {
                try {
                    if (output?.state == AudioTrack.STATE_INITIALIZED) output.stop()
                } catch (_: Exception) { }
                output?.release()
                if (audioTrack === output) audioTrack = null
                if (request == requestId.get() && !closed) {
                    mainHandler.post {
                        if (request == requestId.get() && !closed) onComplete?.invoke()
                    }
                }
            }
        }
    }

    fun stop() {
        requestId.incrementAndGet()
        val current = audioTrack
        try {
            current?.pause()
            current?.flush()
        } catch (_: Exception) { }
    }

    private fun getEngine(): OfflineTts = synchronized(lock) {
        engine ?: run {
            piperPhonemizeInitialize(appContext)
            val model = OfflineTtsVitsModelConfig(
                model = "tts-fa/fa_IR-mana-medium.onnx",
                tokens = "tts-fa/tokens.txt",
                noiseScale = 0.667f,
                noiseScaleW = 0.8f,
                lengthScale = 1.0f
            )
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = model,
                    numThreads = 2,
                    provider = "cpu"
                )
            )
            OfflineTts(assetManager = appContext.assets, config = config).also {
                engine = it
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        stop()
        worker.execute {
            synchronized(lock) {
                engine?.release()
                engine = null
            }
        }
        worker.shutdown()
    }
}
