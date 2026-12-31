package com.myday.app.data

import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.LimitWarning
import com.myday.app.domain.dueWarnings
import com.myday.app.domain.withGiven
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class DayReading(val usage: DailyUsage, val apps: List<AppUsage>)

/** The device's own counters. Calls block: use them off the main thread. */
interface UsageSource {
    fun hasAccess(): Boolean

    fun read(days: List<LocalDate>): List<DayReading>
}

interface LimitAlerts {
    fun allowed(): Boolean

    fun show(warning: LimitWarning)
}

class UsageRepository(
    private val store: Store,
    private val source: UsageSource,
    private val alerts: LimitAlerts,
) {
    fun days(range: LongRange): Flow<List<DailyUsage>> =
        store.read { store.db.history().usage(range.first, range.last) }

    fun topApps(range: LongRange, limit: Int = 5): Flow<List<AppUsage>> =
        store.read { store.db.history().topApps(range.first, range.last, limit) }

    suspend fun showRefreshing() = store.changeState { it.copy(refreshing = true) }

    /**
     * Reads today, and any of the last six days that was not read after it ended. Android forgets the
     * detail after a few days, so what it still knows is kept here for the reports.
     */
    suspend fun refresh() {
        store.ready()
        val today = LocalDate.now()
        val granted = withContext(Dispatchers.IO) { source.hasAccess() }
        if (granted) {
            val known = store.db.history().usageNow(today.toEpochDay() - 6, today.toEpochDay()).associateBy { it.day }
            val missing = (0L..6L).map(today::minusDays).filter { day ->
                val end = day.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                (known[day.toEpochDay()]?.takenAtMillis ?: 0) < end
            }
            val readings = withContext(Dispatchers.IO) { source.read(missing) }
            store.change {
                for ((usage, apps) in readings) {
                    history().saveUsage(usage.keeping(known[usage.day]))
                    val before = history().appsNow(usage.day).associateBy { it.app }
                    history().saveApps(apps.map { it.copy(millis = maxOf(it.millis, before[it.app]?.millis ?: 0)) })
                }
            }
        }

        val current = store.db.history().usageNow(today.toEpochDay(), today.toEpochDay()).firstOrNull()
        val allowed = alerts.allowed()
        var warnings = emptyList<LimitWarning>()
        // Deciding and noting it down in one step keeps two refreshes from giving the same warning.
        store.changeState { saved ->
            warnings = if (allowed && granted && current != null) {
                dueWarnings(current, saved.settings, saved.warningMarks)
            } else {
                emptyList()
            }
            saved.copy(
                refreshing = false,
                lastReading = Reading(System.currentTimeMillis(), granted),
                warningMarks = saved.warningMarks.withGiven(warnings, today.toEpochDay()),
            )
        }
        warnings.forEach(alerts::show)
    }

    suspend fun clearHistory() = store.change {
        history().clearUsage()
        history().clearApps()
    }

    /** A counter only grows during a day. If Android has since forgotten part of it, the older number is right. */
    private fun DailyUsage.keeping(old: DailyUsage?): DailyUsage {
        fun most(a: Long?, b: Long?) = listOfNotNull(a, b).maxOrNull()
        return if (old == null) this else copy(
            mobileBytes = most(mobileBytes, old.mobileBytes),
            wifiBytes = most(wifiBytes, old.wifiBytes),
            screenMillis = most(screenMillis, old.screenMillis),
        )
    }
}
