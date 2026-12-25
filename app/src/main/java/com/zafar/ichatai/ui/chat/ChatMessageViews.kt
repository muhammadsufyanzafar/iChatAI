package com.zafar.ichatai.ui.chat

import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zafar.ichatai.R
import com.zafar.ichatai.ai.AttachmentKind
import com.zafar.ichatai.ai.ChatErrorCode
import com.zafar.ichatai.ai.ModelConfig
import com.zafar.ichatai.ai.attachmentKind
import com.zafar.ichatai.ai.attachmentName
import com.zafar.ichatai.ui.theme.CodeBackground
import com.zafar.ichatai.ui.theme.CodeHeader
import com.zafar.ichatai.ui.theme.CodeText
import com.zafar.ichatai.ui.theme.CodeTextStyle
import com.zafar.ichatai.ui.theme.Radius
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.ChatMessageUi
import dev.jeziellago.compose.markdowntext.MarkdownText
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------------------------------------- user

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserMessage(
    message: ChatMessageUi,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg, bottomStart = Radius.lg, bottomEnd = Radius.xs),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(Radius.lg))
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
        ) {
            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                message.imageUris.forEach { uri ->
                    if (uri.attachmentKind != AttachmentKind.IMAGE) FileChip(uri, Modifier.fillMaxWidth().padding(bottom = Spacing.sm))
                    else AsyncImage(
                        model = uri,
                        contentDescription = stringResource(R.string.attached_photo),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .padding(bottom = Spacing.sm)
                            .clip(RoundedCornerShape(Radius.md)),
                        contentScale = ContentScale.Crop
                    )
                }
                if (message.content.isNotBlank()) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Text(
            text = formatTime(message.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = Spacing.xs, end = Spacing.xs)
        )
    }
}

// ----------------------------------------------------------------------------------------- assistant

@Composable
fun AssistantMessage(
    message: ChatMessageUi,
    modelName: String?,
    isLast: Boolean,
    canAct: Boolean,
    alternatives: List<ModelConfig>,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onRegenerate: () -> Unit,
    onTryModel: (ModelConfig) -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.bot_avatar),
                contentDescription = null,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = "iChatAI",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (modelName != null) {
                Text(
                    text = " · $modelName",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))

        when {
            message.isStreaming && message.content.isEmpty() -> TypingDots(Modifier.padding(start = Spacing.xs, top = Spacing.xs))
            message.content.isNotEmpty() -> MarkdownContent(
                markdown = message.content,
                isStreaming = message.isStreaming,
                onCopyCode = onCopy
            )
        }

        if (message.isError) {
            Spacer(Modifier.height(Spacing.sm))
            ErrorCard(
                code = message.errorCode ?: ChatErrorCode.UNKNOWN,
                alternatives = if (message.errorCode?.suggestsModelSwitch == true) alternatives.take(2) else emptyList(),
                enabled = canAct,
                onRetry = onRegenerate,
                onTryModel = onTryModel
            )
        }

        if (message.isStopped) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Spacing.sm)) {
                Icon(Icons.Outlined.StopCircle, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Spacing.xs))
                Text(stringResource(R.string.message_stopped), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (!message.isStreaming && !message.isError && message.content.isNotEmpty()) {
            MessageActionRow(
                content = message.content,
                showRegenerate = isLast && canAct,
                tokenLabel = tokenLabel(message),
                onCopy = onCopy,
                onShare = onShare,
                onRegenerate = onRegenerate,
                onReport = onReport
            )
        }
    }
}

@Composable
private fun tokenLabel(message: ChatMessageUi): String? {
    val completion = message.completionTokens ?: return null
    return if (message.usageEstimated) stringResource(R.string.tokens_estimated, completion)
    else stringResource(R.string.tokens_reported, completion)
}

