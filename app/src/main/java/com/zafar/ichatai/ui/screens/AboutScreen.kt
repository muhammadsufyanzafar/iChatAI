package com.zafar.ichatai.ui.screens

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.BuildConfig
import com.zafar.ichatai.R
import com.zafar.ichatai.model.UpdateInfo
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.StatusPill
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.SafeIntentHelper
import com.zafar.ichatai.viewmodel.UpdateUIState
import com.zafar.ichatai.viewmodel.UpdateViewModel
import dev.jeziellago.compose.markdowntext.MarkdownText

@Composable
fun AboutScreen(
    onBackClick: () -> Unit = {},
    onNavigateToTerms: () -> Unit = {},
    onNavigateToPrivacy: () -> Unit = {}
) {
    val context = LocalContext.current
    var showReleaseNotes by rememberSaveable { mutableStateOf(false) }
    val updateViewModel: UpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.uiState.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val checking = updateState is UpdateUIState.Checking

    LaunchedEffect(updateState) {
        val message = when (val state = updateState) {
            is UpdateUIState.UpToDate -> context.getString(R.string.latest_version_msg)
            is UpdateUIState.Error -> state.message
            else -> null
        }
        if (message != null) {
            updateViewModel.resetState()
            snackbar.showSnackbar(message)
        }
    }

    AppScaffold(
        title = stringResource(R.string.about_ichatai),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "hero") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.readableWidth().animateEnter(0)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(Spacing.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ichatai_icon),
                            contentDescription = null,
                            modifier = Modifier.size(88.dp).clip(MaterialTheme.shapes.extraLarge)
                        )
                        Spacer(Modifier.height(Spacing.lg))
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            stringResource(R.string.splash_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Spacing.md))
                        StatusPill(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), MaterialTheme.colorScheme.primary)
                    }
                }
            }

            item(key = "app") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.app_version))
                    SettingsGroup {
                        SettingsRow(
                            stringResource(R.string.check_updates),
                            subtitle = stringResource(R.string.about_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                            icon = Icons.Outlined.SystemUpdate,
                            enabled = !checking,
                            onClick = updateViewModel::checkForUpdates,
                            trailing = if (checking) {
                                { CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp)) }
                            } else null
                        )
                        GroupDivider()
                        SettingsRow(stringResource(R.string.release_notes), icon = Icons.Outlined.NewReleases, onClick = { showReleaseNotes = true })
                    }
                }
            }

            item(key = "developer") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.developer))
                    SettingsGroup {
                        SettingsRow(stringResource(R.string.developer_name), icon = Icons.Outlined.Person, trailing = {})
                        GroupDivider()
                        SettingsRow(
                            stringResource(R.string.website),
                            subtitle = "muhammadsufyanzafar.github.io",
                            icon = Icons.Outlined.Code,
                            onClick = { openUrl(context, "https://muhammadsufyanzafar.github.io/portfolio") },
                            trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) }
                        )
                        GroupDivider()
                        SettingsRow(
                            stringResource(R.string.support_email),
                            subtitle = "sufyan.pk444@gmail.com",
                            icon = Icons.Outlined.Email,
                            onClick = { sendEmail(context) }
                        )
                    }
                }
            }

            item(key = "legal") {
                Column(Modifier.readableWidth().animateEnter(3)) {
                    SectionHeader(stringResource(R.string.about_legal))
                    SettingsGroup {
                        SettingsRow(
                            stringResource(R.string.privacy_policy),
                            icon = Icons.Outlined.Policy,
                            onClick = onNavigateToPrivacy,
                            trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) }
                        )
                        GroupDivider()
                        SettingsRow(stringResource(R.string.terms_of_service), icon = Icons.Outlined.Description, onClick = onNavigateToTerms)
                    }
                }
            }

            item(key = "footer") {
                Text(
                    stringResource(R.string.copyright_format, stringResource(R.string.developer_name)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.readableWidth().padding(top = Spacing.md)
                )
            }
        }
    }

    if (showReleaseNotes) ReleaseNotesDialog(onDismiss = { showReleaseNotes = false })

    (updateState as? UpdateUIState.UpdateAvailable)?.let { state ->
        UpdateDialog(updateInfo = state.updateInfo, onDismiss = updateViewModel::resetState)
    }
}

/** Update prompt. A forced update can't be dismissed. */
@Composable
fun UpdateDialog(
    updateInfo: UpdateInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!updateInfo.isForceUpdate) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !updateInfo.isForceUpdate,
            dismissOnClickOutside = !updateInfo.isForceUpdate
        ),
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text(stringResource(R.string.update_available), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.version_format, updateInfo.latestVersionName, updateInfo.releaseDate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                if (updateInfo.platforms.isNotEmpty()) {
                    Text(
                        stringResource(R.string.available_on) + " " + updateInfo.platforms.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(Spacing.lg))
                Text(stringResource(R.string.whats_new), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Spacing.xs))
                updateInfo.changelog.forEach { item ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text("•", color = colors.primary, modifier = Modifier.width(Spacing.lg))
                        Text(item, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { openUrl(context, updateInfo.seeMoreUrl) }) { Text(stringResource(R.string.update_now)) }
        },
        dismissButton = if (updateInfo.isForceUpdate) null else {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.later)) } }
        }
    )
}

@Composable
fun ReleaseNotesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.NewReleases, contentDescription = null) },
        title = { Text(stringResource(R.string.release_notes)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                MarkdownText(
                    markdown = stringResource(R.string.release_notes_markdown),
                    style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            TextButton(onClick = { openUrl(context, "https://ichatai-website.is-cool.dev/release-notes") }) {
                Text(stringResource(R.string.full_archival_fixes))
            }
        }
    )
}

private fun openUrl(context: Context, url: String) {
    SafeIntentHelper.openSecureUrl(context = context, url = url, fallbackErrorMessage = context.getString(R.string.unable_open_link))
}

private fun sendEmail(context: Context) {
    SafeIntentHelper.sendEmail(
        context = context,
        recipient = "sufyan.pk444@gmail.com",
        subject = context.getString(R.string.email_subject),
        body = context.getString(R.string.email_body),
        chooserTitle = context.getString(R.string.compose_email),
        fallbackErrorMessage = context.getString(R.string.no_email_app)
    )
}
