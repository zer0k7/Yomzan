package io.yomzan.app.ui.widget

import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.navigation.Screen
import kotlin.math.abs

internal enum class Face(val title: Int, val layout: Int, val destination: Screen) {
    GOAL(R.string.widget_title_goal, R.layout.widget_yomzan_goal, Screen.Timeline),
    ZEN(R.string.widget_title_zen, R.layout.widget_yomzan_zen, Screen.Settings),
    TIMELINE(R.string.widget_title_timeline, R.layout.widget_yomzan_timeline, Screen.Timeline),
    COMMAND(R.string.widget_title_command_center, R.layout.widget_yomzan_command_center, Screen.Report),
    HABITS(R.string.widget_title_habits, R.layout.widget_yomzan_habits, Screen.Report),
    DATA(R.string.widget_title_data, R.layout.widget_yomzan_data, Screen.DataUsage),
    PILL(R.string.widget_title_pill, R.layout.widget_yomzan_pill, Screen.Timeline);

    val needsNetwork get() = this == DATA || this == PILL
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

private fun WidgetSurface.history(values: List<Long>, left: Float, bottom: Float, span: Float, tall: Float, ceiling: Long) {
    val step = span / HOURS
    repeat(HOURS) { hour ->
        val value = values.getOrNull(hour) ?: 0L
        val height = maxOf(3f, tall * (value.toFloat() / ceiling.coerceAtLeast(1)).coerceIn(0f, 1f))
        bar(left + step * hour, bottom - height, step * 0.68f, height,
            if (value == 0L) colors.track else colors.accent)
    }
}

private fun WidgetSurface.meter(x: Float, y: Float, span: Float, progress: Float) {
    bar(x, y, span, 7f, colors.track)
    if (progress > 0) bar(x, y, (span * progress).coerceIn(3f, span), 7f, colors.accent)
}

internal fun WidgetSurface.drawFace(
    face: Face, settings: UserSettings, usage: DailyUsageSummary?, network: DailyDataUsageSummary?, access: Boolean
) {
    val margin = if (face == Face.PILL) 12f else 16f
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
    val goal = DailyAppGoal.remaining(settings.dailyGoalMinutes, 0L).coerceAtLeast(1L)
    val ratio = used.toFloat() / goal
    val duration = DateTimeUtils.formatDuration(used)
    val apps = usage?.apps.orEmpty().filter { it.totalTimeForegroundMillis > 0 }
        .sortedByDescending { it.totalTimeForegroundMillis }
    val info = usage?.habitInsights
    when (face) {
        Face.GOAL -> {
            text(title, margin, h * 0.18f, span, 13f, accent, true)
            text(duration, margin, h * 0.43f, span, 30f, ink, true)
            meter(margin, h * 0.62f, span, ratio)
            text(label(R.string.widget_goal_amount, (used * 100 / goal).toInt(), DateTimeUtils.formatDuration(goal)),
                margin, h * 0.82f, span, 12f, soft)
        }
        Face.ZEN -> {
            val radius = minOf(width, h) * 0.39f
            arc(width / 2, h / 2, radius, 360f, colors.track)
            arc(width / 2, h / 2, radius, 360f * (1f - ratio).coerceIn(0f, 1f), accent)
            val left = width / 2 - radius * 0.78f
            val room = radius * 1.56f
            text(if (used > goal) label(R.string.widget_over) else title,
                left, h / 2 - 11f, room, 11f, soft, align = 0.5f)
            text(DateTimeUtils.formatDuration(abs(goal - used)), left, h / 2 + 9f, room, 18f, ink, true, align = 0.5f)
        }
        Face.TIMELINE, Face.HABITS -> {
            val timeline = face == Face.TIMELINE
            val values = if (timeline) usage!!.hourlySlots.map { it.totalDurationMillis }
                else info?.hourlyUnlocks.orEmpty().map { it.toLong() }
            text(title, margin, h * 0.19f, span * 0.55f, 13f, accent, true)
            text(if (timeline) duration else (info?.deviceUnlocks ?: 0).toString(),
                margin + span * 0.59f, h * 0.19f, span * 0.41f, 20f, ink, true, align = 1f)
            history(values, margin, h * 0.68f, span, h * 0.32f, values.maxOrNull() ?: 1L)
            if (timeline) {
                text(label(R.string.widget_active_count, apps.size), margin, h * 0.84f, span * 0.43f, 11f, soft)
                apps.firstOrNull()?.let {
                    text(label(R.string.widget_top_app, it.appLabel, DateTimeUtils.formatDuration(it.totalTimeForegroundMillis)),
                        margin + span * 0.46f, h * 0.84f, span * 0.54f, 11f, ink, align = 1f)
                }
            } else {
                text(label(R.string.widget_short_opens, info?.ghostOpensCount ?: 0), margin, h * 0.84f, span, 12f, soft)
            }
        }
        Face.COMMAND -> {
            text(title, margin, h * 0.17f, span * 0.5f, 13f, accent, true)
            text(duration, margin + span * 0.63f, h * 0.17f, span * 0.37f, 18f, ink, true, align = 1f)
            if (apps.isEmpty()) text(label(R.string.widget_no_data), margin, h * 0.58f, span, 14f, soft)
            apps.take(MAX_APPS).forEachIndexed { index, app ->
                val y = h * (0.42f + 0.2f * index)
                text(app.appLabel, margin, y, span * 0.36f, 12f, ink)
                meter(margin + span * 0.39f, y - 3.5f, span * 0.31f,
                    app.totalTimeForegroundMillis.toFloat() / apps.first().totalTimeForegroundMillis)
                text(DateTimeUtils.formatDuration(app.totalTimeForegroundMillis),
                    margin + span * 0.74f, y, span * 0.26f, 12f, soft, align = 1f)
            }
        }
        Face.DATA -> {
            val mobile = network!!.totalMobileBytes
            val allowance = (settings.dailyDataBudgetMb * BillingPlan.BYTES_PER_MB).coerceAtLeast(1L)
            text(title, margin, h * 0.18f, span, 13f, accent, true)
            text(DataSizeUtils.formatBytes(mobile), margin, h * 0.42f, span * 0.57f, 22f, ink, true)
            text(label(R.string.widget_goal_amount, (mobile * 100 / allowance).toInt(), DataSizeUtils.formatBytes(allowance)),
                margin + span * 0.59f, h * 0.42f, span * 0.41f, 11f, soft, align = 1f)
            meter(margin, h * 0.6f, span, mobile.toFloat() / allowance)
            text(label(R.string.widget_wifi_amount, DataSizeUtils.formatBytes(network.totalWifiBytes)),
                margin, h * 0.83f, span, 12f, soft)
        }
        Face.PILL -> {
            val right = width / 2 + 8f
            val room = width / 2 - margin - 8f
            bar(width / 2, h * 0.23f, 1f, h * 0.54f, colors.track)
            text(label(R.string.widget_used), margin, h * 0.3f, room, 10f, accent, true)
            text(duration, margin, h * 0.66f, room, 13f, ink, true)
            text(label(R.string.widget_today_data), right, h * 0.3f, room, 10f, accent, true)
            text(DataSizeUtils.formatBytes(network!!.grandTotalBytes), right, h * 0.66f, room, 13f, ink, true)
        }
    }
}
