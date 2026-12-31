package com.myday.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.myday.app.widget.CompactWidget
import com.myday.app.widget.DashboardWidget
import com.myday.app.widget.FocusWidget
import com.myday.app.widget.UsageWidget
import kotlinx.coroutines.runBlocking

abstract class WidgetReceiver(override val glanceAppWidget: GlanceAppWidget) : GlanceAppWidgetReceiver() {

    // Also runs after a restart and after an app update.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        RefreshWork.start(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // Other widgets or the limit warnings may still need it. This is one small file read.
        runBlocking { RefreshWork.sync(context) }
    }
}

/*
 * The home screen remembers a widget by its receiver's full name. Renaming or moving one of these
 * classes would remove that widget from everyone's home screen.
 */

/** The full dashboard, and the only widget up to version 2.1. */
class MyDayWidgetReceiver : WidgetReceiver(DashboardWidget())

class CompactWidgetReceiver : WidgetReceiver(CompactWidget())

class FocusWidgetReceiver : WidgetReceiver(FocusWidget())

class UsageWidgetReceiver : WidgetReceiver(UsageWidget())

val widgetReceivers: Map<Class<out WidgetReceiver>, () -> GlanceAppWidget> = mapOf(
    MyDayWidgetReceiver::class.java to ::DashboardWidget,
    CompactWidgetReceiver::class.java to ::CompactWidget,
    FocusWidgetReceiver::class.java to ::FocusWidget,
    UsageWidgetReceiver::class.java to ::UsageWidget,
)

fun isPlaced(context: Context, receiver: Class<out WidgetReceiver>): Boolean =
    AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver)).isNotEmpty()

fun anyWidgetPlaced(context: Context): Boolean = widgetReceivers.keys.any { isPlaced(context, it) }
