package com.myday.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.os.Build
import android.text.format.DateFormat
import android.text.format.Formatter
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class MyDayWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = DayRepository(context).today
        val initial = today.first()
        provideContent {
            val day by today.collectAsState(initial)
            WidgetContent(day)
        }
    }

    companion object {
        val SMALL = DpSize(130.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val TALL = DpSize(130.dp, 220.dp)
        val LARGE = DpSize(250.dp, 220.dp)
    }
}

class MyDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MyDayWidget()

    // Also runs after a restart and after an app update.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        RefreshWork.start(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // Limit warnings may still need it. This is one small file read.
        runBlocking { RefreshWork.sync(context) }
    }

    companion object {
        fun isPlaced(context: Context): Boolean = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, MyDayWidgetReceiver::class.java)).isNotEmpty()
    }
}

// ---- Actions ----

// "done" is the opposite of what the user saw, not of what is saved. So a tap on a widget that has not
// yet been redrawn after midnight unticks a goal instead of ticking it for the new day.
private val ItemId = ActionParameters.Key<String>("item-id")
private val Done = ActionParameters.Key<Boolean>("done")

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repository = DayRepository(context)
        repository.edit { it.copy(refreshing = true) }
        repository.refresh()
    }
}

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val done = parameters[Done] ?: return
        DayRepository(context).edit { it.setTaskDone(id, done, LocalDate.now()) }
    }
}

class ToggleGoalAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val done = parameters[Done] ?: return
        DayRepository(context).edit { it.setGoalDone(id, done, LocalDate.now()) }
    }
}

private fun openApp(): Action = actionStartActivity<MainActivity>()

private fun addTask(): Action = actionStartActivity<MainActivity>(
    actionParametersOf(ActionParameters.Key<Boolean>(MainActivity.EXTRA_ADD_TASK) to true),
)

// ---- Surfaces and text ----

private enum class WidgetSurface(val auto: Int, val day: Int, val night: Int) {
    CLEAR(R.drawable.widget_clear, R.drawable.widget_clear_day, R.drawable.widget_clear_night),
    FROSTED(R.drawable.widget_frosted, R.drawable.widget_frosted_day, R.drawable.widget_frosted_night),
    SOLID(R.drawable.widget_solid, R.drawable.widget_solid_day, R.drawable.widget_solid_night),
    TILE(R.drawable.widget_tile, R.drawable.widget_tile_day, R.drawable.widget_tile_night),
    ALERT(R.drawable.widget_alert, R.drawable.widget_alert_day, R.drawable.widget_alert_night),
}

private fun Context.isNight() =
    resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/**
 * From Android 12 the home screen itself picks light or dark. Before that, text colours are fixed when the
 * widget is drawn, so the surface is fixed with them; otherwise the two could disagree until a refresh.
 */
@Composable
private fun GlanceModifier.surface(surface: WidgetSurface): GlanceModifier {
    val drawable = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> surface.auto
        LocalContext.current.isNight() -> surface.night
        else -> surface.day
    }
    return background(ImageProvider(drawable))
}

/** A colour token as Glance wants it: both values at once, so the home screen can switch between them. */
@Composable
private fun dayNight(@ColorRes id: Int): ColorProvider {
    val context = LocalContext.current
    fun value(mode: Int): Color {
        val configuration = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
        }
        return Color(context.createConfigurationContext(configuration).getColor(id))
    }
    return ColorProvider(day = value(Configuration.UI_MODE_NIGHT_NO), night = value(Configuration.UI_MODE_NIGHT_YES))
}

private fun dayName(context: Context, date: LocalDate, style: TextStyle): String =
    date.dayOfWeek.getDisplayName(style, context.resources.configuration.locales[0])

private enum class Face(val layout: Int) {
    DISPLAY(R.layout.widget_text_display),
    BODY(R.layout.widget_text_body),
    STRONG(R.layout.widget_text_strong),
}

