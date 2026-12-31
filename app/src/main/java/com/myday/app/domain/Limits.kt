package com.myday.app.domain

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
fun dueWarnings(
    usage: DailyUsage,
    settings: Settings,
    marks: List<WarningMark>,
): List<LimitWarning> {
    if (!settings.limitWarnings) return emptyList()
    fun due(kind: LimitKind, used: Long?, limit: Long?): LimitWarning? {
        if (used == null || limit == null) return null
        val level = when {
            used >= limit -> LimitLevel.REACHED
            used >= limit * NEAR_SHARE -> LimitLevel.NEAR
            else -> return null
        }
        val given = marks.any {
            it.kind == kind && it.day == usage.day && it.limit == limit && it.level >= level
        }
        return if (given) null else LimitWarning(kind, level, used, limit)
    }
    return listOfNotNull(
        due(LimitKind.MOBILE_DATA, usage.mobileBytes, settings.mobileLimitBytes),
        due(LimitKind.SCREEN_TIME, usage.screenMillis, settings.screenLimitMillis),
    )
}

/** The marks once [warnings] have been given on [day]. */
fun List<WarningMark>.withGiven(warnings: List<LimitWarning>, day: Long): List<WarningMark> {
    val kinds = warnings.map { it.kind }
    return filter { it.kind !in kinds } + warnings.map { WarningMark(it.kind, day, it.limit, it.level) }
}
