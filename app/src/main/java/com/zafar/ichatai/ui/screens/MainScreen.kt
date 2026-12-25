package com.zafar.ichatai.ui.screens

import android.content.ClipData
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.data.repository.AttachmentStore
import com.zafar.ichatai.ui.chat.AssistantMessage
import com.zafar.ichatai.ui.chat.ChatOptionsMenu
import com.zafar.ichatai.ui.chat.ChatTopBar
import com.zafar.ichatai.ui.chat.Composer
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.chat.HomeContent
import com.zafar.ichatai.ui.chat.ReportDialog
import com.zafar.ichatai.ui.chat.TextInputDialog
import com.zafar.ichatai.ui.chat.UserMessage
import com.zafar.ichatai.ui.chat.errorMessageRes
import com.zafar.ichatai.ui.components.NavDrawerContent
import com.zafar.ichatai.ui.components.ServerNotices
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.NotificationHelper
import com.zafar.ichatai.viewmodel.ChatEvent
import com.zafar.ichatai.viewmodel.ChatMessageUi
import com.zafar.ichatai.viewmodel.ChatViewModel
import com.zafar.ichatai.viewmodel.ConversationListViewModel
import com.zafar.ichatai.viewmodel.CreditsViewModel
import com.zafar.ichatai.viewmodel.ServerConfigViewModel
import com.zafar.ichatai.viewmodel.UserViewModel
import kotlinx.coroutines.launch


