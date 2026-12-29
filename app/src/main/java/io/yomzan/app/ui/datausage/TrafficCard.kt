package io.yomzan.app.ui.datausage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.components.YomzanCard

@Composable
internal fun TrafficCard(
    state: NetworkSelection,
    summary: DailyDataUsageSummary,
    full: DailyDataUsageSummary,
    select: (NetworkSelection) -> Unit
) {
    val filter = state.filter
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val hour = filter.selectedHour
    val type = filter.networkType
    YomzanCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp, elevation = 0.dp) {
        Column {
            NetworkTabs(NetworkTypeFilter.entries, type, {
                stringResource(when (it) {
                    NetworkTypeFilter.ALL -> R.string.network_all
                    NetworkTypeFilter.MOBILE -> R.string.network_mobile
                    NetworkTypeFilter.WIFI -> R.string.data_filter_wifi
                    NetworkTypeFilter.HOTSPOT -> R.string.data_filter_hotspot
                })
            }) {
                select(state.copy(filter = filter.copy(networkType = it, sortOrder = DataSortOrder.TOTAL_DESC)))
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (hour == null) stringResource(R.string.data_total_bandwidth) else stringResource(R.string.export_hour, hour),
                    Modifier.weight(1f), style = styles.titleMedium, color = colors.onSurfaceVariant)
                if (hour != null) TextButton(onClick = { select(state.copy(filter = filter.copy(selectedHour = null))) }) {
                    Text(stringResource(R.string.timeline_all_day))
                }
            }
            Text(formatBytes(summary.grandTotalBytes), style = styles.displayMedium)
            if (type == NetworkTypeFilter.ALL) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Legend(R.string.network_mobile, summary.totalMobileBytes, true)
                    Legend(R.string.data_filter_wifi, summary.totalWifiBytes, false)
                }
            }
            if (filter.searchQuery.isBlank() && type != NetworkTypeFilter.HOTSPOT) {
                TrafficChart(state, full, select)
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TransferAmount(R.string.network_received, summary.totalMobileRxBytes + summary.totalWifiRxBytes, Modifier.weight(1f))
                TransferAmount(R.string.network_sent, summary.totalMobileTxBytes + summary.totalWifiTxBytes, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RowScope.Legend(label: Int, bytes: Long, mobile: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(if (mobile) colors.primary else colors.onSurfaceVariant, CircleShape))
        Text(stringResource(R.string.network_slot, stringResource(label), formatBytes(bytes)),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
    }
}

@Composable
private fun TransferAmount(label: Int, amount: Long, modifier: Modifier) {
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatBytes(amount), style = MaterialTheme.typography.titleLarge)
    }
}

private data class Sample(val time: Long, val wifi: Long, val mobile: Long) {
    val total = wifi + mobile
}

@Composable
private fun TrafficChart(state: NetworkSelection, data: DailyDataUsageSummary, select: (NetworkSelection) -> Unit) {
    val filter = state.filter
    val day = state.period == DataPeriod.DAY
    val type = filter.networkType
    val colors = MaterialTheme.colorScheme
    val points = remember(data, type, day) {
        fun point(time: Long, wifi: Long, mobile: Long) = Sample(time,
            if (type == NetworkTypeFilter.MOBILE) 0 else wifi,
            if (type == NetworkTypeFilter.WIFI) 0 else mobile)
        if (day) data.hourlyDataPoints.map { point(it.hour.toLong(), it.wifiBytes, it.mobileBytes) }
        else data.multiDayDataPoints.map { point(it.dateEpochMillis, it.wifiBytes, it.mobileBytes) }
    }
    val peak = points.maxByOrNull { it.total } ?: return
    if (peak.total == 0L) return
    fun open(sample: Sample) {
        if (!day) select(state.pick(sample.time, DataPeriod.DAY))
        else {
            val hour = sample.time.toInt()
            select(state.copy(filter = filter.copy(selectedHour = hour.takeUnless { it == filter.selectedHour })))
        }
    }
    @Composable fun time(sample: Sample) = if (day) stringResource(R.string.export_hour, sample.time.toInt())
        else DateTimeUtils.formatShortDate(sample.time)
    val barHeight = 76.dp
    val large = LocalDensity.current.fontScale > 1.35f
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(barHeight)) {
        points.forEach { sample ->
            val chosen = day && filter.selectedHour == sample.time.toInt()
            val opacity = if (filter.selectedHour == null || chosen) 1f else 0.28f
            val description = stringResource(R.string.network_slot, time(sample), formatBytes(sample.total))
            val action = if (sample.total <= 0L) Modifier else Modifier
                .semantics { contentDescription = description }.clickable(role = Role.Button) { open(sample) }
            Box(Modifier.weight(1f).fillMaxHeight().then(action), contentAlignment = Alignment.BottomCenter) {
                val size = maxOf(if (sample.total > 0L) 5.dp else 2.dp, barHeight * (sample.total.toFloat() / peak.total))
                Column(Modifier.widthIn(max = 32.dp).fillMaxWidth(0.72f).height(size)
                    .clip(RoundedCornerShape(4.dp)).background(colors.onSurface.copy(alpha = 0.1f))) {
                    if (sample.wifi > 0) Box(Modifier.weight(sample.wifi.toFloat()).fillMaxWidth()
                        .background(if (type == NetworkTypeFilter.WIFI) colors.primary.copy(alpha = opacity)
                            else colors.onSurfaceVariant.copy(alpha = opacity)))
                    if (sample.mobile > 0) Box(Modifier.weight(sample.mobile.toFloat()).fillMaxWidth()
                        .background(colors.primary.copy(alpha = opacity)))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val ticks = if (day) listOf(0, 6, 12, 18, 23) else listOf(0, points.lastIndex / 2, points.lastIndex).distinct()
        ticks.forEach { index ->
            if (index in points.indices && (!large || index == 0 || index == points.lastIndex)) {
                Text(if (day) stringResource(R.string.timeline_hour_tick, points[index].time.toInt())
                    else time(points[index]), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    if (filter.selectedHour == null) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button) { open(peak) }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.network_peak, time(peak)), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text(formatBytes(peak.total), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp))
        }
    }
}
