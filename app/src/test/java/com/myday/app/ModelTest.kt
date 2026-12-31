package com.myday.app

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = monday.plusDays(1)

    @Test
    fun `unfinished task carries over to the next day`() {
        val data = AppData().addTask("Buy milk", monday)
        assertFalse(data.on(monday).tasks.single().carriedOver)
        val next = data.on(tuesday).tasks.single()
        assertTrue(next.carriedOver)
        assertFalse(next.done)
    }

    @Test
    fun `finished task shows as done that day and is gone the next`() {
        val added = AppData().addTask("Buy milk", monday)
        val data = added.setTaskDone(added.tasks.single().id, true, monday)
        assertTrue(data.on(monday).tasks.single().done)
        assertTrue(data.on(tuesday).tasks.isEmpty())
    }

    @Test
    fun `goal unticks itself at midnight and stays in the list`() {
        val added = AppData().addGoal("Read 10 pages")
        val data = added.setGoalDone(added.goals.single().id, true, monday)
        assertTrue(data.on(monday).goals.single().done)
        assertFalse(data.on(tuesday).goals.single().done)
    }

    @Test
    fun `ticks can be undone`() {
        var data = AppData().addTask("A", monday).addGoal("B")
        data = data.setTaskDone(data.tasks[0].id, true, monday).setTaskDone(data.tasks[0].id, false, monday)
        data = data.setGoalDone(data.goals[0].id, true, monday).setGoalDone(data.goals[0].id, false, monday)
        assertFalse(data.on(monday).tasks.single().done)
        assertFalse(data.on(monday).goals.single().done)
    }

    @Test
    fun `yesterday's usage is not shown as today's`() {
        val data = AppData().withUsage(UsageSnapshot(monday.toEpochDay(), 0, true, 1, 2, 3))
        assertEquals(1L, data.on(monday).usage?.mobileBytes)
        assertNull(data.on(tuesday).usage?.mobileBytes)
        assertNull(data.on(tuesday).usage?.screenMillis)
        assertTrue(data.on(tuesday).usage!!.accessGranted)
    }

    @Test
    fun `refresh drops tasks finished on earlier days and keeps the rest`() {
        var data = AppData().addTask("old", monday).addTask("open", monday).addTask("today", tuesday)
        data = data.setTaskDone(data.tasks[0].id, true, monday).setTaskDone(data.tasks[2].id, true, tuesday)
        val kept = data.withUsage(UsageSnapshot(tuesday.toEpochDay(), 0, false)).tasks.map { it.title }
        assertEquals(listOf("open", "today"), kept)
    }

    @Test
    fun `blank titles are ignored and others tidied`() {
        assertTrue(AppData().addTask("  \n ", monday).tasks.isEmpty())
        assertEquals("a b", AppData().addGoal("  a \n b ").goals.single().title)
    }

    private val mon = monday.toEpochDay()

    @Test
    fun `data saved by version 1 is kept`() = runBlocking {
        val json = """{"tasks":[{"title":"Old task","createdOn":$mon,"id":"t"}],
            "goals":[{"title":"Old goal","doneOn":$mon,"id":"g"}],
            "usage":{"day":$mon,"takenAtMillis":5,"accessGranted":true,"mobileBytes":7}}"""
        val data = AppDataSerializer.readFrom(json.byteInputStream())
        assertEquals("Old task", data.on(monday).tasks.single().title)
        assertTrue(data.on(monday).goals.single().done)
        assertTrue(data.on(tuesday).tasks.single().carriedOver)
        assertEquals(7L, data.on(monday).usage?.mobileBytes)
        val saved = java.io.ByteArrayOutputStream().also { AppDataSerializer.writeTo(data, it) }.toByteArray()
        assertEquals(data, AppDataSerializer.readFrom(saved.inputStream()))
    }

    @Test
    fun `streak counts days in a row and survives an unfinished today`() {
        assertEquals(0, streak(emptySet(), mon))
        assertEquals(3, streak(setOf(mon, mon - 1, mon - 2, mon - 4), mon))
        assertEquals(2, streak(setOf(mon - 1, mon - 2), mon))
        assertEquals(0, streak(setOf(mon - 2), mon))
    }

    @Test
    fun `goal week ends today and unticking today keeps older days`() {
        var data = AppData().addGoal("Read")
        val id = data.goals.single().id
        data = data.setGoalDone(id, true, monday).setGoalDone(id, true, tuesday).setGoalDone(id, false, tuesday)
        val goal = data.on(tuesday).goals.single()
        assertEquals(listOf(false, false, false, false, false, true, false), goal.week)
        assertEquals(1, goal.streak)
    }

    @Test
    fun `task for tomorrow waits a day and is not carried over then`() {
        val data = AppData().addTask("Pack", monday, tomorrow = true)
        assertTrue(data.on(monday).tasks.isEmpty())
        assertEquals("Pack", data.on(monday).tomorrow.single().title)
        assertFalse(data.on(tuesday).tasks.single().carriedOver)
        assertTrue(data.on(tuesday.plusDays(1)).tasks.single().carriedOver)
        assertEquals("Pack", data.planTask(data.tasks[0].id, monday).on(monday).tasks.single().title)
    }

    @Test
    fun `important tasks come first and finished ones last`() {
        var data = AppData().addTask("plain", monday).addTask("star", monday, important = true)
            .addTask("done", monday, important = true)
        data = data.setTaskDone(data.tasks[2].id, true, monday)
        assertEquals(listOf("star", "plain", "done"), data.on(monday).tasks.map { it.title })
    }

    @Test
    fun `undo puts a deleted item back in its place once`() {
        val data = AppData().addTask("a", monday).addTask("b", monday).addTask("c", monday)
        val b = data.tasks[1]
        assertEquals(data, data.deleteTask(b.id).restoreTask(b, 1).restoreTask(b, 1))
        val goals = AppData().addGoal("x").addGoal("y")
        assertEquals(goals, goals.deleteGoal(goals.goals[0].id).restoreGoal(goals.goals[0], 0))
    }

    @Test
    fun `rename ignores a blank title`() {
        val data = AppData().addTask("a", monday)
        val id = data.tasks[0].id
        assertEquals("b", data.renameTask(id, " b ").tasks[0].title)
        assertEquals("a", data.renameTask(id, "  ").tasks[0].title)
    }

    private fun used(mobile: Long?, limit: Long? = 1000, day: Long = mon, on: Boolean = true) = AppData(
        settings = Settings(mobileLimitBytes = limit, limitWarnings = on),
        usage = UsageSnapshot(day, 0, true, mobileBytes = mobile),
    )

    @Test
    fun `limit warns at 80 percent and when reached`() {
        assertTrue(used(799).dueWarnings().isEmpty())
        assertEquals(LimitLevel.NEAR, used(800).dueWarnings().single().level)
        assertEquals(LimitLevel.NEAR, used(999).dueWarnings().single().level)
        assertEquals(LimitLevel.REACHED, used(1000).dueWarnings().single().level)
    }

    @Test
    fun `no warning when off, without a limit or without a reading`() {
        assertTrue(used(2000, on = false).dueWarnings().isEmpty())
        assertTrue(used(2000, limit = null).dueWarnings().isEmpty())
        assertTrue(used(null).dueWarnings().isEmpty())
    }

    @Test
    fun `each warning is given once until the day or the limit changes`() {
        val near = used(850).let { it.markWarned(it.dueWarnings()) }
        assertTrue(near.dueWarnings().isEmpty())
        val reached = near.copy(usage = near.usage!!.copy(mobileBytes = 1200))
        assertEquals(LimitLevel.REACHED, reached.dueWarnings().single().level)
        val done = reached.markWarned(reached.dueWarnings())
        assertTrue(done.dueWarnings().isEmpty())
        // Marking again with nothing due must not forget what was given.
        assertTrue(done.markWarned(emptyList()).dueWarnings().isEmpty())
        assertEquals(1, done.copy(usage = done.usage!!.copy(day = mon + 1)).dueWarnings().size)
        assertEquals(1, done.copy(settings = done.settings.copy(mobileLimitBytes = 1300)).dueWarnings().size)
    }
}
