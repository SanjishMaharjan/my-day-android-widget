package com.myday.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

@Serializable
enum class LimitKind { MOBILE_DATA, SCREEN_TIME }

@Serializable
enum class LimitLevel { NEAR, REACHED }

/** The last warning given for a limit. A new day or a changed limit starts afresh. */
@Serializable
data class WarningMark(val kind: LimitKind, val day: Long, val limit: Long, val level: LimitLevel)

data class LimitWarning(val kind: LimitKind, val level: LimitLevel, val used: Long, val limit: Long)

private const val NEAR_SHARE = 0.8

/** The warnings today's usage calls for that have not been given yet. */
fun AppData.dueWarnings(): List<LimitWarning> {
    val usage = usage ?: return emptyList()
    if (!settings.limitWarnings) return emptyList()
    fun due(kind: LimitKind, used: Long?, limit: Long?): LimitWarning? {
        if (used == null || limit == null) return null
        val level = when {
            used >= limit -> LimitLevel.REACHED
            used >= limit * NEAR_SHARE -> LimitLevel.NEAR
            else -> return null
        }
        val given = warningMarks.any {
            it.kind == kind && it.day == usage.day && it.limit == limit && it.level >= level
        }
        return if (given) null else LimitWarning(kind, level, used, limit)
    }
    return listOfNotNull(
        due(LimitKind.MOBILE_DATA, usage.mobileBytes, settings.mobileLimitBytes),
        due(LimitKind.SCREEN_TIME, usage.screenMillis, settings.screenLimitMillis),
    )
}

fun AppData.markWarned(warnings: List<LimitWarning>): AppData {
    val day = usage?.day ?: return this
    val kinds = warnings.map { it.kind }
    return copy(
        warningMarks = warningMarks.filter { it.kind !in kinds } +
            warnings.map { WarningMark(it.kind, day, it.limit, it.level) },
    )
}

class LimitNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL, context.getString(R.string.limit_warnings), NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    /** False if the permission is missing, or notifications were turned off in the phone's settings. */
    fun allowed(): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun show(warning: LimitWarning) {
        fun format(value: Long) = when (warning.kind) {
            LimitKind.MOBILE_DATA -> Formatter.formatShortFileSize(context, value)
            LimitKind.SCREEN_TIME -> formatDuration(value)
        }
        val name = context.getString(
            when (warning.kind) {
                LimitKind.MOBILE_DATA -> R.string.mobile_data
                LimitKind.SCREEN_TIME -> R.string.screen_time
            },
        )
        val reached = warning.level == LimitLevel.REACHED
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(MainActivity.EXTRA_OPEN_USAGE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_usage)
            .setColor(context.getColor(R.color.accent))
            .setContentTitle(
                if (reached) context.getString(R.string.warning_reached, name)
                else context.getString(R.string.warning_near, name, format(warning.limit - warning.used)),
            )
            .setContentText(context.getString(R.string.warning_body, format(warning.used), format(warning.limit)))
            .setContentIntent(open)
            .setAutoCancel(true)
            // The count starts again at midnight, so yesterday's warning should not linger.
            .setTimeoutAfter(RefreshWork.untilMidnight(ZonedDateTime.now()).toMillis())
            .build()
        // One notification per limit: "reached" replaces "nearly there".
        manager.notify(warning.kind.ordinal + 1, notification)
    }

    companion object {
        const val CHANNEL = "limits"
    }
}
