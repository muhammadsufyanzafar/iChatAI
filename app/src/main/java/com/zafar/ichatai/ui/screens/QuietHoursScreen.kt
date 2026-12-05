package com.zafar.ichatai.ui.screens

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.ui.viewmodel.NotificationViewModel
import java.util.Calendar
import java.util.Locale

private enum class QuietEdge { START, END }

private fun parseTime(value: String): Pair<Int, Int> {
    val parts = value.split(":")
    return (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 23) to (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuietHoursScreen(
    onBackClick: () -> Unit,
    viewModel: NotificationViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsState()
    val context = LocalContext.current
    val is24Hour = remember { DateFormat.is24HourFormat(context) }
    var editing by rememberSaveable { mutableStateOf<QuietEdge?>(null) }

    /** Stored as "HH:mm"; shown in the user's 12/24-hour preference. */
    fun display(value: String): String {
        val (h, m) = parseTime(value)
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
        return DateFormat.getTimeFormat(context).format(cal.time)
    }

    AppScaffold(title = stringResource(R.string.quiet_hours), onBack = onBackClick) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "toggle") {
                SettingsGroup(Modifier.readableWidth().animateEnter(0)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.enable_quiet_hours),
                        subtitle = if (prefs.quietHoursEnabled) {
                            stringResource(R.string.quiet_hours_summary, display(prefs.quietHoursStart), display(prefs.quietHoursEnd))
                        } else null,
                        icon = Icons.Outlined.Bedtime,
                        checked = prefs.quietHoursEnabled,
                        onCheckedChange = viewModel::toggleQuietHours
                    )
                }
            }
            item(key = "schedule") {
                AnimatedVisibility(
                    visible = prefs.quietHoursEnabled,
                    enter = expandVertically(tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate)) + fadeIn(),
                    exit = shrinkVertically(tween(Motion.SHORT, easing = Motion.EmphasizedAccelerate)) + fadeOut(),
                    modifier = Modifier.readableWidth()
                ) {
                    Column {
                        SectionHeader(stringResource(R.string.schedule))
                        SettingsGroup {
                            SettingsRow(
                                title = stringResource(R.string.start_time),
                                subtitle = display(prefs.quietHoursStart),
                                icon = Icons.Outlined.Bedtime,
                                onClick = { editing = QuietEdge.START }
                            )
                            GroupDivider()
                            SettingsRow(
                                title = stringResource(R.string.end_time),
                                subtitle = display(prefs.quietHoursEnd),
                                icon = Icons.Outlined.WbSunny,
                                onClick = { editing = QuietEdge.END }
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { edge ->
        val (hour, minute) = parseTime(if (edge == QuietEdge.START) prefs.quietHoursStart else prefs.quietHoursEnd)
        val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = is24Hour)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = {
                Text(
                    stringResource(if (edge == QuietEdge.START) R.string.start_time else R.string.end_time),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = { TimePicker(state = state, modifier = Modifier.padding(top = Spacing.sm)) },
            confirmButton = {
                TextButton(onClick = {
                    val time = String.format(Locale.US, "%02d:%02d", state.hour, state.minute)
                    if (edge == QuietEdge.START) viewModel.updateQuietHours(time, prefs.quietHoursEnd)
                    else viewModel.updateQuietHours(prefs.quietHoursStart, time)
                    editing = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
