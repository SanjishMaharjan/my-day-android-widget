package com.myday.app

import android.app.NotificationManager
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.glance.appwidget.compose
import com.myday.app.domain.Repeat
import com.myday.app.domain.Settings
import com.myday.app.domain.TimerStatus
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class AppFlowsTest : Pictures() {
    @Test
    fun guideIsOnTopWithoutAccess() {
        allowAccess(false)
        fill(false)
        showApp(7)
        waitForText("Turn on Usage Access")
        picture("app-guide")
    }

    @Test
    fun tasksInTheApp() {
        allowAccess(true)
        fill(true)
        showApp(12)
        waitForText("Call the bank")
        picture("app-today-noon")

        compose.onNodeWithContentDescription("New task").performTextInput("Typed in the app")
        compose.onNodeWithText("Important").performClick()
        compose.onNodeWithContentDescription("New task").performImeAction()
        waitForText("Typed in the app")

        compose.onNodeWithContentDescription("Options for Typed in the app").performClick()
        compose.onNodeWithText("Delete").performClick()
        waitForText("Undo")
        compose.onNodeWithText("Typed in the app").assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        waitForText("Typed in the app")

        tab("Settings")
        waitForText("Daily limits")
        compose.onNodeWithContentDescription("Raise Mobile data limit").performClick()
        waitForText("1.5 GB")
        compose.onNodeWithText("Limit warnings").performClick()
        waitFor { day.store.settings().limitWarnings }
        compose.waitForIdle()
        picture("app-settings")

        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        tab("Today")
        tab("Settings")
        waitForText("Open notification settings")
        picture("app-settings-blocked")
    }

    @Test
    @Config(qualifiers = "+night")
    fun todayAtNight() {
        allowAccess(true)
        fill(true)
        showApp(20)
        waitForText("Call the bank")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        picture("app-today-night-scrolled")
        tab("Usage")
        waitForText("Last 7 days")
    }

    @Test
    fun reportsByMonth() {
        allowAccess(true)
        fill(true)
        showApp(10)
        waitForText("Call the bank")
        tab("Reports")
        waitForText("Week summary")
        compose.onNodeWithText("Month").performClick()
        scrollTo("Month summary")
        scrollTo("Month")
        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitForIdle()
        scrollTo("Tap a day to see its value.")
        picture("app-reports-month")
        scrollTo("How the score works")
        picture("app-reports-score")
    }

    @Test
    fun habitsFromCreationToArchive() {
        allowAccess(true)
        fill(true)
        showApp(10)
        waitForText("Call the bank")
        scrollTo("All habits")
        compose.onNodeWithText("All habits").performClick()
        waitForText("New habit")
        picture("app-habits")
        compose.onNodeWithText("New habit").performClick()
        waitForText("Every day")
        compose.onNodeWithContentDescription("Name of the habit").performTextInput("Meditate")
        compose.onNodeWithText("Minutes").performClick()
        compose.onNodeWithText("Set days").performClick()
        compose.waitForIdle()
        picture("app-habit-edit")
        scrollTo("Save habit")
        compose.onNodeWithText("Save habit").performClick()
        waitFor { day.store.planNow(0).habits.any { it.title == "Meditate" && it.repeat == Repeat.WEEKDAYS } }

        scrollTo("Drink water")
        compose.onNodeWithText("Drink water").performClick()
        waitForText("Current streak")
        picture("app-habit")
        scrollTo("Archive")
        compose.onNodeWithText("Archive").performClick()
        waitFor { day.store.planNow(0).habits.first { it.id == "water" }.archivedOn != null }
    }

    @Test
    fun focusInTheApp() {
        allowAccess(true)
        fill(true)
        showApp(10)
        waitForText("Call the bank")
        tab("Focus")
        waitForText("Next session")
        compose.onNodeWithText("50 min").performClick()
        waitForText("50:00")
        compose.onNodeWithText("Start").performClick()
        waitFor { day.store.state.data.first().timer.status == TimerStatus.RUNNING }
        waitForText("Pause")
        compose.onNodeWithText("Pause").performClick()
        waitForText("Resume")
        picture("app-focus-paused")
        compose.onNodeWithText("Reset").performClick()
        waitForText("Next session")
    }
}
