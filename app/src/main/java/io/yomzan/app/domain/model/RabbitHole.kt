package io.yomzan.app.domain.model

import java.util.concurrent.TimeUnit

internal const val SESSION_LOOKBACK_DAYS = 7
internal const val MIN_STARTS = 3
internal const val MIN_LONG_SESSIONS = 2
private val boundaryGuard = TimeUnit.SECONDS.toMillis(JOURNEY_GAP_SECONDS.toLong())

/** A verified day of events, held in memory only while reviewing sessions. */
data class SessionDay(
    val start: Long,
    val end: Long,
    val visits: List<AppVisit>,
    val labels: Map<String, String>
)

internal enum class LongSessionWindow(val minutes: Int) {
    TEN(10), TWENTY(20), THIRTY(30)
}

internal data class StartingApp(val pkg: String, val sessions: List<JourneySession>) {
    val average = sessions.sumOf { it.active } / sessions.size
    fun matches(window: LongSessionWindow): List<JourneySession> {
        val threshold = TimeUnit.MINUTES.toMillis(window.minutes.toLong())
        return sessions.filter { it.stops.size > 1 && it.active >= threshold }
    }
}

internal data class RabbitHoleReport(
    val days: List<Long>,
    val labels: Map<String, String>,
    val starts: List<StartingApp>
) {
    val count = starts.sumOf { it.sessions.size }

    fun ranked(window: LongSessionWindow): List<Pair<StartingApp, List<JourneySession>>> =
        starts.filter { it.sessions.size >= MIN_STARTS }
            .map { it to it.matches(window) }
            .filter { it.second.size >= MIN_LONG_SESSIONS }
            .sortedWith(compareByDescending<Pair<StartingApp, List<JourneySession>>> { it.second.size }
                .thenByDescending { it.second.sumOf { session -> session.active } }
                .thenBy { it.first.pkg })
}

internal fun rabbitHoles(days: List<SessionDay>): RabbitHoleReport {
    val ordered = days.distinctBy { it.start }.sortedBy { it.start }
    val sessions = ordered.flatMap { day ->
        // An adjacent day could change the first app or duration of a clipped session.
        groupSessions(day.visits, day.start, day.end).filter {
            it.stops.first().start - day.start > boundaryGuard &&
                day.end - it.stops.last().end > boundaryGuard
        }
    }
    val starts = sessions.asReversed().groupBy { it.stops.first().pkg }
        .map { (pkg, entries) -> StartingApp(pkg, entries) }
    val labels = mutableMapOf<String, String>()
    ordered.forEach { labels.putAll(it.labels) }
    return RabbitHoleReport(ordered.map { it.start }, labels, starts)
}
