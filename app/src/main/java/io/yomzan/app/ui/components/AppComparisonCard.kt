package io.yomzan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.AppUsageInfo

@Composable
fun AppComparisonCard(apps: List<AppUsageInfo>, modifier: Modifier = Modifier) {
    if (apps.size < 2) return
    var first by rememberSaveable { mutableStateOf(apps.first().packageName) }
    var second by rememberSaveable { mutableStateOf(apps[1].packageName) }
    var choosingFirst by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val left = apps.find { it.packageName == first } ?: apps.first { it.packageName != second }
    val right = apps.find { it.packageName == second && it.packageName != left.packageName }
        ?: apps.first { it.packageName != left.packageName }
    val colors = MaterialTheme.colorScheme
    YomzanCard(modifier.fillMaxWidth(), elevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(left, right).forEach { app ->
                    val isFirst = app == left
                    val expanded = choosingFirst == isFirst
                    val hint = stringResource(if (isFirst) R.string.comparison_select_app_a else R.string.comparison_select_app_b)
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                        .background(if (expanded) colors.primaryContainer else colors.surfaceVariant)
                        .clickable(role = Role.Button, onClickLabel = hint) {
                            choosingFirst = if (expanded) null else isFirst
                        }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(app.appLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
                    }
                }
            }
            choosingFirst?.let { isFirst ->
                val excluded = if (isFirst) right else left
                val selected = if (isFirst) left else right
                val options = apps.filterNot { it.packageName == excluded.packageName }
                key(isFirst) {
                    val state = rememberLazyListState(initialFirstVisibleItemIndex = options.indexOf(selected))
                    LazyColumn(Modifier.heightIn(max = 224.dp), state = state) {
                        items(options, key = { it.packageName }) { app ->
                            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                                .selectable(app == selected, role = Role.RadioButton) {
                                    if (isFirst) first = app.packageName else second = app.packageName
                                    choosingFirst = null
                                }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(app.appLabel, style = MaterialTheme.typography.titleMedium,
                                    color = if (app == selected) colors.primary else colors.onSurface)
                                Text(app.packageName, style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            ComparisonLine(R.string.timeline_time, left.totalTimeForegroundMillis, right.totalTimeForegroundMillis)
            ComparisonLine(R.string.report_launches, left.launchCount.toLong(), right.launchCount.toLong(), count = true)
            ComparisonLine(R.string.analytics_per_launch,
                left.avgSessionDurationMillis.takeIf { left.launchCount > 0 },
                right.avgSessionDurationMillis.takeIf { right.launchCount > 0 })
        }
    }
}

@Composable
private fun ComparisonLine(title: Int, left: Long?, right: Long?, count: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography
    @Composable fun label(number: Long?) = when {
        number == null -> stringResource(R.string.analytics_unavailable)
        count -> stringResource(R.string.analytics_count, number)
        else -> DateTimeUtils.formatDuration(number)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = style.bodyMedium, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label(left), style = style.titleLarge)
            Text(label(right), style = style.titleLarge)
        }
        if (left != null && right != null && left + right > 0L) {
            Row(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
                if (left > 0L) Box(Modifier.weight(left.toFloat()).fillMaxHeight().background(colors.primary))
                if (right > 0L) Box(Modifier.weight(right.toFloat()).fillMaxHeight().background(colors.onSurfaceVariant))
            }
        }
    }
}
