package com.myday.app.data

import com.myday.app.domain.MAX_NOTE
import com.myday.app.domain.SavedNote
import kotlinx.coroutines.flow.Flow

class NoteRepository(private val store: Store) {
    /** The last edited first. */
    val all: Flow<List<SavedNote>> = store.read { store.db.notes().notes() }

    /** Saves a new note, or new text for a known one. A note without text is not kept: see [delete]. */
    suspend fun save(id: String, text: String) {
        val clean = text.trimEnd().take(MAX_NOTE)
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        store.change {
            val known = notes().note(id)
            if (known?.text != clean) notes().save(SavedNote(id, clean, known?.createdAt ?: now, now))
        }
    }

    suspend fun delete(id: String): Deleted? = store.change {
        notes().note(id)?.let {
            notes().delete(id)
            Deleted.OfNote(it)
        }
    }
}