@Composable
private fun WidgetText(
    text: String,
    size: Int,
    modifier: GlanceModifier = GlanceModifier.wrapContentWidth(),
    face: Face = Face.BODY,
    @ColorRes color: Int = R.color.ink,
    maxLines: Int = 1,
    struck: Boolean = false,
) {
    val context = LocalContext.current
    val views = RemoteViews(context.packageName, face.layout).apply {
        setTextViewText(R.id.widget_text, text)
        setTextViewTextSize(R.id.widget_text, TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        setInt(R.id.widget_text, "setMaxLines", maxLines)
        if (struck) {
            setInt(R.id.widget_text, "setPaintFlags", Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setColor(R.id.widget_text, "setTextColor", color)
        } else {
            setTextColor(R.id.widget_text, context.getColor(color))
        }
    }
    // Without a height, Glance stretches an embedded view over everything below it on Android 12+.
    AndroidRemoteViews(views, modifier.wrapContentHeight())
}

/** Glance's own progress bar ignores colours before Android 12, so this brings its own drawables. */
@Composable
private fun LimitBar(share: Float, over: Boolean) {
    val layout = if (over) R.layout.widget_limit_bar_over else R.layout.widget_limit_bar
    val views = RemoteViews(LocalContext.current.packageName, layout).apply {
        setProgressBar(R.id.widget_limit_bar, 100, (share * 100).toInt().coerceIn(0, 100), false)
    }
    AndroidRemoteViews(views, GlanceModifier.fillMaxWidth().height(5.dp))
}

// ---- Layout ----

@Composable
private fun WidgetContent(day: DayView) {
    val size = LocalSize.current
    val wide = size.width >= MyDayWidget.WIDE.width
    val tall = size.height >= MyDayWidget.TALL.height
    val glass = when (day.settings.widgetGlass) {
        WidgetGlass.CLEAR -> WidgetSurface.CLEAR
        WidgetGlass.FROSTED -> WidgetSurface.FROSTED
        WidgetGlass.SOLID -> WidgetSurface.SOLID
    }

    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .surface(glass)
            .cornerRadius(28.dp)
            .padding(start = 12.dp, end = 12.dp, top = if (tall) 8.dp else 4.dp, bottom = if (tall) 10.dp else 8.dp),
    ) {
        Header(day, wide)
        if (tall) Spacer(GlanceModifier.height(6.dp))
        when {
            day.usage?.accessGranted == false -> AccessMessage(roomy = wide || tall)
            wide -> StatRow(day, meters = tall)
            else -> StatLines(day)
        }
        if (tall) {
            Spacer(GlanceModifier.height(4.dp))
            Lists(day)
        } else {
            Spacer(GlanceModifier.defaultWeight())
            Counts(day)
        }
    }
}

@Composable
private fun Header(day: DayView, wide: Boolean) {
    val context = LocalContext.current
    // The day the numbers belong to, so a widget waiting for its midnight refresh never lies.
    val date = day.usage?.let { Instant.ofEpochMilli(it.takenAtMillis).atZone(ZoneId.systemDefault()).toLocalDate() }
        ?: LocalDate.now()
    val name = dayName(context, date, if (wide) TextStyle.FULL else TextStyle.SHORT)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().padding(start = 4.dp).clickable(openApp())) {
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
        IconButton(R.drawable.ic_add, R.string.add_task, addTask(), narrow = !wide)
        IconButton(R.drawable.ic_refresh, R.string.refresh, actionRunCallback<RefreshAction>(), narrow = !wide)
    }
}

@Composable
private fun IconButton(icon: Int, description: Int, onClick: Action, narrow: Boolean) {
    Box(
        GlanceModifier.size(width = if (narrow) 32.dp else 44.dp, height = 40.dp).cornerRadius(20.dp).clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(icon),
            contentDescription = LocalContext.current.getString(description),
            modifier = GlanceModifier.size(22.dp),
            colorFilter = ColorFilter.tint(dayNight(R.color.accent)),
        )
    }
}

@Composable
private fun AccessMessage(roomy: Boolean) {
    val context = LocalContext.current
    Column(
        GlanceModifier
            .fillMaxWidth()
            .surface(WidgetSurface.ALERT)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .clickable(openApp()),
    ) {
        WidgetText(context.getString(R.string.widget_access_title), 13, face = Face.STRONG, maxLines = 2)
        if (roomy) WidgetText(context.getString(R.string.widget_access_body), 12, maxLines = 3)
    }
}

private class Stat(val label: String, val value: String, val limit: String?, val share: Float?) {
    val over get() = share != null && share > 1f
}

