package com.zafar.ichatai.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.zafar.ichatai.R
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.SafeIntentHelper

/** What the owner wants every user to see: a maintenance notice, and an announcement the user can close. */
@Composable
fun ServerNotices(
    config: ServerConfig,
    dismissedAnnouncement: String?,
    onDismiss: (ServerConfig.Announcement) -> Unit
) {
    val context = LocalContext.current
    config.maintenance?.let {
        Notice(
            icon = Icons.Outlined.Build,
            title = stringResource(R.string.maintenance_title),
            body = it.message.ifBlank { stringResource(R.string.error_maintenance) }
        )
    }
    val announcement = config.announcement ?: return
    if (!announcement.enabled || announcement.toString() == dismissedAnnouncement) return
    Notice(
        icon = Icons.Outlined.Campaign,
        title = announcement.title,
        body = announcement.body,
        onOpen = announcement.url.takeIf { it.isNotBlank() }?.let { url ->
            { SafeIntentHelper.openSecureUrl(context, url, context.getString(R.string.unable_open_link)) }
        },
        onDismiss = { onDismiss(announcement) }
    )
}

@Composable
private fun Notice(
    icon: ImageVector,
    title: String,
    body: String,
    onOpen: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs)
    ) {
        Row(Modifier.padding(start = Spacing.md, top = Spacing.sm, bottom = Spacing.sm, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleSmall)
                if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (onOpen != null) TextButton(onClick = onOpen) { Text(stringResource(R.string.announcement_open)) }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close)) }
            }
        }
    }
}
