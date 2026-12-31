package com.myday.app

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.myday.app.design.Day
import com.myday.app.design.DayArc
import com.myday.app.design.GlassField
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Meter
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.PrimaryButton
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.RoundCheck
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.ToggleChip
import com.myday.app.design.Type
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.launch

@Composable
fun TodayScreen(
    day: DayView,
    now: LocalDateTime,
    repository: DayRepository,
    snackbar: SnackbarHostState,
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier,
    widgetPlaced: Boolean,
    quickAdd: Boolean,
    onQuickAddShown: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val taskField = remember { FocusRequester() }

    fun edit(change: (AppData) -> AppData) {
        scope.launch { repository.edit(change) }
    }

    fun deleted(title: String, restore: (AppData) -> AppData) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                resources.getString(R.string.deleted, title.take(40)),
                resources.getString(R.string.undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) repository.edit(restore)
        }
    }

    fun deleteTask(id: String) {
        scope.launch {
            var gone: IndexedValue<Task>? = null
            repository.edit { data ->
                gone = data.tasks.withIndex().firstOrNull { it.value.id == id }
                data.deleteTask(id)
            }
            gone?.let { (index, task) -> deleted(task.title) { it.restoreTask(task, index) } }
        }
    }

    fun deleteGoal(id: String) {
        scope.launch {
            var gone: IndexedValue<Goal>? = null
            repository.edit { data ->
                gone = data.goals.withIndex().firstOrNull { it.value.id == id }
                data.deleteGoal(id)
            }
            gone?.let { (index, goal) -> deleted(goal.title) { it.restoreGoal(goal, index) } }
        }
    }

    @Composable
    fun TaskRow(task: TaskItem, later: Boolean) = CheckRow(
        title = task.title,
        done = task.done,
        starred = task.important,
        onToggle = { done -> edit { it.setTaskDone(task.id, done, LocalDate.now()) } },
        onRename = { title -> edit { it.renameTask(task.id, title) } },
        onDelete = { deleteTask(task.id) },
        actions = buildList {
            add(
                stringResource(if (task.important) R.string.unmark_important else R.string.mark_important) to
                    { edit { it.setImportant(task.id, !task.important) } },
            )
            if (later) {
                add(stringResource(R.string.move_today) to { edit { it.planTask(task.id, LocalDate.now()) } })
            } else if (!task.done) {
                add(
                    stringResource(R.string.move_tomorrow) to
                        { edit { it.planTask(task.id, LocalDate.now().plusDays(1)) } },
                )
            }
        },
    ) {
        if (task.carriedOver && !task.done) Note(stringResource(R.string.carried_over))
    }

    LazyColumn(
        modifier.fillMaxSize(),
        state = list,
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        item(key = "header") { Header(now, day.refreshing) { scope.launch { repository.refresh() } } }
        item(key = "usage") {
            if (day.usage?.accessGranted == false) AccessPane() else UsageStrip(day.usage, day.settings)
        }
        if (!widgetPlaced) {
            item(key = "widget") { QuietButton(stringResource(R.string.add_widget), { requestWidget(context) }) }
        }
        item(key = "tasks") {
            LaunchedEffect(quickAdd) {
                if (quickAdd) {
                    taskField.requestFocus()
                    onQuickAddShown()
                }
            }
            Pane {
                PaneTitle(stringResource(R.string.todo)) { DoneCount(day.tasks.count { it.done }, day.tasks.size) }
                AddTask(taskField) { title, tomorrow, important ->
                    edit { it.addTask(title, LocalDate.now(), tomorrow, important) }
                }
                if (day.tasks.isEmpty()) Reading(stringResource(R.string.app_no_tasks), Modifier.padding(top = Space.m))
                for (task in day.tasks) key(task.id) { TaskRow(task, later = false) }
            }
        }
        if (day.tomorrow.isNotEmpty()) {
            item(key = "tomorrow") {
                Pane {
                    PaneTitle(stringResource(R.string.tomorrow))
                    for (task in day.tomorrow) key(task.id) { TaskRow(task, later = true) }
                }
            }
        }
        item(key = "goals") {
            Pane {
                PaneTitle(stringResource(R.string.goals)) { DoneCount(day.goals.count { it.done }, day.goals.size) }
                AddLine(R.string.new_goal) { title -> edit { it.addGoal(title) } }
                if (day.goals.isEmpty()) Reading(stringResource(R.string.app_no_goals), Modifier.padding(top = Space.m))
                for (goal in day.goals) key(goal.id) {
                    CheckRow(
                        title = goal.title,
                        done = goal.done,
                        onToggle = { done -> edit { it.setGoalDone(goal.id, done, LocalDate.now()) } },
                        onRename = { title -> edit { it.renameGoal(goal.id, title) } },
                        onDelete = { deleteGoal(goal.id) },
                    ) { WeekDots(goal) }
                }
            }
        }
    }
}

@Composable
private fun Header(now: LocalDateTime, refreshing: Boolean, onRefresh: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val left = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay())
    val date = now.format(DateTimeFormatter.ofPattern("d MMMM", locale))
    Box(Modifier.fillMaxWidth().height(196.dp)) {
        DayArc(now.toLocalTime(), Modifier.fillMaxWidth().height(128.dp))
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = Space.xs),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    now.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
                    Modifier.semantics { heading() },
                    style = Type.day,
                    color = Day.colors.ink,
                )
                Text(
                    stringResource(R.string.day_left, date, formatDuration(left.toMillis())),
                    style = Type.reading,
                    color = Day.colors.ink,
                )
            }
            GlassIconButton(
                R.drawable.ic_refresh,
                stringResource(if (refreshing) R.string.refreshing else R.string.refresh),
                onRefresh,
                enabled = !refreshing,
            )
        }
    }
}

