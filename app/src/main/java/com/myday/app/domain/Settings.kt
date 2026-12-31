package com.myday.app.domain

import kotlinx.serialization.Serializable

/** From see-through to solid. The names are saved, so do not rename them. */
@Serializable
enum class WidgetGlass { CLEAR, LIGHT, FROSTED, DENSE, SOLID }

@Serializable
enum class ThemeChoice { SYSTEM, LIGHT, DARK }

@Serializable
enum class WidgetSection { USAGE, FOCUS, TASKS, HABITS, GOALS }

@Serializable
data class Settings(
    val mobileLimitBytes: Long? = null,
    val screenLimitMillis: Long? = null,
    val widgetGlass: WidgetGlass = WidgetGlass.FROSTED,
    val limitWarnings: Boolean = false,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    /** Index into the app's glass steps, 0 (clearest) to 4. */
    val appGlass: Int = 2,
    val widgetSections: Set<WidgetSection> = WidgetSection.entries.toSet(),
    val habitReminders: Boolean = true,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val roundsBeforeLongBreak: Int = 4,
    val autoStartBreaks: Boolean = false,
    val focusAlerts: Boolean = true,
    val focusOngoing: Boolean = true,
    val taskTarget: Int? = null,
    val focusTargetMinutes: Int? = null,
    val showScore: Boolean = true,
    /** The user agreed that the phone's speech service may send their voice online. */
    val onlineSpeech: Boolean = false,
)
