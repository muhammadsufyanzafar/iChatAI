package com.zafar.ichatai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.content.ContextCompat
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.StatusPill
import com.zafar.ichatai.ui.theme.LocalReducedMotion
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

internal data class OnboardingPage(
    val key: String,
    @StringRes val title: Int,
    @StringRes val body: Int,
    /** Null means the app logo is the centrepiece. */
    val icon: ImageVector?,
    val satellites: List<ImageVector>,
    val asksForNotifications: Boolean = false
)

/** The notification page is only needed where the permission exists (Android 13+). */
internal fun onboardingPages(sdkInt: Int = Build.VERSION.SDK_INT): List<OnboardingPage> = buildList {
    add(OnboardingPage("welcome", R.string.onboarding_welcome_title, R.string.onboarding_welcome_body, null,
        listOf(Icons.Outlined.Lightbulb, Icons.Outlined.EditNote, Icons.Outlined.School)))
    add(OnboardingPage("models", R.string.onboarding_models_title, R.string.onboarding_models_body, Icons.Outlined.AutoAwesome,
        listOf(Icons.Outlined.Psychology, Icons.Outlined.Bolt, Icons.Outlined.Code)))
    add(OnboardingPage("private", R.string.onboarding_private_title, R.string.onboarding_private_body, Icons.Outlined.Lock,
        listOf(Icons.Outlined.ChatBubbleOutline, Icons.Outlined.Shield, Icons.Outlined.PhoneAndroid)))
    add(OnboardingPage("backup", R.string.onboarding_backup_title, R.string.onboarding_backup_body, Icons.Outlined.CloudUpload,
        listOf(Icons.Outlined.Sync, Icons.Outlined.Restore, Icons.Outlined.PhoneAndroid)))
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        add(OnboardingPage("notify", R.string.onboarding_notify_title, R.string.onboarding_notify_body, Icons.Outlined.NotificationsActive,
            listOf(Icons.Outlined.LocalFireDepartment, Icons.Outlined.CalendarToday, Icons.Outlined.CheckCircle), asksForNotifications = true))
    }
}

/** First-run introduction. [onFinish] is called once, from Skip or Get started. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pages = remember { onboardingPages() }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == pages.lastIndex

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Spacing.sm), contentAlignment = Alignment.CenterEnd) {
            if (!isLast) TextButton(onClick = onFinish) { Text(stringResource(R.string.onboarding_skip)) }
        }

        HorizontalPager(
            state = pagerState,
            key = { pages[it].key },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { index ->
            PageContent(pages[index], Modifier.pageTransition(pagerState, index))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl, vertical = Spacing.lg)
        ) {
            PageIndicator(pagerState.currentPage, pages.size, Modifier.weight(1f))
            Button(
                onClick = {
                    if (isLast) onFinish() else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                },
                modifier = Modifier.height(52.dp).widthIn(min = 140.dp)
            ) {
                AnimatedContent(
                    targetState = isLast,
                    transitionSpec = { fadeIn(tween(Motion.SHORT)) togetherWith fadeOut(tween(Motion.SHORT)) },
                    label = "ctaLabel"
                ) { last ->
                    Text(stringResource(if (last) R.string.onboarding_get_started else R.string.onboarding_next))
                }
            }
        }
    }
}

/** Neighbouring pages fade and shrink a little as they slide away. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pageTransition(state: PagerState, page: Int): Modifier = graphicsLayer {
    val offset = ((state.currentPage - page) + state.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
    alpha = lerp(1f, 0.3f, offset)
    val scale = lerp(1f, 0.9f, offset)
    scaleX = scale
    scaleY = scale
}

@Composable
private fun PageContent(page: OnboardingPage, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Landscape phones and short windows: picture beside the text, so nothing has to scroll off.
        val sideBySide = maxWidth > maxHeight && maxHeight < 520.dp
        val art = minOf(260.dp, if (sideBySide) maxHeight * 0.75f else maxHeight * 0.45f, maxWidth * 0.7f)
        if (sideBySide) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.xl)
            ) {
                Illustration(page, art)
                Spacer(Modifier.width(Spacing.xxl))
                PageText(page, Alignment.Start, Modifier.widthIn(max = 420.dp))
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.xl)
            ) {
                Illustration(page, art)
                Spacer(Modifier.height(Spacing.xxl))
                PageText(page, Alignment.CenterHorizontally, Modifier.widthIn(max = 520.dp))
            }
        }
    }
}

@Composable
private fun PageText(page: OnboardingPage, alignment: Alignment.Horizontal, modifier: Modifier = Modifier) {
    val align = if (alignment == Alignment.Start) TextAlign.Start else TextAlign.Center
    // Scrolls only if the user's font scale makes the text taller than the space left.
    Column(horizontalAlignment = alignment, modifier = modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(page.title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = align,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            stringResource(page.body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align
        )
        if (page.asksForNotifications) {
            Spacer(Modifier.height(Spacing.xl))
            NotificationAsk()
        }
    }
}

@Composable
private fun NotificationAsk() {
    val context = LocalContext.current
    fun granted() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var isGranted by remember { mutableStateOf(granted()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted = it }

    AnimatedContent(targetState = isGranted, label = "notifyState") { on ->
        if (on) {
            StatusPill(stringResource(R.string.onboarding_notify_on), MaterialTheme.colorScheme.primary, icon = Icons.Outlined.CheckCircle)
        } else {
            FilledTonalButton(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.onboarding_notify_allow))
            }
        }
    }
}

/**
 * Drawn illustration: a soft halo, a large tonal disc holding the page's symbol, and three small
 * chips that float around it. Built from theme colours, so it follows light, dark and dynamic colour.
 */
