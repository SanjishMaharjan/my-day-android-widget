package com.myday.app.ui

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.myday.app.R
import com.myday.app.design.Day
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
import com.myday.app.domain.GoalItem
import com.myday.app.domain.Settings
import com.myday.app.domain.UsageSnapshot
import com.myday.app.domain.appendSpoken
import com.myday.app.domain.formatDuration
import com.myday.app.openAppInfo
import com.myday.app.openUsageAccess

@Composable
fun UsageStrip(usage: UsageSnapshot?, settings: Settings) {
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
private fun RowScope.Stat(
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
fun DoneCount(done: Int, all: Int) {
    if (all > 0) Text(stringResource(R.string.count_done, done, all), style = Type.label, color = Day.colors.inkMuted)
}

@Composable
fun AddTask(focus: FocusRequester, onAdd: (title: String, tomorrow: Boolean, important: Boolean) -> Unit) {
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var important by rememberSaveable { mutableStateOf(false) }
    AddLine(
        label = R.string.new_task,
        focus = focus,
        speech = true,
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

/** A text field that adds what was typed, or spoken with [speech]. [extras] show once there is some text. */
@Composable
fun AddLine(
    label: Int,
    focus: FocusRequester = remember { FocusRequester() },
    speech: Boolean = false,
    extras: @Composable () -> Unit = {},
    onAdd: (String) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    val voice = if (speech) rememberVoice { title = appendSpoken(title, it) } else null
    fun submit() {
        voice?.finish()
        if (title.isNotBlank()) onAdd(title)
        title = ""
    }
    GlassField(title, { title = it }, stringResource(label), ::submit, Modifier.padding(top = Space.m), focus) {
        if (voice != null) VoiceButton(voice)
        GlassIconButton(
            R.drawable.ic_add,
            stringResource(R.string.add),
            ::submit,
            enabled = title.isNotBlank(),
            tint = Day.colors.accent,
        )
    }
    if (voice != null) Hearing(voice, Modifier.padding(horizontal = Space.l, vertical = Space.s))
    if (title.isNotBlank()) extras()
}

@Composable
fun CheckRow(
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
fun RenameDialog(title: String, onRename: (String) -> Unit, onClose: () -> Unit) {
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
fun WeekDots(goal: GoalItem) {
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
