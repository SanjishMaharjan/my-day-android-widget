package com.myday.app

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.ACTION_SETTINGS
import android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.design.Day
import com.myday.app.design.MyDayTheme
import com.myday.app.design.Shape
import com.myday.app.design.SkyBackdrop
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.design.floatingGlass
import com.myday.app.design.skyAt
import com.myday.app.domain.Settings
import com.myday.app.ui.DayViewModel
import com.myday.app.ui.EditHabitPage
import com.myday.app.ui.EditNotePage
import com.myday.app.ui.FocusScreen
import com.myday.app.ui.FocusViewModel
import com.myday.app.ui.HabitPage
import com.myday.app.ui.HabitsPage
import com.myday.app.ui.HabitsViewModel
import com.myday.app.ui.NotesPage
import com.myday.app.ui.NotesViewModel
import com.myday.app.ui.Page
import com.myday.app.ui.PagesSaver
import com.myday.app.ui.ReportsScreen
import com.myday.app.ui.ReportsViewModel
import com.myday.app.ui.SettingsScreen
import com.myday.app.ui.TodayScreen
import com.myday.app.ui.UsageScreen
import com.myday.app.ui.UsageViewModel
import com.myday.app.ui.myDayViewModel
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var quickAdd by mutableStateOf(false)
    private var openTab by mutableStateOf<Tab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opens the database and reads the day while the screen is still being set up.
        myDay.run { scope.launch(Dispatchers.Default) { store.today.first() } }
        enableEdgeToEdge()
        if (savedInstanceState == null) follow(intent)
        setContent {
            MyDayApp(
                quickAdd = quickAdd,
                onQuickAddShown = { quickAdd = false },
                openTab = openTab,
                onTabOpened = { openTab = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        quickAdd = intent.getBooleanExtra(EXTRA_ADD_TASK, false)
        val name = intent.getStringExtra(EXTRA_OPEN)
        openTab = Tab.entries.firstOrNull { it.name == name }
    }

    companion object {
        const val EXTRA_ADD_TASK = "add-task"
        const val EXTRA_OPEN = "open"
    }
}

/** [fixedTime] stops the clock, for pictures and tests. */
@Composable
fun MyDayApp(
    quickAdd: Boolean = false,
    onQuickAddShown: () -> Unit = {},
    openTab: Tab? = null,
    onTabOpened: () -> Unit = {},
    fixedTime: LocalDateTime? = null,
) {
    val context = LocalContext.current
    val vm = myDayViewModel { DayViewModel(it) }
    val day by vm.day.collectAsStateWithLifecycle()
    val clock by vm.now.collectAsStateWithLifecycle()
    val now = fixedTime ?: clock
    val settings = day?.settings ?: Settings()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var pages by rememberSaveable(stateSaver = PagesSaver) { mutableStateOf(emptyList()) }
    var widgetPlaced by remember { mutableStateOf(true) }
    val snackbar = remember { SnackbarHostState() }

    // Runs on opening the app and on coming back from Settings, so a new permission shows at once.
    // It waits for the first screen, which it would only slow down.
    val shown = day != null
    LifecycleResumeEffect(shown) {
        if (shown) vm.act {
            widgetPlaced = anyWidgetPlaced(context)
            focus.recover()
            reminders.sync()
            RefreshWork.sync(context)
            usage.refresh()
        }
        onPauseOrDispose { }
    }
    LaunchedEffect(quickAdd) {
        if (quickAdd) {
            tab = Tab.TODAY
            pages = emptyList()
        }
    }
    LaunchedEffect(openTab) {
        if (openTab != null) {
            tab = openTab
            pages = emptyList()
            onTabOpened()
        }
    }
    val resources = LocalResources.current
    LaunchedEffect(vm) {
        // A new deletion replaces the message of the last one instead of waiting behind it.
        vm.deleted.collectLatest { deleted ->
            val result = snackbar.showSnackbar(
                resources.getString(R.string.deleted, deleted.title.take(40)),
                resources.getString(R.string.undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) vm.act { plan.restore(deleted) }
        }
    }
    fun open(page: Page) {
        pages = pages + page
    }
    fun back() {
        pages = pages.dropLast(1)
    }
    BackHandler(pages.isNotEmpty()) { back() }
    BackHandler(pages.isEmpty() && tab != Tab.TODAY) { tab = Tab.TODAY }

    MyDayTheme(settings.theme, settings.appGlass) {
        StatusBarIcons(dark = !Day.colors.dark)
        val lists = Tab.entries.associateWith { key(it) { rememberLazyStaggeredGridState() } }
        val bars = WindowInsets.systemBars.asPaddingValues()
        val padding = PaddingValues(
            start = Space.l,
            end = Space.l,
            top = bars.calculateTopPadding() + Space.s,
            bottom = bars.calculateBottomPadding() + 104.dp, // Clear of the floating tab bar.
        )

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                SkyBackdrop(skyAt(now.toLocalTime(), Day.colors.dark)) {
                    // Nothing is drawn until the data is there, rather than an empty day that fills up.
                    if (day != null) {
                        AnimatedContent(
                            tab to pages.lastOrNull(),
                            Modifier.fillMaxSize().imePadding(),
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) },
                            contentAlignment = Alignment.TopCenter,
                            label = "screen",
                        ) { (shownTab, page) ->
                            val view = day ?: return@AnimatedContent
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                if (page == null) {
                                    val state = lists.getValue(shownTab)
                                    when (shownTab) {
                                        Tab.TODAY -> TodayScreen(
                                            view, now, vm, state, padding, widgetPlaced, quickAdd, onQuickAddShown,
                                            onOpen = ::open, onTab = { tab = it },
                                        )
                                        Tab.USAGE -> UsageScreen(view, myDayViewModel { UsageViewModel(it) }, state, padding)
                                        Tab.FOCUS -> FocusScreen(view, myDayViewModel { FocusViewModel(it) }, state, padding)
                                        Tab.REPORTS ->
                                            ReportsScreen(view.settings, myDayViewModel { ReportsViewModel(it) }, state, padding)
                                        Tab.SETTINGS -> SettingsScreen(view.settings, vm, state, padding)
                                    }
                                } else {
                                    val habits = myDayViewModel { HabitsViewModel(it) }
                                    when (page) {
                                        Page.Habits -> HabitsPage(habits, padding, ::open, ::back)
                                        is Page.Habit -> HabitPage(page.id, habits, vm, padding, ::open, ::back)
                                        Page.Notes ->
                                            NotesPage(myDayViewModel { NotesViewModel(it) }, padding, ::open, ::back)
                                        is Page.EditNote -> EditNotePage(
                                            page.id, page.speak, myDayViewModel { NotesViewModel(it) }, vm, padding, ::back,
                                        )
                                        is Page.EditHabit -> EditHabitPage(page.id, habits, padding, ::back)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.m),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                SnackbarHost(snackbar)
                Row(
                    Modifier
                        .widthIn(max = 480.dp)
                        .floatingGlass(Shape.control)
                        .padding(Space.xs)
                        .selectableGroup(),
                ) {
                    for (entry in Tab.entries) {
                        TabItem(entry, entry == tab, Modifier.weight(1f)) {
                            tab = entry
                            pages = emptyList()
                        }
                    }
                }
            }
        }
    }
}

/** The theme can differ from the phone's, so the clock and icons at the top must follow the app. */
@Composable
private fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val color by animateColorAsState(if (selected) Day.colors.accent else Day.colors.inkMuted, label = "tab")
    val fill by animateColorAsState(if (selected) Day.colors.track else Color.Transparent, label = "tab fill")
    Column(
        modifier
            .clip(Shape.control)
            .background(fill)
            .selectable(selected = selected, role = Role.Tab, onClick = onSelect)
            .padding(horizontal = 5.dp, vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(tab.icon), null, Modifier.size(24.dp), tint = color)
        Text(
            stringResource(tab.label), style = Type.note, color = color, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(9.sp, Type.note.fontSize, 0.5.sp),
        )
    }
}

fun openUsageAccess(context: Context) {
    // Many phones open My Day's own switch when given the package; the rest need the plain list.
    val direct = Intent(ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    try {
        context.startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(ACTION_SETTINGS))
        }
    }
}

fun openNotificationSettings(context: Context) = context.startActivity(
    Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName),
)

fun openAppInfo(context: Context) = context.startActivity(
    Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
)

/** Not every home screen can do this; then the user adds it with a long press, as the README explains. */
fun requestWidget(context: Context, receiver: Class<out WidgetReceiver>) {
    val manager = AppWidgetManager.getInstance(context)
    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(ComponentName(context, receiver), null, null)
    } else {
        Toast.makeText(context, R.string.widget_by_hand, Toast.LENGTH_LONG).show()
    }
}
