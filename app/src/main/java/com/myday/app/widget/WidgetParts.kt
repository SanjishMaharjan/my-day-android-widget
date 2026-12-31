package com.myday.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.text.format.DateFormat
import android.text.format.Formatter
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.layout.wrapContentWidth
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.myday.app.MainActivity
import com.myday.app.R
import com.myday.app.SignalReceiver
import com.myday.app.SpeakTaskActivity
import com.myday.app.Tab
import com.myday.app.domain.DayView
import com.myday.app.domain.Moment
import com.myday.app.domain.Settings
import com.myday.app.domain.ThemeChoice
import com.myday.app.domain.TimerState
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatClock
import com.myday.app.domain.formatDuration
import java.time.format.TextStyle
import java.util.Date

/*
 * The pieces all four widgets are made of. Colours come from the same tokens as the app, and text goes
 * through small layouts because Glance itself can only use system fonts.
 */

/** The theme chosen in the app. Widgets follow it, or the phone when it is "system". */
val LocalWidgetTheme = compositionLocalOf { ThemeChoice.SYSTEM }

/** On Android 12+ the home screen itself switches light and dark. Otherwise colours are fixed when drawn. */
@Composable
private fun followsSystem() =
    LocalWidgetTheme.current == ThemeChoice.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
private fun isNight(): Boolean = when (LocalWidgetTheme.current) {
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
    ThemeChoice.SYSTEM -> LocalContext.current.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

private fun Context.colorIn(@ColorRes id: Int, night: Boolean): Int {
    val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    val configuration = Configuration(resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
    }
    return createConfigurationContext(configuration).getColor(id)
}

internal enum class WidgetSurface(val auto: Int, val day: Int, val night: Int) {
    CLEAR(R.drawable.widget_clear, R.drawable.widget_clear_day, R.drawable.widget_clear_night),
    LIGHT(R.drawable.widget_light, R.drawable.widget_light_day, R.drawable.widget_light_night),
    FROSTED(R.drawable.widget_frosted, R.drawable.widget_frosted_day, R.drawable.widget_frosted_night),
    DENSE(R.drawable.widget_dense, R.drawable.widget_dense_day, R.drawable.widget_dense_night),
    SOLID(R.drawable.widget_solid, R.drawable.widget_solid_day, R.drawable.widget_solid_night),
    TILE(R.drawable.widget_tile, R.drawable.widget_tile_day, R.drawable.widget_tile_night),
    ALERT(R.drawable.widget_alert, R.drawable.widget_alert_day, R.drawable.widget_alert_night),
}

@Composable
internal fun GlanceModifier.surface(surface: WidgetSurface): GlanceModifier = background(
    ImageProvider(
        when {
            followsSystem() -> surface.auto
            isNight() -> surface.night
            else -> surface.day
        },
    ),
)

/** The sheet of glass every widget stands on, with the chosen theme and transparency. */
@Composable
internal fun WidgetGlassPane(
    settings: Settings,
    padding: Dp,
    modifier: GlanceModifier = GlanceModifier,
    content: @Composable ColumnScope.() -> Unit,
) = CompositionLocalProvider(LocalWidgetTheme provides settings.theme) {
    Column(
        modifier
            .fillMaxSize()
            .appWidgetBackground()
            .surface(WidgetSurface.valueOf(settings.widgetGlass.name))
            .cornerRadius(28.dp)
            .padding(horizontal = 12.dp, vertical = padding),
        content = content,
    )
}

/** A colour token as Glance wants it: both values at once, so the home screen can switch between them. */
@Composable
internal fun token(@ColorRes id: Int): ColorProvider {
    val context = LocalContext.current
    if (!followsSystem()) return Color(context.colorIn(id, isNight())).let { ColorProvider(day = it, night = it) }
    return ColorProvider(day = Color(context.colorIn(id, false)), night = Color(context.colorIn(id, true)))
}

internal enum class Face(val layout: Int) {
    DISPLAY(R.layout.widget_text_display),
    BODY(R.layout.widget_text_body),
    STRONG(R.layout.widget_text_strong),
}

@Composable
private fun RemoteViews.color(view: Int, @ColorRes color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && followsSystem()) {
        setColor(view, "setTextColor", color)
    } else {
        setTextColor(view, LocalContext.current.colorIn(color, isNight()))
    }
}

