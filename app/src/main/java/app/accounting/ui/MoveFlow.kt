package app.accounting.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.backup.BackupData
import app.accounting.backup.BackupTooNewException
import app.accounting.backup.BackupZip
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.move.OldApp
import app.accounting.move.OldAppState
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private enum class MoveStep { OFFER, TOO_OLD, START, UNLOCK, READING, CONFIRM, WORKING, DONE, FAILED }

/**
 * Moves the data of the previous app here: offer, its lock, the read, the confirm, the restore and the comparison.
 * Only a copy that compares equal counts as moved; then the previous app is told it is done. [onClose] is "Not now".
 * [restore] is injected by tests: the unequal case.
 */
@Composable
fun MoveFlow(
    state: OldAppState,
    repository: AccountingRepository,
    onClose: () -> Unit,
    restore: suspend (AccountingRepository, BackupData) -> Boolean = ::restoreAndCompare,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    // Saved across rotation. The steps that run work again from the start after it; a confirm without its data goes back to the offer.
    var step by rememberSaveable {
        mutableStateOf(if (state == OldAppState.READY) MoveStep.OFFER else MoveStep.TOO_OLD)
    }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf<Bundle?>(null) }
    var lockOn by rememberSaveable { mutableStateOf(false) }
    var hasData by rememberSaveable { mutableStateOf(false) }
    var moved by rememberSaveable { mutableStateOf(0) }
    var data by remember { mutableStateOf<BackupData?>(null) }

    fun failed(text: String?) {
        failure = text
        step = MoveStep.FAILED
    }

    // Back from the previous app's update: the offer replaces the update step, or the flow closes if it was removed.
    val currentOnClose by rememberUpdatedState(onClose)
    val owner = LocalActivity.current as? LifecycleOwner
    DisposableEffect(owner) {
        val lifecycle = owner?.lifecycle ?: return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && step == MoveStep.TOO_OLD) {
                when (OldApp.state(context)) {
                    OldAppState.READY -> step = MoveStep.OFFER
                    OldAppState.NONE -> currentOnClose()
                    OldAppState.TOO_OLD -> Unit
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(step) {
        try {
            when (step) {
                MoveStep.START -> {
                    val bundle = OldApp.settings(context)
                    settings = bundle
                    lockOn = bundle.getBundle("settings")?.getBoolean("app_lock") == true
                    step = if (lockOn && canUseAppLock(context)) MoveStep.UNLOCK else MoveStep.READING
                }
                MoveStep.UNLOCK -> {
                    // A lock that cannot be opened here is not bypassed: the move stops.
                    if (activity == null) failed(null) else showUnlockPrompt(activity) { step = MoveStep.READING }
                }
                MoveStep.READING -> {
                    data = withContext(Dispatchers.IO) {
                        OldApp.openBackup(context).use { BackupZip.read(it, AppDatabase.VERSION) }
                    }
                    hasData = repository.hasStoredData()
                    step = MoveStep.CONFIRM
                }
                MoveStep.CONFIRM -> if (data == null) step = MoveStep.OFFER
                MoveStep.WORKING -> {
                    val d = data
                    val s = settings
                    if (d == null || s == null) {
                        step = MoveStep.OFFER
                    } else if (!withContext(Dispatchers.IO) { restore(repository, d) }) {
                        failed(null)
                    } else {
                        withContext(Dispatchers.IO) { OldApp.applySettings(context, s) }
                        if (lockOn) AppLockState.unlock()
                        Tutorial.markDone(context)
                        OldApp.markDone(context)
                        moved = d.expenses.size
                        data = null
                        settings = null
                        step = MoveStep.DONE
                    }
                }
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupTooNewException) {
            failed(context.getString(R.string.backup_error_newer))
        } catch (e: Exception) {
            failed(null)
        }
    }

    when (step) {
        MoveStep.OFFER -> AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.move_offer_title)) },
            text = { Text(stringResource(R.string.move_offer_text)) },
            confirmButton = {
                TextButton(onClick = { failure = null; step = MoveStep.START }) { Text(stringResource(R.string.move_move)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.move_not_now)) } },
        )
        MoveStep.TOO_OLD -> AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.move_old_title)) },
            text = { Text(stringResource(R.string.move_old_text)) },
            confirmButton = {
                TextButton(onClick = { openPreviousApp(context) }) { Text(stringResource(R.string.move_open_old)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.move_not_now)) } },
        )
        MoveStep.START, MoveStep.READING, MoveStep.WORKING -> AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(if (step == MoveStep.WORKING) R.string.move_working else R.string.move_reading))
                }
            },
            confirmButton = {},
        )
        MoveStep.UNLOCK -> AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { step = MoveStep.OFFER },
            text = { Text(stringResource(R.string.move_unlock_text)) },
            confirmButton = {
                TextButton(onClick = { if (activity != null) showUnlockPrompt(activity) { step = MoveStep.READING } }) {
                    Text(stringResource(R.string.app_lock_unlock))
                }
            },
            dismissButton = { TextButton(onClick = { step = MoveStep.OFFER }) { Text(stringResource(R.string.import_cancel)) } },
        )
        MoveStep.CONFIRM -> data?.let { d ->
            val counts = listOf(d.expenses.size, d.trades.size, d.cryptoTransfers.size)
            AlertDialog(
                modifier = Modifier.tapHaptics(),
                onDismissRequest = { data = null; step = MoveStep.OFFER },
                title = { Text(stringResource(if (hasData) R.string.backup_confirm_title else R.string.move_offer_title)) },
                text = {
                    Text(
                        if (hasData) {
                            stringResource(
                                R.string.backup_confirm_text,
                                d.created.substringBefore('T'),
                                d.appVersion,
                                counts[0],
                                counts[1],
                                counts[2],
                                d.categories.size,
                            )
                        } else {
                            stringResource(R.string.move_confirm_text, counts[0], counts[1], counts[2], d.categories.size)
                        },
                    )
                },
                confirmButton = {
                    TextButton(onClick = { step = MoveStep.WORKING }) {
                        Text(
                            stringResource(R.string.move_move),
                            color = if (hasData) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    }
                },
                dismissButton = { TextButton(onClick = { data = null; step = MoveStep.OFFER }) { Text(stringResource(R.string.import_cancel)) } },
            )
        }
        MoveStep.DONE -> AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { restartApp(context) },
            title = { Text(stringResource(R.string.move_done_title)) },
            text = {
                Column {
                    Text(context.resources.getQuantityString(R.plurals.move_entries, moved, moved))
                    Text(stringResource(R.string.move_done_text), modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { openPreviousAppSettings(context) }) { Text(stringResource(R.string.move_show_old)) }
            },
            dismissButton = { TextButton(onClick = { restartApp(context) }) { Text(stringResource(R.string.tour_close)) } },
        )
        MoveStep.FAILED -> AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.move_failed_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.move_failed_text))
                    failure?.let { Text(it, modifier = Modifier.padding(top = 12.dp)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { failure = null; step = MoveStep.START }) { Text(stringResource(R.string.move_try_again)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.tour_close)) } },
        )
    }
}

/**
 * Restores [data], then compares the database with it. Not equal, or a failed restore: the data from before is put back,
 * so this app keeps what it had. The database version is left out: a later version of this app has a newer one than the
 * previous app. Call it on Dispatchers.IO.
 */
internal suspend fun restoreAndCompare(repository: AccountingRepository, data: BackupData): Boolean {
    val before = repository.exportBackup(data.appVersion, data.created)
    var equal = false
    try {
        repository.restoreBackup(data)
        equal = repository.exportBackup(data.appVersion, data.created).copy(databaseVersion = data.databaseVersion) == data
    } finally {
        if (!equal) withContext(NonCancellable) { repository.restoreBackup(before) }
    }
    return equal
}

/** The previous app's launcher; both apps have the same name and icon, so the settings page of its package is shown too. */
private fun openPreviousApp(context: Context) {
    context.packageManager.getLaunchIntentForPackage(OldApp.PACKAGE)?.let { context.startActivity(it) }
}

private fun openPreviousAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", OldApp.PACKAGE, null)))
}

/** A new instance of the app, so the switches of Settings read the moved settings. */
private fun restartApp(context: Context) {
    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
}
