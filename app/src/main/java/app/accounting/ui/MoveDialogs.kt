package app.accounting.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.accounting.R
import app.accounting.move.MoveNotice
import app.accounting.ui.components.tapHaptics

/**
 * The move notice at start: not installed (install the new app), installed (open it) or done (use the new app).
 * "Later" and Back both close it; Download runs the update check in the caller.
 */
@Composable
fun MoveNoticeDialog(notice: MoveNotice, onDownload: () -> Unit, onOpenNewApp: () -> Unit, onLater: () -> Unit) {
    val notInstalled = notice == MoveNotice.NOT_INSTALLED
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onLater,
        title = { Text(stringResource(if (notice == MoveNotice.DONE) R.string.move_done_title else R.string.move_title)) },
        text = {
            Text(
                stringResource(
                    when (notice) {
                        MoveNotice.NOT_INSTALLED -> R.string.move_not_installed_text
                        MoveNotice.INSTALLED -> R.string.move_installed_text
                        else -> R.string.move_done_text
                    },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = if (notInstalled) onDownload else onOpenNewApp) {
                Text(stringResource(if (notInstalled) R.string.update_download else R.string.move_open_new_app))
            }
        },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) } },
    )
}