@Composable
internal fun WidgetText(
    text: String,
    size: Int,
    modifier: GlanceModifier = GlanceModifier.wrapContentWidth(),
    face: Face = Face.BODY,
    @ColorRes color: Int = R.color.ink,
    maxLines: Int = 1,
    struck: Boolean = false,
) {
    val views = RemoteViews(LocalContext.current.packageName, face.layout).apply {
        setTextViewText(R.id.widget_text, text)
        setTextViewTextSize(R.id.widget_text, TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        setInt(R.id.widget_text, "setMaxLines", maxLines)
        if (struck) {
            setInt(R.id.widget_text, "setPaintFlags", Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG)
        }
        color(R.id.widget_text, color)
    }
    // Without a height, Glance stretches an embedded view over everything below it on Android 12+.
    AndroidRemoteViews(views, modifier.wrapContentHeight())
}

/** Time left. While the timer runs the home screen counts down by itself, without waking My Day. */
@Composable
internal fun WidgetTimer(timer: TimerState, now: Moment, size: Int, modifier: GlanceModifier = GlanceModifier.wrapContentWidth()) {
    val left = timer.left(now)
    if (timer.status != TimerStatus.RUNNING) {
        return WidgetText(formatClock(left), size, modifier, face = Face.DISPLAY)
    }
    val views = RemoteViews(LocalContext.current.packageName, R.layout.widget_timer).apply {
        setChronometer(R.id.widget_timer, now.sinceBootMillis + left, null, true)
        setChronometerCountDown(R.id.widget_timer, true)
        setTextViewTextSize(R.id.widget_timer, TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        color(R.id.widget_timer, R.color.ink)
    }
    AndroidRemoteViews(views, modifier.wrapContentHeight())
}

@Composable
internal fun WidgetMeter(share: Float, over: Boolean = false) {
    val modifier = GlanceModifier.fillMaxWidth().height(5.dp)
    val context = LocalContext.current
    val night = isNight()
    if (followsSystem()) {
        val layout = if (over) R.layout.widget_limit_bar_over else R.layout.widget_limit_bar
        val views = RemoteViews(context.packageName, layout).apply {
            setProgressBar(R.id.widget_limit_bar, 100, (share * 100).toInt().coerceIn(0, 100), false)
        }
        return AndroidRemoteViews(views, modifier)
    }
    // Fixed colours need a picture: a progress bar takes its colours from the phone's setting.
    val bitmap = createBitmap(200, 10)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun line(color: Int, end: Float) {
        paint.color = context.colorIn(color, night)
        canvas.drawRoundRect(0f, 0f, end, 10f, 5f, 5f, paint)
    }
    line(R.color.track, 200f)
    if (share > 0) line(if (over) R.color.alert else R.color.bar, (share.coerceAtMost(1f) * 200f).coerceAtLeast(10f))
    Image(ImageProvider(bitmap), null, modifier, ContentScale.FillBounds)
}

internal fun openApp(tab: Tab = Tab.TODAY): Action = actionStartActivity<MainActivity>(
    actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_OPEN) to tab.name),
)

internal fun addTask(): Action = actionStartActivity<MainActivity>(
    actionParametersOf(ActionParameters.Key<Boolean>(MainActivity.EXTRA_ADD_TASK) to true),
)

/** Opens a small window that listens at once. A task can be typed there as well. */
internal fun speakTask(): Action = actionStartActivity<SpeakTaskActivity>()

