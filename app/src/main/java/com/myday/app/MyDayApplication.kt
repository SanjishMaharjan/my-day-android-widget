package com.myday.app

import android.app.Application
import android.content.Context
import androidx.glance.appwidget.updateAll
import com.myday.app.data.DataManager
import com.myday.app.data.FocusRepository
import com.myday.app.data.MyDayDatabase
import com.myday.app.data.NoteRepository
import com.myday.app.data.PlanRepository
import com.myday.app.data.Store
import com.myday.app.data.UsageRepository
import com.myday.app.data.openSavedState
import com.myday.app.domain.Moment
import com.myday.app.platform.Alarms
import com.myday.app.platform.FocusSignals
import com.myday.app.platform.Notifier
import com.myday.app.platform.Reminders
import com.myday.app.platform.UsageReader
import com.myday.app.platform.phoneClock
import com.myday.app.widget.CompactWidget
import com.myday.app.widget.DashboardWidget
import com.myday.app.widget.FocusWidget
import com.myday.app.widget.UsageWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MyDayApplication : Application() {
    val container by lazy { AppContainer(this) }
}

val Context.myDay: AppContainer get() = (applicationContext as MyDayApplication).container

/** Builds each part once and hands it to whoever needs it: the app, the widgets and background work. */
class AppContainer(
    private val context: Context,
    clock: () -> Moment = { phoneClock(context) },
    val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
) {
    private val alarms = Alarms(context)
    val notifier = Notifier(context)
    val store = Store(MyDayDatabase.open(context), openSavedState(context, scope)) { redrawWidgets() }
    val reminders = Reminders(context, store, alarms)
    val plan = PlanRepository(store) { reminders.sync() }
    val notes = NoteRepository(store)
    val focus = FocusRepository(store, FocusSignals(context, alarms, notifier), clock)
    val usage = UsageRepository(store, UsageReader(context), notifier)
    val data = DataManager(store) {
        focus.recover()
        reminders.sync()
        RefreshWork.sync(context, this)
    }

    /** Background refreshes serve the widgets and the limit warnings. */
    suspend fun needsBackgroundRefresh(): Boolean =
        anyWidgetPlaced(context) || store.settings().limitWarnings

    private suspend fun redrawWidgets() {
        for (widget in listOf(DashboardWidget(), CompactWidget(), FocusWidget(), UsageWidget())) {
            widget.updateAll(context)
        }
    }
}
