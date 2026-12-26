package com.zafar.ichatai.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.SafeIntentHelper

private data class SocialLink(val name: String, val iconRes: Int, val url: String)

private val socialLinks = listOf(
    SocialLink("X", R.drawable.twitter, "https://x.com/m_sufyan_zafar"),
    SocialLink("LinkedIn", R.drawable.linkedin, "https://www.linkedin.com/in/muhammad-sufyan-zafar-pk/"),
    SocialLink("Instagram", R.drawable.instagram, "https://www.instagram.com/muhammadsufyanzafar/"),
    SocialLink("GitHub", R.drawable.github, "https://github.com/muhammadsufyanzafar")
)

@Composable
fun ContactUsScreen(
    onBackClick: () -> Unit = {},
    onNavigateToFAQ: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {},
    showFeedback: Boolean = true
) {
    val context = LocalContext.current

    AppScaffold(title = stringResource(R.string.contact_us), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "whatsapp") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.readableWidth().animateEnter(0)
                ) {
                    Column(Modifier.fillMaxWidth().padding(Spacing.xl)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconContainer(Icons.AutoMirrored.Outlined.Chat, tint = MaterialTheme.colorScheme.onPrimaryContainer, size = 44)
                            Spacer(Modifier.width(Spacing.md))
                            Column {
                                Text(
                                    stringResource(R.string.chat_whatsapp),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    stringResource(R.string.chat_whatsapp_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.lg))
                        Button(onClick = { startWhatsAppChat(context) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text(stringResource(R.string.start_chat))
                        }
                    }
                }
            }

            item(key = "channels") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.get_in_touch))
                    SettingsGroup {
                        SettingsRow(
                            stringResource(R.string.email_support),
                            subtitle = stringResource(R.string.email_support_desc),
                            icon = Icons.Outlined.Email,
                            onClick = { sendEmail(context) }
                        )
                        GroupDivider()
                        if (showFeedback) {
                            SettingsRow(
                                stringResource(R.string.feedback),
                                subtitle = stringResource(R.string.send_feedback_desc),
                                icon = Icons.Outlined.Feedback,
                                onClick = onNavigateToFeedback
                            )
                            GroupDivider()
                        }
                        SettingsRow(
                            stringResource(R.string.official_website),
                            subtitle = stringResource(R.string.visit_site_desc),
                            icon = Icons.Outlined.Language,
                            onClick = { openUrl(context, "https://ichatai-website.is-cool.dev/") }
                        )
                        GroupDivider()
                        SettingsRow(
                            stringResource(R.string.faq_full),
                            icon = Icons.AutoMirrored.Outlined.HelpOutline,
                            onClick = onNavigateToFAQ
                        )
                    }
                }
            }

            item(key = "social") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.follow_us))
                    SettingsGroup {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = Spacing.lg, horizontal = Spacing.sm),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            socialLinks.forEach { link -> SocialIconButton(link) { openUrl(context, link.url) } }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Brand logos are drawn on a fixed white tile: several are black marks that would vanish on a dark surface,
 * and brand guidelines ask for their original colours.
 */
@Composable
private fun SocialIconButton(link: SocialLink, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = link.name, onClick = onClick)
            .padding(Spacing.sm)
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(link.iconRes), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(link.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun startWhatsAppChat(context: Context) {
    val message = context.getString(R.string.whatsapp_chat_message)
    SafeIntentHelper.openSecureUrl(
        context = context,
        url = "https://wa.me/+923445054799?text=${Uri.encode(message)}",
        fallbackErrorMessage = context.getString(R.string.whatsapp_not_installed)
    )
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

private fun openUrl(context: Context, url: String) {
    SafeIntentHelper.openSecureUrl(
        context = context,
        url = url,
        fallbackErrorMessage = context.getString(R.string.unable_open_link)
    )
}
