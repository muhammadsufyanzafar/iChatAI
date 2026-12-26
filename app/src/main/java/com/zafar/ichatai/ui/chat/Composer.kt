package com.zafar.ichatai.ui.chat

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zafar.ichatai.R
import com.zafar.ichatai.ai.AttachmentKind
import com.zafar.ichatai.ai.TokenEstimator
import com.zafar.ichatai.ai.attachmentKind
import com.zafar.ichatai.ui.theme.Radius
import com.zafar.ichatai.ui.theme.Spacing

/**
 * Message composer. Multi-line field that grows up to ~6 lines, attachment strip, and a single trailing
 * button that is "Send" when idle and "Stop" while a reply is generating.
 */
@Composable
fun Composer(
    text: String,
    attachments: List<Uri>,
    isGenerating: Boolean,
    enabled: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** Null hides the button. */
    onAddAttachment: (() -> Unit)?,
    onRemoveAttachment: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    isAttaching: Boolean = false
) {
    val canSend = enabled && !isGenerating && !isAttaching && (text.isNotBlank() || attachments.isNotEmpty())
    val estimatedTokens = remember(text.length / 200) { if (text.length > 1_500) TokenEstimator.estimate(text) else 0 }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.xl),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp
    ) {
        Column(Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
            AnimatedVisibility(visible = attachments.isNotEmpty() || isAttaching) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.padding(start = Spacing.xs, top = Spacing.sm, bottom = Spacing.xs)
                ) {
                    items(attachments, key = { it.toString() }) { uri ->
                        val isImage = uri.attachmentKind == AttachmentKind.IMAGE
                        Box(
                            Modifier
                                .height(64.dp)
                                .width(if (isImage) 64.dp else 200.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (isImage) {
                                AsyncImage(
                                    model = uri,
                                    contentDescription = stringResource(R.string.attached_photo),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                FileChip(uri, Modifier.align(Alignment.CenterStart).padding(end = Spacing.xl))
                            }
                            IconButton(
                                onClick = { onRemoveAttachment(uri) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(22.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            ) {
                                Icon(Icons.Filled.Close, stringResource(R.string.remove), tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    if (isAttaching) item(key = "attaching") {
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                if (onAddAttachment != null) {
                    IconButton(onClick = onAddAttachment, enabled = enabled && !isGenerating && !isAttaching) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.attachments))
                    }
                } else {
                    Spacer(Modifier.width(Spacing.md))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (text.isEmpty()) {
                        Text(
                            stringResource(R.string.ask_anything),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        enabled = enabled,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("composer_input")
                    )
                }

                AnimatedContent(
                    targetState = isGenerating,
                    transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.8f)) },
                    label = "sendStop",
                    modifier = Modifier.padding(bottom = 4.dp, end = 2.dp)
                ) { generating ->
                    if (generating) {
                        FilledIconButton(
                            onClick = onStop,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.onSurface,
                                contentColor = MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.testTag("composer_stop")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.action_stop))
                        }
                    } else {
                        FilledIconButton(
                            onClick = onSend,
                            enabled = canSend,
                            modifier = Modifier.testTag("composer_send")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.action_send), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (estimatedTokens > 0) {
                Text(
                    stringResource(R.string.input_long_hint, estimatedTokens),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.md, bottom = Spacing.xs)
                )
            }
        }
    }
}
