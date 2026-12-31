package com.myday.app.ui

import android.Manifest
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.myday.app.R
import com.myday.app.design.Day
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Note
import com.myday.app.design.QuietButton
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.myDay
import com.myday.app.openNotificationSettings

/** The panes of a screen: one column on a phone, two side by side where there is room. */
@Composable
fun Panes(
    state: LazyStaggeredGridState,
    padding: PaddingValues,
    content: LazyStaggeredGridScope.() -> Unit,
) = LazyVerticalStaggeredGrid(
    columns = StaggeredGridCells.Adaptive(340.dp),
    modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
    state = state,
    contentPadding = padding,
    verticalItemSpacing = Space.m,
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    content = content,
)

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) = Row(
    modifier.padding(start = Space.xs, top = Space.l, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (onBack != null) GlassIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack)
    Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.day, color = Day.colors.ink)
}

@Composable
fun formatBytes(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
fun SwitchRow(
    label: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
) = Row(
    modifier
        .clip(Shape.tile)
        .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Space.m),
) {
    Column(Modifier.weight(1f)) {
        Text(label, style = Type.body, color = Day.colors.ink)
        if (help != null) Note(help)
    }
    Switch(checked = on, onCheckedChange = null)
}

/** Asks for the notification permission where Android has one, and only when it is missing. */
class NotificationAccess(val allowed: Boolean, val ask: () -> Unit)

@Composable
fun rememberNotificationAccess(channel: String): NotificationAccess {
    val notifier = LocalContext.current.myDay.notifier
    var allowed by remember { mutableStateOf(notifier.allowed(channel)) }
    LifecycleResumeEffect(channel) {
        allowed = notifier.allowed(channel)
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = notifier.allowed(channel)
    }
    return NotificationAccess(allowed) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifier.allowed(channel)) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** A switch for something that needs notifications, with a way out when the phone blocks them. */
@Composable
fun NotificationSwitch(
    label: String,
    help: String,
    on: Boolean,
    channel: String,
    onChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val access = rememberNotificationAccess(channel)
    SwitchRow(
        label, on,
        onChange = {
            onChange(it)
            if (it) access.ask()
        },
        help = help,
    )
    if (on && !access.allowed) {
        Note(stringResource(R.string.notifications_blocked), Modifier.padding(vertical = Space.s), Day.colors.alert)
        QuietButton(stringResource(R.string.notification_settings), { openNotificationSettings(context) })
    }
}

/** A value with − and + beside it. [steps] is every value it can take. */
@Composable
fun <T> StepRow(label: String, value: T, steps: List<T>, format: @Composable (T) -> String, onChange: (T) -> Unit) {
    // A value between two steps, from a backup for example, moves to the nearest one by position.
    val index = steps.indexOf(value).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = Space.s)) {
            Text(format(value), style = Type.figureSmall, color = Day.colors.ink)
            Note(label)
        }
        GlassIconButton(
            R.drawable.ic_remove, stringResource(R.string.lower, label), { onChange(steps[index - 1]) },
            enabled = index > 0,
        )
        GlassIconButton(
            R.drawable.ic_add, stringResource(R.string.raise, label), { onChange(steps[index + 1]) },
            enabled = index < steps.lastIndex,
        )
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onClose: () -> Unit) =
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onClose()
                },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        shape = Shape.pane,
    )