/** The day the numbers belong to, so a widget waiting for its midnight refresh never lies. */
@Composable
internal fun WidgetHeader(day: DayView, wide: Boolean, tab: Tab = Tab.TODAY, add: Boolean = true) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val name = day.date.dayOfWeek.getDisplayName(if (wide) TextStyle.FULL else TextStyle.SHORT, locale)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().padding(start = 4.dp).clickable(openApp(tab))) {
            WidgetText(name, 20, face = Face.DISPLAY)
            if (wide) {
                val status = when {
                    day.refreshing -> context.getString(R.string.refreshing)
                    day.usage != null -> context.getString(
                        R.string.updated_at,
                        DateFormat.getTimeFormat(context).format(Date(day.usage.takenAtMillis)),
                    )
                    else -> null
                }
                if (status != null) WidgetText(status, 12, color = R.color.ink_muted)
            }
        }
        val width = if (!wide) 32.dp else if (add) 37.dp else 44.dp
        if (add) IconButton(R.drawable.ic_mic, R.string.speak_task, speakTask(), width)
        // There is no room for both in a narrow widget.
        if (add && wide) IconButton(R.drawable.ic_add, R.string.add_task, addTask(), width)
        IconButton(R.drawable.ic_refresh, R.string.refresh, actionRunCallback<RefreshAction>(), width)
    }
}

@Composable
internal fun IconButton(icon: Int, description: Int, onClick: Action, width: Dp = 44.dp) {
    Box(
        GlanceModifier.size(width = width, height = 40.dp).cornerRadius(20.dp).clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(icon),
            contentDescription = LocalContext.current.getString(description),
            modifier = GlanceModifier.size(22.dp),
            colorFilter = ColorFilter.tint(token(R.color.accent)),
        )
    }
}


/** Start, pause or resume, and stop while a session is under way. */
@Composable
internal fun TimerButtons(timer: TimerState) {
    fun send(command: String) = actionRunCallback<TimerAction>(actionParametersOf(Command to command))
    Row {
        when (timer.status) {
            TimerStatus.IDLE -> IconButton(R.drawable.ic_play, R.string.start, send(SignalReceiver.TIMER_START))
            TimerStatus.RUNNING -> IconButton(R.drawable.ic_pause, R.string.pause, send(SignalReceiver.TIMER_PAUSE))
            TimerStatus.PAUSED -> IconButton(R.drawable.ic_play, R.string.resume, send(SignalReceiver.TIMER_RESUME))
        }
        if (timer.status != TimerStatus.IDLE) {
            IconButton(R.drawable.ic_stop, R.string.stop, send(SignalReceiver.TIMER_STOP))
        }
    }
}

@Composable
internal fun AccessMessage(roomy: Boolean) {
    val context = LocalContext.current
    Column(
        GlanceModifier
            .fillMaxWidth()
            .surface(WidgetSurface.ALERT)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .clickable(openApp(Tab.USAGE)),
    ) {
        WidgetText(context.getString(R.string.widget_access_title), 13, face = Face.STRONG, maxLines = 2)
        if (roomy) WidgetText(context.getString(R.string.widget_access_body), 12, maxLines = 3)
    }
}

internal class Stat(val label: String, val value: String, val limit: String?, val share: Float?) {
    val over get() = share != null && share > 1f
}

@Composable
internal fun stats(day: DayView): List<Stat> {
    val context = LocalContext.current
    fun stat(label: Int, value: Long?, limit: Long?, format: (Long) -> String): Stat {
        val left = if (value == null || limit == null) null else limit - value
        return Stat(
            label = context.getString(label),
            value = value?.let(format) ?: context.getString(R.string.no_value),
            limit = left?.let {
                if (it < 0) context.getString(R.string.over_limit, format(-it))
                else context.getString(R.string.left_of_limit, format(it))
            },
            share = if (value == null || limit == null) null else value.toFloat() / limit,
        )
    }
    val bytes = { value: Long -> Formatter.formatShortFileSize(context, value) }
    return listOf(
        stat(R.string.mobile_data, day.usage?.mobileBytes, day.settings.mobileLimitBytes, bytes),
        stat(R.string.screen_time, day.usage?.screenMillis, day.settings.screenLimitMillis, ::formatDuration),
        stat(R.string.wifi, day.usage?.wifiBytes, null, bytes),
    )
}

