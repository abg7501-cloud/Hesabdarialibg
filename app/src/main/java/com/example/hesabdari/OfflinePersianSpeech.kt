package com.example.hesabdari

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Explicitly started, on-device Persian speech recognition. */
class OfflinePersianSpeech(
    private val activity: Activity,
    private val onText: (String) -> Unit,
    private val onFailure: (String) -> Unit,
    private val onListeningTimeout: () -> Unit = {}
) : RecognitionListener {

    companion object {
        const val PERMISSION_REQUEST = 7412
        private const val MODEL_ASSET = "model-fa"
    }

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var loading = false
    private var listening = false
    // Tracks explicit user intent, including while the model is loading asynchronously.
    private var wantsListening = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun start() {
        wantsListening = true
        if (listening || loading) return
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION_REQUEST)
            return
        }
        ensureModelAndListen()
    }

    fun onPermissionResult(requestCode: Int, grantResults: IntArray) {
        if (requestCode != PERMISSION_REQUEST) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED && wantsListening) {
            ensureModelAndListen()
        } else {
            wantsListening = false
            onFailure("برای استفاده از میکروفون، اجازهٔ ضبط صدا لازم است.")
        }
    }

    private fun ensureModelAndListen() {
        if (model != null) {
            beginListening()
            return
        }
        if (loading) return
        loading = true
        StorageService.unpack(
            activity,
            MODEL_ASSET,
            "vosk-model-fa",
            { loaded ->
                loading = false
                model = loaded
                // The Activity may have paused while the model was unpacking.
                // Never open the microphone unless an explicit start is still pending.
                if (wantsListening) beginListening()
            },
            { exception ->
                loading = false
                if (wantsListening) {
                    wantsListening = false
                    onFailure("مدل فارسی آفلاین آماده نشد: ${exception.message ?: "خطای نامشخص"}")
                }
            }
        )
    }

    private fun beginListening() {
        if (!wantsListening || activity.isFinishing || activity.isDestroyed) return
        val loaded = model ?: return
        try {
            val recognizer = Recognizer(loaded, 16000.0f)
            speechService = SpeechService(recognizer, 16000.0f).also {
                listening = true
                it.startListening(this)
            }
        } catch (exception: Exception) {
            listening = false
            wantsListening = false
            onFailure("شروع تشخیص گفتار ممکن نشد: ${exception.message ?: "خطای نامشخص"}")
        }
    }

    override fun onResult(hypothesis: String?) { deliver(hypothesis) }
    override fun onFinalResult(hypothesis: String?) { deliver(hypothesis) }

    private fun deliver(json: String?) {
        val recognized = try {
            JSONObject(json ?: "{}").optString("text").trim()
        } catch (_: Exception) { "" }
        if (recognized.isBlank()) return
        mainHandler.post {
            stopListening()
            onText(recognized)
        }
    }

    override fun onPartialResult(hypothesis: String?) = Unit

    override fun onError(exception: Exception?) {
        mainHandler.post {
            stopListening()
            onFailure(exception?.message ?: "خطا در تشخیص گفتار")
        }
    }

    override fun onTimeout() {
        mainHandler.post {
            stopListening()
            onListeningTimeout()
        }
    }

    fun stopListening() {
        // Also cancels a pending asynchronous model load from starting the microphone later.
        wantsListening = false
        listening = false
        speechService?.let {
            try { it.stop() } catch (_: Exception) { }
            try { it.shutdown() } catch (_: Exception) { }
        }
        speechService = null
    }

    fun close() {
        stopListening()
        model?.close()
        model = null
    }
}
