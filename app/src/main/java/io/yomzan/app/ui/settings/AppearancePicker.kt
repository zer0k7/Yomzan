package io.yomzan.app.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.ui.theme.*

private val TouchSize = 48.dp
private const val SELECT_MS = 180
private const val REST_SCALE = 0.92f
private val PreviewBars = listOf(0.32f, 0.54f, 0.85f, 0.46f, 0.68f, 1f, 0.64f)

private val ThemeMode.label get() = when (this) {
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.AMOLED -> R.string.settings_theme_amoled
    ThemeMode.DYNAMIC -> R.string.settings_theme_dynamic
}

private val AccentColorPreset.label get() = when (this) {
    AccentColorPreset.SAPPHIRE -> R.string.accent_sapphire
    AccentColorPreset.EMERALD -> R.string.accent_emerald
    AccentColorPreset.CRIMSON -> R.string.accent_crimson
    AccentColorPreset.AMBER -> R.string.accent_amber
    AccentColorPreset.AMETHYST -> R.string.accent_amethyst
    AccentColorPreset.SLATE -> R.string.accent_slate
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearancePicker(
    theme: ThemeMode,
    accent: AccentColorPreset,
    dynamic: ColorScheme?,
    changeTheme: (ThemeMode) -> Unit,
    changeAccent: (AccentColorPreset) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val options = ThemeMode.entries.filter { it != ThemeMode.DYNAMIC || dynamic != null }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { mode ->
                val selected = mode == theme
                val label = stringResource(mode.label)
                val description = when (mode) {
                    ThemeMode.AMOLED -> stringResource(R.string.settings_black_accessible)
                    ThemeMode.DYNAMIC -> stringResource(R.string.settings_dynamic_accessible)
                    else -> label
                }
                Column(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                        .selectable(selected, role = Role.RadioButton) { if (!selected) changeTheme(mode) }
                        .semantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThemePreview(mode, accent, dynamic, selected)
                    Text(label, modifier = Modifier.clearAndSetSemantics { }, textAlign = TextAlign.Center,
                        color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        if (theme == ThemeMode.DYNAMIC && dynamic != null) {
            Text(stringResource(R.string.settings_dynamic_note), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_accent_label), modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                Text(stringResource(accent.label), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = AccentColorPreset.entries.size
                val perRow = if (maxWidth >= TouchSize * count) count else count / 2
                FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = perRow,
                    horizontalArrangement = if (perRow == count) Arrangement.SpaceBetween else Arrangement.SpaceEvenly) {
                    AccentColorPreset.entries.forEach { preset ->
                        val selected = preset == accent
                        val label = stringResource(preset.label)
                        val color = Color(if (theme == ThemeMode.LIGHT) preset.secondaryColorLong else preset.primaryColorLong)
                        val scale by animateFloatAsState(if (selected) 1f else REST_SCALE, tween(SELECT_MS), label = "Accent")
                        Box(
                            Modifier.size(TouchSize).clip(CircleShape)
                                .selectable(selected, role = Role.RadioButton) { if (!selected) changeAccent(preset) }
                                .semantics { contentDescription = label }
                                .padding(3.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                                .border(2.dp, if (selected) color else Color.Transparent, CircleShape)
                                .padding(5.dp).background(color, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = checkColor(color))
                        }
                    }
                }
            }
        }
    }
}

private fun checkColor(color: Color) = if (color.luminance() > 0.18f) Color.Black else Color.White

@Composable
private fun ThemePreview(mode: ThemeMode, accent: AccentColorPreset, dynamic: ColorScheme?, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val background = when (mode) {
        ThemeMode.LIGHT -> LightSurface
        ThemeMode.DARK -> BrandDarkBg
        ThemeMode.AMOLED -> BrandAmoledBg
        ThemeMode.DYNAMIC -> dynamic?.background ?: colors.background
    }
    val tint = when (mode) {
        ThemeMode.LIGHT -> Color(accent.secondaryColorLong)
        ThemeMode.DYNAMIC -> dynamic?.primary ?: colors.primary
        else -> Color(accent.primaryColorLong)
    }
    val ink = if (background.luminance() > 0.5f) LightTextPrimary else DarkTextPrimary
    val scale by animateFloatAsState(if (selected) 1f else REST_SCALE, tween(SELECT_MS), label = "Preview")
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier.fillMaxWidth().height(82.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .background(background, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 9.dp, vertical = 12.dp)) {
            Box(Modifier.fillMaxWidth(0.46f).height(4.dp).background(ink, CircleShape))
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth(0.32f).height(3.dp).background(ink.copy(alpha = 0.4f), CircleShape))
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(25.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom) {
                PreviewBars.forEachIndexed { index, fraction ->
                    Box(Modifier.weight(1f).fillMaxHeight(fraction)
                        .background(tint.copy(alpha = if (index == PreviewBars.lastIndex) 1f else 0.58f), CircleShape))
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.55f).align(Alignment.CenterHorizontally).height(4.dp)
                .background(ink.copy(alpha = 0.3f), CircleShape))
        }
        if (selected) {
            Icon(Icons.Outlined.Check, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(17.dp)
                .background(colors.primary, CircleShape).padding(2.dp), tint = checkColor(colors.primary))
        }
    }
}
