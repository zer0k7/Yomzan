package io.yomzan.app.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.model.TimelineSelection
import io.yomzan.app.ui.components.YomzanCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val HOURS = 24
private const val MONTHS = 12
private const val HOUR_TICK = 6
private const val MONTH_TICK = 3
private const val DAYS_PER_WEEK = 7
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

private data class Bucket(val date: LocalDate, val duration: Long)

private fun TimelineSelection.openBucket(index: Int, bucket: Bucket) = when (period) {
    TimelinePeriod.DAY -> copy(hour = index.takeUnless { it == hour })
    TimelinePeriod.YEAR -> select(bucket.date, TimelinePeriod.MONTH)
    else -> select(bucket.date, TimelinePeriod.DAY)
}

private fun TimelineData.buckets(first: LocalDate): List<Bucket> {
    if (period == TimelinePeriod.DAY) {
        val hours = hourlySlots.associateBy { it.hour }
        return List(HOURS) { Bucket(first, hours[it]?.totalDurationMillis ?: 0L) }
    }
    val days = dailySummaries.associate {
        DateTimeUtils.toZonedDateTime(it.dateEpochMillis).toLocalDate() to it.totalScreenTimeMillis
    }
    if (period == TimelinePeriod.YEAR) {
        val months = LongArray(MONTHS)
        days.forEach { (day, duration) -> months[day.monthValue - 1] += duration }
        return List(MONTHS) { Bucket(first.plusMonths(it.toLong()), months[it]) }
    }
    return List(if (period == TimelinePeriod.WEEK) DAYS_PER_WEEK else first.lengthOfMonth()) {
        val date = first.plusDays(it.toLong())
        Bucket(date, days[date] ?: 0L)
    }
}

