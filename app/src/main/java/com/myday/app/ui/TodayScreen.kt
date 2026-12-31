package com.myday.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.myday.app.MyDayWidgetReceiver
import com.myday.app.R
import com.myday.app.Tab
import com.myday.app.design.Day
import com.myday.app.design.DayArc
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Meter
import com.myday.app.design.Note
import com.myday.app.design.OneLine
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.domain.DayView
import com.myday.app.domain.MINUTE
import com.myday.app.domain.TaskItem
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatDuration
import com.myday.app.domain.score
import com.myday.app.requestWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.launch

/** Everything about one day. [onOpen] shows a page such as the habit editor above the tabs. */
@Composable
fun TodayScreen(
    day: DayView,
    now: LocalDateTime,
    vm: DayViewModel,
    list: LazyStaggeredGridState,
    padding: PaddingValues,
    widgetPlaced: Boolean,
    quickAdd: Boolean,
    onQuickAddShown: () -> Unit,
    onOpen: (Page) -> Unit,
    onTab: (Tab) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val taskField = remember { FocusRequester() }
    val goalField = remember { FocusRequester() }
    val noAccess = day.usage?.accessGranted == false

    // The positions of the panes that a quick action scrolls to: header, access, overview, tasks, tomorrow, habits.
    val tasksAt = 2 + (if (noAccess) 1 else 0)
    val goalsAt = tasksAt + 2 + (if (day.tomorrow.isNotEmpty()) 1 else 0)
    fun type(at: Int, field: FocusRequester) {
        scope.launch {
            list.animateScrollToItem(at)
            field.requestFocus()
        }
    }

    Panes(list, padding) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            Header(now, day.refreshing) { vm.act { usage.refresh() } }
        }
        if (noAccess) item(key = "access") { AccessPane() }
        item(key = "overview") {
            Overview(day, onScore = { onTab(Tab.REPORTS) }) {
                QuickAction(R.drawable.ic_today, R.string.quick_task) { type(tasksAt, taskField) }
                QuickAction(R.drawable.ic_habit, R.string.quick_habit) { onOpen(Page.EditHabit(null)) }
                QuickAction(R.drawable.ic_star, R.string.quick_goal) { type(goalsAt, goalField) }
                QuickAction(R.drawable.ic_note, R.string.note) { onOpen(Page.EditNote(null)) }
                if (day.timer.status == TimerStatus.IDLE) {
                    QuickAction(R.drawable.ic_focus, R.string.quick_focus) {
                        vm.act { focus.start() }
                        onTab(Tab.FOCUS)
                    }
                }
            }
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
                    vm.act { plan.addTask(title, LocalDate.now(), tomorrow, important) }
                }
                if (day.tasks.isEmpty()) Reading(stringResource(R.string.app_no_tasks), Modifier.padding(top = Space.m))
                for (task in day.tasks) key(task.id) { TaskRow(task, later = false, vm, onTab) }
            }
        }
        if (day.tomorrow.isNotEmpty()) {
            item(key = "tomorrow") {
                Pane {
                    PaneTitle(stringResource(R.string.tomorrow))
                    for (task in day.tomorrow) key(task.id) { TaskRow(task, later = true, vm, onTab) }
                }
            }
        }
        item(key = "habits") {
            HabitsPane(
                day,
                onLog = { item, amount -> vm.act { plan.logHabit(item.habit.id, amount, LocalDate.now()) } },
                onOpen = onOpen,
            )
        }
        item(key = "goals") {
            Pane {
                PaneTitle(stringResource(R.string.goals)) { DoneCount(day.goals.count { it.done }, day.goals.size) }
                AddLine(R.string.new_goal, goalField) { title -> vm.act { plan.addGoal(title, LocalDate.now()) } }
                if (day.goals.isEmpty()) Reading(stringResource(R.string.app_no_goals), Modifier.padding(top = Space.m))
                for (goal in day.goals) key(goal.id) {
                    CheckRow(
                        title = goal.title,
                        done = goal.done,
                        onToggle = { done -> vm.act { plan.setGoalDone(goal.id, done, LocalDate.now()) } },
                        onRename = { title -> vm.act { plan.renameGoal(goal.id, title) } },
                        onDelete = { vm.delete { plan.deleteGoal(goal.id) } },
                    ) { WeekDots(goal) }
                }
            }
        }
        item(key = "notes") { NotesPane(myDayViewModel { NotesViewModel(it) }, onOpen) }
        if (!noAccess) item(key = "usage") { UsageStrip(day.usage, day.settings) }
        if (!widgetPlaced) {
            item(key = "widget") {
                QuietButton(stringResource(R.string.add_widget), { requestWidget(context, MyDayWidgetReceiver::class.java) })
            }
        }
    }
}

