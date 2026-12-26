package com.zafar.ichatai.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.data.FaqData
import com.zafar.ichatai.data.HelpCategory
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.EmptyState
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.SafeIntentHelper
import com.zafar.ichatai.viewmodel.HelpViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelpAndFaqScreen(
    onBackClick: () -> Unit = {},
    onContactClick: (() -> Unit)? = null,
    viewModel: HelpViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<HelpCategory?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val faqs by viewModel.faqs.collectAsState()

    val filtered = remember(searchQuery, selectedCategory, faqs) {
        faqs.orEmpty().filter { faq ->
            (searchQuery.isBlank() || faq.question.contains(searchQuery, true) || faq.answer.contains(searchQuery, true)) &&
                (selectedCategory == null || faq.category == selectedCategory)
        }
    }

    AppScaffold(title = stringResource(R.string.help_faq), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "search") {
                Column(Modifier.readableWidth().animateEnter(0)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.search_help)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            AnimatedVisibility(searchQuery.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.clear))
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.extraLarge,
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = Spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text(stringResource(R.string.show_all)) }
                        )
                        HelpCategory.entries.forEach { category ->
                            val selected = selectedCategory == category
                            FilterChip(
                                selected = selected,
                                onClick = { selectedCategory = if (selected) null else category },
                                label = { Text(stringResource(category.titleRes)) },
                                leadingIcon = { Icon(category.icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            )
                        }
                    }
                }
            }

            item(key = "faqHeader") {
                SectionHeader(
                    if (selectedCategory != null) stringResource(R.string.category_faq_title, stringResource(selectedCategory!!.titleRes))
                    else stringResource(R.string.faq_title),
                    Modifier.readableWidth()
                )
            }

            when {
                faqs == null -> item(key = "loading") {
                    Box(Modifier.readableWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                filtered.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = if (searchQuery.isBlank()) stringResource(R.string.help_no_faqs) else stringResource(R.string.no_results, searchQuery),
                        modifier = Modifier.readableWidth()
                    )
                }
                else -> itemsIndexed(filtered, key = { _, faq -> faq.question }) { index, faq ->
                    FaqItem(
                        faq = faq,
                        expanded = expanded == faq.question,
                        onToggle = { expanded = if (expanded == faq.question) null else faq.question },
                        first = index == 0,
                        last = index == filtered.lastIndex,
                        modifier = Modifier.readableWidth().animateItemPlacement()
                    )
                }
            }

            item(key = "contact") {
                Column(Modifier.readableWidth().padding(top = Spacing.md)) {
                    SectionHeader(stringResource(R.string.still_need_help))
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(Spacing.xl)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconContainer(
                                    Icons.AutoMirrored.Outlined.Chat,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(Modifier.width(Spacing.md))
                                Text(
                                    stringResource(R.string.whatsapp_assist),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(Modifier.height(Spacing.lg))
                            Button(
                                onClick = {
                                    SafeIntentHelper.openSecureUrl(
                                        context = context,
                                        url = "https://wa.me/+923445054799?text=${Uri.encode("Hello, I need assistance with iChatAI.")}",
                                        fallbackErrorMessage = context.getString(R.string.whatsapp_not_installed)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text(stringResource(R.string.chat_whatsapp)) }
                        }
                    }
                    Spacer(Modifier.height(Spacing.md))
                    SettingsGroup {
                        if (onContactClick != null) {
                            SettingsRow(stringResource(R.string.contact_us), icon = Icons.Outlined.Email, onClick = onContactClick)
                            GroupDivider()
                        }
                        SettingsRow(
                            stringResource(R.string.view_service_status),
                            icon = Icons.Outlined.MonitorHeart,
                            onClick = {
                                SafeIntentHelper.openSecureUrl(
                                    context = context,
                                    url = "https://ichatai-website.is-cool.dev/service-status",
                                    fallbackErrorMessage = context.getString(R.string.could_not_open_link)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

/** One FAQ as part of a joined group: rounded only at the group's top and bottom edges. */
@Composable
private fun FaqItem(
    faq: FaqData,
    expanded: Boolean,
    onToggle: () -> Unit,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(Motion.MEDIUM), label = "chevron")
    val zero = CornerSize(0.dp)
    val base = MaterialTheme.shapes.large
    val shape = when {
        first && last -> base
        first -> base.copy(bottomStart = zero, bottomEnd = zero)
        last -> base.copy(topStart = zero, topEnd = zero)
        else -> base.copy(all = zero)
    }
    val stateText = stringResource(if (expanded) R.string.help_expanded else R.string.help_collapsed)
    Surface(shape = shape, color = colors.surfaceContainer, modifier = modifier) {
        Column {
            if (!first) HorizontalDivider(Modifier.padding(horizontal = Spacing.lg), color = colors.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = stateText }
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(faq.question, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.sm))
                Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.rotate(rotation))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate)) + fadeIn(),
                exit = shrinkVertically(tween(Motion.SHORT, easing = Motion.EmphasizedAccelerate)) + fadeOut()
            ) {
                Text(
                    faq.answer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg)
                )
            }
        }
    }
}
