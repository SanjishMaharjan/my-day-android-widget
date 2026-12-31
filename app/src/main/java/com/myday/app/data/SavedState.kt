package com.myday.app.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.Goal
import com.myday.app.domain.GoalDay
import com.myday.app.domain.Settings
import com.myday.app.domain.Task
import com.myday.app.domain.TimerState
import com.myday.app.domain.WarningMark
import com.myday.app.domain.newId
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The settings and the small things that are state rather than history. Everything else is in Room. */
@Serializable
data class SavedState(
    val settings: Settings = Settings(),
    val warningMarks: List<WarningMark> = emptyList(),
    val timer: TimerState = TimerState(),
    val refreshing: Boolean = false,
    /** The last reading of the device counters. */
    val lastReading: Reading? = null,

    // Up to version 2.1 this file also held the tasks, goals and usage. They wait here until they are in Room.
    @SerialName("tasks") val oldTasks: List<Task> = emptyList(),
    @SerialName("goals") val oldGoals: List<OldGoal> = emptyList(),
    @SerialName("usage") val oldUsage: OldUsage? = null,
) {
    val hasOldData: Boolean get() = oldTasks.isNotEmpty() || oldGoals.isNotEmpty() || oldUsage != null
}

@Serializable
data class Reading(val takenAtMillis: Long, val accessGranted: Boolean)

/** Version 1 kept only [doneOn], the last day. Version 2 kept [doneDays]. */
@Serializable
data class OldGoal(
    val title: String,
    val doneOn: Long? = null,
    val id: String = newId(),
    val doneDays: Set<Long> = emptySet(),
) {
    val allDays: Set<Long> get() = doneDays + setOfNotNull(doneOn)
}

@Serializable
data class OldUsage(
    val day: Long,
    val takenAtMillis: Long,
    val accessGranted: Boolean,
    val mobileBytes: Long? = null,
    val wifiBytes: Long? = null,
    val screenMillis: Long? = null,
)

object SavedStateSerializer : Serializer<SavedState> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue = SavedState()

    override suspend fun readFrom(input: InputStream): SavedState = try {
        json.decodeFromString<SavedState>(input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Cannot read saved data", e)
    }

    override suspend fun writeTo(t: SavedState, output: OutputStream) =
        output.write(json.encodeToString(SavedState.serializer(), t).encodeToByteArray())
}

const val SAVED_STATE_FILE = "my_day.json"

fun openSavedState(context: Context, scope: CoroutineScope): DataStore<SavedState> = DataStoreFactory.create(
    serializer = SavedStateSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { SavedState() },
    scope = scope,
    produceFile = { context.dataStoreFile(SAVED_STATE_FILE) },
)

/**
 * Copies what version 1 to 2.1 saved into Room. Safe to repeat: rows that are already there are kept, so
 * a crash halfway loses nothing. The caller empties the old lists only after this has been committed.
 */
suspend fun MyDayDatabase.importOldData(old: SavedState, today: Long) {
    plan().addTasks(old.oldTasks.mapIndexed { index, task -> task.copy(position = index.toLong()) })
    plan().addGoals(
        old.oldGoals.mapIndexed { index, goal ->
            Goal(goal.title, goal.allDays.minOrNull() ?: today, goal.id, index.toLong())
        },
    )
    plan().addGoalDays(old.oldGoals.flatMap { goal -> goal.allDays.map { GoalDay(goal.id, it) } })
    old.oldUsage?.takeIf { it.accessGranted }?.let {
        history().saveUsage(DailyUsage(it.day, it.takenAtMillis, it.mobileBytes, it.wifiBytes, it.screenMillis))
    }
}
