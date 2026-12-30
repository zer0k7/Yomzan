package io.yomzan.app.domain.model

import java.util.concurrent.TimeUnit

internal enum class ReturnWindow(val minutes: Int) {
    ONE(1), FIVE(5), FIFTEEN(15);
    val millis = TimeUnit.MINUTES.toMillis(minutes.toLong())
}

internal data class ReturnVisit(val stop: JourneyStop, val away: Long)

internal data class AppReturns(val pkg: String, val visits: List<ReturnVisit>) {
    val active = visits.sumOf { it.stop.active }
}

internal data class ReturnReport(val apps: List<AppReturns>) {
    val count = apps.sumOf { it.visits.size }
    val active = apps.sumOf { it.active }
}

/** Sessions are newest first, but stops inside each session are chronological. */
internal fun quickReturns(sessions: List<JourneySession>): Map<ReturnWindow, ReturnReport> {
    val lastEnd = mutableMapOf<String, Long>()
    val returns = mutableMapOf<String, MutableList<ReturnVisit>>()
    for (session in sessions.asReversed()) {
        for (stop in session.stops) {
            val previous = lastEnd.put(stop.pkg, stop.end) ?: continue
            val away = stop.start - previous
            if (away in 1..ReturnWindow.FIFTEEN.millis) {
                returns.getOrPut(stop.pkg) { mutableListOf() }.add(ReturnVisit(stop, away))
            }
        }
    }
    // Compute the three views alongside the journey on the worker dispatcher.
    return ReturnWindow.entries.associateWith { window ->
        val apps = returns.mapNotNull { (pkg, visits) ->
            val matches = visits.asReversed().filter { it.away <= window.millis }
            if (matches.isEmpty()) null else AppReturns(pkg, matches)
        }.sortedWith(compareByDescending<AppReturns> { it.active }
            .thenByDescending { it.visits.size }.thenBy { it.pkg })
        ReturnReport(apps)
    }
}
