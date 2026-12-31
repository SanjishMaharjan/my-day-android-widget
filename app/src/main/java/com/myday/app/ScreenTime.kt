package com.myday.app

enum class ScreenEventType { ACTIVITY_RESUMED, ACTIVITY_PAUSED, SCREEN_ON, SCREEN_OFF }

/** [activity] is "package/class", or empty for screen events. */
data class ScreenEvent(val type: ScreenEventType, val timeMillis: Long, val activity: String = "") {
    val app: String get() = activity.substringBefore('/')
}

/**
 * Time between [from] and [to] with the screen on and at least one activity in front.
 *
 * Overlapping activities (split screen) count once, and the lock screen does not count because no
 * activity is resumed behind it. [events] must be in time order and should start some hours before
 * [from], so that a session running across midnight is known; only its part after [from] counts.
 */
fun screenTimeMillis(events: List<ScreenEvent>, from: Long, to: Long): Long {
    val resumed = mutableSetOf<String>()
    var screenOn = true
    var activeSince: Long? = null
    var total = 0L

    fun close(until: Long) {
        activeSince?.let { total += (minOf(until, to) - maxOf(it, from)).coerceAtLeast(0) }
        activeSince = null
    }

    for (event in events) {
        when (event.type) {
            ScreenEventType.ACTIVITY_RESUMED -> resumed += event.activity
            ScreenEventType.ACTIVITY_PAUSED -> resumed -= event.activity
            ScreenEventType.SCREEN_ON -> screenOn = true
            ScreenEventType.SCREEN_OFF -> {
                screenOn = false
                // Also forgets an activity that crashed and never reported a pause.
                resumed.clear()
            }
        }
        val active = screenOn && resumed.isNotEmpty()
        if (active && activeSince == null) activeSince = event.timeMillis
        if (!active) close(event.timeMillis)
    }
    close(to)
    return total
}

/** Time in front per app, longest first. In split screen each app gets the full time. */
fun appTimes(events: List<ScreenEvent>, from: Long, to: Long): List<Pair<String, Long>> =
    events.filter { it.activity.isNotEmpty() }.map { it.app }.distinct()
        .map { app -> app to screenTimeMillis(events.filter { it.activity.isEmpty() || it.app == app }, from, to) }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }

fun formatDuration(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}
