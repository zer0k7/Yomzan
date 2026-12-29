package io.yomzan.app.domain.model

/** Attribute each instant to the most recently focused app, including on split screens. */
internal class ForegroundSessions(
    private val start: Long,
    private val end: Long,
    private val record: (String, Long, Long) -> Unit
) {
    private var current: String? = null
    private var activity: String? = null
    private var since = start
    private var interactive: Boolean? = null
    private var unlocked = false
    private var locked = false

    fun resume(pkg: String, name: String?, time: Long): Boolean {
        if (time >= end || interactive == false || locked) return false
        if (current == pkg) {
            activity = name
            return false
        }
        finish(time)
        current = pkg
        activity = name
        since = maxOf(time, start)
        return time >= start
    }

    fun pause(pkg: String, name: String?, time: Long) {
        if (current == pkg && (name == null || activity == null || activity == name)) finish(time)
    }

    fun wake(): Boolean {
        val changed = interactive != true
        interactive = true
        return changed
    }

    fun unlock(): Boolean {
        val changed = !unlocked
        unlocked = true
        locked = false
        interactive = true
        return changed
    }

    fun lock(time: Long, keyguard: Boolean) {
        finish(time)
        unlocked = false
        if (keyguard) locked = true else interactive = false
    }

    fun finish(time: Long) {
        val pkg = current ?: return
        val until = minOf(time, end)
        if (since < until) record(pkg, since, until)
        current = null
        activity = null
    }
}

internal fun overnightUsage(
    appsByUid: Map<Int, DataUsageInfo>,
    bytesByUid: Map<Int, Long>
): List<SleepDataLeakInfo> {
    val total = bytesByUid.values.sum()
    if (total <= 0) return emptyList()
    return bytesByUid.mapNotNull { (uid, bytes) ->
        val app = appsByUid[uid] ?: return@mapNotNull null
        if (app.isHotspot || bytes < NIGHT_DISPLAY_MIN_BYTES) return@mapNotNull null
        SleepDataLeakInfo(app, bytes, 100f * bytes / total)
    }.sortedByDescending { it.sleepBytes }
}

private const val NIGHT_DISPLAY_MIN_BYTES = 512L * 1024

/** Completed IST days only. An unrecorded day is not evidence that the goal was met. */
internal fun recordedGoals(
    minutes: Int,
    endExclusive: java.time.LocalDate,
    days: Map<java.time.LocalDate, Long>
): DisciplineStreaks {
    if (minutes <= 0) return DisciplineStreaks()
    val successes = days.filter { (date, used) ->
        date < endExclusive && DailyAppGoal.remaining(minutes, used) >= 0
    }.keys.sorted()
    var best = 0
    var running = 0
    var previous: java.time.LocalDate? = null
    for (date in successes) {
        running = if (previous?.plusDays(1) == date) running + 1 else 1
        best = maxOf(best, running)
        previous = date
    }
    return DisciplineStreaks(
        goalStreakDays = if (previous == endExclusive.minusDays(1)) running else 0,
        bestGoalStreakDays = best,
        goalsMetLastWeek = successes.count { it >= endExclusive.minusDays(7) },
        goalsMetLastMonth = successes.count { it >= endExclusive.minusDays(30) }
    )
}
