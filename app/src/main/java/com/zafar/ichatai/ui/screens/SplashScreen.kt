package com.zafar.ichatai.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.theme.LocalReducedMotion
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.SplashViewModel
import com.zafar.ichatai.viewmodel.StartupStage
import kotlinx.coroutines.launch

/**
 * Brand splash. While it shows, [SplashViewModel] fetches Remote Config (models and keys) so the first
 * message goes out with the current configuration. It never waits longer than a few seconds.
 */
@Composable
fun SplashScreen(
    onNavigateToMain: () -> Unit,
    viewModel: SplashViewModel = hiltViewModel()
) {
    val stage by viewModel.stage.collectAsState()
    val finished by viewModel.finished.collectAsState()
    val navigate by rememberUpdatedState(onNavigateToMain)
    LaunchedEffect(finished) { if (finished) navigate() }

    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current

    // Entrance: logo scales up with a soft spring, text rises in after it.
    val logo = remember { Animatable(if (reduced) 1f else 0f) }
    val text = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        launch { logo.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f)) }
        launch { text.animateTo(1f, tween(Motion.LONG, delayMillis = 200, easing = Motion.EmphasizedDecelerate)) }
    }
    val breathe = rememberInfiniteTransition(label = "halo")
    val halo by breathe.animateFloat(
        initialValue = 0.92f,
        targetValue = if (reduced) 0.92f else 1.08f,
        animationSpec = infiniteRepeatable(tween(1_400), RepeatMode.Reverse),
        label = "haloScale"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(184.dp)
                        .graphicsLayer { scaleX = halo * logo.value; scaleY = halo * logo.value; alpha = logo.value }
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.22f), colors.background.copy(alpha = 0f))))
                )
                Image(
                    painter = painterResource(id = R.drawable.ichatai_icon),
                    contentDescription = null,
                    modifier = Modifier
                        .size(120.dp)
                        .graphicsLayer { scaleX = 0.7f + 0.3f * logo.value; scaleY = 0.7f + 0.3f * logo.value; alpha = logo.value }
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { alpha = text.value; translationY = (1f - text.value) * 24.dp.toPx() }
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, color = colors.onBackground)
                Spacer(Modifier.height(Spacing.xs))
                Text(stringResource(R.string.splash_desc), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = Spacing.xxl)
                .graphicsLayer { alpha = text.value }
        ) {
            StartupStatus(stage)
            Spacer(Modifier.height(Spacing.lg))
            Text(
                stringResource(R.string.splash_by),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun StartupStatus(stage: StartupStage) {
    val colors = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            (fadeIn(tween(Motion.MEDIUM)) + slideInVertically { it / 2 }) togetherWith
                (fadeOut(tween(Motion.SHORT)) + slideOutVertically { -it / 2 })
        },
        label = "startupStatus",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) { current ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            when (current) {
                StartupStage.CONNECTING -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                StartupStage.READY -> Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                StartupStage.OFFLINE -> Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(
                    when (current) {
                        StartupStage.CONNECTING -> R.string.splash_connecting
                        StartupStage.READY -> R.string.splash_ready
                        StartupStage.OFFLINE -> R.string.splash_offline
                    }
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant
            )
        }
    }
}
