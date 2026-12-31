package com.myday.app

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import kotlinx.coroutines.launch

private const val MB = 1_000_000L
private const val HALF_HOUR = 30 * 60_000L

/** The steps a limit moves through. Null is "off". */
val MobileLimits: List<Long?> =
    listOf(null, 50, 100, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000, 7500, 10_000).map { it?.times(MB) }
val ScreenLimits: List<Long?> = listOf(null) + (1..24).map { it * HALF_HOUR }

@Composable
fun SettingsScreen(
    settings: Settings,
    repository: DayRepository,
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun set(change: (Settings) -> Settings) {
        scope.launch { repository.edit { it.copy(settings = change(it.settings)) } }
    }

    LazyColumn(
        modifier.fillMaxSize(),
        state = list,
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        item { ScreenTitle(R.string.tab_settings) }
        item {
            Pane {
                PaneTitle(stringResource(R.string.limits))
                Reading(stringResource(R.string.limits_help), Modifier.padding(top = Space.xs, bottom = Space.s))
                LimitRow(
                    stringResource(R.string.mobile_data),
                    settings.mobileLimitBytes,
                    MobileLimits,
                    { Formatter.formatShortFileSize(context, it) },
                ) { limit -> set { it.copy(mobileLimitBytes = limit) } }
                LimitRow(
                    stringResource(R.string.screen_time),
                    settings.screenLimitMillis,
                    ScreenLimits,
                    ::formatDuration,
                ) { limit -> set { it.copy(screenLimitMillis = limit) } }
                WarningsRow(settings) { on ->
                    scope.launch {
                        repository.edit { it.copy(settings = it.settings.copy(limitWarnings = on)) }
                        RefreshWork.sync(context)
                    }
                }
            }
        }
        item {
            Pane {
                PaneTitle(stringResource(R.string.widget_glass))
                Reading(stringResource(R.string.widget_glass_help), Modifier.padding(top = Space.xs, bottom = Space.m))
                Choice(
                    listOf(
                        WidgetGlass.CLEAR to stringResource(R.string.glass_clear),
                        WidgetGlass.FROSTED to stringResource(R.string.glass_frosted),
                        WidgetGlass.SOLID to stringResource(R.string.glass_solid),
                    ),
                    settings.widgetGlass,
                    { glass -> set { it.copy(widgetGlass = glass) } },
                )
            }
        }
        item {
            Pane {
                PaneTitle(stringResource(R.string.privacy))
                Reading(stringResource(R.string.privacy_body), Modifier.padding(top = Space.xs))
            }
        }
    }
}

@Composable
private fun WarningsRow(settings: Settings, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val notifier = remember { LimitNotifier(context) }
    var allowed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        allowed = notifier.allowed()
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = notifier.allowed()
    }
    val on = settings.limitWarnings

    Row(
        Modifier
            .padding(top = Space.s)
            .clip(Shape.tile)
            .toggleable(value = on, role = Role.Switch) { turnOn ->
                onChange(turnOn)
                if (turnOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifier.allowed()) {
                    ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            .padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.limit_warnings), style = Type.body, color = Day.colors.ink)
            Note(stringResource(R.string.limit_warnings_help))
        }
        Switch(checked = on, onCheckedChange = null)
    }
    if (on && !allowed) {
        Note(stringResource(R.string.warnings_blocked), Modifier.padding(vertical = Space.s), Day.colors.alert)
        QuietButton(stringResource(R.string.notification_settings), { openNotificationSettings(context) })
    } else if (on && settings.mobileLimitBytes == null && settings.screenLimitMillis == null) {
        Note(stringResource(R.string.warnings_need_limit), Modifier.padding(top = Space.xs))
    }
}

@Composable
private fun LimitRow(
    label: String,
    value: Long?,
    steps: List<Long?>,
    format: (Long) -> String,
    onChange: (Long?) -> Unit,
) {
    val index = steps.indexOf(value).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = Space.s)) {
            Text(value?.let(format) ?: stringResource(R.string.off), style = Type.figureSmall, color = Day.colors.ink)
            Note(label)
        }
        GlassIconButton(
            R.drawable.ic_remove,
            stringResource(R.string.lower, label),
            { onChange(steps[index - 1]) },
            enabled = index > 0,
        )
        GlassIconButton(
            R.drawable.ic_add,
            stringResource(R.string.raise, label),
            { onChange(steps[index + 1]) },
            enabled = index < steps.lastIndex,
        )
    }
}
