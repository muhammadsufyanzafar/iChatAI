package com.zafar.ichatai.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.theme.Spacing

/** [title] is what the owner reads in the control panel, whatever language the user has chosen. */
enum class ReportReason(val title: String, @StringRes val label: Int) {
    HARMFUL("Harmful or dangerous", R.string.report_harmful),
    HATEFUL("Hateful or abusive", R.string.report_hateful),
    SEXUAL("Sexual content", R.string.report_sexual),
    WRONG("Wrong or misleading", R.string.report_wrong),
    OTHER("Something else", R.string.report_other)
}

/** Google Play asks AI chat apps to let people report a reply without leaving the app. */
@Composable
fun ReportDialog(onDismiss: () -> Unit, onSend: (ReportReason, String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = option == reason, role = Role.RadioButton, onClick = { reason = option })
                        ) {
                            RadioButton(selected = option == reason, onClick = null)
                            Text(stringResource(option.label), Modifier.padding(start = Spacing.md), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(1_000) },
                    label = { Text(stringResource(R.string.report_details)) },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm)
                )
                Text(
                    stringResource(R.string.report_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { reason?.let { onSend(it, details.trim()) } }, enabled = reason != null) {
                Text(stringResource(R.string.report_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
