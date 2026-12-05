package com.zafar.ichatai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.SettingsSwitchRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.ui.viewmodel.NotificationViewModel

@Composable
fun NotificationSettingsScreen(
    onBackClick: () -> Unit,
    onNavigateToQuietHours: () -> Unit,
    viewModel: NotificationViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsState()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.toggleAllowNotifications(true)
        }
    }

    // Sync UI with actual system permission status on start
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val isGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            
            if (prefs.allowNotifications != isGranted) {
                viewModel.toggleAllowNotifications(isGranted)
            }
        }
    }

    val enabled = prefs.allowNotifications

    AppScaffold(title = stringResource(R.string.notifications), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "general") {
                SettingsGroup(Modifier.readableWidth().animateEnter(0)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.allow_notifications),
                        subtitle = stringResource(R.string.general_notifications),
                        icon = if (enabled) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
                        checked = enabled,
                        onCheckedChange = { on ->
                            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.toggleAllowNotifications(on)
                            }
                        }
                    )
                }
            }

            item(key = "types") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.notification_types))
                    SettingsGroup {
                        SettingsSwitchRow(
                            title = stringResource(R.string.push_notifications),
                            icon = Icons.Outlined.Notifications,
                            checked = prefs.pushNotifications,
                            onCheckedChange = viewModel::togglePushNotifications,
                            enabled = enabled
                        )
                        GroupDivider()
                        SettingsSwitchRow(
                            title = stringResource(R.string.sound_vibration),
                            icon = Icons.AutoMirrored.Outlined.VolumeUp,
                            checked = prefs.soundAndVibration,
                            onCheckedChange = viewModel::toggleSoundAndVibration,
                            enabled = enabled
                        )
                        GroupDivider()
                        SettingsSwitchRow(
                            title = stringResource(R.string.vibration),
                            icon = Icons.Outlined.Vibration,
                            checked = prefs.vibrationEnabled,
                            onCheckedChange = viewModel::toggleVibration,
                            enabled = enabled
                        )
                    }
                }
            }

            item(key = "alerts") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.specific_alerts))
                    SettingsGroup {
                        SettingsSwitchRow(
                            title = stringResource(R.string.new_feature_announcements),
                            icon = Icons.Outlined.Campaign,
                            checked = prefs.newFeatureAnnouncements,
                            onCheckedChange = viewModel::toggleNewFeatureAnnouncements,
                            enabled = enabled
                        )
                        GroupDivider()
                        SettingsSwitchRow(
                            title = stringResource(R.string.daily_streak_reminder),
                            icon = Icons.Outlined.LocalFireDepartment,
                            checked = prefs.dailyStreakReminder,
                            onCheckedChange = viewModel::toggleDailyStreakReminder,
                            enabled = enabled
                        )
                        GroupDivider()
                        SettingsRow(
                            title = stringResource(R.string.quiet_hours_config),
                            icon = Icons.Outlined.Bedtime,
                            enabled = enabled,
                            onClick = onNavigateToQuietHours
                        )
                    }
                }
            }
        }
    }
}
