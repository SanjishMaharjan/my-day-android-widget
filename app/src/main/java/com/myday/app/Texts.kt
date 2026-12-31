package com.myday.app

import com.myday.app.domain.Habit
import com.myday.app.domain.Repeat

/** A weekly habit's streak counts weeks, the others count the days that were planned. */
fun streakText(habit: Habit): Int = when (habit.repeat) {
    Repeat.DAILY -> R.plurals.streak
    Repeat.WEEKDAYS -> R.plurals.streak_planned
    Repeat.WEEKLY -> R.plurals.streak_weeks
}
