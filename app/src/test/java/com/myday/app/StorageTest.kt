package com.myday.app

import android.app.Application
import androidx.datastore.dataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.myday.app.data.MyDayDatabase
import com.myday.app.data.SAVED_STATE_FILE
import com.myday.app.domain.DailyReport
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.Moment
import com.myday.app.domain.MINUTE
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.WidgetGlass
import com.myday.app.domain.appendSpoken
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tasks, goals and habits as they are saved, the move from older versions, and recovery after the app was killed. */
@RunWith(RobolectricTestRunner::class)
class StorageTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val today = LocalDate.now()
    private val day = today.toEpochDay()
    private var now = Moment(System.currentTimeMillis(), 1_000_000, 1)

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    /** One life of the app's process. Everything in memory is gone afterwards; the files stay. */
    private fun <T> process(block: suspend AppContainer.() -> T): T = runBlocking {
        val job = Job()
        val app = AppContainer(context, { now }, CoroutineScope(Dispatchers.IO + job))
        try {
            app.block()
        } finally {
            app.store.db.close()
            job.cancelAndJoin()
        }
    }

    private suspend fun AppContainer.view(date: LocalDate = today) = store.read { store.day(date) }.first()

    private fun later(minutes: Long) {
        now = now.copy(wallMillis = now.wallMillis + minutes * MINUTE, sinceBootMillis = now.sinceBootMillis + minutes * MINUTE)
    }

    private fun oldFile(text: String) =
        context.dataStoreFile(SAVED_STATE_FILE).apply { parentFile!!.mkdirs() }.writeText(text)

    // ---- Coming from an older version ----

    @Test
    fun `everything saved by version 2_1 moves into the database`() {
        oldFile(
            """{"tasks":[{"title":"Second","createdOn":${day - 2},"id":"b"},
            {"title":"First","createdOn":$day,"id":"a","important":true},
            {"title":"Later","createdOn":$day,"id":"c","plannedFor":${day + 1}},
            {"title":"Done","createdOn":$day,"id":"d","doneOn":$day}],
            "goals":[{"title":"Read","id":"g","doneDays":[${day - 2},${day - 1},$day]},{"title":"New","id":"h"}],
            "usage":{"day":$day,"takenAtMillis":5,"accessGranted":true,"mobileBytes":1,"wifiBytes":2,"screenMillis":3},
            "refreshing":true,
            "settings":{"mobileLimitBytes":500000000,"widgetGlass":"SOLID","limitWarnings":true},
            "warningMarks":[{"kind":"MOBILE_DATA","day":$day,"limit":500000000,"level":"NEAR"}]}""",
        )
        process {
            val view = view()
            assertEquals(listOf("First", "Second", "Done"), view.tasks.map { it.title })
            assertTrue(view.tasks[1].carriedOver)
            assertEquals(listOf("Later"), view.tomorrow.map { it.title })
            assertEquals(listOf("Read" to 3, "New" to 0), view.goals.map { it.title to it.streak })
            assertEquals(500_000_000L, view.settings.mobileLimitBytes)
            assertEquals(WidgetGlass.SOLID, view.settings.widgetGlass)
            assertTrue(view.settings.limitWarnings)
            assertEquals(1, store.state.data.first().warningMarks.size)
            assertEquals(3L, usage.days(day..day).first().single().screenMillis)
            assertFalse(store.state.data.first().hasOldData)
        }
        // The next start neither repeats the move nor brings back what was deleted since.
        process { plan.deleteTask("a") }
        process { assertEquals(listOf("Second", "Done"), view().tasks.map { it.title }) }
    }

    @Test
    fun `data saved by version 1 is kept`() {
        oldFile("""{"tasks":[{"title":"Old","createdOn":$day}],"goals":[{"title":"Goal","doneOn":$day}],"usage":null}""")
        process {
            assertEquals("Old", view().tasks.single().title)
            assertTrue(view().goals.single().done)
        }
    }

    @Test
    fun `a crash between the two steps of the move loses and doubles nothing`() {
        val file = """{"tasks":[{"title":"Old","createdOn":$day,"id":"a"}],"goals":[{"title":"G","id":"g","doneDays":[$day]}]}"""
        oldFile(file)
        process { store.ready() }
        // The rows were saved, but the old lists were not emptied.
        oldFile(file)
        process {
            assertEquals(1, view().tasks.size)
            assertEquals(1, view().goals.single().streak)
        }
    }

    private fun schema(version: Int) = Json
        .parseToJsonElement(java.io.File("schemas/${MyDayDatabase::class.java.name}/$version.json").readText())
        .jsonObject.getValue("database").jsonObject

    @Test
    fun `the database of version 3_0 keeps its rows and gains notes`() {
        val old = schema(1)
        val hash = old.getValue("identityHash").jsonPrimitive.content
        val file = context.getDatabasePath(MyDayDatabase.NAME).apply { parentFile!!.mkdirs() }
        // As Room itself made it, from the exported file.
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (entity in old.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                val indices = entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                for (item in listOf(entity) + indices) {
                    db.execSQL(item.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT INTO room_master_table VALUES (42, '$hash')")
            db.execSQL("INSERT INTO tasks (title, createdOn, id, important, position) VALUES ('Kept', $day, 'a', 0, 1)")
            db.version = 1
        }
        process {
            assertEquals("Kept", view().tasks.single().title)
            notes.save("n", "New")
            assertEquals("New", notes.all.first().single().text)
            val cursor = store.db.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table")
            cursor.use {
                it.moveToFirst()
                assertEquals(schema(2).getValue("identityHash").jsonPrimitive.content, it.getString(0))
            }
        }
    }

    // ---- Notes ----

    @Test
    fun `notes are saved, changed, ordered and undone`() = process {
        notes.save("a", "First\nmore  ")
        Thread.sleep(5)
        notes.save("b", "Second")
        notes.save("c", "  \n ")
        assertEquals(listOf("b", "a"), notes.all.first().map { it.id })
        val first = notes.all.first().last()
        assertEquals("First" to "First\nmore", first.title to first.text)
        Thread.sleep(5)
        // Opening a note and leaving it as it was does not move it up.
        notes.save("a", "First\nmore")
        assertEquals("b", notes.all.first().first().id)
        notes.save("a", "Changed")
        assertEquals(first.createdAt, notes.all.first().first().createdAt)
        val gone = notes.delete("a")!!
        assertEquals(listOf("b"), notes.all.first().map { it.id })
        plan.restore(gone)
        assertEquals("Changed", notes.all.first().first().text)
        assertNull(notes.delete("gone"))
    }

    @Test
    fun `spoken words join what is there with one space`() {
        assertEquals("Buy milk", appendSpoken("", " Buy milk "))
        assertEquals("Buy milk and bread", appendSpoken("Buy milk", "and bread"))
        assertEquals("One\ntwo", appendSpoken("One\n", "two"))
        assertEquals("One", appendSpoken("One", " "))
    }

    // ---- Tasks and goals ----

    @Test
    fun `unfinished tasks carry over and finished ones leave the list but stay in the reports`() = process {
        plan.addTask("  Buy   milk ", today)
        plan.addTask(" ", today)
        plan.addTask("Pack", today, tomorrow = true, important = true)
        val milk = view().tasks.single()
        assertEquals("Buy milk", milk.title)
        assertEquals(listOf("Pack", "Buy milk"), view(today.plusDays(1)).tasks.map { it.title })
        assertEquals(listOf(false, true), view(today.plusDays(1)).tasks.map { it.carriedOver })

        plan.setTaskDone(milk.id, true, today)
        assertTrue(view().tasks.single().done)
        assertEquals(listOf("Pack"), view(today.plusDays(1)).tasks.map { it.title })
        assertEquals(DailyReport(day, tasksDone = 1), store.reports(day..day).first().single())
    }

    @Test
    fun `tasks can be renamed, marked, moved and undone`() = process {
        plan.addTask("A", today)
        plan.addTask("B", today)
        val a = view().tasks[0].id
        plan.setImportant(view().tasks[1].id, true)
        assertEquals(listOf("B", "A"), view().tasks.map { it.title })
        plan.renameTask(a, "A2")
        plan.renameTask(a, "  ")
        plan.planTask(a, today.plusDays(1))
        assertEquals("A2", view().tomorrow.single().title)
        plan.planTask(a, today)
        plan.setTaskDone(a, true, today)
        plan.setTaskDone(a, false, today)
        assertFalse(view().tasks.first { it.id == a }.done)
        // An id that is gone is ignored.
        plan.setTaskDone("gone", true, today)
        assertNull(plan.deleteTask("gone"))
    }

    @Test
    fun `undo puts deleted items back in their place with their history`() = process {
        for (name in listOf("A", "B", "C")) plan.addTask(name, today)
        val task = plan.deleteTask(view().tasks[1].id)!!
        plan.restore(task)
        plan.restore(task)
        assertEquals(listOf("A", "B", "C"), view().tasks.map { it.title })

        plan.addGoal("Goal", today)
        val goal = view().goals.single().id
        for (back in 0L..2L) plan.setGoalDone(goal, true, today.minusDays(back))
        val gone = plan.deleteGoal(goal)!!
        assertTrue(view().goals.isEmpty())
        plan.restore(gone)
        assertEquals(3, view().goals.single().streak)

        plan.saveHabit(Habit("Habit", day, id = "h"), today)
        plan.logHabit("h", 1, today)
        val habit = plan.deleteHabit("h")!!
        assertTrue(store.planNow(day).habitLogs.isEmpty())
        plan.restore(habit)
        assertTrue(view().habits.single().done)
    }

    @Test
    fun `goals untick themselves at midnight`() = process {
        plan.addGoal("Read", today)
        plan.setGoalDone(view().goals.single().id, true, today)
        assertTrue(view().goals.single().done)
        val next = view(today.plusDays(1)).goals.single()
        assertFalse(next.done)
        assertEquals(1, next.streak)
    }

    // ---- Habits ----

    @Test
    fun `counts add up to done and a new target starts today`() = process {
        plan.saveHabit(Habit("Water", day - 9, id = "h", kind = HabitKind.COUNT, target = 2), today)
        plan.logHabit("h", 2, today.minusDays(1))
        plan.logHabit("h", 1, today)
        assertFalse(view().habits.single().done)
        plan.logHabit("h", 2, today)
        assertEquals(2, view().habits.single().streak)
        plan.saveHabit(view().habits.single().habit.copy(target = 3), today)
        assertFalse(view().habits.single().done)
        // Yesterday was finished by yesterday's target.
        assertEquals(1, view().habits.single().streak)
        plan.logHabit("h", 0, today)
        assertEquals(0, view().habits.single().amount)
    }

    @Test
    fun `archiving hides a habit and keeps its history`() = process {
        plan.saveHabit(Habit("Read", day, id = "h"), today)
        plan.logHabit("h", 1, today)
        plan.archiveHabit("h", true, today)
        assertTrue(view().habits.isEmpty())
        plan.archiveHabit("h", false, today)
        assertTrue(view().habits.single().done)
    }

    @Test
    fun `correcting a past day corrects its report`() = process {
        plan.saveHabit(Habit("Read", day - 3, id = "h"), today)
        plan.logHabit("h", 1, today.minusDays(2))
        assertEquals(1, store.reports(day - 2..day - 2).first().single().habitsDone)
        plan.logHabit("h", 0, today.minusDays(2))
        assertEquals(0, store.reports(day - 2..day - 2).first().single().habitsDone)
    }

    // ---- Reports ----

    @Test
    fun `days on which the app did not run are filled in, and days before it was used are not`() = process {
        store.ready()
        store.db.history().saveReports(listOf(DailyReport(day - 3)))
        store.db.plan().save(com.myday.app.domain.Task("Open", day - 2))
        plan.addGoal("Goal", today)
        val reports = store.reports(day - 9..day).first()
        assertEquals((day - 3..day).toList(), reports.map { it.day })
        assertEquals(listOf(0, 1, 1, 1), reports.map { it.tasksOpen })
        // Deleting something today does not rewrite yesterday.
        plan.deleteTask(view().tasks.single().id)
        assertEquals(listOf(0, 1, 1, 0), store.reports(day - 3..day).first().map { it.tasksOpen })
    }

    @Test
    fun `the first change of a day does not rewrite the day before`() = process {
        store.ready()
        store.db.plan().save(com.myday.app.domain.Task("Open", day - 1, id = "a"))
        store.db.history().saveReports(listOf(DailyReport(day - 1, tasksOpen = 1)))
        plan.deleteTask("a")
        assertEquals(listOf(1, 0), store.reports(day - 1..day).first().map { it.tasksOpen })
    }

    // ---- The focus timer across lives of the process ----

    @Test
    fun `a running timer survives the process and finishes once`() {
        process {
            focus.setTask("t", "Letter")
            focus.start()
        }
        later(10)
        process { assertEquals(15 * MINUTE, view().timer.left(now)) }
        later(40)
        process {
            focus.recover()
            focus.settle()
            val session = focus.recent.first().single()
            assertTrue(session.completed)
            assertEquals("Letter", session.taskTitle)
            assertEquals(25 * MINUTE, session.focusedMillis)
            assertEquals(Phase.SHORT_BREAK to TimerStatus.IDLE, view().timer.let { it.phase to it.status })
            assertEquals(25 * MINUTE, view(java.time.Instant.ofEpochMilli(session.startedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()).report.focusMillis)
        }
    }

    @Test
    fun `a restart of the phone keeps a paused timer and a running one`() {
        process { focus.start() }
        later(5)
        now = now.copy(sinceBootMillis = 10, boot = 2)
        process {
            focus.recover()
            assertEquals(20 * MINUTE, view().timer.left(now))
            focus.pause()
        }
        later(600)
        now = now.copy(sinceBootMillis = 10, boot = 3)
        process {
            focus.recover()
            assertEquals(TimerStatus.PAUSED, view().timer.status)
            assertEquals(20 * MINUTE, view().timer.left(now))
        }
    }

    @Test
    fun `stop keeps the session, reset does not, and a running timer cannot be replaced`() = process {
        focus.choose(Phase.FOCUS, 50)
        focus.start()
        later(7)
        focus.choose(Phase.SHORT_BREAK)
        assertEquals(43 * MINUTE, view().timer.left(now))
        focus.stop()
        val session = focus.recent.first().single()
        assertFalse(session.completed)
        assertEquals(7 * MINUTE, session.focusedMillis)
        focus.start()
        later(3)
        focus.reset()
        assertEquals(TimerStatus.IDLE, view().timer.status)
        assertEquals(1, focus.recent.first().size)
        focus.deleteSession(session)
        assertTrue(focus.recent.first().isEmpty())
    }

    @Test
    fun `breaks start by themselves when asked to`() = process {
        store.changeSettings { it.copy(autoStartBreaks = true) }
        focus.start()
        later(26)
        focus.settle()
        assertEquals(Phase.SHORT_BREAK to TimerStatus.RUNNING, view().timer.let { it.phase to it.status })
        assertEquals(5 * MINUTE, view().timer.left(now))
        later(5)
        focus.settle()
        assertEquals(Phase.FOCUS to TimerStatus.IDLE, view().timer.let { it.phase to it.status })
        assertEquals(1, focus.recent.first().size)
    }

    // ---- The user's own copy ----

    @Test
    fun `a saved copy brings everything back`() {
        val copy = process {
            plan.addTask("Task", today)
            notes.save("n", "Note")
            plan.addGoal("Goal", today)
            plan.setGoalDone(view().goals.single().id, true, today)
            plan.saveHabit(Habit("Habit", day, id = "h"), today)
            plan.logHabit("h", 1, today)
            focus.start()
            later(5)
            focus.stop()
            store.changeSettings { it.copy(taskTarget = 4) }
            data.export().also { data.deleteAll() }
        }
        process {
            assertTrue(view().run { tasks.isEmpty() && goals.isEmpty() && habits.isEmpty() && settings.taskTarget == null })
            assertTrue(focus.recent.first().isEmpty() && notes.all.first().isEmpty())
            plan.addTask("Replaced by the copy", today)
            data.restore(copy)
            assertEquals("Task", view().tasks.single().title)
            assertEquals("Note", notes.all.first().single().text)
            assertTrue(view().goals.single().done && view().habits.single().done)
            assertEquals(1, focus.recent.first().size)
            assertEquals(4, view().settings.taskTarget)
        }
    }

    @Test
    fun `a wrong file changes nothing`() = process {
        plan.addTask("Task", today)
        for (text in listOf("", "hello", "{}", """{"format":99}""", """{"format":1,"goalDays":[{"goalId":"none","day":1}]}""")) {
            assertTrue(text, runCatching { data.restore(text) }.isFailure)
        }
        assertEquals("Task", view().tasks.single().title)
    }
}