@Composable
private fun TaskRow(task: TaskItem, later: Boolean, vm: DayViewModel, onTab: (Tab) -> Unit) = CheckRow(
    title = task.title,
    done = task.done,
    starred = task.important,
    onToggle = { done -> vm.act { plan.setTaskDone(task.id, done, LocalDate.now()) } },
    onRename = { title -> vm.act { plan.renameTask(task.id, title) } },
    onDelete = { vm.delete { plan.deleteTask(task.id) } },
    actions = buildList {
        if (!task.done) {
            add(
                stringResource(R.string.focus_on_this) to {
                    vm.act { focus.setTask(task.id, task.title) }
                    onTab(Tab.FOCUS)
                },
            )
        }
        add(
            stringResource(if (task.important) R.string.unmark_important else R.string.mark_important) to
                { vm.act { plan.setImportant(task.id, !task.important) } },
        )
        if (later) {
            add(stringResource(R.string.move_today) to { vm.act { plan.planTask(task.id, LocalDate.now()) } })
        } else if (!task.done) {
            add(
                stringResource(R.string.move_tomorrow) to
                    { vm.act { plan.planTask(task.id, LocalDate.now().plusDays(1)) } },
            )
        }
    },
) {
    if (task.carriedOver && !task.done) Note(stringResource(R.string.carried_over))
}

@Composable
private fun Header(now: LocalDateTime, refreshing: Boolean, onRefresh: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val left = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay())
    val date = now.format(DateTimeFormatter.ofPattern("d MMMM", locale))
    Box(Modifier.fillMaxWidth()) {
        DayArc(now.toLocalTime(), Modifier.fillMaxWidth().height(128.dp))
        Row(
            Modifier.padding(start = Space.xs, top = 118.dp),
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

/** The day in four numbers. Each is left out while there is nothing to measure. */
@Composable
private fun Overview(day: DayView, onScore: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    val score = day.report.score().takeIf { day.settings.showScore }
    val focusGoal = day.settings.focusTargetMinutes?.let { it * MINUTE }
    Pane {
        PaneTitle(stringResource(R.string.overview)) {
            if (score != null) {
                val spoken = stringResource(R.string.score_spoken, score.value)
                Text(
                    stringResource(R.string.score_value, score.value),
                    Modifier
                        .clip(Shape.control)
                        .clickable(role = Role.Button, onClick = onScore)
                        .padding(horizontal = Space.m, vertical = Space.m)
                        .semantics { contentDescription = spoken },
                    style = Type.label,
                    color = Day.colors.accent,
                )
            }
        }
        Row(Modifier.padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            Progress(
                R.string.tasks,
                day.report.tasksDone,
                day.settings.taskTarget ?: (day.report.tasksDone + day.report.tasksOpen),
                Modifier.weight(1f),
            )
            Progress(R.string.habits, day.habits.count { it.done }, day.habits.size, Modifier.weight(1f))
        }
        Row(Modifier.padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            Progress(R.string.goals, day.goals.count { it.done }, day.goals.size, Modifier.weight(1f))
            Progress(
                R.string.focus_time,
                formatDuration(day.report.focusMillis),
                focusGoal?.let { day.report.focusMillis.toFloat() / it },
                Modifier.weight(1f),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = Space.l),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            content = actions,
        )
    }
}

@Composable
private fun Progress(label: Int, done: Int, all: Int, modifier: Modifier) = Progress(
    label,
    if (all == 0) stringResource(R.string.no_value) else stringResource(R.string.count_done, done, all),
    if (all == 0) null else done.toFloat() / all,
    modifier,
)

@Composable
private fun Progress(label: Int, value: String, share: Float?, modifier: Modifier) =
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = Type.figureSmall, color = Day.colors.ink, maxLines = 1)
        Note(stringResource(label))
        // The empty track stays, so the four line up.
        Meter(share ?: 0f, over = false, Modifier.padding(top = Space.s))
    }

@Composable
private fun RowScope.QuickAction(icon: Int, label: Int, onClick: () -> Unit) = Column(
    Modifier
        .weight(1f)
        .clip(Shape.tile)
        .background(Day.colors.tileFill)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = Space.xs, vertical = Space.s),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.xs),
) {
    Icon(painterResource(icon), null, Modifier.size(20.dp), tint = Day.colors.accent)
    Text(stringResource(label), style = Type.label, color = Day.colors.ink, maxLines = 1, autoSize = OneLine)
}
