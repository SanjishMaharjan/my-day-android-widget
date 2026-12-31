package com.myday.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextInput
import com.myday.app.domain.SavedNote
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class NotesFlowTest : Pictures() {
    private suspend fun notes(): List<SavedNote> = day.notes.all.first()

    private fun words(text: String) =
        Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    private fun open(onPhone: Boolean, microphone: Boolean = true) {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(onPhone)
        if (microphone) shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        allowAccess(true)
        fill(true)
        showApp(10)
        waitForText("Call the bank")
    }

    /** Presses the button itself. A tap by position can land on the tab bar floating above it. */
    private fun press(button: SemanticsMatcher) =
        compose.onNode(button and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)

    private fun recognizer() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    @Test
    fun aSpokenNote() {
        open(onPhone = true)
        scrollTo("All notes")
        picture("app-today-notes")
        press(hasContentDescription("Speak a new note"))
        waitForText("Listening…")
        compose.runOnIdle { recognizer().triggerOnPartialResults(words("remember the")) }
        waitForText("remember the")
        picture("app-note-listening")
        compose.runOnIdle { recognizer().triggerOnResults(words("Remember the tickets")) }
        // It goes on after a pause, and silence then ends it without a complaint.
        waitForText("Listening…")
        compose.runOnIdle { recognizer().triggerOnResults(words("and the passport")) }
        waitForText("Remember the tickets and the passport")
        compose.runOnIdle { recognizer().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH) }
        waitForText("Speak")
        picture("app-note")

        press(hasContentDescription("Back"))
        waitFor { notes().any { it.text == "Remember the tickets and the passport" } }

        scrollTo("All notes")
        press(hasText("All notes"))
        waitForText("Search notes")
        picture("app-notes")
        compose.onNodeWithContentDescription("Search notes").performTextInput("PASSPORT")
        compose.waitForIdle()
        compose.onNodeWithText("Ask Maya about the train on Friday").assertDoesNotExist()
        press(hasText("Remember the tickets and the passport"))
        waitForText("Delete note")
        press(hasText("Delete note"))
        waitFor { notes().none { it.text.startsWith("Remember") } }
        waitForText("Undo")
        press(hasText("Undo"))
        waitFor { notes().any { it.text.startsWith("Remember") } }
    }

    @Test
    fun leavingTheAppKeepsWhatWasSaid() {
        open(onPhone = true)
        scrollTo("All notes")
        press(hasContentDescription("Speak a new note"))
        waitForText("Listening…")
        compose.runOnIdle { recognizer().triggerOnPartialResults(words("half a sentence")) }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        waitFor { notes().any { it.text == "half a sentence" } }
    }

    @Test
    fun aSpokenTask() {
        open(onPhone = true)
        press(hasContentDescription("Speak"))
        waitForText("Listening…")
        compose.runOnIdle { recognizer().triggerOnResults(words("Water the plants")) }
        waitForText("Important")
        picture("app-task-spoken")
        press(hasContentDescription("Add"))
        waitFor { day.store.planNow(0).tasks.any { it.title == "Water the plants" } }
    }

    @Test
    fun withoutPhoneSpeechTheUserDecidesAndIsAskedOnce() {
        open(onPhone = false, microphone = false)
        press(hasContentDescription("Speak"))
        waitForText("Send your voice online?")
        picture("app-speech-online")
        assertNull(shadowOf(compose.activity).nextStartedActivityForResult)
        press(hasText("Not now"))
        compose.waitForIdle()
        assertNull(shadowOf(compose.activity).nextStartedActivityForResult)

        press(hasContentDescription("Speak"))
        waitForText("Allow")
        press(hasText("Allow"))
        waitFor { day.store.settings().onlineSpeech }
        var started: Intent? = null
        waitFor { shadowOf(compose.activity).nextStartedActivityForResult?.intent?.also { started = it } != null }
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, started!!.action)
        compose.runOnIdle {
            shadowOf(compose.activity).receiveResult(
                started, Activity.RESULT_OK,
                Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("Call home")),
            )
        }
        waitForText("Important")

        press(hasContentDescription("Speak"))
        waitFor { shadowOf(compose.activity).nextStartedActivityForResult != null }
        compose.onNodeWithText("Send your voice online?").assertDoesNotExist()
    }

    @Test
    fun aMissingLanguageCanBeDownloaded() {
        open(onPhone = true)
        press(hasContentDescription("Speak"))
        waitForText("Listening…")
        compose.runOnIdle { recognizer().triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) }
        waitForText("Get language")
        compose.onNodeWithText("Allow").assertIsDisplayed()
        compose.onNodeWithText("Listening…").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [30])
    fun android11AsksBeforeUsingTheService() {
        allowAccess(true)
        fill(true)
        showApp(10)
        waitForText("Call the bank")
        press(hasContentDescription("Speak"))
        waitForText("Send your voice online?")
        assertTrue(shadowOf(compose.activity).nextStartedActivityForResult == null)
    }
}
