package io.yomzan.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import io.yomzan.app.domain.model.DailyAppGoal
import kotlinx.coroutines.launch
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.AppCategory
import io.yomzan.app.domain.model.AppDetailInfo
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.ui.theme.ColorRemoved

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailBottomSheet(
    appDetail: AppDetailInfo,
    onDismissRequest: () -> Unit,
    onSaveOverride: suspend (CustomAppOverride) -> Unit,
    periodLabel: String? = null,
    showLaunches: Boolean = true
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedCategory by rememberSaveable(appDetail.packageName) { mutableStateOf(appDetail.category) }
    var isDistraction by rememberSaveable(appDetail.packageName) { mutableStateOf(appDetail.isDistraction) }
    var isWifiPreferred by rememberSaveable(appDetail.packageName) { mutableStateOf(appDetail.isWifiPreferred) }

    var goal by rememberSaveable(appDetail.packageName) { mutableStateOf(appDetail.dailyLimitMinutes?.toString().orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Surface(
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                shape = RoundedCornerShape(2.dp)
            ) {
                Box(modifier = Modifier.size(width = 36.dp, height = 4.dp))
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconView(
                        packageName = appDetail.packageName,
                        appName = appDetail.appLabel,
                        isRemoved = appDetail.isRemoved,
                        size = 56.dp
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = appDetail.appLabel,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (appDetail.isRemoved) ColorRemoved else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = appDetail.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (appDetail.isDistraction) {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.timeline_flagged),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            if (periodLabel != null) {
                item {
                    Text(periodLabel, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Key Metrics Grid
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        title = stringResource(R.string.timeline_time),
                        value = DateTimeUtils.formatDuration(appDetail.todayForegroundMillis),
                        modifier = Modifier.weight(1f)
                    )
                    if (showLaunches) {
                        MetricTile(
                            title = stringResource(R.string.timeline_detail_launches),
                            value = "${appDetail.todayLaunchCount}",
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            title = stringResource(R.string.timeline_detail_average),
                            value = DateTimeUtils.formatDuration(appDetail.todayAvgSessionMillis),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Single-App 24h Activity Profile
            if (appDetail.hourlySlots.any { it.totalDurationMillis > 0 }) {
                item {
                    Text(
                        text = stringResource(R.string.app_detail_hourly_distribution),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleAppHourlyBarChart(hourlySlots = appDetail.hourlySlots)
                }
            }

            // 7-Day History Trajectory
            if (appDetail.recentDaysUsage.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.app_detail_weekly_trajectory),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleApp7DayChart(recentDaysUsage = appDetail.recentDaysUsage)
                }
            }

            // Ghost Micro-Checks
            if (appDetail.ghostOpensCount > 0) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.app_detail_ghost_opens_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.app_detail_ghost_opens_desc, appDetail.ghostOpensCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (!appDetail.isRemoved) {
                item { AppControls(appDetail.packageName, goal) { goal = it } }
            }

            // Category Reassignment Chips
            item {
                Text(
                    text = stringResource(R.string.app_detail_category_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val categories = listOf(
                        AppCategory.PRODUCTIVITY, AppCategory.SOCIAL, AppCategory.ENTERTAINMENT,
                        AppCategory.GAMES, AppCategory.COMMUNICATION, AppCategory.UTILITIES,
                        AppCategory.SYSTEM, AppCategory.OTHER
                    )
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }

            // Distraction Flag Toggle
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_detail_distraction_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.app_detail_distraction_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = isDistraction,
                        onCheckedChange = { isDistraction = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Wi-Fi Preferred Toggle
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_wifi_preferred),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.app_wifi_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = isWifiPreferred,
                        onCheckedChange = { isWifiPreferred = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Save Action Button
            item {
                if (failed) Text(stringResource(R.string.settings_save_failed), color = MaterialTheme.colorScheme.error)
                Button(
                    enabled = !saving && DailyAppGoal.valid(goal),
                    onClick = {
                        if (!saving) {
                            saving = true
                            val draft = CustomAppOverride(appDetail.packageName, selectedCategory, isDistraction,
                                isWifiPreferred, goal.toIntOrNull())
                            scope.launch {
                                try {
                                    onSaveOverride(draft)
                                    onDismissRequest()
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    failed = true
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = stringResource(R.string.app_detail_save_changes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SingleAppHourlyBarChart(
    hourlySlots: List<io.yomzan.app.domain.model.HourlyUsageSlot>,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxDuration = hourlySlots.maxOfOrNull { it.totalDurationMillis } ?: 1L

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(80.dp)
            .padding(horizontal = 4.dp)
    ) {
        val count = 24
        val barWidth = (size.width / count) * 0.7f
        val slotSpacing = size.width / count

        for (h in 0 until count) {
            val slot = hourlySlots.getOrNull(h)
            val duration = slot?.totalDurationMillis ?: 0L
            val heightRatio = if (maxDuration > 0) (duration.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f) else 0f
            val x = h * slotSpacing + (slotSpacing - barWidth) / 2f
            val barHeight = maxOf(4f, heightRatio * size.height)

            // Background baseline slot
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, size.height - 4f),
                size = Size(barWidth, 4f),
                cornerRadius = CornerRadius(2f, 2f)
            )

            // Active bar
            if (duration > 0) {
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }
        }
    }
}

@Composable
private fun SingleApp7DayChart(
    recentDaysUsage: List<Pair<Long, Long>>,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxDuration = recentDaysUsage.maxOfOrNull { it.second } ?: 1L

    val textPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 24f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(90.dp)
            .padding(horizontal = 8.dp)
    ) {
        val count = recentDaysUsage.size
        val chartHeight = size.height - 26f
        val barWidth = (size.width / count) * 0.5f
        val slotSpacing = size.width / count

        for (i in 0 until count) {
            val (dateMillis, duration) = recentDaysUsage[i]
            val heightRatio = if (maxDuration > 0) (duration.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f) else 0f
            val x = i * slotSpacing + (slotSpacing - barWidth) / 2f
            val barHeight = maxOf(4f, heightRatio * chartHeight)

            val dayLabel = DateTimeUtils.toZonedDateTime(dateMillis).dayOfWeek.name.take(3)

            // Bar
            drawRoundRect(
                color = if (duration > 0) primaryColor else trackColor,
                topLeft = Offset(x, chartHeight - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(4f, 4f)
            )

            // Day label
            drawContext.canvas.nativeCanvas.drawText(
                dayLabel,
                x + barWidth / 2f,
                size.height - 2f,
                textPaint
            )
        }
    }
}
