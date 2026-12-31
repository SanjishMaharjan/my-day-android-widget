package com.myday.app.platform

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

enum class SpeechProblem { NOTHING_HEARD, LANGUAGE, MICROPHONE, OTHER }

fun canDictateOnPhone(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

fun speechIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())

/**
 * Turns speech into text with the recognizer that runs on the phone itself, so no sound leaves it.
 * With [continuous] it goes on after each pause until it is stopped or hears nothing more.
 * Everything here runs on the main thread.
 */
@RequiresApi(Build.VERSION_CODES.S)
class Dictation(
    private val context: Context,
    private val continuous: Boolean,
    private val onText: (String) -> Unit,
    private val onProblem: (SpeechProblem) -> Unit,
) : RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private var stopping = false
    private var heard = false

    var listening by mutableStateOf(false)
        private set

    /** What was understood of the sentence being spoken. It can still change. */
    var partial by mutableStateOf("")
        private set

    private val request = speechIntent().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

    fun start() {
        if (listening) return
        stopping = false
        heard = false
        listening = true
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also {
            it.setRecognitionListener(this)
            it.startListening(request)
        }
    }

    /** Ends after the sentence under way, which still arrives. */
    fun stop() {
        stopping = true
        recognizer?.stopListening()
    }

    /** Ends at once and keeps what was understood so far. */
    fun finish() {
        if (!listening) return
        keepPartial()
        close()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun downloadLanguage() {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context).run {
            triggerModelDownload(request)
            destroy()
        }
    }

    private fun keepPartial() {
        if (partial.isNotBlank()) onText(partial)
        partial = ""
    }

    private fun close() {
        listening = false
        partial = ""
        recognizer?.destroy()
        recognizer = null
    }

    private fun Bundle?.best() =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    override fun onPartialResults(results: Bundle?) {
        if (!listening) return
        // An empty update says nothing new. The words before it still count.
        results.best().ifBlank { null }?.let { partial = it }
    }

    override fun onResults(results: Bundle?) {
        if (!listening) return
        val text = results.best().ifBlank { partial }
        partial = ""
        if (text.isNotBlank()) {
            heard = true
            onText(text)
        }
        if (continuous && !stopping && text.isNotBlank()) recognizer?.startListening(request) else close()
    }

    override fun onError(error: Int) {
        if (!listening) return
        val had = heard || partial.isNotBlank() || stopping
        keepPartial()
        close()
        when (error) {
            // Silence after speaking is simply the end.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                if (!had) onProblem(SpeechProblem.NOTHING_HEARD)
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                onProblem(SpeechProblem.LANGUAGE)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onProblem(SpeechProblem.MICROPHONE)
            else -> onProblem(SpeechProblem.OTHER)
        }
    }

    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
