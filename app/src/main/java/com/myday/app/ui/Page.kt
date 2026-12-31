package com.myday.app.ui

import androidx.compose.runtime.saveable.Saver

/** A page above the tabs. Back returns to the one below. */
sealed interface Page {
    data object Habits : Page

    data class Habit(val id: String) : Page

    /** A null [id] makes a new habit. */
    data class EditHabit(val id: String?) : Page
}

val PagesSaver = Saver<List<Page>, ArrayList<String>>(
    save = { pages ->
        pages.mapTo(ArrayList()) {
            when (it) {
                Page.Habits -> "habits"
                is Page.Habit -> "habit:${it.id}"
                is Page.EditHabit -> "edit:${it.id.orEmpty()}"
            }
        }
    },
    restore = { saved ->
        saved.map {
            val id = it.substringAfter(':', "")
            when (it.substringBefore(':')) {
                "habit" -> Page.Habit(id)
                "edit" -> Page.EditHabit(id.ifEmpty { null })
                else -> Page.Habits
            }
        }
    },
)
