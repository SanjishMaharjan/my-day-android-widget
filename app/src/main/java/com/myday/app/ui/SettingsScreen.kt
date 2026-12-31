package com.myday.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.myday.app.CompactWidgetReceiver
import com.myday.app.FocusWidgetReceiver
import com.myday.app.MyDayWidgetReceiver
import com.myday.app.R
import com.myday.app.RefreshWork
import com.myday.app.UsageWidgetReceiver
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.GlassSteps
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Space
import com.myday.app.design.ToggleChip
import com.myday.app.domain.Settings
import com.myday.app.domain.ThemeChoice
import com.myday.app.domain.WidgetGlass
import com.myday.app.domain.WidgetSection
import com.myday.app.domain.formatDuration
import com.myday.app.myDay
import com.myday.app.platform.Notifier
import com.myday.app.requestWidget
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MB = 1_000_000L
private const val HALF_HOUR = 30 * 60_000L

/** The steps a limit moves through. Null is "off". */
val MobileLimits: List<Long?> =
    listOf(null, 50, 100, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000, 7500, 10_000).map { it?.times(MB) }
val ScreenLimits: List<Long?> = listOf(null) + (1..24).map { it * HALF_HOUR }
val TaskTargets: List<Int?> = listOf(null) + (1..20)
val FocusTargets: List<Int?> = listOf(null, 15, 30, 45, 60, 90, 120, 150, 180, 240, 300, 360, 420, 480)
private val BreakLengths = listOf(1, 2, 3, 4, 5, 7, 10, 15, 20, 25, 30, 45, 60)

@Composable
fun SettingsScreen(settings: Settings, vm: DayViewModel, list: LazyStaggeredGridState, padding: PaddingValues) {
    fun set(change: (Settings) -> Settings) = vm.act { store.changeSettings(change) }

    Panes(list, padding) {
        item(key = "title", span = StaggeredGridItemSpan.FullLine) { ScreenTitle(stringResource(R.string.tab_settings)) }
        item(key = "limits") { LimitsPane(settings, vm, ::set) }
        item(key = "look") { AppearancePane(settings, ::set) }
        item(key = "targets") { TargetsPane(settings, ::set) }
        item(key = "focus") { FocusPane(settings, vm) }
        item(key = "habits") {
            Pane {
                PaneTitle(stringResource(R.string.habits))
                NotificationSwitch(
                    stringResource(R.string.habit_reminders), stringResource(R.string.habit_reminders_help),
                    settings.habitReminders, Notifier.HABITS,
                ) { on ->
                    vm.act {
                        store.changeSettings { it.copy(habitReminders = on) }
                        reminders.sync()
                    }
                }
            }
        }
        item(key = "widgets") { WidgetsPane(settings, ::set) }
        item(key = "privacy") { DataPane(settings, ::set) }
    }
}

private typealias Change = ((Settings) -> Settings) -> Unit

@Composable
private fun AppearancePane(settings: Settings, set: Change) = Pane {
    PaneTitle(stringResource(R.string.appearance))
    Choice(
        listOf(
            ThemeChoice.SYSTEM to stringResource(R.string.theme_system),
            ThemeChoice.LIGHT to stringResource(R.string.theme_light),
            ThemeChoice.DARK to stringResource(R.string.theme_dark),
        ),
        settings.theme,
        { theme -> set { it.copy(theme = theme) } },
        Modifier.padding(vertical = Space.m),
    )
    GlassSlider(stringResource(R.string.app_glass), settings.appGlass, GlassSteps.size) { step ->
        set { it.copy(appGlass = step) }
    }
}

@Composable
private fun GlassSlider(label: String, step: Int, count: Int, onChange: (Int) -> Unit) {
    // Follows the finger at once, and saves when it lifts.
    var value by remember(step) { mutableStateOf(step.toFloat()) }
    Reading(label, color = Day.colors.ink)
    Slider(
        value = value,
        onValueChange = { value = it },
        onValueChangeFinished = { onChange(value.roundToInt()) },
        modifier = Modifier.semantics { contentDescription = label },
        valueRange = 0f..(count - 1f),
        steps = count - 2,
        colors = SliderDefaults.colors(
            thumbColor = Day.colors.accent,
            activeTrackColor = Day.colors.accent,
            inactiveTrackColor = Day.colors.track,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Day.colors.inkMuted,
        ),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Note(stringResource(R.string.glass_clear))
        Note(stringResource(R.string.glass_solid))
    }
}

