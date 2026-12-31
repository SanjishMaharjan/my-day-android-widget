package com.myday.app.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.myday.app.R
import com.myday.app.design.Day
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.myDay
import com.myday.app.openAppInfo
import com.myday.app.platform.Dictation
import com.myday.app.platform.SpeechProblem
import com.myday.app.platform.canDictateOnPhone
import com.myday.app.platform.speechIntent
import kotlinx.coroutines.launch

/** Speaking into a field. [partial] is the sentence under way, not yet part of the text. */
class Voice(
    private val dictation: Dictation?,
    private val begin: () -> Unit,
) {
    val listening: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dictation?.listening == true
    val partial: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dictation?.partial.orEmpty() else ""

    fun toggle() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && listening) dictation?.stop() else begin()
    }

    fun finish() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dictation?.finish()
    }
}

private enum class VoiceAsk { NO_PHONE_SPEECH, LANGUAGE, MICROPHONE, NO_SERVICE }

/**
 * Speech goes to the recognizer on the phone. Where there is none, or it lacks the language, the phone's
 * usual speech service can do it, but that one may send the sound online. So the user decides first.
 */
@Composable
fun rememberVoice(continuous: Boolean = false, onText: (String) -> Unit): Voice {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deliver by rememberUpdatedState(onText)
    var ask by remember { mutableStateOf<VoiceAsk?>(null) }

    val service = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !words.isNullOrBlank()) deliver(words)
    }
    fun useService() {
        try {
            service.launch(speechIntent())
        } catch (_: ActivityNotFoundException) {
            ask = VoiceAsk.NO_SERVICE
        }
    }
    fun offerService(reason: VoiceAsk) {
        scope.launch { if (context.myDay.store.settings().onlineSpeech) useService() else ask = reason }
    }

    val dictation = remember(context) {
        if (!canDictateOnPhone(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else {
            Dictation(context, continuous, { deliver(it) }) { problem ->
                when (problem) {
                    SpeechProblem.LANGUAGE -> offerService(VoiceAsk.LANGUAGE)
                    SpeechProblem.MICROPHONE -> ask = VoiceAsk.MICROPHONE
                    SpeechProblem.NOTHING_HEARD -> toast(context, R.string.heard_nothing)
                    SpeechProblem.OTHER -> toast(context, R.string.speech_failed)
                }
            }
        }
    }
    val microphone = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
        if (!allowed) ask = VoiceAsk.MICROPHONE
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dictation?.start()
    }
    val voice = remember(dictation) {
        Voice(dictation) {
            when {
                dictation == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> offerService(VoiceAsk.NO_PHONE_SPEECH)
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                    dictation.start()
                else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    // The microphone is never left on behind another app or page.
    LifecycleResumeEffect(voice) { onPauseOrDispose { voice.finish() } }

    val close = { ask = null }
    when (val reason = ask) {
        VoiceAsk.NO_PHONE_SPEECH, VoiceAsk.LANGUAGE -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.speech_online_title)) },
            text = {
                Text(
                    stringResource(if (reason == VoiceAsk.LANGUAGE) R.string.speech_no_language else R.string.speech_not_on_phone) +
                        " " + stringResource(R.string.speech_online_body),
                )
            },
            confirmButton = {
                TextButton({
                    close()
                    scope.launch {
                        context.myDay.store.changeSettings { it.copy(onlineSpeech = true) }
                        useService()
                    }
                }) { Text(stringResource(R.string.speech_allow)) }
            },
            dismissButton = {
                Row {
                    if (reason == VoiceAsk.LANGUAGE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        TextButton({
                            close()
                            dictation?.downloadLanguage()
                            toast(context, R.string.speech_downloading)
                        }) { Text(stringResource(R.string.speech_download)) }
                    }
                    TextButton(close) { Text(stringResource(R.string.not_now)) }
                }
            },
            shape = Shape.pane,
        )
        VoiceAsk.MICROPHONE -> ConfirmDialog(
            stringResource(R.string.microphone_title), stringResource(R.string.microphone_body),
            stringResource(R.string.app_info_button), { openAppInfo(context) }, close,
        )
        VoiceAsk.NO_SERVICE -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.speech_none_title)) },
            text = { Text(stringResource(R.string.speech_none_body)) },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } },
            shape = Shape.pane,
        )
        null -> Unit
    }
    return voice
}

private fun toast(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@Composable
fun VoiceButton(voice: Voice) = GlassIconButton(
    if (voice.listening) R.drawable.ic_stop else R.drawable.ic_mic,
    stringResource(if (voice.listening) R.string.stop_listening else R.string.speak),
    voice::toggle,
    tint = if (voice.listening) Day.colors.alert else Day.colors.accent,
)

/** What is being heard, while it is being heard. */
@Composable
fun Hearing(voice: Voice, modifier: Modifier = Modifier) {
    if (!voice.listening) return
    Reading(
        voice.partial.ifBlank { stringResource(R.string.listening) },
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        Day.colors.accent,
    )
}
