package com.zafar.ichatai.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zafar.ichatai.R
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.ui.theme.Radius
import com.zafar.ichatai.ui.theme.Spacing

/**
 * Navigation drawer: new chat, search, pinned and recent conversations, then destinations.
 * Conversation rows are keyed by id; the list is lazy so hundreds of chats stay smooth.
 */
@Composable
fun NavDrawerContent(
    isOnline: Boolean,
    userName: String,
    userAvatarUri: String?,
    userGender: String,
    conversations: List<ChatSessionWithCount>,
    currentSessionId: Long?,
    searchQuery: String,
    features: ServerConfig.Features,
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onChatClick: (Long) -> Unit,
    onItemClick: (String) -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = Radius.xl, bottomEnd = Radius.xl),
        modifier = Modifier.width(320.dp)
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                Modifier.padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.bot_avatar),
                    contentDescription = null,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(Spacing.sm))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isOnline) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text(
                            stringResource(if (isOnline) R.string.online else R.string.offline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onNewChat) { Icon(Icons.Outlined.EditNote, stringResource(R.string.new_chat)) }
            }

            // Search
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.find_chats_placeholder)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) { Icon(Icons.Outlined.Close, stringResource(R.string.clear)) }
                    }
                },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.md),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md)
            )

            // Conversations
            val pinned = if (searchQuery.isBlank()) conversations.filter { it.session.isPinned } else emptyList()
            val others = if (searchQuery.isBlank()) conversations.filterNot { it.session.isPinned } else conversations
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = Spacing.sm),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Spacing.sm)
            ) {
                if (conversations.isEmpty()) {
                    item {
                        Text(
                            stringResource(if (searchQuery.isBlank()) R.string.no_chats_yet else R.string.no_history_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(Spacing.lg)
                        )
                    }
                }
                if (pinned.isNotEmpty()) {
                    item(key = "h_pinned") { DrawerSectionHeader(stringResource(R.string.pinned)) }
                    items(pinned, key = { "p${it.session.id}" }) { item ->
                        ConversationRow(item, item.session.id == currentSessionId, Icons.Outlined.PushPin) { onChatClick(item.session.id) }
                    }
                }
                if (others.isNotEmpty()) {
                    item(key = "h_recent") {
                        DrawerSectionHeader(stringResource(if (searchQuery.isBlank()) R.string.recent_chats else R.string.search_results))
                    }
                    items(others, key = { "c${it.session.id}" }) { item ->
                        ConversationRow(item, item.session.id == currentSessionId, null) { onChatClick(item.session.id) }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
                DrawerLink(Icons.Outlined.History, stringResource(R.string.chat_history)) { onItemClick("history") }
                DrawerLink(Icons.Outlined.StarOutline, stringResource(R.string.favorites_title)) { onItemClick("favorites") }
                DrawerLink(Icons.Outlined.Archive, stringResource(R.string.archived_chats)) { onItemClick("archived") }
                if (features.savedPrompts) DrawerLink(Icons.Outlined.Bookmarks, stringResource(R.string.saved_prompts)) { onItemClick("prompts") }
                if (features.memory) DrawerLink(Icons.Outlined.Psychology, stringResource(R.string.memory_title)) { onItemClick("memory") }
                if (features.usage) DrawerLink(Icons.Outlined.BarChart, stringResource(R.string.usage_title)) { onItemClick("usage") }
                DrawerLink(Icons.Outlined.AutoAwesome, stringResource(R.string.ai_credits)) { onItemClick("credits") }
                if (features.subscription) {
                    DrawerLink(Icons.Outlined.WorkspacePremium, stringResource(R.string.subscription)) { onItemClick("subscription") }
                }
                DrawerLink(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.help_faq)) { onItemClick("help") }
            }

            // Profile row
            Surface(
                onClick = { onItemClick("account") },
                color = Color.Transparent,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.md),
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)
            ) {
                Row(Modifier.padding(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(userAvatarUri, userGender, size = 36.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        userName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onItemClick("settings") }) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.md, top = Spacing.md, bottom = Spacing.xs)
    )
}

@Composable
private fun ConversationRow(item: ChatSessionWithCount, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = {
            Text(item.session.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        },
        icon = icon?.let { { Icon(it, null, modifier = Modifier.size(16.dp)) } },
        selected = selected,
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unselectedContainerColor = Color.Transparent
        ),
        modifier = Modifier.height(44.dp)
    )
}

@Composable
private fun DrawerLink(icon: ImageVector, label: String, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        icon = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
        selected = false,
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
        modifier = Modifier.height(42.dp)
    )
}

/** User avatar: built-in drawable ("res:" URIs), a stored photo, or a gender-based default. */
@Composable
fun UserAvatar(avatarUri: String?, gender: String, size: Dp, modifier: Modifier = Modifier) {
    val m = modifier
        .size(size)
        .clip(CircleShape)
    when {
        avatarUri != null && !avatarUri.startsWith("res:") ->
            AsyncImage(model = avatarUri, contentDescription = stringResource(R.string.user_profile_desc), modifier = m, contentScale = ContentScale.Crop)
        else -> {
            val res = when (avatarUri ?: gender) {
                "res:avatar_user_male", "Male" -> R.drawable.avatar_user_male
                "res:avatar_user_female", "Female" -> R.drawable.avatar_user_female
                else -> R.drawable.avatar_default
            }
            Image(painterResource(res), stringResource(R.string.user_profile_desc), m, contentScale = ContentScale.Crop)
        }
    }
}