@Composable
private fun LimitsPane(settings: Settings, vm: DayViewModel, set: Change) = Pane {
    PaneTitle(stringResource(R.string.limits))
    Reading(stringResource(R.string.limits_help), Modifier.padding(top = Space.xs, bottom = Space.s))
    val off = stringResource(R.string.off)
    StepRow(
        stringResource(R.string.mobile_data), settings.mobileLimitBytes, MobileLimits,
        { if (it == null) off else formatBytes(it) },
    ) { limit -> set { it.copy(mobileLimitBytes = limit) } }
    StepRow(
        stringResource(R.string.screen_time), settings.screenLimitMillis, ScreenLimits,
        { if (it == null) off else formatDuration(it) },
    ) { limit -> set { it.copy(screenLimitMillis = limit) } }
    val context = LocalContext.current
    NotificationSwitch(
        stringResource(R.string.limit_warnings), stringResource(R.string.limit_warnings_help),
        settings.limitWarnings, Notifier.LIMITS,
    ) { on ->
        vm.act {
            store.changeSettings { it.copy(limitWarnings = on) }
            RefreshWork.sync(context)
        }
    }
    if (settings.limitWarnings && settings.mobileLimitBytes == null && settings.screenLimitMillis == null) {
        Note(stringResource(R.string.warnings_need_limit), Modifier.padding(top = Space.xs))
    }
}

@Composable
private fun TargetsPane(settings: Settings, set: Change) = Pane {
    PaneTitle(stringResource(R.string.targets))
    Reading(stringResource(R.string.targets_help), Modifier.padding(top = Space.xs, bottom = Space.s))
    val off = stringResource(R.string.off)
    StepRow(
        stringResource(R.string.task_target), settings.taskTarget, TaskTargets,
        { if (it == null) off else pluralStringResource(R.plurals.tasks_count, it, it) },
    ) { target -> set { it.copy(taskTarget = target) } }
    StepRow(
        stringResource(R.string.focus_target), settings.focusTargetMinutes, FocusTargets,
        { if (it == null) off else formatDuration(it * 60_000L) },
    ) { target -> set { it.copy(focusTargetMinutes = target) } }
    SwitchRow(
        stringResource(R.string.show_score), settings.showScore, { on -> set { it.copy(showScore = on) } },
        help = stringResource(R.string.show_score_help),
    )
}

