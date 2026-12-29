package io.yomzan.app.ui.widget

import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.navigation.Screen
import kotlin.math.abs

internal enum class Face(val title: Int, val layout: Int, val destination: Screen) {
    DASHBOARD(R.string.widget_title_dashboard, R.layout.widget_yomzan_dashboard, Screen.Timeline),
    GOAL(R.string.widget_title_goal, R.layout.widget_yomzan_goal, Screen.Timeline),
    ZEN(R.string.widget_title_zen, R.layout.widget_yomzan_zen, Screen.Settings),
    TIMELINE(R.string.widget_title_timeline, R.layout.widget_yomzan_timeline, Screen.Timeline),
    COMMAND(R.string.widget_title_command_center, R.layout.widget_yomzan_command_center, Screen.Report),
    HABITS(R.string.widget_title_habits, R.layout.widget_yomzan_habits, Screen.Report),
    DATA(R.string.widget_title_data, R.layout.widget_yomzan_data, Screen.DataUsage),
    PILL(R.string.widget_title_pill, R.layout.widget_yomzan_pill, Screen.Timeline);

    val needsNetwork get() = this == DATA || this == PILL || this == DASHBOARD
}

internal data class WidgetColors(val text: Int, val muted: Int, val accent: Int, val track: Int)

internal interface WidgetSurface {
    val width: Float
    val height: Float
    val colors: WidgetColors
    fun label(id: Int, vararg args: Any): String
    fun text(value: String, x: Float, centerY: Float, span: Float, size: Float, color: Int, bold: Boolean = false, align: Float = 0f)
    fun bar(x: Float, y: Float, width: Float, height: Float, color: Int)
    fun arc(x: Float, y: Float, radius: Float, sweep: Float, color: Int)
}

private const val HOURS = 24
private const val MAX_APPS = 3
private const val GOAL_SEGMENTS = 16
private const val FULL_CIRCLE = 360f

private fun WidgetSurface.history(values: List<Long>, left: Float, bottom: Float, span: Float, tall: Float, ceiling: Long) {
    val step = span / HOURS
    repeat(HOURS) { hour ->
        val value = values.getOrNull(hour) ?: 0L
        val height = maxOf(3f, tall * (value.toFloat() / ceiling.coerceAtLeast(1)).coerceIn(0f, 1f))
        bar(left + step * hour, bottom - height, step * 0.68f, height,
            when {
                value == 0L -> colors.track
                value == ceiling -> colors.text
                else -> colors.accent
            })
    }
}

private fun WidgetSurface.meter(x: Float, y: Float, span: Float, progress: Float) {
    bar(x, y, span, 7f, colors.track)
    if (progress > 0) bar(x, y, (span * progress).coerceIn(3f, span), 7f, colors.accent)
}

