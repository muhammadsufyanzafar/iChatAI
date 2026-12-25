package com.zafar.ichatai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.zafar.ichatai.R
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing

private data class SettingsEntry(
    val icon: ImageVector,
    val title: Int,
    val subtitle: Int?,
    val onClick: () -> Unit
)

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit = {},
    onNavigateToSubscription: () -> Unit = {},
    onNavigateToAccount: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToStorage: () -> Unit = {},
    onNavigateToCloudSync: () -> Unit = {},
    onNavigateToLanguage: () -> Unit = {},
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToAIModelPreferences: () -> Unit = {},
    onNavigateToHelp: () -> Unit = {},
    onNavigateToTerms: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToContact: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {},
    onNavigateToMemory: () -> Unit = {},
    onNavigateToUsage: () -> Unit = {},
    onNavigateToArchived: () -> Unit = {},
    features: ServerConfig.Features = ServerConfig.Features(),
) {
    val sections = listOf(
        R.string.account to listOfNotNull(
            SettingsEntry(Icons.Outlined.Person, R.string.user_profile, R.string.user_profile_subtitle, onNavigateToAccount),
            SettingsEntry(Icons.Outlined.Shield, R.string.subscription, R.string.subscription_subtitle, onNavigateToSubscription).takeIf { features.subscription }
        ),
        R.string.settings_section_ai to listOfNotNull(
            SettingsEntry(Icons.Outlined.AutoAwesome, R.string.ai_model_preferences, R.string.ai_model_subtitle, onNavigateToAIModelPreferences),
            SettingsEntry(Icons.Outlined.Psychology, R.string.memory_title, R.string.memory_subtitle, onNavigateToMemory).takeIf { features.memory },
            SettingsEntry(Icons.Outlined.BarChart, R.string.usage_title, R.string.usage_subtitle, onNavigateToUsage).takeIf { features.usage }
        ),
        R.string.application to listOf(
            SettingsEntry(Icons.Outlined.Palette, R.string.appearance, R.string.appearance_subtitle, onNavigateToAppearance),
            SettingsEntry(Icons.Outlined.Translate, R.string.language_title, R.string.language_subtitle, onNavigateToLanguage),
            SettingsEntry(Icons.Outlined.Notifications, R.string.notifications, R.string.notifications_subtitle, onNavigateToNotifications)
        ),
        R.string.data to listOfNotNull(
            SettingsEntry(Icons.Outlined.CloudQueue, R.string.cloud_sync, R.string.cloud_sync_subtitle, onNavigateToCloudSync).takeIf { features.cloudBackup },
            SettingsEntry(Icons.Outlined.Storage, R.string.storage_management, R.string.storage_subtitle, onNavigateToStorage),
            SettingsEntry(Icons.Outlined.Archive, R.string.archived_chats, null, onNavigateToArchived)
        ),
        R.string.support_about to listOfNotNull(
            SettingsEntry(Icons.AutoMirrored.Outlined.HelpOutline, R.string.help_faq, null, onNavigateToHelp),
            SettingsEntry(Icons.Outlined.Feedback, R.string.feedback, null, onNavigateToFeedback).takeIf { features.feedback },
            SettingsEntry(Icons.Outlined.Email, R.string.contact_us, null, onNavigateToContact),
            SettingsEntry(Icons.Outlined.Description, R.string.terms_of_service, null, onNavigateToTerms),
            SettingsEntry(Icons.Outlined.Info, R.string.about_app, R.string.about_subtitle, onNavigateToAbout)
        )
    )

    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }

    AppScaffold(title = stringResource(R.string.settings), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            sections.forEachIndexed { index, (header, entries) ->
                item(key = header) {
                    Column(Modifier.readableWidth().animateEnter(index)) {
                        SectionHeader(stringResource(header))
                        SettingsGroup {
                            entries.forEachIndexed { i, entry ->
                                if (i > 0) GroupDivider()
                                SettingsRow(
                                    title = stringResource(entry.title),
                                    subtitle = entry.subtitle?.let { stringResource(it) },
                                    icon = entry.icon,
                                    onClick = entry.onClick
                                )
                            }
                        }
                    }
                }
            }
            if (version != null) {
                item(key = "version") {
                    Text(
                        text = stringResource(R.string.settings_version, version),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.readableWidth().padding(top = Spacing.md)
                    )
                }
            }
        }
    }
}
