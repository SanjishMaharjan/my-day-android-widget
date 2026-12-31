package com.myday.app

import android.app.AppOpsManager
import android.app.Application
import android.app.NotificationManager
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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.myday.app.design.MyDayTheme
import com.myday.app.design.SkyBackdrop
import com.myday.app.design.skyAt
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Draws the widget and the app, checks the key text, and saves images to app/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val today = LocalDate.now()

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun sample(access: Boolean): AppData {
        val time = today.atTime(14, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        var data = AppData()
            .addTask("Finish motivation letter", today.minusDays(1))
            .addTask("Call the bank", today, important = true)
            .addTask("Buy groceries", today)
            .addTask("Pack for the trip", today, tomorrow = true)
            .addGoal("Read 10 pages").addGoal("Walk 30 minutes")
        data = data.setTaskDone(data.tasks[2].id, true, today)
        for (back in 0L..4L) data = data.setGoalDone(data.goals[0].id, true, today.minusDays(back))
        data = data.setGoalDone(data.goals[1].id, true, today.minusDays(3))
        return data.copy(
            settings = Settings(mobileLimitBytes = 1_000_000_000, screenLimitMillis = 3 * 3_600_000L),
            usage = if (access) {
                UsageSnapshot(today.toEpochDay(), time, true, 348_000_000, 2_140_000_000, 11_520_000)
            } else {
                UsageSnapshot(today.toEpochDay(), time, false)
            },
        )
    }

    private fun save(name: String, bitmap: Bitmap) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun widget(name: String, size: DpSize, data: AppData, night: Boolean): List<String> = runBlocking {
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        DayRepository(app).edit { data }
        val views = MyDayWidget().compose(app, size = size)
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
    private fun assertNothingSquashed(name: String, view: View) {
        if (view is TextView && view.text.isNotBlank()) {
            assertTrue("$name: no room for '${view.text}'", view.width > 0 && view.height >= view.lineHeight * 0.8f)
        }
        if (view is ViewGroup && view !is AdapterView<*>) {
            for (i in 0 until view.childCount) assertNothingSquashed(name, view.getChildAt(i))
        }
    }

    @Test
    fun widgetAtEverySize() {
        val sizes = mapOf(
            "small" to MyDayWidget.SMALL,
            "wide" to MyDayWidget.WIDE,
            "tall" to DpSize(150.dp, 300.dp),
            "large" to DpSize(320.dp, 400.dp),
        )
        for ((name, size) in sizes) for (night in listOf(false, true)) for (access in listOf(true, false)) {
            val label = "$name-${if (night) "dark" else "light"}${if (access) "" else "-no-access"}"
            val shown = widget("widget-$label", size, sample(access), night)
            assertTrue("$label: $shown", shown.any { it == today.dayOfWeek.getDisplayName(if (size.width < 250.dp) TextStyle.SHORT else TextStyle.FULL, Locale.getDefault()) })
            assertTrue("$label: $shown", ("Usage Access is off" in shown) == !access)
            assertTrue("$label: $shown", ("Screen time" in shown) == access)
            if (name == "tall" || name == "large") {
                assertTrue("$label: $shown", shown.containsAll(listOf("Finish motivation letter", "Carried over")))
            }
        }
    }

    @Test
    @Config(sdk = [29])
    fun widgetOnAndroid10() {
        for (night in listOf(false, true)) {
            val shown = widget("android10-${if (night) "dark" else "light"}", DpSize(320.dp, 400.dp), sample(true), night)
            assertTrue("$shown", "3h 12m" in shown)
        }
    }

    @Test
    fun emptyWidget() {
        widget("widget-large-empty", DpSize(320.dp, 400.dp), AppData(), night = false)
    }

    @Test
    fun widgetGlassChoices() {
        for (glass in WidgetGlass.entries) {
            val data = sample(true).let { it.copy(settings = it.settings.copy(widgetGlass = glass)) }
            widget("glass-${glass.name.lowercase()}", DpSize(320.dp, 200.dp), data, night = false)
        }
    }

    /** Source of res/drawable-nodpi/widget_preview.png. */
    @Test
    fun pickerPreview() {
        val settings = Settings(1_000_000_000, 4 * 3_600_000L, WidgetGlass.SOLID)
        widget("preview", DpSize(320.dp, 420.dp), sample(true).copy(settings = settings), night = false)
    }

    private fun allowAccess(allowed: Boolean) =
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED,
        )

    private fun waitForText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun picture(name: String) = save(name, compose.onRoot().captureToImage().asAndroidBitmap())

    private fun showApp(hour: Int) =
        compose.setContent { MyDayTheme { MyDayApp(fixedTime = today.atTime(hour, 40)) } }

    @Test
    fun guideIsOnTopWithoutAccess() {
        allowAccess(false)
        runBlocking { DayRepository(app).edit { sample(false) } }
        showApp(7)
        waitForText("Turn on Usage Access")
        picture("app-guide")
    }

    @Test
    fun tasksInTheApp() {
        allowAccess(true)
        runBlocking { DayRepository(app).edit { sample(true) } }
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

        compose.onNodeWithText("Settings").performClick()
        waitForText("Daily limits")
        compose.onNodeWithContentDescription("Raise Mobile data limit").performClick()
        waitForText("1.5 GB")
        compose.onNodeWithText("Limit warnings").performClick()
        compose.waitUntil(10_000) { runBlocking { DayRepository(app).today.first().settings.limitWarnings } }
        compose.waitForIdle()
        picture("app-settings")

        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        compose.onNodeWithText("Today").performClick()
        compose.onNodeWithText("Settings").performClick()
        waitForText("Open notification settings")
        picture("app-settings-blocked")
    }

    @Test
    @Config(qualifiers = "+night")
    fun todayAtNight() {
        allowAccess(true)
        runBlocking { DayRepository(app).edit { sample(true) } }
        showApp(20)
        waitForText("Call the bank")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        picture("app-today-night-scrolled")
        compose.onNodeWithText("Usage").performClick()
        waitForText("Last 7 days")
    }

    private fun weekPicture(name: String) {
        val hours = listOf(null, 3.2, 4.6, 2.1, 5.0, 3.8, 2.4)
        val days = hours.mapIndexed { index, value ->
            DayUsage(today.minusDays(6L - index), 300_000_000L * index, 0, value?.let { (it * 3_600_000).toLong() })
        }
        val icon = app.getDrawable(R.mipmap.ic_launcher)!!
        val apps = listOf("Video" to 62, "Messages" to 41, "Browser" to 23).map { AppUsage(it.first, icon, it.second * 60_000L) }
        compose.setContent {
            MyDayTheme {
                SkyBackdrop(skyAt(LocalTime.of(18, 0), isSystemInDarkTheme())) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ScreenTitle(R.string.tab_usage)
                        WeekPane(days, Settings(screenLimitMillis = 4 * 3_600_000L))
                        AppsPane(apps)
                    }
                }
            }
        }
        compose.onNodeWithText("2h 24m").assertExists()
        compose.onNodeWithText("Daily average 3h 44m").assertExists()
        picture(name)
    }

    @Test
    fun weekLight() = weekPicture("app-usage-dusk")

    @Test
    @Config(qualifiers = "+night")
    fun weekDark() = weekPicture("app-usage-dusk-dark")
}
