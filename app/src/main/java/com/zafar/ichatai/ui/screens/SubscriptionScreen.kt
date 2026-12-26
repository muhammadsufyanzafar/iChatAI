package com.zafar.ichatai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.StatusPill
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing

/**
 * Plans preview. Billing is not implemented yet, so nothing here can be bought; every plan says so plainly
 * instead of offering buttons that do nothing.
 */
@Composable
fun SubscriptionScreen(
    onBackClick: () -> Unit = {},
    plans: List<ServerConfig.Plan> = ServerConfig().pricing.plans
) {
    AppScaffold(title = stringResource(R.string.subscription), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "current") { CurrentPlanCard(Modifier.readableWidth().animateEnter(0)) }
            if (plans.isNotEmpty()) {
                item(key = "header") {
                    SectionHeader(stringResource(R.string.available_plans), Modifier.readableWidth())
                }
            }
            itemsIndexed(plans) { index, plan ->
                val yearly = plan.period == "year"
                PlanCard(
                    title = plan.title.ifBlank { stringResource(if (yearly) R.string.pro_annual else R.string.pro_monthly) },
                    price = plan.price,
                    duration = stringResource(if (yearly) R.string.year else R.string.month),
                    features = plan.features.ifEmpty { if (yearly) yearlyBenefits() else monthlyBenefits() },
                    isPopular = plan.popular,
                    savingsText = if (plan.savePercent > 0) stringResource(R.string.save_percent, plan.savePercent) else null,
                    modifier = Modifier.readableWidth().animateEnter(1 + index)
                )
            }
        }
    }
}

@Composable
private fun yearlyBenefits() = listOf(
    stringResource(R.string.all_pro_monthly_benefits),
    stringResource(R.string.access_beta_features),
    stringResource(R.string.early_access_new_models)
)

@Composable
private fun monthlyBenefits() = listOf(
    stringResource(R.string.unlimited_messages),
    stringResource(R.string.faster_ai_responses),
    stringResource(R.string.priority_support)
)

@Composable
fun CurrentPlanCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(Spacing.xl)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconContainer(Icons.Outlined.WorkspacePremium, size = 44)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.current_plan_format, stringResource(R.string.free_plan)),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(stringResource(R.string.benefits_active), style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text(
                stringResource(R.string.subscription_coming_soon_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PlanCard(
    title: String,
    price: String,
    duration: String,
    features: List<String>,
    modifier: Modifier = Modifier,
    isPopular: Boolean = false,
    savingsText: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer,
        border = if (isPopular) BorderStroke(2.dp, colors.primary) else null,
        modifier = modifier
    ) {
        Column(
            Modifier
                .then(
                    if (isPopular) Modifier.background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.08f), colors.surfaceContainer)))
                    else Modifier
                )
                .padding(Spacing.xl)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (isPopular) StatusPill(stringResource(R.string.best_value), colors.primary)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(price, style = MaterialTheme.typography.headlineMedium)
                Text(
                    " / $duration",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            if (savingsText != null) {
                Text(savingsText, style = MaterialTheme.typography.labelLarge, color = colors.tertiary)
            }
            Spacer(Modifier.height(Spacing.lg))
            features.forEach { feature ->
                Row(Modifier.padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(feature, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.coming_soon), textAlign = TextAlign.Center)
            }
        }
    }
}
