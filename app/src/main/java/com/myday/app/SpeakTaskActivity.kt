package com.myday.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.myday.app.design.Day
import com.myday.app.design.GlassField
import com.myday.app.design.GlassIconButton
import com.myday.app.design.MyDayTheme
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.PrimaryButton
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.ToggleChip
import com.myday.app.design.skyAt
import com.myday.app.domain.Settings
import com.myday.app.domain.appendSpoken
import com.myday.app.ui.Hearing
import com.myday.app.ui.VoiceButton
import com.myday.app.ui.rememberVoice
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

/**
 * A small window over the home screen for speaking a task. A widget cannot use the microphone itself,
 * and this opens much sooner than the whole app.
 */
class SpeakTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = myDay
        setContent {
            val settings by produceState<Settings?>(null) { value = app.store.settings() }
            settings?.let {
                MyDayTheme(it.theme, it.appGlass) {
                    SpeakTask(onClose = ::finish) { title, tomorrow, important ->
                        app.scope.launch { app.plan.addTask(title, LocalDate.now(), tomorrow, important) }
                        Toast.makeText(this, R.string.task_added, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakTask(onClose: () -> Unit, onAdd: (title: String, tomorrow: Boolean, important: Boolean) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var important by rememberSaveable { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }
    val voice = rememberVoice { title = appendSpoken(title, it) }
    LaunchedEffect(Unit) {
        if (!started) voice.toggle()
        started = true
    }
    val dark = Day.colors.dark
    val sky = remember(dark) { skyAt(LocalTime.now(), dark) }
    fun add() {
        voice.finish()
        if (title.isNotBlank()) onAdd(title, tomorrow, important)
    }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .systemBarsPadding()
            .imePadding()
            .padding(Space.l),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Pane(
            Modifier
                .widthIn(max = 480.dp)
                // The app's sky under the glass, since any wallpaper can be behind it.
                .background(Brush.verticalGradient(sky.all), Shape.pane)
                // Taps on it must not close the window.
                .pointerInput(Unit) { },
        ) {
            PaneTitle(stringResource(R.string.new_task)) {
                GlassIconButton(R.drawable.ic_close, stringResource(R.string.close), onClose)
            }
            GlassField(
                title, { title = it }, stringResource(R.string.speak_or_type), ::add, Modifier.padding(top = Space.s),
            ) { VoiceButton(voice) }
            Hearing(voice, Modifier.padding(horizontal = Space.l, vertical = Space.s))
            Row(Modifier.padding(vertical = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                ToggleChip(stringResource(R.string.for_tomorrow), tomorrow) { tomorrow = it }
                ToggleChip(stringResource(R.string.important), important) { important = it }
            }
            if (title.isNotBlank()) PrimaryButton(stringResource(R.string.add_task), ::add)
        }
    }
}
