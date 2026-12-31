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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.design.Day
import com.myday.app.design.MyDayTheme
import com.myday.app.design.Shape
import com.myday.app.design.SkyBackdrop
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.design.floatingGlass
import com.myday.app.design.glassSource
import com.myday.app.design.skyAt
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var quickAdd by mutableStateOf(false)
    private var openUsage by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) follow(intent)
        setContent {
            MyDayTheme {
                MyDayApp(
                    quickAdd = quickAdd,
                    onQuickAddShown = { quickAdd = false },
                    openUsage = openUsage,
                    onUsageOpened = { openUsage = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        quickAdd = intent.getBooleanExtra(EXTRA_ADD_TASK, false)
        openUsage = intent.getBooleanExtra(EXTRA_OPEN_USAGE, false)
    }

    companion object {
        const val EXTRA_ADD_TASK = "add-task"
        const val EXTRA_OPEN_USAGE = "open-usage"
    }
}

enum class Tab(val label: Int, val icon: Int) {
    TODAY(R.string.tab_today, R.drawable.ic_today),
    USAGE(R.string.tab_usage, R.drawable.ic_usage),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings),
}

/** [fixedTime] stops the clock, for pictures and tests. */
@Composable
fun MyDayApp(
    quickAdd: Boolean = false,
    onQuickAddShown: () -> Unit = {},
    openUsage: Boolean = false,
    onUsageOpened: () -> Unit = {},
    fixedTime: LocalDateTime? = null,
) {
    val context = LocalContext.current
    val repository = remember { DayRepository(context) }
    val scope = rememberCoroutineScope()
    val day by repository.today.collectAsStateWithLifecycle(initialValue = null)
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var widgetPlaced by remember { mutableStateOf(true) }
    var now by remember { mutableStateOf(fixedTime ?: LocalDateTime.now()) }
    val snackbar = remember { SnackbarHostState() }

    // Runs on opening the app and on coming back from Settings, so a new permission shows at once.
    LifecycleResumeEffect(Unit) {
        widgetPlaced = MyDayWidgetReceiver.isPlaced(context)
        val job = scope.launch {
            RefreshWork.sync(context)
            repository.refresh()
            while (fixedTime == null) {
                now = LocalDateTime.now()
                delay(60_000)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    LaunchedEffect(quickAdd) { if (quickAdd) tab = Tab.TODAY }
    LaunchedEffect(openUsage) {
        if (openUsage) {
            tab = Tab.USAGE
            onUsageOpened()
        }
    }

    val behind = rememberGraphicsLayer()
    val lists = Tab.entries.associateWith { key(it) { rememberLazyListState() } }
    val list = lists.getValue(tab)
    val bars = WindowInsets.systemBars.asPaddingValues()
    val padding = PaddingValues(
        start = Space.l,
        end = Space.l,
        top = bars.calculateTopPadding() + Space.s,
        bottom = bars.calculateBottomPadding() + 104.dp, // Clear of the floating tab bar.
    )

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassSource(behind)) {
            SkyBackdrop(skyAt(now.toLocalTime(), isSystemInDarkTheme())) {
                val view = day
                if (view != null) {
                    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                        val width = Modifier.widthIn(max = 640.dp)
                        when (tab) {
                            Tab.TODAY -> TodayScreen(
                                view, now, repository, snackbar, list, padding, width,
                                widgetPlaced, quickAdd, onQuickAddShown,
                            )
                            Tab.USAGE -> UsageScreen(view, repository, list, padding, width)
                            Tab.SETTINGS -> SettingsScreen(view.settings, repository, list, padding, width)
                        }
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            SnackbarHost(snackbar)
            Row(
                Modifier
                    // Reading the scroll position redraws the blur as the list moves.
                    .floatingGlass(behind, Shape.control) { list.firstVisibleItemScrollOffset }
                    .padding(Space.xs)
                    .selectableGroup(),
            ) {
                for (entry in Tab.entries) TabItem(entry, entry == tab) { tab = entry }
            }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, onSelect: () -> Unit) {
    val color = if (selected) Day.colors.accent else Day.colors.inkMuted
    Column(
        Modifier
            .clip(Shape.control)
            .selectable(selected = selected, role = Role.Tab, onClick = onSelect)
            .widthIn(min = 92.dp)
            .padding(vertical = Space.s, horizontal = Space.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(tab.icon), null, Modifier.size(24.dp), tint = color)
        Text(stringResource(tab.label), style = Type.note, color = color)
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

fun requestWidget(context: Context) {
    val manager = AppWidgetManager.getInstance(context)
    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(ComponentName(context, MyDayWidgetReceiver::class.java), null, null)
    }
}