@Composable
private fun Illustration(page: OnboardingPage, size: Dp) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    // With reduced motion the chips stay still and no frame clock is kept running.
    val float: State<Float> = if (reduced) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        rememberInfiniteTransition(label = "float").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2_400), RepeatMode.Reverse),
            label = "floatT"
        )
    }
    val chipColors = listOf(
        colors.tertiaryContainer to colors.onTertiaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.primaryContainer to colors.onPrimaryContainer
    )
    // Chip positions as fractions of the illustration size (x, y from centre).
    val anchors = listOf(-0.36f to -0.30f, 0.38f to -0.12f, -0.22f to 0.36f)

    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.18f), colors.background.copy(alpha = 0f))))
        )
        Surface(shape = CircleShape, color = colors.primaryContainer, modifier = Modifier.size(size * 0.56f)) {
            Box(contentAlignment = Alignment.Center) {
                if (page.icon == null) {
                    Image(painterResource(R.drawable.ichatai_icon), contentDescription = null, modifier = Modifier.size(size * 0.40f))
                } else {
                    Icon(page.icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(size * 0.24f))
                }
            }
        }
        page.satellites.forEachIndexed { i, icon ->
            val (x, y) = anchors[i]
            val (bg, fg) = chipColors[i]
            val chip = size * 0.20f
            Surface(
                shape = CircleShape,
                color = bg,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset(size * x, size * y)
                    .graphicsLayer {
                        // Each chip bobs on its own phase so the group never moves in lockstep.
                        val t = float.value
                        val phase = if (i % 2 == 0) t else 1f - t
                        translationY = (phase - 0.5f) * 10.dp.toPx()
                    }
                    .size(chip)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(chip * 0.5f))
                }
            }
        }
    }
}

@Composable
private fun PageIndicator(current: Int, count: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.onboarding_page_of, current + 1, count)
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics { contentDescription = description }
    ) {
        repeat(count) { i ->
            val selected = i == current
            val width by animateDpAsState(if (selected) 24.dp else 8.dp, tween(Motion.MEDIUM), label = "dotWidth")
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                tween(Motion.MEDIUM),
                label = "dotColor"
            )
            Box(Modifier.size(width = width, height = 8.dp).clip(CircleShape).background(color))
        }
    }
}
