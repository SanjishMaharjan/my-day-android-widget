package com.myday.app

import android.app.AppOpsManager
import android.app.Application
import android.appwidget.AppWidgetHostView
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.myday.app.data.Reading
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyReport
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.FocusSession
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.HabitLog
import com.myday.app.domain.Repeat
import com.myday.app.domain.Settings
import com.myday.app.widget.DashboardWidget
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Draws the widgets and the app with sample data, and saves pictures to app/build/screenshots. */
abstract class Pictures {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    protected val app = ApplicationProvider.getApplicationContext<Application>()
    protected val today = LocalDate.now()

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    protected val day get() = app.myDay

    /** A day like any other, with a few weeks behind it. */
    protected fun fill(access: Boolean, change: (Settings) -> Settings = { it }) = runBlocking {
        val epoch = today.toEpochDay()
        val time = today.atTime(14, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val random = Random(7)
        day.data.deleteAll()
        with(day.plan) {
            addTask("Finish motivation letter", today.minusDays(1))
            addTask("Call the bank", today, important = true)
            addTask("Buy groceries", today)
            addTask("Pack for the trip", today, tomorrow = true)
            setTaskDone(day.store.today.first().tasks.first { it.title == "Buy groceries" }.id, true, today)
            day.notes.save("n1", "Ideas for the letter\nStart with the project from last year, then why this course.")
            day.notes.save("n2", "Ask Maya about the train on Friday")
            addGoal("Read 10 pages", today)
            addGoal("Walk 30 minutes", today)
            val (read, walk) = day.store.today.first().goals.map { it.id }
            for (back in 0L..4L) setGoalDone(read, true, today.minusDays(back))
            setGoalDone(walk, true, today.minusDays(3))
            saveHabit(Habit("Drink water", epoch - 60, "water", HabitKind.COUNT, 8), today)
            saveHabit(Habit("Stretch", epoch - 60, "stretch", reminderMinute = 480), today)
            saveHabit(Habit("Run", epoch - 60, "run", HabitKind.MINUTES, 30, Repeat.WEEKLY, perWeek = 3), today)
        }
        day.store.change {
            plan().addHabitLogs(
                (0L..50L).flatMap { back ->
                    listOf(
                        HabitLog("water", epoch - back, if (back == 0L) 5 else random.nextInt(3, 9), 8),
                        HabitLog("stretch", epoch - back, if (back == 9L) 0 else 1, 1),
                    )
                },
            )
            history().saveReports(
                (1L..45L).filter { it !in 11L..13L }.map { back ->
                    DailyReport(
                        epoch - back, random.nextInt(0, 6), random.nextInt(0, 3), random.nextInt(0, 3), 2,
                        random.nextInt(0, 4), 3, random.nextInt(0, 5) * 25 * 60_000L,
                    )
                },
            )
            history().addSessions(
                (0L..5L).map { back ->
                    FocusSession(
                        "s$back", epoch - back, time - back * 86_400_000, time - back * 86_400_000 + 1_500_000, 1_500_000,
                        if (back == 2L) 660_000 else 1_500_000, back != 2L, null, "Finish motivation letter".takeIf { back < 3 },
                    )
                },
            )
            if (access) {
                for (back in 0L..45L) {
                    val screen = if (back == 6L) null else 11_520_000L - back % 7 * 1_100_000
                    history().saveUsage(DailyUsage(epoch - back, time, 348_000_000 - back * 5_000_000, 2_140_000_000, screen))
                }
                history().saveApps(
                    listOf("Video" to 62, "Messages" to 41, "Browser" to 23)
                        .map { AppUsage(epoch, "app.${it.first}", it.first, it.second * 60_000L) },
                )
            }
        }
        day.store.changeState {
            it.copy(
                settings = change(Settings(mobileLimitBytes = 1_000_000_000, screenLimitMillis = 3 * 3_600_000L)),
                lastReading = Reading(time, access),
            )
        }
    }

    protected fun save(name: String, bitmap: Bitmap) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    protected fun widget(name: String, size: DpSize, night: Boolean, widget: GlanceAppWidget = DashboardWidget()): List<String> = runBlocking {
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        val views = widget.compose(app, size = size)
        val density = app.resources.displayMetrics.density
        val width = (size.width.value * density).toInt()
        val height = (size.height.value * density).toInt()
        // Lists only fill in inside a real widget host view.
        val parent = AppWidgetHostView(compose.activity)
        compose.activity.setContentView(parent, ViewGroup.LayoutParams(width, height))
        parent.addView(views.apply(compose.activity, parent), FrameLayout.LayoutParams(width, height))
        repeat(3) {
            ShadowLooper.idleMainLooper()
            parent.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            parent.layout(0, 0, width, height)
        }
        val bitmap = Bitmap.createBitmap(width + 48, height + 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // A busy stand-in for a wallpaper, so the picture shows how much comes through the glass.
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xFFE4572E.toInt(), 0xFF7B2D8B.toInt(), 0xFF17BEBB.toInt()), null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPaint(paint)
        canvas.translate(24f, 24f)
        parent.draw(canvas)
        save(name, bitmap)
        assertNothingSquashed(name, parent)
        texts(parent)
    }

    /** Text can be present yet have no room, which looks the same to a check on text alone. */
    protected fun assertNothingSquashed(name: String, view: View) {
        if (view is TextView && view.text.isNotBlank()) {
            assertTrue("$name: no room for '${view.text}'", view.width > 0 && view.height >= view.layout.height - 2)
        }
        if (view is ViewGroup && view !is AdapterView<*>) {
            for (i in 0 until view.childCount) assertNothingSquashed(name, view.getChildAt(i))
        }
    }

    protected fun allowAccess(allowed: Boolean) =
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED,
        )

    protected fun waitForText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /** For what is saved rather than shown. Lets the main thread work, which a plain wait does not. */
    protected fun waitFor(done: suspend () -> Boolean) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        runBlocking { done() }
    }

    protected fun picture(name: String) = save(name, compose.onRoot().captureToImage().asAndroidBitmap())

    protected fun showApp(hour: Int) =
        compose.setContent { MyDayApp(fixedTime = today.atTime(hour, 40)) }

    /** Opens a tab. "Focus" and "Usage" are also words elsewhere, so this looks for the tab itself. */
    protected fun tab(name: String) =
        compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performSemanticsAction(SemanticsActions.OnClick)

    protected fun scrollTo(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text) or hasAnyDescendant(hasText(text)))
        compose.waitForIdle()
    }

    protected fun modes(access: Boolean) = listOf(false, true).map { it to "${if (it) "dark" else "light"}${if (access) "" else "-no-access"}" }
}
