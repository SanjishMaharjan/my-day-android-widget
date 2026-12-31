package com.myday.app

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import androidx.glance.appwidget.updateAll
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object AppDataSerializer : Serializer<AppData> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue = AppData()

    override suspend fun readFrom(input: InputStream): AppData = try {
        json.decodeFromString<AppData>(input.readBytes().decodeToString()).upgraded()
    } catch (e: SerializationException) {
        throw CorruptionException("Cannot read saved data", e)
    }

    override suspend fun writeTo(t: AppData, output: OutputStream) =
        output.write(json.encodeToString(AppData.serializer(), t).encodeToByteArray())
}

private val Context.appData: DataStore<AppData> by dataStore(
    fileName = "my_day.json",
    serializer = AppDataSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { AppData() },
)

/** The only way the app, the widget and the background work reach the saved data. */
class DayRepository(context: Context) {
    private val context = context.applicationContext
    private val store = this.context.appData

    /** Evaluates "today" on every change, so a refresh after midnight moves to the new day. */
    val today: Flow<DayView> = store.data.map { it.on(LocalDate.now()) }

    suspend fun edit(change: (AppData) -> AppData) {
        store.updateData { change(it) }
        MyDayWidget().updateAll(context)
    }

    /** Background refreshes serve the widget and the limit warnings. */
    suspend fun needsBackgroundRefresh(): Boolean =
        MyDayWidgetReceiver.isPlaced(context) || store.data.first().settings.limitWarnings

    suspend fun week(): WeekUsage? = withContext(Dispatchers.IO) { UsageReader(context).readWeek() }

    suspend fun refresh() {
        val snapshot = withContext(Dispatchers.IO) { UsageReader(context).read() }
        val notifier = LimitNotifier(context)
        val allowed = notifier.allowed()
        var warnings = emptyList<LimitWarning>()
        // Deciding and noting it down in one step keeps two refreshes from giving the same warning.
        edit { data ->
            val updated = data.withUsage(snapshot)
            warnings = if (allowed) updated.dueWarnings() else emptyList()
            updated.markWarned(warnings)
        }
        warnings.forEach(notifier::show)
    }
}