@Composable
private fun UsageStrip(usage: UsageSnapshot?, settings: Settings) {
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    Pane {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            Stat(R.string.mobile_data, usage?.mobileBytes, settings.mobileLimitBytes, size)
            Stat(R.string.screen_time, usage?.screenMillis, settings.screenLimitMillis, ::formatDuration)
            Stat(R.string.wifi, usage?.wifiBytes, null, size)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(
    label: Int,
    value: Long?,
    limit: Long?,
    format: (Long) -> String,
) {
    Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {}) {
        Text(
            value?.let(format) ?: stringResource(R.string.no_value),
            style = Type.figureSmall,
            color = Day.colors.ink,
            maxLines = 1,
        )
        Note(stringResource(label))
        if (value != null && limit != null) {
            val over = value > limit
            Meter(value.toFloat() / limit, over, Modifier.padding(top = Space.s, bottom = Space.xs))
            Note(
                stringResource(
                    if (over) R.string.over_limit else R.string.left_of_limit,
                    format(if (over) value - limit else limit - value),
                ),
                color = if (over) Day.colors.alert else Day.colors.inkMuted,
            )
        }
    }
}

@Composable
fun AccessPane() {
    val context = LocalContext.current
    Pane {
        PaneTitle(stringResource(R.string.access_title))
        Reading(stringResource(R.string.access_why), Modifier.padding(top = Space.xs), Day.colors.ink)
        Reading(stringResource(R.string.access_steps), Modifier.padding(vertical = Space.m), Day.colors.ink)
        PrimaryButton(stringResource(R.string.access_button), { openUsageAccess(context) })
        // Android 13+ can block sensitive switches for apps installed from an APK file.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Note(stringResource(R.string.access_blocked), Modifier.padding(vertical = Space.m))
            QuietButton(stringResource(R.string.app_info_button), { openAppInfo(context) })
        }
    }
}

@Composable
private fun DoneCount(done: Int, all: Int) {
    if (all > 0) Text(stringResource(R.string.count_done, done, all), style = Type.label, color = Day.colors.inkMuted)
}

@Composable
private fun AddTask(focus: FocusRequester, onAdd: (title: String, tomorrow: Boolean, important: Boolean) -> Unit) {
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var important by rememberSaveable { mutableStateOf(false) }
    AddLine(
        label = R.string.new_task,
        focus = focus,
        extras = {
            Row(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                ToggleChip(stringResource(R.string.for_tomorrow), tomorrow) { tomorrow = it }
                ToggleChip(stringResource(R.string.important), important) { important = it }
            }
        },
    ) { title ->
        onAdd(title, tomorrow, important)
        tomorrow = false
        important = false
    }
}

/** A text field that adds what was typed. [extras] show only while something is typed. */
@Composable
private fun AddLine(
    label: Int,
    focus: FocusRequester = remember { FocusRequester() },
    extras: @Composable () -> Unit = {},
    onAdd: (String) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    fun submit() {
        if (title.isNotBlank()) onAdd(title)
        title = ""
    }
    GlassField(title, { title = it }, stringResource(label), ::submit, Modifier.padding(top = Space.m), focus) {
        GlassIconButton(
            R.drawable.ic_add,
            stringResource(R.string.add),
            ::submit,
            enabled = title.isNotBlank(),
            tint = Day.colors.accent,
        )
    }
    if (title.isNotBlank()) extras()
}

@Composable
private fun CheckRow(
    title: String,
    done: Boolean,
    onToggle: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    starred: Boolean = false,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
    details: @Composable ColumnScope.() -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val colors = Day.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .clip(Shape.tile)
                .toggleable(value = done, role = Role.Checkbox, onValueChange = onToggle)
                .padding(vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            RoundCheck(done)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = Type.body,
                    color = if (done) colors.inkMuted else colors.ink,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                details()
            }
            if (starred && !done) {
                Icon(
                    painterResource(R.drawable.ic_star),
                    stringResource(R.string.important),
                    Modifier.size(20.dp),
                    tint = colors.accent,
                )
            }
        }
        Box {
            GlassIconButton(
                R.drawable.ic_more,
                stringResource(R.string.options_for, title),
                { menu = true },
                tint = colors.inkMuted,
            )
            DropdownMenu(menu, { menu = false }, shape = Shape.tile) {
                val rename = stringResource(R.string.rename) to { renaming = true }
                val delete = stringResource(R.string.delete) to onDelete
                for ((label, action) in actions + rename + delete) {
                    DropdownMenuItem(
                        text = { Text(label, style = Type.body) },
                        onClick = {
                            menu = false
                            action()
                        },
                    )
                }
            }
        }
    }
    if (renaming) RenameDialog(title, onRename) { renaming = false }
}

@Composable
private fun RenameDialog(title: String, onRename: (String) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(title) }
    fun save() {
        onRename(text)
        onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rename)) },
        text = { GlassField(text, { text = it }, stringResource(R.string.rename), ::save) },
        confirmButton = {
            TextButton(onClick = ::save, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        shape = Shape.pane,
    )
}

/** The last seven days of a goal, today on the right, and the streak once there is one. */
@Composable
private fun WeekDots(goal: GoalItem) {
    val spoken = stringResource(R.string.week_done, goal.week.count { it })
    Row(
        Modifier.padding(top = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            Modifier.clearAndSetSemantics { contentDescription = spoken },
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            for (done in goal.week) {
                Box(Modifier.size(9.dp).clip(Shape.control).background(if (done) Day.colors.bar else Day.colors.track))
            }
        }
        if (goal.streak > 1) {
            Note(pluralStringResource(R.plurals.streak, goal.streak, goal.streak), Modifier.padding(start = Space.s))
        }
    }
}
