package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.update.Release
import app.accounting.update.WhatsNew

/** Offer of a newer release; "Later" hides that version from the automatic check. */
@Composable
fun UpdateDialog(release: Release, currentVersion: String, onDownload: () -> Unit, onLater: () -> Unit) {
    val small = MaterialTheme.typography.bodySmall
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.update_title)) },
        text = {
            Column {
                Text(stringResource(R.string.update_text, release.tag.removePrefix("v"), currentVersion))
                Text(
                    stringResource(R.string.update_data_note),
                    style = small,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (release.notes.isNotBlank()) {
                    Text(
                        release.notes,
                        style = small,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(max = 140.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDownload) { Text(stringResource(R.string.update_download)) } },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) } },
    )
}

/** Weekly reminder to check for updates (only while the automatic check is off). Back counts as Later. */
@Composable
fun UpdateReminderDialog(onCheckNow: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.update_reminder_title)) },
        text = { Text(stringResource(R.string.update_reminder_text)) },
        confirmButton = { TextButton(onClick = onCheckNow) { Text(stringResource(R.string.update_reminder_check)) } },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) } },
    )
}

/** What's new after an update: the store notes of the versions since the last start (one heading per version when there are several). OK stores the version. */
@Composable
fun WhatsNewDialog(notes: List<WhatsNew.Note>, currentVersion: String, onClose: () -> Unit) {
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.whats_new_title, currentVersion)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                notes.forEachIndexed { i, note ->
                    if (notes.size > 1) {
                        Text(
                            WhatsNew.versionName(note.code),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = if (i == 0) 0.dp else 12.dp),
                        )
                    }
                    Text(note.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.whats_new_ok)) } },
    )
}
