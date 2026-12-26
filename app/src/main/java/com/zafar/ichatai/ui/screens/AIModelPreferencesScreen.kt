package com.zafar.ichatai.ui.screens

import com.zafar.ichatai.ui.components.AppScaffold
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.zafar.ichatai.ai.ResponseLength
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ai.ModelConfig
import com.zafar.ichatai.ui.chat.priceLabel
import com.zafar.ichatai.ui.components.GlassCard
import com.zafar.ichatai.viewmodel.AIModelPreferencesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AIModelPreferencesScreen(
    onBackClick: () -> Unit,
    viewModel: AIModelPreferencesViewModel = hiltViewModel()
) {
    val models by viewModel.models.collectAsState()
    val selectedModelId by viewModel.selectedModelId.collectAsState()
    val temperature by viewModel.temperature.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val responseLength by viewModel.responseLength.collectAsState()
    val customInstructions by viewModel.customInstructions.collectAsState()
    var editingInstructions by remember { mutableStateOf(false) }

    if (editingInstructions) {
        com.zafar.ichatai.ui.chat.TextInputDialog(
            title = stringResource(R.string.custom_instructions),
            initial = customInstructions,
            confirmLabel = stringResource(R.string.save),
            supportingText = stringResource(R.string.custom_instructions_desc),
            placeholder = stringResource(R.string.custom_instructions_hint),
            allowEmpty = true,
            onDismiss = { editingInstructions = false },
            onConfirm = { viewModel.setCustomInstructions(it); editingInstructions = false }
        )
    }

    AppScaffold(
        title = stringResource(R.string.ai_model_preferences_title),
        onBack = onBackClick
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp)
        ) {
            // Primary AI Model Section
            item {
                Text(
                    text = stringResource(R.string.primary_ai_model),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    alpha = 0.5f // Slightly more opaque for better readability
                ) {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        if (isLoading && models.size <= 1) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(32.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            models.forEach { model ->
                                key(model.id) {
                                    ModelOption(
                                        model = model,
                                        isSelected = model.id == selectedModelId,
                                        onSelect = { viewModel.selectModel(model.id) }
                                    )
                                    if (model != models.last()) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Response Creativity Section
            item {
                Text(
                    text = stringResource(R.string.response_creativity),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    alpha = 0.5f
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Slider(
                            value = temperature,
                            onValueChange = { viewModel.setTemperature(it) },
                            valueRange = 0f..1f,
                            steps = 1, // This gives 3 discrete steps: 0, 0.5, 1
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                            )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            CreativityLabel(stringResource(R.string.precise), isActive = temperature < 0.3f)
                            CreativityLabel(stringResource(R.string.balanced), isActive = temperature in 0.3f..0.7f)
                            CreativityLabel(stringResource(R.string.imaginative), isActive = temperature > 0.7f)
                        }
                        
                        Spacer(modifier = Modifier.height(24.dp))
                        
                        Text(
                            text = stringResource(R.string.creativity_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Personalization
            item {
                Text(
                    text = stringResource(R.string.personalization),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                GlassCard(modifier = Modifier.fillMaxWidth(), alpha = 0.5f) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.response_length),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ResponseLength.entries.forEachIndexed { index, length ->
                                SegmentedButton(
                                    selected = responseLength == length,
                                    onClick = { viewModel.setResponseLength(length) },
                                    shape = SegmentedButtonDefaults.itemShape(index, ResponseLength.entries.size)
                                ) {
                                    Text(
                                        stringResource(
                                            when (length) {
                                                ResponseLength.CONCISE -> R.string.response_concise
                                                ResponseLength.BALANCED -> R.string.response_balanced
                                                ResponseLength.DETAILED -> R.string.response_detailed
                                            }
                                        )
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingInstructions = true },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.custom_instructions),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    customInstructions.ifBlank { stringResource(R.string.custom_instructions_desc) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ModelOption(
    model: ModelConfig,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (model.isRecommended) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = stringResource(R.string.recommended),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = listOf(model.description, priceLabel(model)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                lineHeight = 16.sp
            )
        }
        RadioButton(
            selected = isSelected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            )
        )
    }
}

@Composable
fun CreativityLabel(text: String, isActive: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
    )
}
