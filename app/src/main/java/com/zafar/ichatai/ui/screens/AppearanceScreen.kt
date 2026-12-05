package com.zafar.ichatai.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.AccentColor
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.ui.theme.ThemeMode
import com.zafar.ichatai.viewmodel.AppearanceViewModel

@Composable
fun AppearanceScreen(
    viewModel: AppearanceViewModel,
    onBackClick: () -> Unit
) {
    val themeMode by viewModel.themeMode.collectAsState()
    val accentColor by viewModel.accentColor.collectAsState()

    AppScaffold(title = stringResource(R.string.appearance), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "preview") { ThemePreview(Modifier.readableWidth().animateEnter(0)) }

            item(key = "mode") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.theme_mode))
                    SettingsGroup(Modifier.selectableGroup()) {
                        val options = listOf(
                            Triple(ThemeMode.LIGHT, R.string.light, Icons.Outlined.LightMode),
                            Triple(ThemeMode.DARK, R.string.dark, Icons.Outlined.DarkMode),
                            Triple(ThemeMode.SYSTEM, R.string.system_default, Icons.Outlined.BrightnessAuto)
                        )
                        options.forEachIndexed { index, (mode, label, icon) ->
                            if (index > 0) GroupDivider()
                            ThemeOptionRow(
                                title = stringResource(label),
                                icon = icon,
                                selected = themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) }
                            )
                        }
                    }
                }
            }

            item(key = "accent") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.accent_color))
                    SettingsGroup {
                        AccentColorGrid(
                            selectedColor = accentColor,
                            onColorSelected = viewModel::setAccentColor,
                            modifier = Modifier.padding(Spacing.lg)
                        )
                    }
                }
            }

            item(key = "reset") {
                OutlinedButton(
                    onClick = viewModel::resetToDefaults,
                    modifier = Modifier.readableWidth().padding(top = Spacing.sm).height(52.dp).animateEnter(3)
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.reset_to_defaults))
                }
            }
        }
    }
}

/** A small chat mock that recolours live as the user changes theme and accent. */
@Composable
private fun ThemePreview(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val surface by animateColorAsState(colors.surfaceContainer, tween(Motion.LONG), label = "previewSurface")
    val userBubble by animateColorAsState(colors.primary, tween(Motion.LONG), label = "previewUser")
    val aiBubble by animateColorAsState(colors.surfaceContainerHighest, tween(Motion.LONG), label = "previewAi")
    Surface(shape = MaterialTheme.shapes.extraLarge, color = surface, modifier = modifier) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(stringResource(R.string.appearance_preview), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Surface(shape = MaterialTheme.shapes.large, color = userBubble, modifier = Modifier.widthIn(max = 260.dp)) {
                    Text(
                        stringResource(R.string.appearance_preview_user),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onPrimary,
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)
                    )
                }
            }
            Row(verticalAlignment = Alignment.Top) {
                IconContainer(Icons.Outlined.BrightnessAuto, size = 28)
                Spacer(Modifier.width(Spacing.sm))
                Surface(shape = MaterialTheme.shapes.large, color = aiBubble, modifier = Modifier.widthIn(max = 280.dp)) {
                    Text(
                        stringResource(R.string.appearance_preview_ai),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeOptionRow(title: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconContainer(icon)
        Spacer(Modifier.width(Spacing.lg))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        RadioButton(selected = selected, onClick = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentColorGrid(
    selectedColor: AccentColor,
    onColorSelected: (AccentColor) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        AccentColor.available.forEach { color ->
            AccentColorItem(color = color, isSelected = selectedColor == color, onClick = { onColorSelected(color) })
        }
    }
}

@Composable
fun AccentColorItem(
    color: AccentColor,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val ring by animateDpAsState(if (isSelected) 3.dp else 0.dp, tween(Motion.SHORT), label = "accentRing")
    val scale by animateFloatAsState(if (isSelected) 1f else 0.88f, spring(dampingRatio = 0.55f), label = "accentScale")
    val swatch: Brush = if (color == AccentColor.DYNAMIC) {
        Brush.sweepGradient(listOf(colors.primary, colors.tertiary, colors.secondary, colors.primary))
    } else {
        Brush.linearGradient(listOf(color.color, color.darkColor))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = isSelected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = Spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .border(ring, colors.onSurface, CircleShape)
                .padding(5.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(swatch),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.AnimatedVisibility(isSelected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(color.displayNameRes),
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}