internal fun WidgetSurface.drawFace(
    face: Face, settings: UserSettings, usage: DailyUsageSummary?, network: DailyDataUsageSummary?, access: Boolean
) {
    val compact = face == Face.PILL && height < 100f
    val margin = if (compact) minOf(14f, width * 0.06f) else minOf(20f, width * 0.087f)
    val typeScale = (height / 145f).coerceIn(0.85f, 1.35f)
    val heading = 16f * typeScale
    val caption = 14f * typeScale
    val span = width - 2 * margin
    val ink = colors.text
    val soft = colors.muted
    val accent = colors.accent
    val h = height
    val title = label(face.title)
    if (!access || (face != Face.DATA && usage == null) || (face.needsNetwork && network == null)) {
        text(title, margin, h * 0.32f, span, 12f, accent, true)
        text(label(if (access) R.string.widget_sync_error else R.string.widget_open_access),
            margin, h * 0.65f, span, 14f, ink, true)
        return
    }
    val used = usage?.totalScreenTimeMillis ?: 0L
    val goal = DailyAppGoal.remaining(settings.dailyGoalMinutes, 0L)
    val ratio = if (goal > 0) used.toFloat() / goal else 0f
    val duration = DateTimeUtils.formatDuration(used)
    val apps = usage?.apps.orEmpty().filter { it.totalTimeForegroundMillis > 0 }
        .sortedByDescending { it.totalTimeForegroundMillis }
    val info = usage?.habitInsights
    val hours = usage?.hourlySlots.orEmpty().associate { it.hour to it.totalDurationMillis }
    val activity = List(HOURS) { hours[it] ?: 0L }
    if (goal <= 0 && (face == Face.GOAL || face == Face.ZEN)) {
        text(label(R.string.widget_used), margin, h * 0.19f, span, heading, accent, true)
        text(duration, margin, h * 0.45f, span, minOf(34f * typeScale, span * 0.27f), ink, true)
        if (face == Face.ZEN) {
            text(label(R.string.app_goal_off), margin, h * 0.78f, span, caption, soft)
        } else {
            history(activity, margin, h * 0.86f, span, h * 0.24f, activity.maxOrNull() ?: 1L)
        }
        return
    }
    when (face) {
        Face.GOAL -> {
            text(title, margin, h * 0.19f, span, heading, accent, true)
            text(duration, margin, h * 0.43f, span, minOf(34f * typeScale, span * 0.27f), ink, true)
            val step = span / GOAL_SEGMENTS
            repeat(GOAL_SEGMENTS) { segment ->
                bar(margin + step * segment, h * 0.59f, step * 0.72f, h * 0.1f,
                    if (segment < ratio * GOAL_SEGMENTS) accent else colors.track)
            }
            text(label(R.string.widget_goal_amount, (used * 100 / goal).toInt(), DateTimeUtils.formatDuration(goal)),
                margin, h * 0.82f, span, caption, soft, true)
        }
        Face.ZEN -> {
            val radius = minOf(width, h) * 0.413f
            arc(width / 2, h / 2, radius, 360f, colors.track)
            arc(width / 2, h / 2, radius, 360f * (1f - ratio).coerceIn(0f, 1f), accent)
            val left = width / 2 - radius * 0.78f
            val room = radius * 1.56f
            text(if (used > goal) label(R.string.widget_over) else title,
                left, h / 2 - radius * 0.22f, room, radius * 0.22f, soft, align = 0.5f)
            text(DateTimeUtils.formatDuration(abs(goal - used)), left, h / 2 + radius * 0.17f, room, radius * 0.35f, ink, true, align = 0.5f)
        }
        Face.TIMELINE, Face.HABITS -> {
            val timeline = face == Face.TIMELINE
            val values = if (timeline) activity
                else info?.hourlyUnlocks.orEmpty().map { it.toLong() }
            text(title, margin, h * 0.19f, span * 0.55f, heading, accent, true)
            text(if (timeline) duration else (info?.deviceUnlocks ?: 0).toString(),
                margin + span * 0.59f, h * 0.19f, span * 0.41f, 27f * typeScale, ink, true, align = 1f)
            history(values, margin, h * 0.68f, span, h * 0.34f, values.maxOrNull() ?: 1L)
            if (timeline) {
                text(label(R.string.widget_active_count, apps.size), margin, h * 0.84f, span * 0.43f, caption, soft)
                apps.firstOrNull()?.let {
                    text(label(R.string.widget_top_app, it.appLabel, DateTimeUtils.formatDuration(it.totalTimeForegroundMillis)),
                        margin + span * 0.46f, h * 0.84f, span * 0.54f, caption, ink, align = 1f)
                }
            } else {
                text(label(R.string.widget_short_opens, info?.ghostOpensCount ?: 0), margin, h * 0.84f, span, caption, soft)
            }
        }
        Face.COMMAND -> {
            text(title, margin, h * 0.17f, span * 0.5f, heading, accent, true)
            text(duration, margin + span * 0.63f, h * 0.17f, span * 0.37f, 24f * typeScale, ink, true, align = 1f)
            if (apps.isEmpty()) text(label(R.string.widget_no_data), margin, h * 0.58f, span, 14f, soft)
            apps.take(MAX_APPS).forEachIndexed { index, app ->
                val y = h * (0.42f + 0.2f * index)
                text(app.appLabel, margin, y, span * 0.36f, caption, ink, true)
                meter(margin + span * 0.39f, y - 3.5f, span * 0.31f,
                    app.totalTimeForegroundMillis.toFloat() / apps.first().totalTimeForegroundMillis)
                text(DateTimeUtils.formatDuration(app.totalTimeForegroundMillis),
                    margin + span * 0.74f, y, span * 0.26f, caption, ink, true, align = 1f)
            }
        }
        Face.DATA -> {
            val mobile = network!!.totalMobileBytes
            val allowance = settings.dailyDataBudgetMb * BillingPlan.BYTES_PER_MB
            val radius = minOf(h * 0.28f, span * 0.15f)
            val centerX = width - margin - radius
            val budgetRatio = mobile.toFloat() / allowance.coerceAtLeast(1L)
            val left = if (allowance > 0) span - radius * 2 - 14f else span
            text(title, margin, h * 0.18f, left, heading, accent, true)
            text(DataSizeUtils.formatBytes(mobile), margin, h * 0.43f, left, minOf(31f * typeScale, left * 0.205f), ink, true)
            if (allowance > 0) {
                arc(centerX, h * 0.45f, radius, FULL_CIRCLE, colors.track)
                arc(centerX, h * 0.45f, radius, FULL_CIRCLE * budgetRatio.coerceAtMost(1f), accent)
                text(label(R.string.widget_percent, (budgetRatio * 100).toInt()), centerX - radius * 0.82f,
                    h * 0.45f, radius * 1.64f, radius * 0.5f, ink, true, align = 0.5f)
                text(label(R.string.widget_budget_amount, DataSizeUtils.formatBytes(allowance)),
                    margin, h * 0.65f, left, caption, soft)
            } else {
                val share = mobile.toFloat() / network.grandTotalBytes.coerceAtLeast(1L)
                meter(margin, h * 0.61f, span, share)
            }
            text(label(R.string.widget_wifi_amount, DataSizeUtils.formatBytes(network.totalWifiBytes)),
                margin, h * 0.84f, span, caption, ink, true)
        }
        Face.PILL, Face.DASHBOARD -> {
            val data = requireNotNull(network)
            val room = span * 0.47f
            val right = width - margin - room
            if (compact) {
                val valueSize = minOf(25f, h * 0.35f, room * 0.245f)
                val labelSize = minOf(15f, h * 0.24f, room * 0.19f)
                bar(width / 2, h * 0.2f, 1.5f, h * 0.6f, colors.track)
                text(label(R.string.widget_used), margin, h * 0.29f, room, labelSize, accent, true)
                text(duration, margin, h * 0.66f, room, valueSize, ink, true)
                text(label(R.string.widget_today_data), right, h * 0.29f, room, labelSize, accent, true)
                text(DataSizeUtils.formatBytes(data.grandTotalBytes), right, h * 0.66f, room, valueSize, ink, true)
            } else {
                val metricSize = minOf(caption, room * 0.101f)
                val valueSize = minOf(30f * typeScale, room * 0.25f)
                text(label(R.string.widget_used), margin, h * 0.16f, room, heading, accent, true)
                text(duration, margin, h * 0.37f, room, valueSize, ink, true)
                text(label(R.string.widget_today_data), right, h * 0.16f, room, heading, accent, true)
                text(DataSizeUtils.formatBytes(data.grandTotalBytes), right, h * 0.37f, room, valueSize, ink, true)
                bar(width / 2, h * 0.13f, 1.5f, h * 0.74f, colors.track)
                history(activity, margin, h * 0.83f, room, h * 0.28f, activity.maxOrNull() ?: 1L)
                val portion = data.totalMobileBytes.toFloat() / data.grandTotalBytes.coerceAtLeast(1L)
                meter(right, h * 0.53f, room, portion)
                for ((index, pair) in listOf(
                    R.string.widget_combo_mobile to data.totalMobileBytes,
                    R.string.widget_combo_wifi to data.totalWifiBytes
                ).withIndex()) {
                    val y = h * (0.7f + index * 0.16f)
                    text(label(pair.first), right, y, room * 0.40f, metricSize, if (index == 0) accent else soft, true)
                    text(DataSizeUtils.formatBytes(pair.second), right + room * 0.4f, y, room * 0.6f,
                        metricSize, ink, true, align = 1f)
                }
            }
        }
    }
}
