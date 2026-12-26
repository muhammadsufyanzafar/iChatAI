package com.zafar.ichatai.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Message
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.FeedbackViewModel

private const val MAX_SCREENSHOTS = 5

/** Categories are stored in English (they go into the GitHub issue); only the label is translated. */
private data class CategoryUi(val icon: ImageVector, val label: Int?)

private fun categoryUi(category: String): CategoryUi = when (category) {
    "General Feedback" -> CategoryUi(Icons.AutoMirrored.Outlined.Message, R.string.feedback_general)
    "Bug / Crash Report" -> CategoryUi(Icons.Outlined.BugReport, R.string.feedback_bug)
    "Feature Request" -> CategoryUi(Icons.Outlined.AutoAwesome, R.string.feedback_feature)
    "AI Model Accuracy / Hallucination" -> CategoryUi(Icons.Outlined.Psychology, R.string.feedback_accuracy)
    "UI / Design Suggestion" -> CategoryUi(Icons.Outlined.Palette, R.string.feedback_ui)
    "Credit & Billing Inquiry" -> CategoryUi(Icons.Outlined.AccountBalanceWallet, R.string.feedback_billing)
    else -> CategoryUi(Icons.Outlined.Info, null)
}

@Composable
fun FeedbackScreen(
    onBackClick: () -> Unit = {},
    viewModel: FeedbackViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val failMessage = stringResource(R.string.feedback_fail)

    LaunchedEffect(uiState.submitSuccess) {
        val success = uiState.submitSuccess ?: return@LaunchedEffect
        viewModel.resetSubmissionStatus()
        if (success) {
            // The screen closes on success, so a toast is the message that survives the pop.
            Toast.makeText(context, context.getString(R.string.feedback_success), Toast.LENGTH_LONG).show()
            onBackClick()
        } else {
            snackbarHostState.showSnackbar(failMessage)
        }
    }

    // The system picker needs no storage permission.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        uris.forEach { viewModel.attachScreenshot(it) }
    }

    AppScaffold(
        title = stringResource(R.string.send_feedback),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            SubmitBar(
                isSubmitting = uiState.isSubmitting,
                enabled = uiState.description.isNotBlank(),
                onSubmit = viewModel::submitFeedback
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "intro") { IntroCard(Modifier.readableWidth().animateEnter(0)) }

            item(key = "category") {
                CategoryPicker(
                    categories = viewModel.categories,
                    selected = uiState.selectedCategory,
                    onSelect = viewModel::onCategorySelected,
                    modifier = Modifier.readableWidth().animateEnter(1)
                )
            }

            item(key = "description") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.description_label))
                    OutlinedTextField(
                        value = uiState.description,
                        onValueChange = viewModel::onDescriptionChanged,
                        placeholder = { Text(stringResource(R.string.feedback_placeholder)) },
                        supportingText = { Text(stringResource(R.string.required)) },
                        minLines = 6,
                        maxLines = 12,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "screenshots") {
                Screenshots(
                    screenshots = uiState.attachedScreenshots,
                    onRemove = viewModel::removeScreenshot,
                    onAdd = { picker.launch("image/*") },
                    modifier = Modifier.readableWidth().animateEnter(3)
                )
            }
        }
    }
}

@Composable
private fun IntroCard(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
    ) {
        Row(Modifier.fillMaxWidth().padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            IconContainer(Icons.Outlined.ChatBubbleOutline, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text(
                    stringResource(R.string.help_improve_ichatai),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    stringResource(R.string.feedback_header_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(
    categories: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        SectionHeader(stringResource(R.string.category_label))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            categories.forEach { category ->
                val ui = categoryUi(category)
                FilterChip(
                    selected = category == selected,
                    onClick = { onSelect(category) },
                    label = { Text(ui.label?.let { stringResource(it) } ?: category) },
                    leadingIcon = { Icon(ui.icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                )
            }
        }
    }
}

@Composable
private fun Screenshots(
    screenshots: List<Uri>,
    onRemove: (Uri) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.screenshots_label), Modifier.weight(1f))
            Text(
                "${screenshots.size}/$MAX_SCREENSHOTS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (screenshots.isEmpty()) {
            Surface(
                onClick = onAdd,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().height(120.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    IconContainer(Icons.Outlined.AddPhotoAlternate)
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        stringResource(R.string.tap_to_attach),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                items(screenshots, key = { it.toString() }) { uri ->
                    ScreenshotTile(uri, onRemove = { onRemove(uri) })
                }
                if (screenshots.size < MAX_SCREENSHOTS) {
                    item(key = "add") {
                        Surface(
                            onClick = onAdd,
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(100.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.AddPhotoAlternate,
                                    contentDescription = stringResource(R.string.add_more),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotTile(uri: Uri, onRemove: () -> Unit) {
    Box(
        Modifier
            .size(100.dp)
            .clip(MaterialTheme.shapes.medium)
    ) {
        AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 48dp touch target, smaller visual button.
        FilledTonalIconButton(
            onClick = onRemove,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            ),
            modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.xxs).size(32.dp)
        ) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SubmitBar(isSubmitting: Boolean, enabled: Boolean, onSubmit: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
        Button(
            onClick = onSubmit,
            enabled = enabled && !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md)
                .height(52.dp)
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = LocalContentColor.current, // the button is disabled while sending
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(if (isSubmitting) R.string.submitting else R.string.submit_feedback))
        }
    }
}
