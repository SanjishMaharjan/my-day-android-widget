package com.myday.app.domain

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Longer than anyone types, and still small enough for one database row. */
const val MAX_NOTE = 100_000

@Serializable
@Entity(tableName = "notes")
data class SavedNote(
    @PrimaryKey val id: String,
    val text: String,
    val createdAt: Long,
    val editedAt: Long,
) {
    val title: String get() = text.trim().lineSequence().first()
}

/** Puts [spoken] after [text] with one space between them, or none after a new line. */
fun appendSpoken(text: String, spoken: String): String {
    val words = spoken.trim()
    return when {
        words.isEmpty() -> text
        text.isEmpty() || text.last().isWhitespace() -> text + words
        else -> "$text $words"
    }
}