@Composable
internal fun StatRow(day: DayView, meters: Boolean) {
    val stats = stats(day)
    val showLimits = meters && stats.any { it.share != null }
    Row(GlanceModifier.fillMaxWidth().clickable(openApp(Tab.USAGE))) {
        stats.forEachIndexed { index, stat ->
            if (index > 0) Spacer(GlanceModifier.width(6.dp))
            Column(
                GlanceModifier
                    .defaultWeight()
                    .surface(WidgetSurface.TILE)
                    .padding(horizontal = if (meters) 8.dp else 5.dp, vertical = if (meters) 8.dp else 4.dp),
            ) {
                WidgetText(stat.value, if (meters) 17 else 15, face = Face.DISPLAY, color = if (stat.over) R.color.alert else R.color.ink)
                WidgetText(stat.label, 11, color = R.color.ink_muted)
                if (showLimits) {
                    // Every tile keeps the space, so the three stay the same height.
                    Spacer(GlanceModifier.height(5.dp))
                    if (stat.share == null) {
                        Spacer(GlanceModifier.height(5.dp))
                    } else {
                        WidgetMeter(stat.share, stat.over)
                    }
                    Spacer(GlanceModifier.height(3.dp))
                    WidgetText(stat.limit ?: " ", 11, color = if (stat.over) R.color.alert else R.color.ink_muted)
                }
            }
        }
    }
}

@Composable
internal fun StatLines(day: DayView) {
    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp(Tab.USAGE))) {
        stats(day).forEach { stat ->
            Row(GlanceModifier.fillMaxWidth()) {
                WidgetText(stat.label, 11, GlanceModifier.defaultWeight(), color = R.color.ink_muted)
                WidgetText(stat.value, 11, face = Face.STRONG, color = if (stat.over) R.color.alert else R.color.ink)
            }
        }
    }
}

@Composable
internal fun SectionTitle(label: Int, done: Int, all: Int) {
    val context = LocalContext.current
    Row(
        GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WidgetText(context.getString(label), 16, GlanceModifier.defaultWeight(), face = Face.DISPLAY)
        if (all > 0) {
            WidgetText(context.getString(R.string.count_done, done, all), 12, face = Face.STRONG, color = R.color.ink_muted)
        }
    }
}

@Composable
internal fun EmptyLine(message: Int, onClick: Action) {
    Box(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).clickable(onClick)) {
        WidgetText(LocalContext.current.getString(message), 13, color = R.color.ink_muted, maxLines = 3)
    }
}

@Composable
internal fun CheckRow(
    title: String,
    done: Boolean,
    onToggle: Action,
    note: String? = null,
    starred: Boolean = false,
    maxLines: Int = 2,
    vertical: Dp = 9.dp,
) {
    val spoken = LocalContext.current.getString(if (done) R.string.done_item else R.string.open_item, title)
    Row(
        GlanceModifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = vertical)
            .clickable(onToggle)
            .semantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            ImageProvider(if (done) R.drawable.ic_done else R.drawable.ic_ring),
            contentDescription = null,
            modifier = GlanceModifier.size(24.dp),
            colorFilter = ColorFilter.tint(token(if (done) R.color.accent else R.color.ink_muted)),
        )
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            WidgetText(title, 14, color = if (done) R.color.ink_muted else R.color.ink, maxLines = maxLines, struck = done)
            if (note != null) WidgetText(note, 11, color = R.color.ink_muted)
        }
        if (starred) {
            Image(
                ImageProvider(R.drawable.ic_star),
                contentDescription = LocalContext.current.getString(R.string.important),
                modifier = GlanceModifier.size(16.dp),
                colorFilter = ColorFilter.tint(token(R.color.accent)),
            )
        }
    }
}
