package com.zafar.ichatai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.util.Patterns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.UserViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class ProfileDialog { NAME, EMAIL, GENDER, BIRTHDAY, DELETE }

/** Stored gender values (kept in English for compatibility) and their labels. */
private val genderOptions = listOf("Male" to R.string.male, "Female" to R.string.female, "Prefer not to say" to R.string.prefer_not_to_say)

/** Date of birth is stored as text in this pattern (unchanged from earlier versions). */
private const val DOB_PATTERN = "MMM dd, yyyy"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AccountDetailsScreen(
    viewModel: UserViewModel,
    onBackClick: () -> Unit,
    onAccountDeleted: () -> Unit
) {
    val userName by viewModel.userName.collectAsState()
    val userEmail by viewModel.userEmail.collectAsState()
    val gender by viewModel.gender.collectAsState()
    val dateOfBirth by viewModel.dateOfBirth.collectAsState()
    val avatarUri by viewModel.avatarUri.collectAsState()

    var dialog by rememberSaveable { mutableStateOf<ProfileDialog?>(null) }
    var showAvatarSheet by rememberSaveable { mutableStateOf(false) }
    var showFullScreenAvatar by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun notify(res: Int) = scope.launch { snackbar.showSnackbar(context.getString(res)) }

    // The system photo picker needs no storage permission; the ViewModel copies the image into app storage.
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.updateAvatarUri(it.toString()) }
        showAvatarSheet = false
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        bitmap?.let {
            val file = File(context.cacheDir, "avatar_capture.jpg")
            FileOutputStream(file).use { out -> it.compress(Bitmap.CompressFormat.JPEG, 90, out) }
            viewModel.updateAvatarUri(Uri.fromFile(file).toString())
        }
        showAvatarSheet = false
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraLauncher.launch(null) else notify(R.string.camera_permission_required)
    }

    if (showFullScreenAvatar) {
        Dialog(onDismissRequest = { showFullScreenAvatar = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            // Photo viewer: black is intentional, independent of the theme.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { showFullScreenAvatar = false },
                contentAlignment = Alignment.Center
            ) {
                AvatarImage(avatarUri, gender, Modifier.fillMaxWidth(), ContentScale.Fit)
                IconButton(
                    onClick = { showFullScreenAvatar = false },
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(Spacing.lg)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cancel), tint = Color.White)
                }
            }
        }
    }

    if (showAvatarSheet) {
        ModalBottomSheet(onDismissRequest = { showAvatarSheet = false }) {
            Column(Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding()) {
                Text(stringResource(R.string.profile_photo), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Spacing.lg))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md), modifier = Modifier.fillMaxWidth()) {
                    AvatarOption(Icons.Outlined.PhotoLibrary, stringResource(R.string.gallery), Modifier.weight(1f)) {
                        galleryLauncher.launch("image/*")
                    }
                    AvatarOption(Icons.Outlined.CameraAlt, stringResource(R.string.camera), Modifier.weight(1f)) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            cameraLauncher.launch(null)
                        } else {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.xl))
                Text(stringResource(R.string.built_in_avatars), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    listOf(
                        R.drawable.avatar_user_male to "res:avatar_user_male",
                        R.drawable.avatar_user_female to "res:avatar_user_female",
                        R.drawable.avatar_default to "res:avatar_default"
                    ).forEach { (resId, uri) ->
                        val selected = avatarUri == uri
                        Image(
                            painter = painterResource(resId),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier)
                                .padding(if (selected) 3.dp else 0.dp)
                                .clip(CircleShape)
                                .clickable { viewModel.updateAvatarUri(uri); showAvatarSheet = false }
                        )
                    }
                }
                if (avatarUri != null) {
                    Spacer(Modifier.height(Spacing.lg))
                    TextButton(onClick = { viewModel.updateAvatarUri(null); showAvatarSheet = false }) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(R.string.profile_remove_photo), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    when (dialog) {
        ProfileDialog.NAME -> TextFieldDialog(
            title = stringResource(R.string.edit_name),
            icon = Icons.Outlined.Person,
            initialValue = userName,
            maxLength = 30,
            onDismiss = { dialog = null },
            onSave = { viewModel.updateUserName(it.trim()); dialog = null }
        )
        ProfileDialog.EMAIL -> TextFieldDialog(
            title = stringResource(R.string.edit_email),
            icon = Icons.Outlined.Email,
            initialValue = userEmail,
            maxLength = 50,
            isEmail = true,
            onDismiss = { dialog = null },
            onSave = { viewModel.updateUserEmail(it.trim()); dialog = null }
        )
        ProfileDialog.GENDER -> GenderDialog(
            current = gender,
            onDismiss = { dialog = null },
            onSave = { viewModel.updateGender(it); dialog = null }
        )
        ProfileDialog.BIRTHDAY -> BirthdayDialog(
            current = dateOfBirth,
            onDismiss = { dialog = null },
            onSave = { viewModel.updateDateOfBirth(it); dialog = null }
        )
        ProfileDialog.DELETE -> ConfirmDialog(
            title = stringResource(R.string.delete_account),
            message = stringResource(R.string.delete_account_msg),
            confirmLabel = stringResource(R.string.delete_all_data),
            onDismiss = { dialog = null },
            onConfirm = { dialog = null; viewModel.deleteAccount(onFailed = { notify(R.string.delete_account_failed) }, onComplete = onAccountDeleted) }
        )
        null -> Unit
    }

    val notSet = stringResource(R.string.not_set)
    val genderLabel = stringResource(genderOptions.firstOrNull { it.first == gender }?.second ?: R.string.prefer_not_to_say)

    AppScaffold(
        title = stringResource(R.string.account_details_title),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.readableWidth().animateEnter(0)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.xl, horizontal = Spacing.lg),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val changePhoto = stringResource(R.string.profile_photo)
                        val viewPhoto = stringResource(R.string.profile_view_photo)
                        Box(contentAlignment = Alignment.BottomEnd) {
                            AvatarImage(
                                avatarUri, gender,
                                Modifier
                                    .size(112.dp)
                                    .clip(CircleShape)
                                    .combinedClickable(
                                        onClick = { showAvatarSheet = true },
                                        onLongClick = { showFullScreenAvatar = true },
                                        role = Role.Button
                                    )
                                    .semantics {
                                        contentDescription = changePhoto
                                        onLongClick(label = viewPhoto) { showFullScreenAvatar = true; true }
                                    },
                                ContentScale.Crop
                            )
                            FilledTonalIconButton(
                                onClick = { showAvatarSheet = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = changePhoto, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.height(Spacing.lg))
                        Text(userName, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                        AnimatedContent(userEmail, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "email") { email ->
                            Text(
                                email.ifBlank { stringResource(R.string.profile_no_email) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "info") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.profile_personal_info))
                    SettingsGroup {
                        SettingsRow(stringResource(R.string.display_name), subtitle = userName, icon = Icons.Outlined.Person, onClick = { dialog = ProfileDialog.NAME })
                        GroupDivider()
                        SettingsRow(stringResource(R.string.email_address), subtitle = userEmail.ifEmpty { notSet }, icon = Icons.Outlined.Email, onClick = { dialog = ProfileDialog.EMAIL })
                        GroupDivider()
                        SettingsRow(stringResource(R.string.gender), subtitle = genderLabel, icon = Icons.Outlined.Face, onClick = { dialog = ProfileDialog.GENDER })
                        GroupDivider()
                        SettingsRow(
                            stringResource(R.string.date_of_birth),
                            subtitle = dateOfBirth?.takeIf { it.isNotBlank() } ?: notSet,
                            icon = Icons.Outlined.Cake,
                            onClick = { dialog = ProfileDialog.BIRTHDAY }
                        )
                    }
                    Text(
                        stringResource(R.string.profile_local_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xs, top = Spacing.sm)
                    )
                }
            }

            item(key = "danger") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.profile_danger_zone))
                    SettingsGroup {
                        SettingsRow(
                            stringResource(R.string.delete_account),
                            subtitle = stringResource(R.string.profile_delete_sub),
                            icon = Icons.Outlined.DeleteForever,
                            destructive = true,
                            onClick = { dialog = ProfileDialog.DELETE }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AvatarImage(avatarUri: String?, gender: String, modifier: Modifier, contentScale: ContentScale) {
    val builtIn = when {
        avatarUri == null -> when (gender) {
            "Female" -> R.drawable.avatar_user_female
            "Male" -> R.drawable.avatar_user_male
            else -> R.drawable.avatar_default
        }
        avatarUri.startsWith("res:") -> when (avatarUri) {
            "res:avatar_user_male" -> R.drawable.avatar_user_male
            "res:avatar_user_female" -> R.drawable.avatar_user_female
            else -> R.drawable.avatar_default
        }
        else -> null
    }
    if (builtIn != null) {
        Image(painterResource(builtIn), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        AsyncImage(
            model = avatarUri,
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
            error = painterResource(R.drawable.avatar_default)
        )
    }
}

@Composable
fun AvatarOption(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
    ) {
        Column(Modifier.padding(vertical = Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(Spacing.sm))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun TextFieldDialog(
    title: String,
    icon: ImageVector,
    initialValue: String,
    maxLength: Int,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    isEmail: Boolean = false
) {
    var text by rememberSaveable { mutableStateOf(initialValue) }
    val trimmed = text.trim()
    val error = when {
        isEmail && trimmed.isNotEmpty() && !Patterns.EMAIL_ADDRESS.matcher(trimmed).matches() -> stringResource(R.string.invalid_email)
        !isEmail && trimmed.isEmpty() -> stringResource(R.string.profile_name_required)
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= maxLength) text = it },
                singleLine = true,
                isError = error != null,
                label = { Text(title) },
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        Text(error.orEmpty(), modifier = Modifier.weight(1f))
                        Text("${text.length}/$maxLength")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isEmail) KeyboardType.Email else KeyboardType.Text,
                    capitalization = if (isEmail) KeyboardCapitalization.None else KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = error == null) { Text(stringResource(R.string.save_changes)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun GenderDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Face, contentDescription = null) },
        title = { Text(stringResource(R.string.select_gender)) },
        text = {
            Column(Modifier.selectableGroup()) {
                genderOptions.forEach { (value, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .selectable(selected = selected == value, onClick = { selected = value }, role = Role.RadioButton)
                            .padding(vertical = Spacing.md)
                    ) {
                        RadioButton(selected = selected == value, onClick = null)
                        Spacer(Modifier.width(Spacing.md))
                        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/**
 * The M3 date picker works in UTC midnight millis, so the stored text is parsed and formatted in UTC; using the
 * device zone shifted the date by a day west of Greenwich. Future dates can't be picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthdayDialog(current: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    fun format(locale: Locale) = SimpleDateFormat(DOB_PATTERN, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val initial = remember(current) {
        current?.let { text ->
            listOf(Locale.getDefault(), Locale.US).firstNotNullOfOrNull { runCatching { format(it).parse(text)?.time }.getOrNull() }
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial,
        yearRange = 1900..java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onSave(format(Locale.getDefault()).format(Date(it))) } ?: onDismiss() },
                enabled = state.selectedDateMillis != null
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    ) {
        DatePicker(state = state)
    }
}
