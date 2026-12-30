package io.yomzan.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.ui.widget.Face
import kotlinx.coroutines.delay

private val ChoiceGap = 12.dp
private val SectionGap = 18.dp
private val PageInset = 20.dp
private const val REFRESH_FEEDBACK_MS = 2500L

// Match the target grid sizes in the launcher provider XML.
private enum class LayoutChoice(val face: Face, val description: Int, val columns: Int, val rows: Int) {
    DASHBOARD(Face.DASHBOARD, R.string.widget_dashboard_desc, 4, 2),
    TOTALS(Face.PILL, R.string.widget_pill_desc, 3, 1),
    TIME(Face.GOAL, R.string.widget_goal_desc, 2, 2),
    LEFT(Face.ZEN, R.string.widget_zen_desc, 2, 2),
    APPS(Face.COMMAND, R.string.widget_command_center_desc, 4, 2),
    HOURLY(Face.TIMELINE, R.string.widget_timeline_desc, 4, 2),
    MOBILE(Face.DATA, R.string.widget_data_desc, 3, 2),
    UNLOCKS(Face.HABITS, R.string.widget_habits_desc, 4, 2)
}

@Composable
internal fun WidgetGallery(
    installed: Collection<Face>,
    manual: Boolean,
    onPin: (Face) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    preview: @Composable (Face) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf(LayoutChoice.DASHBOARD) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            delay(REFRESH_FEEDBACK_MS)
            refreshing = false
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding()) {
        val inset = if (maxWidth < 360.dp) 16.dp else PageInset
        val split = maxWidth >= 500.dp * scale && maxHeight < 490.dp
        val compact = maxHeight < 670.dp
        val gap = if (compact) ChoiceGap else SectionGap
        val pinPreview = !split && maxHeight >= 510.dp * scale && maxWidth >= 300.dp * scale
        val pinButton = !manual && maxHeight >= 270.dp * scale
        val overview: @Composable () -> Unit = {
            GalleryHeader(installed.isNotEmpty(), refreshing, onRefresh = {
                onRefresh()
                refreshing = true
            }, onDismiss = onDismiss)
            WidgetPreview(selected, installed.count { it == selected.face }, refreshing, compact, preview)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(SectionGap)) {
            if (split) {
                Column(Modifier.weight(0.85f).verticalScroll(rememberScrollState()).padding(bottom = ChoiceGap),
                    verticalArrangement = Arrangement.spacedBy(ChoiceGap)) { overview() }
            }
            Column(Modifier.weight(1f)) {
                if (pinPreview) {
                    Column(verticalArrangement = Arrangement.spacedBy(ChoiceGap)) { overview() }
                    Spacer(Modifier.height(gap))
                }
                Column(Modifier.weight(1f, fill = false).padding(bottom = gap).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(SectionGap)) {
                    if (!split && !pinPreview) overview()
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 264.dp * scale) 2 else 1
                        LayoutOptions(selected, columns, compact) { selected = it }
                    }
                    if (manual) {
                        Text(stringResource(R.string.widget_manual), style = type.bodyMedium, color = colors.onSurfaceVariant)
                    } else if (!pinButton) {
                        AddWidgetButton { onPin(selected.face) }
                    }
                }
                if (pinButton) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Box(Modifier.padding(vertical = if (compact) 12.dp else 14.dp)) { AddWidgetButton { onPin(selected.face) } }
                }
            }
        }
    }
}

@Composable
private fun AddWidgetButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.widget_add), textAlign = TextAlign.Center)
    }
}

@Composable
private fun GalleryHeader(showRefresh: Boolean, refreshing: Boolean, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.widget_gallery_title), Modifier.weight(1f), style = type.headlineSmall)
        if (showRefresh) {
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.widget_refresh))
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, stringResource(R.string.button_close))
        }
    }
}

@Composable
private fun WidgetPreview(
    selected: LayoutChoice, placed: Int, refreshing: Boolean, compact: Boolean, preview: @Composable (Face) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(ChoiceGap)) {
        val tint = colors.primary.copy(alpha = 0.15f).compositeOver(colors.surface)
        Box(Modifier.fillMaxWidth().height(if (compact) 126.dp else 184.dp)
            .background(Brush.linearGradient(listOf(tint, colors.surfaceVariant)), MaterialTheme.shapes.extraLarge)
            .padding(if (compact) 10.dp else 16.dp), contentAlignment = Alignment.Center) {
            preview(selected.face)
        }
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(selected.face.title), Modifier.weight(1f), style = type.titleLarge)
                Text(stringResource(R.string.widget_grid_size, selected.columns, selected.rows),
                    style = type.titleMedium, color = colors.primary)
            }
            Text(stringResource(selected.description), style = type.bodyMedium, color = colors.onSurfaceVariant, minLines = 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.widget_sample), Modifier.weight(1f),
                    style = type.labelMedium, color = colors.onSurfaceVariant)
                if (refreshing || placed > 0) {
                    Text(if (refreshing) stringResource(R.string.widget_refresh_requested)
                        else stringResource(R.string.widget_pinned, placed),
                        Modifier.weight(1f), style = type.labelMedium, color = colors.primary, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun LayoutOptions(selected: LayoutChoice, columns: Int, compact: Boolean, select: (LayoutChoice) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(ChoiceGap)) {
        for (row in LayoutChoice.entries.chunked(columns)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(ChoiceGap)) {
                for (choice in row) {
                    val active = selected == choice
                    Surface(selected = active, onClick = { select(choice) },
                        modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.RadioButton },
                        shape = MaterialTheme.shapes.medium,
                        color = if (active) colors.primary.copy(alpha = 0.11f).compositeOver(colors.surface)
                            else colors.surfaceVariant,
                        contentColor = if (active) colors.primary else colors.onSurface,
                        border = if (active) BorderStroke(1.dp, colors.primary) else null) {
                        Row(Modifier.heightIn(min = if (compact) 48.dp else 52.dp).padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                            if (active) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                            Text(stringResource(choice.face.title), style = type.labelLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
