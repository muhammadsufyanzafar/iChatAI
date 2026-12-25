package com.zafar.ichatai.ui.screens

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.network.ServerAccount
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.EmptyState
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.CreditsViewModel

@Composable
fun CreditsScreen(
    onBackClick: () -> Unit = {},
    onNavigateToCheckIn: () -> Unit = {},
    viewModel: CreditsViewModel = hiltViewModel()
) {
    val account by viewModel.account.collectAsState()
    val config by viewModel.config.collectAsState()
    val features = config.features
    val transactions = account.transactions
    val context = LocalContext.current
    val activity = context as? android.app.Activity

    LaunchedEffect(viewModel) {
        viewModel.refresh()
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    AppScaffold(title = stringResource(R.string.credits_title), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            modifier = Modifier.fillMaxSize()
        ) {
            // No list spacing: history rows join into one group, other blocks pad themselves.
            item(key = "balance") { AvailableCreditsCard(account.credits, Modifier.readableWidth().animateEnter(0)) }

            if (features.checkIn || features.ads) item(key = "boost") {
                Column(Modifier.readableWidth().padding(top = Spacing.md).animateEnter(1)) {
                    SectionHeader(stringResource(R.string.boost_your_credits))
                    SettingsGroup {
                        if (features.checkIn) {
                            BoostItem(
                                icon = Icons.Outlined.CalendarMonth,
                                title = stringResource(R.string.daily_checkin),
                                buttonText = stringResource(R.string.check_in),
                                onClick = onNavigateToCheckIn
                            )
                        }
                        if (features.checkIn && features.ads) GroupDivider()
                        if (features.ads) {
                            BoostItem(
                                icon = Icons.Outlined.PlayCircle,
                                title = stringResource(R.string.watch_short_ad),
                                subtitle = stringResource(R.string.credits_reward, config.pricing.adReward),
                                buttonText = stringResource(R.string.credits_watch),
                                onClick = { activity?.let(viewModel::showRewardedAd) }
                            )
                        }
                    }
                }
            }

            item(key = "historyHeader") {
                SectionHeader(stringResource(R.string.credit_history), Modifier.readableWidth().padding(top = Spacing.md))
            }
            if (transactions.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        title = stringResource(R.string.credits_history_empty),
                        modifier = Modifier.readableWidth()
                    )
                }
            } else {
                itemsIndexed(transactions, key = { _, t -> t.id }) { index, transaction ->
                    val first = index == 0
                    val last = index == transactions.lastIndex
                    val shape = when {
                        first && last -> MaterialTheme.shapes.large
                        first -> MaterialTheme.shapes.large.copy(bottomStart = CornerZero, bottomEnd = CornerZero)
                        last -> MaterialTheme.shapes.large.copy(topStart = CornerZero, topEnd = CornerZero)
                        else -> MaterialTheme.shapes.extraSmall.copy(all = CornerZero)
                    }
                    Surface(
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.readableWidth()
                    ) {
                        Column {
                            if (!first) GroupDivider()
                            HistoryItem(transaction)
                        }
                    }
                }
            }
        }
    }
}

private val CornerZero = androidx.compose.foundation.shape.CornerSize(0.dp)

@Composable
fun AvailableCreditsCard(credits: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shown by animateIntAsState(credits, tween(Motion.EXTRA_LONG, easing = Motion.EmphasizedDecelerate), label = "credits")
    val progress by animateFloatAsState((credits / 100f).coerceIn(0f, 1f), tween(Motion.EXTRA_LONG), label = "creditsProgress")
    val label = stringResource(R.string.available_credits)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, modifier = modifier) {
        Column(
            Modifier
                .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.10f), colors.surfaceContainer)))
                .padding(Spacing.xl)
                .semantics(mergeDescendants = true) {}
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconContainer(Icons.Outlined.Toll, size = 44)
                Spacer(Modifier.width(Spacing.md))
                Text(label, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("$shown", style = MaterialTheme.typography.displayMedium, color = colors.onSurface)
            Spacer(Modifier.height(Spacing.lg))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                trackColor = colors.surfaceContainerHighest
            )
        }
    }
}

@Composable
fun BoostItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    buttonText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconContainer(icon)
        Spacer(Modifier.width(Spacing.lg))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(Spacing.sm))
        FilledTonalButton(onClick = onClick) { Text(buttonText) }
    }
}

@Composable
fun HistoryItem(transaction: ServerAccount.Transaction) {
    val context = LocalContext.current
    val dateString = DateUtils.formatDateTime(
        context,
        transaction.at,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME
    )
    val detail = transaction.type.substringAfter(':', "")
    val (icon, label) = when (transaction.type.substringBefore(':')) {
        "checkin" -> Icons.Outlined.EventAvailable to stringResource(R.string.daily_checkin_day, detail.toIntOrNull() ?: 0)
        "ad" -> Icons.Outlined.PlayCircle to stringResource(R.string.ad_watched)
        "message" -> Icons.AutoMirrored.Outlined.Chat to stringResource(R.string.credit_message, detail.substringAfter('/'))
        "import" -> Icons.Outlined.Toll to stringResource(R.string.credit_import)
        "merge" -> Icons.Outlined.Toll to stringResource(R.string.credit_merge)
        "signup" -> Icons.Outlined.Toll to stringResource(R.string.credit_signup)
        else -> Icons.Outlined.Toll to stringResource(R.string.credit_admin)
    }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(colors.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(Spacing.lg))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(dateString, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        val positive = transaction.amount >= 0
        Text(
            text = if (positive) "+${transaction.amount}" else "${transaction.amount}",
            style = MaterialTheme.typography.titleMedium,
            color = if (positive) colors.primary else colors.error
        )
    }
}
