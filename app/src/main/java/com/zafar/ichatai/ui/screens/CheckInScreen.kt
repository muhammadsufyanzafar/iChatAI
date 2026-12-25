package com.zafar.ichatai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.LocalReducedMotion
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.CheckInViewModel
import com.zafar.ichatai.viewmodel.streakAt

@Composable
fun CheckInScreen(
    onBackClick: () -> Unit = {},
    viewModel: CheckInViewModel = hiltViewModel()
) {
    val account by viewModel.account.collectAsState()
    val config by viewModel.config.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val rewards = config.pricing.checkInRewards
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val handleCheckIn = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.performCheckIn()
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val streak = remember(account, rewards.size) { account.streakAt(System.currentTimeMillis(), rewards.size) }
    val canCheckInToday = streak.canCheckIn && !isBusy

    AppScaffold(title = stringResource(R.string.daily_checkin), onBack = onBackClick) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = screenContentPadding(padding)
        ) {
            item(span = { GridItemSpan(3) }) {
                StreakInfoCard(streak.claimed, Modifier.animateEnter(0))
            }
            items(rewards.size - 1) { index ->
                DayCard(
                    day = index + 1,
                    reward = rewards[index],
                    isClaimed = index < streak.claimed,
                    isCurrent = index == streak.claimed && canCheckInToday,
                    onCheckIn = handleCheckIn,
                    modifier = Modifier.animateEnter(1 + index)
                )
            }
            item(span = { GridItemSpan(3) }) {
                JackpotCard(
                    reward = rewards.last(),
                    isClaimed = streak.claimed == rewards.size,
                    isCurrent = streak.claimed == rewards.size - 1 && canCheckInToday,
                    onCheckIn = handleCheckIn,
                    modifier = Modifier.animateEnter(7)
                )
            }
        }
    }
}

@Composable
fun StreakInfoCard(streak: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val active = streak > 0
    val fireColor by animateColorAsState(if (active) colors.tertiary else colors.outline, tween(Motion.LONG), label = "fireColor")
    val progress by animateFloatAsState(streak / 7f, tween(Motion.EXTRA_LONG, easing = Motion.EmphasizedDecelerate), label = "streakProgress")
    val reduced = LocalReducedMotion.current
    val pulse = rememberInfiniteTransition(label = "flame")
    val flameScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (active && !reduced) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "flameScale"
    )

    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(Spacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(92.dp),
                    color = fireColor,
                    trackColor = colors.surfaceContainerHighest,
                    strokeWidth = 8.dp,
                    strokeCap = StrokeCap.Round
                )
                Icon(
                    Icons.Rounded.Whatshot,
                    contentDescription = null,
                    tint = fireColor,
                    modifier = Modifier.size(40.dp).scale(flameScale)
                )
            }
            Spacer(Modifier.width(Spacing.xl))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.streak_title), style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
                AnimatedContent(
                    targetState = streak,
                    transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) togetherWith fadeOut() },
                    label = "streakCount"
                ) { value ->
                    Text(stringResource(R.string.streak_format, value), style = MaterialTheme.typography.headlineMedium)
                }
                Spacer(Modifier.height(Spacing.xs))
                Text(stringResource(R.string.streak_description), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun DayCard(
    day: Int,
    reward: Int,
    isClaimed: Boolean,
    isCurrent: Boolean,
    onCheckIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when {
            isCurrent -> colors.primaryContainer
            isClaimed -> colors.surfaceContainerLow
            else -> colors.surfaceContainer
        },
        tween(Motion.MEDIUM),
        label = "dayContainer"
    )
    val content = when {
        isCurrent -> colors.onPrimaryContainer
        isClaimed -> colors.onSurfaceVariant
        else -> colors.onSurface
    }
    val state = stringResource(
        when {
            isClaimed -> R.string.claimed
            isCurrent -> R.string.check_in
            else -> R.string.locked
        }
    )
    val dayLabel = stringResource(R.string.day_format, day)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
        border = if (isCurrent) BorderStroke(2.dp, colors.primary) else null,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$dayLabel, +$reward, $state" }
    ) {
        Column(
            Modifier.padding(Spacing.sm).heightIn(min = 124.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(dayLabel, style = MaterialTheme.typography.labelLarge)
            Text("+$reward", style = MaterialTheme.typography.headlineSmall)
            when {
                isCurrent -> Button(onClick = onCheckIn, modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
                    Text(stringResource(R.string.check_in), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                isClaimed -> Box(
                    Modifier.size(28.dp).clip(CircleShape).background(colors.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                }
                else -> Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.outline, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun JackpotCard(
    reward: Int,
    isClaimed: Boolean,
    isCurrent: Boolean,
    onCheckIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val background = if (isClaimed) {
        Brush.linearGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerLow))
    } else {
        Brush.linearGradient(listOf(colors.tertiaryContainer, colors.primaryContainer))
    }
    val content = if (isClaimed) colors.onSurfaceVariant else colors.onTertiaryContainer
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        contentColor = content,
        border = if (isCurrent) BorderStroke(2.dp, colors.tertiary) else null,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.background(background).padding(Spacing.xl),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.day_format, 7), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.jackpot), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.credits_reward, reward), style = MaterialTheme.typography.bodyMedium)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Diamond, contentDescription = null, tint = if (isClaimed) colors.outline else colors.tertiary, modifier = Modifier.size(44.dp))
                when {
                    isCurrent -> {
                        Spacer(Modifier.height(Spacing.sm))
                        Button(onClick = onCheckIn) { Text(stringResource(R.string.claim)) }
                    }
                    isClaimed -> Text(
                        stringResource(R.string.collected),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