/** The chat screen: drawer, top bar, home (new chat) or conversation, and the composer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: ChatViewModel = hiltViewModel(),
    conversationsViewModel: ConversationListViewModel = hiltViewModel(),
    userViewModel: UserViewModel = hiltViewModel(),
    creditsViewModel: CreditsViewModel = hiltViewModel(),
    serverConfigViewModel: ServerConfigViewModel = hiltViewModel(),
    onNavigateToHistory: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToArchived: () -> Unit = {},
    onNavigateToPrompts: () -> Unit = {},
    onNavigateToMemory: () -> Unit = {},
    onNavigateToUsage: () -> Unit = {},
    onNavigateToSubscription: () -> Unit = {},
    onNavigateToCredits: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToAccount: () -> Unit = {},
    onNavigateToHelp: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val inputText by viewModel.inputText.collectAsState()
    val attachments by viewModel.selectedAttachments.collectAsState()
    val isAttaching by viewModel.isAttaching.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val account by creditsViewModel.account.collectAsState()
    val totalCredits = account.credits
    val userName by userViewModel.userName.collectAsState()
    val userAvatarUri by userViewModel.avatarUri.collectAsState()
    val userGender by userViewModel.gender.collectAsState()
    val drawerQuery by conversationsViewModel.searchQuery.collectAsState()
    val recent by conversationsViewModel.recentConversations.collectAsState()
    val searchResults by conversationsViewModel.chatHistory.collectAsState()
    val serverConfig by serverConfigViewModel.config.collectAsState()
    val dismissedAnnouncement by serverConfigViewModel.dismissedAnnouncement.collectAsState()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showInstructions by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var actionTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var reportTargetId by rememberSaveable { mutableStateOf<Long?>(null) }

    val copiedText = stringResource(R.string.copied_to_clipboard)
    val copy: (String) -> Unit = { text ->
        clipboard.setText(AnnotatedString(text))
        // Android 13+ shows its own clipboard confirmation.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
        }
    }
    val share: (String, Int) -> Unit = { text, titleRes -> shareText(context, text, context.getString(titleRes)) }

    // ---------------------------------------------------------------- side effects

    // A language change starts a fresh chat so replies don't mix languages (existing behaviour).
    val contextLanguage = context.resources.configuration.locales[0].language
    LaunchedEffect(contextLanguage) {
        if (currentLanguage != contextLanguage) {
            viewModel.updateLanguage(contextLanguage)
            if (state.messages.isNotEmpty()) viewModel.createNewChat()
        }
    }

    LaunchedEffect(totalCredits) {
        if (totalCredits in 1..4) NotificationHelper.showLowCreditsNotification(context)
    }

    // A paid reply (or one refused for lack of credits) changes what the balance should show.
    LaunchedEffect(state.isGenerating) {
        if (!state.isGenerating && (state.model?.credits ?: 0) > 0) creditsViewModel.refresh()
    }

    // The global memory switch lives in another screen; re-read it when we come back.
    LaunchedEffect(Unit) { viewModel.refreshGlobalMemorySetting() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                ChatEvent.Busy -> context.getString(R.string.busy_generating)
                is ChatEvent.Rejected -> context.getString(errorMessageRes(event.code))
                is ChatEvent.Notice -> context.getString(event.message)
                is ChatEvent.SwitchedModel -> context.getString(R.string.switched_model, event.modelName)
            }
            snackbar.showSnackbar(message)
        }
    }

    LaunchedEffect(drawerState.isOpen) { if (drawerState.isOpen) keyboard?.hide() }

    BackHandler {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            else -> showExitDialog = true
        }
    }

    // ---------------------------------------------------------------- attachments

    val pickPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(AttachmentStore.MAX_ATTACHMENTS), viewModel::attach
    )
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents(), viewModel::attach)
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) viewModel.attach(listOf(AttachmentStore.cameraUri(context)))
    }
    fun open(app: () -> Unit) {
        try {
            app()
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.no_app_for_this), Toast.LENGTH_SHORT).show()
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) open { takePicture.launch(AttachmentStore.cameraUri(context)) }
        else Toast.makeText(context, context.getString(R.string.camera_permission_denied), Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- scrolling

    // Follow the newest content while the user is at the bottom; stop following once they scroll up.
    var followBottom by remember { mutableStateOf(true) }
    val hasLoadEarlier = state.canLoadEarlier
    val bottomIndex = state.messages.size + (if (hasLoadEarlier) 1 else 0) // the trailing anchor item
    val lastLength = state.messages.lastOrNull()?.content?.length ?: 0

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) followBottom = false }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && !listState.canScrollForward) followBottom = true
        }
    }
    LaunchedEffect(state.sessionId) {
        followBottom = true
        if (state.messages.isNotEmpty()) listState.scrollToItem(bottomIndex)
    }
    LaunchedEffect(state.messages.size, lastLength) {
        if (followBottom && state.messages.isNotEmpty()) listState.scrollToItem(bottomIndex)
    }
    val showScrollToBottom by remember { derivedStateOf { listState.canScrollForward } }

    // ---------------------------------------------------------------- dialogs

    if (showExitDialog) {
        ConfirmDialog(
            title = stringResource(R.string.exit_app_title),
            message = stringResource(R.string.exit_app_message),
            confirmLabel = stringResource(R.string.exit),
            onDismiss = { showExitDialog = false },
            onConfirm = { (context as? ComponentActivity)?.finish() }
        )
    }
    if (showRename) {
        TextInputDialog(
            title = stringResource(R.string.chat_rename_title),
            initial = state.title,
            confirmLabel = stringResource(R.string.save),
            singleLine = true,
            onDismiss = { showRename = false },
            onConfirm = { viewModel.renameCurrent(it); showRename = false }
        )
    }
    if (showInstructions) {
        TextInputDialog(
            title = stringResource(R.string.chat_instructions),
            initial = state.systemPrompt.orEmpty(),
            confirmLabel = stringResource(R.string.save),
            supportingText = stringResource(R.string.chat_instructions_hint),
            allowEmpty = true,
            onDismiss = { showInstructions = false },
            onConfirm = { viewModel.setChatInstructions(it.trim().ifBlank { null }); showInstructions = false }
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_chat_title),
            message = stringResource(R.string.delete_chat_msg),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { showDelete = false },
            onConfirm = { viewModel.deleteCurrent(); showDelete = false }
        )
    }
    val editTarget = editTargetId?.let { id -> state.messages.firstOrNull { it.id == id } }
    if (editTarget != null) {
        TextInputDialog(
            title = stringResource(R.string.message_edit_title),
            initial = editTarget.content,
            confirmLabel = stringResource(R.string.message_edit_send),
            supportingText = stringResource(R.string.message_edit_hint),
            onDismiss = { editTargetId = null },
            onConfirm = { text ->
                editTargetId = null
                followBottom = true
                viewModel.editAndResend(editTarget.id, text)
            }
        )
    }
    reportTargetId?.let { id ->
        ReportDialog(
            onDismiss = { reportTargetId = null },
            onSend = { reason, details -> viewModel.report(id, reason, details); reportTargetId = null }
        )
    }
    val actionTarget = actionTargetId?.let { id -> state.messages.firstOrNull { it.id == id } }
    if (actionTarget != null) {
        ModalBottomSheet(onDismissRequest = { actionTargetId = null }, sheetState = rememberModalBottomSheetState()) {
            Column(Modifier.navigationBarsPadding().padding(bottom = Spacing.md)) {
                SheetAction(Icons.Outlined.ContentCopy, stringResource(R.string.action_copy)) {
                    copy(actionTarget.content); actionTargetId = null
                }
                SheetAction(Icons.Outlined.IosShare, stringResource(R.string.action_share)) {
                    share(actionTarget.content, R.string.share_message_title); actionTargetId = null
                }
                if (!state.isGenerating) {
                    SheetAction(Icons.Outlined.Edit, stringResource(R.string.action_edit)) {
                        editTargetId = actionTarget.id; actionTargetId = null
                    }
                }
            }
        }
    }
    if (showAttachmentSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachmentSheet = false }, sheetState = rememberModalBottomSheetState()) {
            Column(Modifier.navigationBarsPadding().padding(bottom = Spacing.md)) {
                if (serverConfig.features.images) {
                    SheetAction(Icons.Outlined.CameraAlt, stringResource(R.string.camera)) {
                        showAttachmentSheet = false
                        cameraPermission.launch(android.Manifest.permission.CAMERA)
                    }
                    SheetAction(Icons.Outlined.Image, stringResource(R.string.gallery)) {
                        showAttachmentSheet = false
                        open { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    }
                }
                if (serverConfig.features.files) {
                    SheetAction(Icons.AutoMirrored.Outlined.InsertDriveFile, stringResource(R.string.files_pdf_text)) {
                        showAttachmentSheet = false
                        open { pickFiles.launch("*/*") } // the content decides, not the reported type
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- layout

    val closeDrawerThen: (() -> Unit) -> Unit = { action -> scope.launch { drawerState.close() }; action() }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            NavDrawerContent(
                isOnline = isOnline,
                userName = userName,
                userAvatarUri = userAvatarUri,
                userGender = userGender,
                conversations = if (drawerQuery.isBlank()) recent else searchResults,
                currentSessionId = state.sessionId,
                searchQuery = drawerQuery,
                features = serverConfig.features,
                onSearchQueryChange = conversationsViewModel::onSearchQueryChange,
                onNewChat = { closeDrawerThen(viewModel::createNewChat) },
                onChatClick = { id -> closeDrawerThen { viewModel.loadChat(id) } },
                onItemClick = { route ->
                    val target: () -> Unit = when (route) {
                        "history" -> onNavigateToHistory
                        "favorites" -> onNavigateToFavorites
                        "archived" -> onNavigateToArchived
                        "prompts" -> onNavigateToPrompts
                        "memory" -> onNavigateToMemory
                        "usage" -> onNavigateToUsage
                        "subscription" -> onNavigateToSubscription
                        "credits" -> onNavigateToCredits
                        "settings" -> onNavigateToSettings
                        "account" -> onNavigateToAccount
                        "help" -> onNavigateToHelp
                        "feedback" -> onNavigateToFeedback
                        else -> ({})
                    }
                    closeDrawerThen(target)
                }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column(Modifier.statusBarsPadding()) {
                    Box {
                        ChatTopBar(
                            title = state.title,
                            model = state.model,
                            models = state.models,
                            credits = totalCredits,
                            showChatActions = !state.isNewChat,
                            onMenu = { scope.launch { drawerState.open() } },
                            onSelectModel = viewModel::selectModel,
                            onCredits = onNavigateToCredits,
                            onNewChat = viewModel::createNewChat,
                            onOptions = { showOptions = true },
                        )
                        Box(Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = Spacing.sm)) {
                            ChatOptionsMenu(
                                expanded = showOptions,
                                isPinned = state.isPinned,
                                isArchived = state.isArchived,
                                memoryEnabledForChat = state.memoryEnabledForChat,
                                globalMemoryEnabled = state.globalMemoryEnabled,
                                onDismiss = { showOptions = false },
                                onRename = { showRename = true },
                                onTogglePin = viewModel::togglePinCurrent,
                                onToggleArchive = viewModel::archiveCurrent,
                                onInstructions = { showInstructions = true },
                                onToggleMemory = viewModel::setChatMemoryEnabled,
                                onExport = {
                                    scope.launch {
                                        viewModel.exportCurrentAsMarkdown()?.let { share(it, R.string.share_chat_title) }
                                    }
                                },
                                onDelete = { showDelete = true }
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = !isOnline,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) { OfflineBanner() }
                    ServerNotices(serverConfig, dismissedAnnouncement, serverConfigViewModel::dismiss)
                }
            },
            bottomBar = {
                Composer(
                    text = inputText,
                    attachments = attachments,
                    isGenerating = state.isGeneratingHere,
                    enabled = true,
                    onTextChange = viewModel::onInputChange,
                    onSend = {
                        followBottom = true
                        viewModel.send()
                    },
                    onStop = viewModel::stopGeneration,
                    isAttaching = isAttaching,
                    onAddAttachment = if (!serverConfig.features.images && !serverConfig.features.files) null else ({
                        if (attachments.size < AttachmentStore.MAX_ATTACHMENTS) showAttachmentSheet = true
                        else Toast.makeText(context, context.getString(R.string.max_attachments_reached), Toast.LENGTH_SHORT).show()
                    }),
                    onRemoveAttachment = viewModel::removeAttachment,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                )
            }
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (state.isNewChat) {
                    HomeContent(
                        greeting = greeting(context),
                        userName = userName,
                        recent = recent.take(4),
                        onSuggestion = { prompt, sendNow ->
                            if (sendNow) {
                                followBottom = true
                                viewModel.sendPrompt(prompt)
                            } else {
                                viewModel.onInputChange(prompt)
                            }
                        },
                        onOpenChat = viewModel::loadChat,
                        onSeeAll = onNavigateToHistory,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    MessageList(
                        state = state,
                        listState = listState,
                        alternatives = { viewModel.alternativeModels() },
                        onLoadEarlier = viewModel::loadEarlier,
                        onUserLongPress = { actionTargetId = it.id },
                        onCopy = copy,
                        onShare = { share(it, R.string.share_message_title) },
                        onRegenerate = { id -> followBottom = true; viewModel.regenerate(id) },
                        onTryModel = { id, modelId -> followBottom = true; viewModel.retryWithModel(id, modelId) },
                        onReport = { reportTargetId = it }
                    )

                    AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = Spacing.sm)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                followBottom = true
                                scope.launch { listState.animateScrollToItem(bottomIndex) }
                            },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.action_scroll_bottom))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageList(
    state: com.zafar.ichatai.viewmodel.ChatUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    alternatives: () -> List<com.zafar.ichatai.ai.ModelConfig>,
    onLoadEarlier: () -> Unit,
    onUserLongPress: (ChatMessageUi) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onRegenerate: (Long) -> Unit,
    onTryModel: (Long, String) -> Unit,
    onReport: (Long) -> Unit
) {
    val modelNames = remember(state.models) { state.models.associate { it.id to it.displayName } }
    val lastAssistantId = state.messages.lastOrNull { !it.isUser }?.id

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        modifier = Modifier
            .fillMaxSize()
            .testTag("message_list")
    ) {
        if (state.canLoadEarlier) {
            item(key = "load_earlier") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onLoadEarlier) { Text(stringResource(R.string.action_load_earlier)) }
                }
            }
        }
        itemsIndexed(state.messages, key = { _, m -> m.id }, contentType = { _, m -> if (m.isUser) 0 else 1 }) { _, message ->
            if (message.isUser) {
                UserMessage(message = message, onLongPress = { onUserLongPress(message) })
            } else {
                val isLast = message.id == lastAssistantId
                AssistantMessage(
                    message = message,
                    modelName = message.modelId?.let { modelNames[it] ?: it.substringAfter('/') },
                    isLast = isLast,
                    canAct = !state.isGenerating,
                    alternatives = if (message.isError && isLast) remember(state.model?.id) { alternatives() } else emptyList(),
                    onCopy = onCopy,
                    onShare = onShare,
                    onRegenerate = { onRegenerate(message.id) },
                    onTryModel = { onTryModel(message.id, it.id) },
                    onReport = { onReport(message.id) }
                )
            }
        }
        // Zero-height anchor: scrolling to it always lands on the true end of the list.
        item(key = "bottom_anchor") { Spacer(Modifier.height(1.dp)) }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    )
}

@Composable
private fun OfflineBanner() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.WifiOff, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(R.string.offline), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun greeting(context: Context): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> context.getString(R.string.good_morning)
        in 12..16 -> context.getString(R.string.good_afternoon)
        in 17..20 -> context.getString(R.string.good_evening)
        else -> context.getString(R.string.good_night)
    }
}

private fun shareText(context: Context, text: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        clipData = ClipData.newPlainText(title, text)
    }
    context.startActivity(Intent.createChooser(intent, title))
}

