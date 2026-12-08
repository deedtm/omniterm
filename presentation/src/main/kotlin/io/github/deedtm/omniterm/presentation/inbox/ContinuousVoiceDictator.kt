package io.github.deedtm.omniterm.presentation.inbox

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Quiet, continuous in-app Russian speech dictator backed by Android's SpeechRecognizer.
 *
 * Improvements over naive restart loops:
 * - On Android 13+ (API 33+), uses official EXTRA_SEGMENTED_SESSION so ONE single listening
 *   session stays open across pauses (zero stop/restart chimes!).
 * - Reuses a single SpeechRecognizer instance instead of destroying/recreating on every pause.
 * - Uses smart silence/no-match backoff and stops gracefully after repeated silent timeouts
 *   instead of looping start/stop chimes on background noise.
 */
class ContinuousVoiceDictator(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onCommittedSegment: (String) -> Unit,
    private val onStopped: (errorHint: String?) -> Unit,
    private val onAudioLevel: (Float) -> Unit = {},
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var lastPartial = ""
    private var heardSpeechInSession = false
    private var consecutiveSilentErrors = 0

    fun isAvailable(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun start(): Boolean {
        if (!isAvailable()) return false
        active = true
        lastPartial = ""
        heardSpeechInSession = false
        consecutiveSilentErrors = 0
        mainHandler.post {
            ensureRecognizerCreated()
            startListeningInternal()
        }
        return true
    }

    fun stop() {
        active = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            val leftover = lastPartial.trim()
            lastPartial = ""
            if (leftover.isNotEmpty()) {
                onCommittedSegment(leftover)
            }
            onPartialText("")
            onAudioLevel(0f)
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun ensureRecognizerCreated(): SpeechRecognizer? {
        recognizer?.let { return it }
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (sr == null) {
            active = false
            onStopped("Не удалось запустить распознавание речи")
            return null
        }
        sr.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() {
                    heardSpeechInSession = true
                    consecutiveSilentErrors = 0
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (!active) return
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    onAudioLevel(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    onAudioLevel(0f)
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    if (!active) return
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        if (partial.count { it.isLetterOrDigit() } >= 2) {
                            heardSpeechInSession = true
                            consecutiveSilentErrors = 0
                        }
                        lastPartial = partial
                        onPartialText(partial)
                    }
                }

                override fun onSegmentResults(segmentResults: Bundle) {
                    if (!active) return
                    val segment = segmentResults
                        .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .ifBlank { lastPartial.trim() }
                    lastPartial = ""
                    onPartialText("")
                    if (segment.isNotBlank()) {
                        heardSpeechInSession = true
                        consecutiveSilentErrors = 0
                        onCommittedSegment(segment)
                    }
                }

                override fun onEndOfSegmentedSession() {
                    val leftover = lastPartial.trim()
                    lastPartial = ""
                    onPartialText("")
                    onAudioLevel(0f)
                    if (leftover.isNotBlank()) {
                        onCommittedSegment(leftover)
                    }
                    if (!active) return
                    if (heardSpeechInSession) {
                        heardSpeechInSession = false
                        scheduleRestart(delayMs = 550L)
                    } else {
                        active = false
                        destroyRecognizerOnMain()
                        onStopped("Диктовка остановлена из-за тишины")
                    }
                }

                override fun onResults(results: Bundle?) {
                    val finalText = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .ifBlank { lastPartial.trim() }
                    lastPartial = ""
                    onPartialText("")
                    onAudioLevel(0f)
                    if (finalText.isNotBlank()) {
                        consecutiveSilentErrors = 0
                        onCommittedSegment(finalText)
                    }
                    if (active) {
                        scheduleRestart(delayMs = if (finalText.isNotBlank()) 550L else 1_100L)
                    }
                }

                override fun onError(error: Int) {
                    val leftover = lastPartial.trim()
                    lastPartial = ""
                    onPartialText("")
                    onAudioLevel(0f)
                    if (leftover.isNotBlank()) {
                        onCommittedSegment(leftover)
                        consecutiveSilentErrors = 0
                    }
                    if (!active) return
                    when (error) {
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        SpeechRecognizer.ERROR_NO_MATCH,
                        -> {
                            if (heardSpeechInSession) {
                                heardSpeechInSession = false
                                consecutiveSilentErrors = 0
                                scheduleRestart(delayMs = 800L)
                            } else {
                                consecutiveSilentErrors++
                                if (consecutiveSilentErrors >= MAX_SILENT_RETRIES) {
                                    active = false
                                    destroyRecognizerOnMain()
                                    onStopped("Тишина — нажмите «Голос», когда будете готовы говорить")
                                } else {
                                    scheduleRestart(delayMs = 1_400L)
                                }
                            }
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            scheduleRestart(delayMs = 900L)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            active = false
                            destroyRecognizerOnMain()
                            onStopped("Нужно разрешение на микрофон")
                        }
                        else -> {
                            consecutiveSilentErrors++
                            if (consecutiveSilentErrors >= MAX_SILENT_RETRIES) {
                                active = false
                                destroyRecognizerOnMain()
                                onStopped("Распознавание речи приостановлено")
                            } else {
                                scheduleRestart(delayMs = 1_200L)
                            }
                        }
                    }
                }
            },
        )
        recognizer = sr
        return sr
    }

    private fun startListeningInternal() {
        if (!active) return
        val sr = ensureRecognizerCreated() ?: return
        heardSpeechInSession = false

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 12_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 30_000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(
                    RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                    RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                )
            }
        }
        runCatching { sr.startListening(intent) }.onFailure {
            active = false
            destroyRecognizerOnMain()
            onStopped("Не удалось начать диктовку")
        }
    }

    private fun destroyRecognizerOnMain() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startListeningInternal() }, delayMs)
    }

    companion object {
        private const val MAX_SILENT_RETRIES = 2
    }
}