@Composable
internal fun TimelineOverview(
    data: TimelineData,
    selection: TimelineSelection,
    dailyGoalMinutes: Int,
    onSelect: (TimelineSelection) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val day = data.period == TimelinePeriod.DAY
    val goal = TimeUnit.MINUTES.toMillis(dailyGoalMinutes.toLong())
    val recorded = data.dailySummaries.size
    val buckets = remember(data) { data.buckets(selection.window.firstDate) }
    val peak = buckets.indices.maxBy { buckets[it].duration }
    val highlight = selection.hour ?: peak
    val total = data.totalDurationMillis
    val showChart = buckets[peak].duration > 0
    val largeText = LocalDensity.current.fontScale > 1.3f

    YomzanCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp, elevation = 0.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.timeline_time), style = styles.titleMedium, color = colors.onSurfaceVariant)
                    Text(DateTimeUtils.formatDuration(total),
                        style = if (largeText || data.period == TimelinePeriod.YEAR) styles.displayMedium else styles.displayLarge,
                        color = colors.onSurface)
                    if (day && goal > 0) {
                        Text(stringResource(R.string.timeline_summary_goal, DateTimeUtils.formatDuration(goal)),
                            style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    } else if (!day && recorded > 0) {
                        Text(stringResource(R.string.timeline_average, DateTimeUtils.formatDuration(total / recorded)),
                            style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                if (day && goal > 0 && !largeText) {
                    GoalRing(total.toFloat() / goal)
                } else if (!day && !largeText) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(stringResource(R.string.timeline_days, recorded),
                            style = styles.headlineMedium, color = colors.onSurface)
                        Text(stringResource(R.string.timeline_recorded_days),
                            style = styles.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (showChart) {
                Spacer(Modifier.height(18.dp))
                UsageBars(buckets, highlight, selection, onSelect)
                val label = bucketLabel(data.period, highlight, buckets[highlight])
                val time = DateTimeUtils.formatDuration(buckets[highlight].duration)
                val peakLink = if (selection.hour != null) Modifier else Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { onSelect(selection.openBucket(peak, buckets[peak])) }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(peakLink),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).background(colors.primary, CircleShape))
                    if (selection.hour != null) {
                        Text(stringResource(R.string.timeline_peak_time, label, time),
                            Modifier.weight(1f), style = styles.titleMedium)
                        TextButton(onClick = { onSelect(selection.copy(hour = null)) }) {
                            Text(stringResource(R.string.timeline_all_day))
                        }
                    } else {
                        Text(stringResource(R.string.timeline_peak, label), Modifier.weight(1f),
                            color = colors.onSurfaceVariant, style = styles.bodyMedium)
                        Text(time, style = styles.titleMedium)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                            Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalRing(fraction: Float) {
    val colors = MaterialTheme.colorScheme
    val accent = if (fraction > 1f) colors.error else colors.primary
    Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(accent.copy(alpha = 0.14f), style = stroke)
            if (fraction > 0f) drawArc(accent, -90f, 360f * fraction.coerceAtMost(1f), false, style = stroke)
        }
        Text(stringResource(R.string.timeline_percentage, (fraction * 100).toInt()),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun bucketLabel(period: TimelinePeriod, index: Int, bucket: Bucket) = when (period) {
    TimelinePeriod.DAY -> stringResource(R.string.export_hour, index)
    TimelinePeriod.WEEK, TimelinePeriod.MONTH -> shortDate.format(bucket.date)
    TimelinePeriod.YEAR -> shortMonth.format(bucket.date)
}

@Composable
private fun UsageBars(
    buckets: List<Bucket>,
    highlight: Int,
    selection: TimelineSelection,
    onSelect: (TimelineSelection) -> Unit
) {
    val period = selection.period
    val colors = MaterialTheme.colorScheme
    val maximum = buckets.maxOf { it.duration }.coerceAtLeast(1L)
    val step = when (period) {
        TimelinePeriod.DAY -> HOUR_TICK
        TimelinePeriod.WEEK -> if (LocalDensity.current.fontScale > 1.3f) 2 else 1
        TimelinePeriod.MONTH -> DAYS_PER_WEEK
        TimelinePeriod.YEAR -> MONTH_TICK
    }
    Row(Modifier.fillMaxWidth().height(88.dp)) {
        buckets.forEachIndexed { index, bucket ->
            val active = index == highlight
            val hasData = bucket.duration > 0L
            val description = stringResource(R.string.timeline_open_bucket,
                bucketLabel(period, index, bucket), DateTimeUtils.formatDuration(bucket.duration))
            val action = if (!hasData) Modifier else Modifier
                .semantics {
                    contentDescription = description
                    selected = selection.hour == index
                }
                .clickable(role = Role.Button) {
                    onSelect(selection.openBucket(index, bucket))
                }
            Box(Modifier.weight(1f).fillMaxHeight().then(action), contentAlignment = Alignment.BottomCenter) {
                val fraction = bucket.duration.toFloat() / maximum
                val shape = RoundedCornerShape(4.dp)
                val tint = when {
                    active -> colors.primary
                    !hasData -> colors.onSurface.copy(alpha = 0.13f)
                    selection.hour != null -> colors.primary.copy(alpha = 0.28f)
                    else -> colors.primary.copy(alpha = 0.54f)
                }
                Box(Modifier.fillMaxWidth(0.68f).height(maxOf(if (hasData) 5.dp else 2.dp, 86.dp * fraction))
                    .clip(shape).background(tint))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        for (index in buckets.indices step step) {
            val date = buckets[index].date
            val tick = when (period) {
                TimelinePeriod.DAY -> stringResource(R.string.timeline_hour_tick, index)
                TimelinePeriod.WEEK -> weekday.format(date)
                TimelinePeriod.MONTH -> stringResource(R.string.timeline_day_tick, date.dayOfMonth)
                TimelinePeriod.YEAR -> shortMonth.format(date)
            }
            Box(Modifier.weight(minOf(step, buckets.size - index).toFloat()),
                contentAlignment = if (step == 1) Alignment.Center else Alignment.CenterStart) {
                Text(tick, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}
