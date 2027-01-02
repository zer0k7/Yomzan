package io.yomzan.app.domain.model

import java.util.concurrent.TimeUnit

internal const val JOURNEY_GAP_SECONDS = 20
private val gapMillis = TimeUnit.SECONDS.toMillis(JOURNEY_GAP_SECONDS.toLong())
private val hourMillis = TimeUnit.HOURS.toMillis(1)

/** A foreground interval from the same event pass as Timeline. End is exclusive. */
data class AppVisit(val pkg: String, val start: Long, val end: Long, val block: Int) {
    val duration get() = end - start

    internal fun follows(previous: AppVisit) =
        block == previous.block && start - previous.end in 0..gapMillis
}

internal data class JourneyStop(
    val pkg: String, val start: Long, val active: Long,
    // A stop can contain short idle gaps. Active time alone cannot tell us when the app was left.
    val end: Long = start + active
)
internal data class JourneySession(val stops: List<JourneyStop>) {
    val active = stops.sumOf { it.active }
}

internal data class JourneyPattern(val from: String, val to: String, val visits: List<JourneyStop>) {
    val active = visits.sumOf { it.active }
}

internal data class AppJourney(
    val sessions: List<JourneySession>,
    val patterns: List<JourneyPattern>,
    val apps: Map<String, AppUsageInfo>,
    val partial: Boolean
) {
    val returns = quickReturns(sessions)
    val switches = sessions.sumOf { it.stops.size - 1 }
    val active = sessions.sumOf { it.active }
}

/** Group in event order. Idle time separates visits but never contributes to active time. */
internal fun TimelineData.journey(hour: Int?): AppJourney {
    require(period == TimelinePeriod.DAY)
    require(hour == null || hour in 0..23)
    val start = startEpochMillis + (hour ?: 0) * hourMillis
    val end = if (hour == null) endEpochMillis else minOf(start + hourMillis, endEpochMillis)
    val sessions = groupSessions(visits, start, end)
    return journeyFromSessions(sessions)
}

internal fun groupSessions(visits: List<AppVisit>, start: Long, end: Long): List<JourneySession> {
    val sessions = mutableListOf<JourneySession>()
    var stops = mutableListOf<JourneyStop>()
    var previous: AppVisit? = null
    for (visit in visits) {
        val clipped = visit.copy(start = maxOf(start, visit.start), end = minOf(end, visit.end))
        if (clipped.duration <= 0) continue
        if (previous != null && !clipped.follows(previous)) {
            sessions.add(JourneySession(stops))
            stops = mutableListOf()
        }
        val last = stops.lastOrNull()
        if (last?.pkg == clipped.pkg) {
            stops[stops.lastIndex] = last.copy(active = last.active + clipped.duration, end = clipped.end)
        } else {
            stops.add(JourneyStop(clipped.pkg, clipped.start, clipped.duration))
        }
        previous = clipped
    }
    if (stops.isNotEmpty()) sessions.add(JourneySession(stops))
    return sessions
}

private fun TimelineData.journeyFromSessions(sessions: List<JourneySession>): AppJourney {
    val pairs = mutableMapOf<Pair<String, String>, MutableList<JourneyStop>>()
    for (session in sessions) {
        for (index in 1 until session.stops.size) {
            val from = session.stops[index - 1]
            val to = session.stops[index]
            pairs.getOrPut(from.pkg to to.pkg) { mutableListOf() }.add(to)
        }
    }
    val patterns = pairs.mapNotNull { (pair, visits) ->
        if (visits.size < 2) null else JourneyPattern(pair.first, pair.second, visits)
    }.sortedWith(compareByDescending<JourneyPattern> { it.visits.size }.thenByDescending { it.active })

    val apps = hourlySlots.flatMap { it.appBreakdown }.associateByTo(mutableMapOf()) { it.packageName }
    topApps.associateByTo(apps) { it.packageName }
    val partial = visits.sumOf { it.duration } < totalDurationMillis
    return AppJourney(sessions.asReversed(), patterns, apps, partial)
}
