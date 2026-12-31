package com.myday.app

import android.Manifest
import android.content.ComponentName
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSpeechRecognizer

/** The window that the widgets' microphone opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class SpeakTaskTest {
    private val app = ApplicationProvider.getApplicationContext<MyDayApplication>()

    // Before the activity starts, because it listens at once.
    @get:Rule(order = 0)
    val phone = object : ExternalResource() {
        override fun before() {
            ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
            shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<SpeakTaskActivity>()

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun tasks() = runBlocking { app.myDay.store.planNow(0).tasks }

    private fun press(text: String) =
        compose.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)

    @Before
    fun listens() = waitForText("Listening…")

    @Test
    fun aSpokenTaskIsAddedAndTheWindowCloses() {
        compose.runOnIdle {
            shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(
                Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("Water the plants"))
                },
            )
        }
        waitForText("Water the plants")
        press("Important")
        compose.waitForIdle()
        java.io.File("build/screenshots/app-speak-task.png").apply { parentFile!!.mkdirs() }.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        press("Add a task")
        compose.waitUntil(10_000) { tasks().isNotEmpty() }
        assertEquals("Water the plants" to true, tasks().single().let { it.title to it.important })
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun aTaskCanBeTypedAndTheWindowClosedWithoutAdding() {
        compose.onNodeWithContentDescription("Speak or type").performTextInput("Typed")
        waitForText("Add a task")
        compose.onNodeWithText("Add a task").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.activity.isFinishing }
        assertTrue(tasks().isEmpty())
    }

    @Test
    fun theWindowIsPrivateAndNotListedAmongRecentApps() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, SpeakTaskActivity::class.java), 0)
        assertFalse(info.exported)
        assertTrue(info.flags and android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    }
}
