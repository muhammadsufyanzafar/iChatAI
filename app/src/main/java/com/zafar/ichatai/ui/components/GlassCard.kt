package com.zafar.ichatai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's standard card: an opaque, flat container with a hairline outline.
 *
 * (Name kept for compatibility. It used to be a translucent "glass" card; translucency over the glow
 * background hurt contrast and cost overdraw. [alpha] and [borderAlpha] are still honoured so callers that
 * relied on a softer card keep their intent, but default to the flat design.)
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color? = null,
    alpha: Float = 1f,
    borderAlpha: Float = 1f,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val color = containerColor ?: scheme.surfaceContainer.copy(alpha = alpha.coerceIn(0.85f, 1f))
    val border = BorderStroke(borderWidth, scheme.outlineVariant.copy(alpha = borderAlpha.coerceIn(0.5f, 1f)))
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, border = border) {
            Column(content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = color, border = border) {
            Column(content = content)
        }
    }
}