@Composable
private fun MessageActionRow(
    content: String,
    showRegenerate: Boolean,
    tokenLabel: String?,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onRegenerate: () -> Unit,
    onReport: () -> Unit
) {
    var copied by remember(content) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }
    Row(
        modifier = Modifier.padding(top = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmallAction(
            icon = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            label = stringResource(if (copied) R.string.action_copied else R.string.action_copy)
        ) {
            onCopy(content)
            copied = true
        }
        SmallAction(Icons.Outlined.Share, stringResource(R.string.action_share)) { onShare(content) }
        if (showRegenerate) SmallAction(Icons.Outlined.Refresh, stringResource(R.string.action_regenerate), onRegenerate)
        SmallAction(Icons.Outlined.Flag, stringResource(R.string.report_title), onReport)
        if (tokenLabel != null) {
            Spacer(Modifier.width(Spacing.xs))
            Text(tokenLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ErrorCard(
    code: ChatErrorCode,
    alternatives: List<ModelConfig>,
    enabled: Boolean,
    onRetry: () -> Unit,
    onTryModel: (ModelConfig) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = stringResource(errorMessageRes(code)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (code.canRetry) {
                Row(
                    modifier = Modifier
                        .padding(top = Spacing.sm)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    OutlinedButton(onClick = onRetry, enabled = enabled) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(Spacing.xs))
                        Text(stringResource(R.string.action_retry))
                    }
                    alternatives.forEach { alt ->
                        TextButton(onClick = { onTryModel(alt) }, enabled = enabled) {
                            Text(stringResource(R.string.action_try_model, alt.displayName), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

fun errorMessageRes(code: ChatErrorCode): Int = when (code) {
    ChatErrorCode.MISSING_API_KEY -> R.string.error_missing_api_key
    ChatErrorCode.UNAUTHORIZED -> R.string.error_unauthorized
    ChatErrorCode.RATE_LIMITED -> R.string.error_rate_limited
    ChatErrorCode.DAILY_LIMIT -> R.string.error_daily_limit
    ChatErrorCode.PROVIDER_UNAVAILABLE -> R.string.error_provider_unavailable
    ChatErrorCode.MODEL_UNAVAILABLE -> R.string.error_model_unavailable
    ChatErrorCode.CONTEXT_TOO_LONG -> R.string.error_context_too_long
    ChatErrorCode.CONTENT_REJECTED -> R.string.error_content_rejected
    ChatErrorCode.INSUFFICIENT_CREDITS -> R.string.error_insufficient_credits
    ChatErrorCode.EMPTY_RESPONSE -> R.string.error_empty_response
    ChatErrorCode.TIMEOUT -> R.string.error_timeout
    ChatErrorCode.NETWORK -> R.string.error_network
    ChatErrorCode.VISION_NOT_SUPPORTED -> R.string.error_vision_not_supported
    ChatErrorCode.INTERRUPTED -> R.string.error_interrupted
    ChatErrorCode.NOT_ALLOWED -> R.string.error_not_allowed
    ChatErrorCode.FEATURE_OFF -> R.string.error_feature_off
    ChatErrorCode.MAINTENANCE -> R.string.error_maintenance
    ChatErrorCode.ATTACHMENT_TOO_LARGE -> R.string.error_attachment_too_large
    ChatErrorCode.ATTACHMENT_UNREADABLE -> R.string.error_attachment_unreadable
    ChatErrorCode.ATTACHMENT_UNSUPPORTED -> R.string.error_attachment_unsupported
    ChatErrorCode.UNKNOWN -> R.string.error_unknown
}

// ------------------------------------------------------------------------------------------ markdown

@Composable
fun MarkdownContent(
    markdown: String,
    isStreaming: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val segments = remember(markdown) { MarkdownSegments.parse(markdown) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        segments.forEachIndexed { index, segment ->
            val isLastSegment = index == segments.lastIndex
            when (segment) {
                is MessageSegment.Prose -> MarkdownText(
                    markdown = if (isStreaming && isLastSegment) segment.markdown + CURSOR else segment.markdown,
                    style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    linkColor = MaterialTheme.colorScheme.primary,
                    isTextSelectable = !isStreaming
                )
                is MessageSegment.Code -> CodeBlock(segment, onCopyCode)
            }
        }
    }
}

private const val CURSOR = " ▍"

@Composable
fun CodeBlock(segment: MessageSegment.Code, onCopy: (String) -> Unit) {
    val highlighted = remember(segment.code, segment.language) { SyntaxHighlighter.highlight(segment.code, segment.language) }
    val clipboard = LocalClipboardManager.current
    var copied by remember(segment.code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }
    Surface(color = CodeBackground, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CodeHeader)
                    .padding(start = Spacing.md, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = segment.language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelMedium,
                    color = CodeText.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(segment.code))
                        onCopy(segment.code)
                        copied = true
                    },
                    enabled = segment.isClosed
                ) {
                    Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, null, Modifier.size(14.dp), tint = CodeText)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        stringResource(if (copied) R.string.action_copied else R.string.action_copy_code),
                        style = MaterialTheme.typography.labelMedium,
                        color = CodeText
                    )
                }
            }
            Box(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(Spacing.md)
            ) {
                Text(text = highlighted, style = CodeTextStyle, softWrap = false)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ helpers

@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    val description = stringResource(R.string.generating)
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500, delayMillis = i * 150), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(
                Modifier
                    .size(7.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
    }
}

fun formatTime(timestamp: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp))

/** An attached PDF or text file. */
@Composable
fun FileChip(uri: Uri, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(Radius.sm), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (uri.attachmentKind == AttachmentKind.PDF) Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                uri.attachmentName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
