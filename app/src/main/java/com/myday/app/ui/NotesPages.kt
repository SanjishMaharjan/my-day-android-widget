package com.myday.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.R
import com.myday.app.design.Day
import com.myday.app.design.GlassField
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.PrimaryButton
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.domain.MAX_NOTE
import com.myday.app.domain.SavedNote
import com.myday.app.domain.appendSpoken
import com.myday.app.domain.newId

private const val LATEST = 3

/** The latest notes on the Today tab. */
@Composable
fun NotesPane(vm: NotesViewModel, onOpen: (Page) -> Unit) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    Pane {
        PaneTitle(stringResource(R.string.notes)) {
            GlassIconButton(
                R.drawable.ic_mic, stringResource(R.string.speak_note), { onOpen(Page.EditNote(null, speak = true)) },
                tint = Day.colors.accent,
            )
            GlassIconButton(
                R.drawable.ic_add, stringResource(R.string.new_note), { onOpen(Page.EditNote(null)) },
                tint = Day.colors.accent,
            )
        }
        if (notes?.isEmpty() == true) Reading(stringResource(R.string.notes_empty), Modifier.padding(top = Space.xs))
        for (note in notes.orEmpty().take(LATEST)) NoteText(note, lines = 2) { onOpen(Page.EditNote(note.id)) }
        if (!notes.isNullOrEmpty()) {
            QuietButton(stringResource(R.string.all_notes), { onOpen(Page.Notes) }, Modifier.padding(top = Space.s))
        }
    }
}

@Composable
private fun NoteText(note: SavedNote, lines: Int, onOpen: () -> Unit) {
    val edited = DateUtils.formatDateTime(
        LocalContext.current, note.editedAt,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Shape.tile)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(vertical = Space.s),
    ) {
        Text(
            note.text.trim(), style = Type.body, color = Day.colors.ink, maxLines = lines, overflow = TextOverflow.Ellipsis,
        )
        Note(edited)
    }
}

@Composable
fun NotesPage(vm: NotesViewModel, padding: PaddingValues, onOpen: (Page) -> Unit, onBack: () -> Unit) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    val shown = notes.orEmpty().filter { it.text.contains(search.trim(), ignoreCase = true) }
    Panes(rememberLazyStaggeredGridState(), padding) {
        item(span = StaggeredGridItemSpan.FullLine) { ScreenTitle(stringResource(R.string.notes), onBack = onBack) }
        item(span = StaggeredGridItemSpan.FullLine) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                PrimaryButton(stringResource(R.string.speak), { onOpen(Page.EditNote(null, speak = true)) }, Modifier.weight(1f))
                QuietButton(stringResource(R.string.write), { onOpen(Page.EditNote(null)) }, Modifier.weight(1f))
            }
        }
        if (!notes.isNullOrEmpty()) {
            item(span = StaggeredGridItemSpan.FullLine) {
                GlassField(search, { search = it }, stringResource(R.string.search_notes), {})
            }
        }
        if (notes != null && shown.isEmpty()) {
            item {
                Pane { Reading(stringResource(if (search.isBlank()) R.string.notes_empty else R.string.notes_not_found)) }
            }
        }
        items(shown, key = { it.id }) { note ->
            Pane(padding = PaddingValues(horizontal = Space.l, vertical = Space.s)) {
                NoteText(note, lines = 6) { onOpen(Page.EditNote(note.id)) }
            }
        }
    }
}

/** One note. There is no save button: it is saved when the page or the app is left. */
@Composable
fun EditNotePage(
    id: String?,
    speak: Boolean,
    vm: NotesViewModel,
    day: DayViewModel,
    padding: PaddingValues,
    onBack: () -> Unit,
) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    val saved = notes ?: return
    val noteId = rememberSaveable { id ?: newId() }
    var text by rememberSaveable { mutableStateOf(saved.firstOrNull { it.id == noteId }?.text.orEmpty()) }
    var deleted by remember { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }

    val voice = rememberVoice(continuous = true) { text = appendSpoken(text, it).take(MAX_NOTE) }
    LifecycleResumeEffect(noteId) {
        onPauseOrDispose {
            voice.finish()
            when {
                deleted -> Unit
                // Emptied on purpose. The undo message still offers it back.
                text.isBlank() -> day.delete { this.notes.delete(noteId) }
                else -> vm.act { this.notes.save(noteId, text) }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (speak && !started) voice.toggle()
        started = true
    }

    Panes(rememberLazyStaggeredGridState(), padding) {
        item(span = StaggeredGridItemSpan.FullLine) {
            ScreenTitle(stringResource(if (id == null) R.string.new_note else R.string.note), onBack = onBack)
        }
        item(span = StaggeredGridItemSpan.FullLine) {
            Pane {
                val label = stringResource(R.string.note_hint)
                BasicTextField(
                    text,
                    { if (it.length <= MAX_NOTE) text = it },
                    Modifier.fillMaxWidth().heightIn(min = 220.dp).semantics { contentDescription = label },
                    textStyle = Type.body.copy(color = Day.colors.ink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    cursorBrush = SolidColor(Day.colors.accent),
                ) { field ->
                    Box {
                        if (text.isEmpty() && !voice.listening) Text(label, style = Type.body, color = Day.colors.inkMuted)
                        field()
                    }
                }
                Hearing(voice, Modifier.padding(vertical = Space.s))
                PrimaryButton(stringResource(if (voice.listening) R.string.stop_listening else R.string.speak), voice::toggle)
                Note(stringResource(R.string.note_saved_by_itself), Modifier.padding(top = Space.m))
            }
        }
        if (text.isNotBlank()) {
            item(span = StaggeredGridItemSpan.FullLine) {
                QuietButton(
                    stringResource(R.string.delete_note),
                    {
                        voice.finish()
                        deleted = true
                        day.delete {
                            // First what is on the screen, so that undo brings back all of it.
                            this.notes.save(noteId, text)
                            this.notes.delete(noteId)
                        }
                        onBack()
                    },
                )
            }
        }
    }
}