@Composable
private fun stats(day: DayView): List<Stat> {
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
private fun StatRow(day: DayView, meters: Boolean) {
    val stats = stats(day)
    val showLimits = meters && stats.any { it.share != null }
    Row(GlanceModifier.fillMaxWidth().clickable(openApp())) {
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
                        LimitBar(stat.share, stat.over)
                    }
                    Spacer(GlanceModifier.height(3.dp))
                    WidgetText(stat.limit ?: " ", 11, color = if (stat.over) R.color.alert else R.color.ink_muted)
                }
            }
        }
    }
}

@Composable
private fun StatLines(day: DayView) {
    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp())) {
        stats(day).forEach { stat ->
            Row(GlanceModifier.fillMaxWidth()) {
                WidgetText(stat.label, 11, GlanceModifier.defaultWeight(), color = R.color.ink_muted)
                WidgetText(stat.value, 11, face = Face.STRONG, color = if (stat.over) R.color.alert else R.color.ink)
            }
        }
    }
}

@Composable
private fun Counts(day: DayView) {
    val context = LocalContext.current
    fun line(label: Int, done: Int, all: Int) =
        "${context.getString(label)} ${context.getString(R.string.count_done, done, all)}"
    Row(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp())) {
        WidgetText(
            line(R.string.todo, day.tasks.count { it.done }, day.tasks.size),
            11,
            GlanceModifier.defaultWeight(),
            face = Face.STRONG,
        )
        WidgetText(line(R.string.goals, day.goals.count { it.done }, day.goals.size), 11, face = Face.STRONG)
    }
}

@Composable
private fun Lists(day: DayView) {
    val context = LocalContext.current
    LazyColumn(GlanceModifier.fillMaxSize()) {
        item { SectionTitle(R.string.todo, day.tasks.count { it.done }, day.tasks.size) }
        if (day.tasks.isEmpty()) item { EmptyLine(R.string.no_tasks, addTask()) }
        items(day.tasks) { task ->
            CheckRow(
                title = task.title,
                done = task.done,
                note = if (task.carriedOver && !task.done) context.getString(R.string.carried_over) else null,
                starred = task.important && !task.done,
                onToggle = actionRunCallback<ToggleTaskAction>(actionParametersOf(ItemId to task.id, Done to !task.done)),
            )
        }
        item { SectionTitle(R.string.goals, day.goals.count { it.done }, day.goals.size) }
        if (day.goals.isEmpty()) item { EmptyLine(R.string.no_goals, openApp()) }
        items(day.goals) { goal ->
            CheckRow(
                title = goal.title,
                done = goal.done,
                note = if (goal.streak > 1) {
                    context.resources.getQuantityString(R.plurals.streak, goal.streak, goal.streak)
                } else {
                    null
                },
                starred = false,
                onToggle = actionRunCallback<ToggleGoalAction>(actionParametersOf(ItemId to goal.id, Done to !goal.done)),
            )
        }
        item { Spacer(GlanceModifier.height(14.dp)) }
    }
}

@Composable
private fun SectionTitle(label: Int, done: Int, all: Int) {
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
private fun EmptyLine(message: Int, onClick: Action) {
    Box(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).clickable(onClick)) {
        WidgetText(LocalContext.current.getString(message), 13, color = R.color.ink_muted, maxLines = 3)
    }
}

@Composable
private fun CheckRow(title: String, done: Boolean, note: String?, starred: Boolean, onToggle: Action) {
    val spoken = LocalContext.current.getString(if (done) R.string.done_item else R.string.open_item, title)
    Row(
        GlanceModifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 9.dp)
            .clickable(onToggle)
            .semantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            ImageProvider(if (done) R.drawable.ic_done else R.drawable.ic_ring),
            contentDescription = null,
            modifier = GlanceModifier.size(24.dp),
            colorFilter = ColorFilter.tint(dayNight(if (done) R.color.accent else R.color.ink_muted)),
        )
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            WidgetText(title, 14, color = if (done) R.color.ink_muted else R.color.ink, maxLines = 2, struck = done)
            if (note != null) WidgetText(note, 11, color = R.color.ink_muted)
        }
        if (starred) {
            Image(
                ImageProvider(R.drawable.ic_star),
                contentDescription = LocalContext.current.getString(R.string.important),
                modifier = GlanceModifier.size(16.dp),
                colorFilter = ColorFilter.tint(dayNight(R.color.accent)),
            )
        }
    }
}
