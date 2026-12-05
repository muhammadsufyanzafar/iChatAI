package com.zafar.ichatai.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsSwitchRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.LanguageViewModel

data class LanguageOption(val nameRes: Int, val code: String, val flag: String)

private val languages = listOf(
    LanguageOption(R.string.lang_en, "en", "🇺🇸"),
    LanguageOption(R.string.lang_es, "es", "🇪🇸"),
    LanguageOption(R.string.lang_fr, "fr", "🇫🇷"),
    LanguageOption(R.string.lang_de, "de", "🇩🇪"),
    LanguageOption(R.string.lang_zh, "zh", "🇨🇳"),
    LanguageOption(R.string.lang_it, "it", "🇮🇹"),
    LanguageOption(R.string.lang_ur, "ur", "🇵🇰"),
    LanguageOption(R.string.lang_hi, "hi", "🇮🇳"),
    LanguageOption(R.string.lang_ar, "ar", "🇸🇦"),
    LanguageOption(R.string.lang_pt, "pt", "🇵🇹")
)

@Composable
fun LanguageScreen(
    onBackClick: () -> Unit,
    viewModel: LanguageViewModel = hiltViewModel()
) {
    val selectedLanguage by viewModel.selectedLanguage.collectAsState()
    val isTranslateEnabled by viewModel.isTranslateEnabled.collectAsState()

    AppScaffold(title = stringResource(R.string.language_title), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "translate") {
                SettingsGroup(Modifier.readableWidth().animateEnter(0)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.translate_incoming_messages),
                        subtitle = stringResource(R.string.translate_description),
                        icon = Icons.Outlined.Translate,
                        checked = isTranslateEnabled,
                        onCheckedChange = viewModel::setTranslateEnabled
                    )
                }
            }
            item(key = "languages") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.app_language))
                    SettingsGroup(Modifier.selectableGroup()) {
                        languages.forEachIndexed { index, language ->
                            if (index > 0) GroupDivider()
                            LanguageItem(
                                language = language,
                                isSelected = selectedLanguage == language.code,
                                onClick = { viewModel.setLanguage(language.code) }
                            )
                        }
                    }
                }
            }
            item(key = "reset") {
                Box(Modifier.readableWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = viewModel::resetToDefaults) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(R.string.reset_to_defaults))
                    }
                }
            }
        }
    }
}

@Composable
fun LanguageItem(
    language: LanguageOption,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (isSelected) colors.primary.copy(alpha = 0.08f) else colors.surfaceContainer,
        tween(Motion.SHORT),
        label = "languageRow"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .selectable(selected = isSelected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Text(text = language.flag, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.width(Spacing.lg))
        Text(
            text = stringResource(language.nameRes),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isSelected) colors.primary else colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        RadioButton(selected = isSelected, onClick = null)
    }
}
