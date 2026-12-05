package com.zafar.ichatai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Screen background. Previously drew an accent-tinted gradient glow; the redesign uses a calm, solid
 * background so content and the accent colour stand out (and to avoid a full-screen gradient layer).
 */
@Composable
fun GlowBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()
    }
}