@Composable
private fun FocusPane(settings: Settings, vm: DayViewModel) = Pane {
    fun set(change: (Settings) -> Settings) = vm.act {
        store.changeSettings(change)
        focus.settingsChanged()
    }
    val minutes: @Composable (Int) -> String = { pluralStringResource(R.plurals.minutes, it, it) }
    PaneTitle(stringResource(R.string.focus_settings))
    StepRow(stringResource(R.string.phase_focus), settings.focusMinutes, FocusLengths, minutes) { value ->
        set { it.copy(focusMinutes = value) }
    }
    StepRow(stringResource(R.string.phase_short_break), settings.shortBreakMinutes, BreakLengths, minutes) { value ->
        set { it.copy(shortBreakMinutes = value) }
    }
    StepRow(stringResource(R.string.phase_long_break), settings.longBreakMinutes, BreakLengths, minutes) { value ->
        set { it.copy(longBreakMinutes = value) }
    }
    StepRow(
        stringResource(R.string.long_break_after), settings.roundsBeforeLongBreak, (2..8).toList(),
        { pluralStringResource(R.plurals.sessions, it, it) },
    ) { value -> set { it.copy(roundsBeforeLongBreak = value) } }
    SwitchRow(
        stringResource(R.string.auto_breaks), settings.autoStartBreaks, { on -> set { it.copy(autoStartBreaks = on) } },
    )
    NotificationSwitch(
        stringResource(R.string.focus_alerts), stringResource(R.string.focus_alerts_help),
        settings.focusAlerts, Notifier.FOCUS_END,
    ) { on -> set { it.copy(focusAlerts = on) } }
    SwitchRow(
        stringResource(R.string.focus_ongoing), settings.focusOngoing, { on -> set { it.copy(focusOngoing = on) } },
        help = stringResource(R.string.focus_ongoing_help),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetsPane(settings: Settings, set: Change) = Pane {
    val context = LocalContext.current
    PaneTitle(stringResource(R.string.widgets))
    Column(Modifier.padding(vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for ((name, receiver) in listOf(
            R.string.widget_dashboard to MyDayWidgetReceiver::class.java,
            R.string.widget_compact to CompactWidgetReceiver::class.java,
            R.string.widget_focus to FocusWidgetReceiver::class.java,
            R.string.widget_usage to UsageWidgetReceiver::class.java,
        )) {
            QuietButton(stringResource(R.string.add_named_widget, stringResource(name)), { requestWidget(context, receiver) })
        }
    }
    GlassSlider(stringResource(R.string.widget_glass), settings.widgetGlass.ordinal, WidgetGlass.entries.size) { step ->
        set { it.copy(widgetGlass = WidgetGlass.entries[step]) }
    }
    Note(stringResource(R.string.widget_glass_help), Modifier.padding(top = Space.xs, bottom = Space.l))
    Reading(stringResource(R.string.widget_sections), Modifier.padding(bottom = Space.s), Day.colors.ink)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        for (section in WidgetSection.entries) {
            val name = when (section) {
                WidgetSection.USAGE -> R.string.tab_usage
                WidgetSection.FOCUS -> R.string.tab_focus
                WidgetSection.TASKS -> R.string.todo
                WidgetSection.HABITS -> R.string.habits
                WidgetSection.GOALS -> R.string.goals
            }
            ToggleChip(stringResource(name), section in settings.widgetSections) { on ->
                set { it.copy(widgetSections = if (on) it.widgetSections + section else it.widgetSections - section) }
            }
        }
    }
}

private enum class Ask { RESTORE, CLEAR_USAGE, DELETE_ALL }

@Composable
private fun DataPane(settings: Settings, set: Change) = Pane {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<Ask?>(null) }
    var file by remember { mutableStateOf<Uri?>(null) }

    /** Says how it went: silence after "delete" or "restore" would leave the user guessing. */
    fun run(done: Int, action: suspend () -> Unit) {
        scope.launch {
            val message = try {
                action()
                done
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                R.string.data_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) run(R.string.export_done) {
            val text = context.myDay.data.export()
            withContext(Dispatchers.IO) {
                // "wt" also shortens a longer file that is being replaced.
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(text.encodeToByteArray()) }
            }
        }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        file = uri
        if (uri != null) ask = Ask.RESTORE
    }

    PaneTitle(stringResource(R.string.privacy))
    Reading(stringResource(R.string.privacy_body), Modifier.padding(top = Space.xs, bottom = Space.s))
    SwitchRow(
        stringResource(R.string.online_speech), settings.onlineSpeech, { on -> set { it.copy(onlineSpeech = on) } },
        Modifier.padding(bottom = Space.m), stringResource(R.string.online_speech_help),
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        QuietButton(stringResource(R.string.export), { export.launch("my-day-${LocalDate.now()}.json") })
        QuietButton(stringResource(R.string.restore), { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
        Note(stringResource(R.string.export_help))
        QuietButton(stringResource(R.string.clear_usage), { ask = Ask.CLEAR_USAGE })
        QuietButton(stringResource(R.string.delete_all), { ask = Ask.DELETE_ALL })
    }
    val close = { ask = null }
    when (ask) {
        Ask.RESTORE -> ConfirmDialog(
            stringResource(R.string.restore), stringResource(R.string.restore_ask), stringResource(R.string.replace),
            {
                val uri = file
                if (uri != null) run(R.string.restore_done) {
                    val text = withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes().decodeToString() }
                    }
                    context.myDay.data.restore(text)
                }
            },
            close,
        )
        Ask.CLEAR_USAGE -> ConfirmDialog(
            stringResource(R.string.clear_usage), stringResource(R.string.clear_usage_ask), stringResource(R.string.delete),
            { run(R.string.data_deleted) { context.myDay.usage.clearHistory() } }, close,
        )
        Ask.DELETE_ALL -> ConfirmDialog(
            stringResource(R.string.delete_all), stringResource(R.string.delete_all_ask), stringResource(R.string.delete),
            { run(R.string.data_deleted) { context.myDay.data.deleteAll() } }, close,
        )
        null -> Unit
    }
}
