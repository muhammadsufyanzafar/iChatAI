package com.zafar.ichatai.ui.screens

import com.zafar.ichatai.ui.components.AppScaffold
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.zafar.ichatai.R
import com.zafar.ichatai.data.local.entity.UsageTotals
import com.zafar.ichatai.ui.theme.AppShapes
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.UsageViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(
    onBackClick: () -> Unit,
    viewModel: UsageViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val number = NumberFormat.getIntegerInstance()

    AppScaffold(title = stringResource(R.string.usage_title), onBack = onBackClick) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                stringResource(R.string.usage_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.isEmpty) {
                Text(
                    stringResource(R.string.usage_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.xl)
                )
                return@Column
            }

            PeriodCard(stringResource(R.string.usage_today), state.today, number)
            PeriodCard(stringResource(R.string.usage_week), state.week, number)
            PeriodCard(stringResource(R.string.usage_month), state.month, number)

            if (state.byModel.isNotEmpty()) {
                Card {
                    Text(stringResource(R.string.usage_by_model), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Spacing.sm))
                    state.byModel.forEachIndexed { i, m ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = Spacing.xs))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                m.modelId,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${number.format(m.requests)} · ${number.format(m.totalTokens)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.usage_errors), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(number.format(state.errors), style = MaterialTheme.typography.titleMedium)
                }
            }

            Text(
                stringResource(R.string.usage_estimate_note, state.month.estimatedRequests, state.month.requests),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PeriodCard(label: String, totals: UsageTotals, number: NumberFormat) {
    Card {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Spacing.sm))
        Row(Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.usage_requests), number.format(totals.requests), Modifier.weight(1f))
            Stat(stringResource(R.string.usage_prompt_tokens), number.format(totals.promptTokens), Modifier.weight(1f))
            Stat(stringResource(R.string.usage_completion_tokens), number.format(totals.completionTokens), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.lg)) { content() }
    }
}
