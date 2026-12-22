package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.backup.AutoBackup
import app.accounting.backup.AutoBackupFrequency
import app.accounting.backup.BackupInFile
import app.accounting.backup.BackupData
import app.accounting.backup.BackupZip
import app.accounting.backup.BackupTooNewException
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.move.OldApp
import app.accounting.move.OldAppState
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/** Export saves every table in one zip (xlsx + rules csv); Restore replaces all the data with such a file. */
@Composable
fun BackupScreen(
    repository: AccountingRepository,
    appVersion: String,
    onBack: () -> Unit,
    initialPending: BackupData? = null, // lets tests reach the confirm dialog without the system picker
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var message by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(initialPending) }
    var auto by remember { mutableStateOf(autoState(context)) }
    // Saveable: the activity can be recreated (e.g. rotation) while the file picker is open.
    var autoWanted by rememberSaveable { mutableStateOf(AutoBackupFrequency.OFF) } // the value the file picker is for
    // The file picked for the automatic backup, not stored until it is accepted; saveable, so the question survives rotation.
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var found by remember { mutableStateOf<BackupInFile?>(null) } // the backup that file already holds
    var appEmpty by remember { mutableStateOf(false) } // read with [found]
    var showDriveGuide by rememberSaveable { mutableStateOf(false) }
    // The previous app is on the phone: its data can move here (see MoveFlow). Read once per open.
    var oldApp by remember { mutableStateOf(OldApp.state(context)) }
    var moving by rememberSaveable { mutableStateOf(false) }
    val autoFileName = remember(auto.uri) { auto.uri?.let { displayName(context, it) } }

    fun runAutoNow() {
        scope.launch {
            busy = true
            message = null
            errorText = null
            try {
                if (AutoBackup.run(context, repository, appVersion)) message = context.getString(R.string.backup_auto_saved)
            } finally {
                auto = autoState(context)
                busy = false
            }
        }
    }

    val autoPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupZip.ZIP_MIME)) { uri ->
        if (uri != null && autoWanted != AutoBackupFrequency.OFF) {
            message = null
            errorText = null
            found = null
            picked = uri
        }
    }

    fun useFile(uri: Uri) {
        picked = null
        found = null
        try {
            AutoBackup.enable(context, autoWanted, uri)
            auto = autoState(context)
            runAutoNow()
        } catch (e: SecurityException) {
            auto = autoState(context)
            errorText = context.getString(R.string.backup_export_error)
        }
    }

    val saveError = stringResource(R.string.backup_export_error)

    // A file that already holds a backup is asked about before the first run.
    LaunchedEffect(picked) {
        val uri = picked ?: return@LaunchedEffect
        busy = true
        val inFile = try {
            withContext(Dispatchers.IO) {
                appEmpty = !AutoBackup.appHoldsEntries(repository)
                AutoBackup.backupIn(context, uri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            picked = null
            errorText = saveError
            return@LaunchedEffect
        } finally {
            busy = false
        }
        if (inFile == null) useFile(uri) else found = inFile
    }

    fun chooseAuto(value: AutoBackupFrequency) {
        if (value == auto.frequency) return
        when {
            value == AutoBackupFrequency.OFF -> {
                AutoBackup.disable(context)
                auto = autoState(context)
            }
            auto.frequency == AutoBackupFrequency.OFF -> {
                autoWanted = value
                autoPicker.launch(AUTO_FILE_NAME)
            }
            else -> {
                AutoBackup.setFrequency(context, value)
                auto = autoState(context)
            }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupZip.ZIP_MIME)) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                message = null
                errorText = null
                try {
                    val created = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    val data = withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use {
                            BackupZip.write(it, repository, appVersion, created)
                        } ?: throw IOException("Cannot open the output file")
                    }
                    message = context.getString(
                        R.string.backup_exported,
                        data.expenses.size,
                        data.trades.size,
                        data.cryptoTransfers.size,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errorText = context.getString(R.string.backup_export_error)
                } finally {
                    busy = false
                }
            }
        }
    }

    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                message = null
                errorText = null
                try {
                    pending = withContext(Dispatchers.IO) {
                        context.openOrThrow(uri).use { BackupZip.read(it, AppDatabase.VERSION) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BackupTooNewException) {
                    errorText = context.getString(R.string.backup_error_newer)
                } catch (e: Exception) {
                    errorText = context.getString(R.string.backup_error_invalid)
                } finally {
                    busy = false
                }
            }
        }
    }

    fun restore(data: BackupData) {
        scope.launch {
            busy = true
            message = null
            errorText = null
            try {
                withContext(Dispatchers.IO) { repository.restoreBackup(data) }
                AutoBackup.clearKept(context)
                auto = autoState(context)
                message = context.getString(R.string.backup_restored, data.expenses.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = context.getString(R.string.backup_restore_error)
            } finally {
                busy = false
            }
        }
    }

    pending?.let { data ->
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.backup_confirm_text,
                        data.created.substringBefore('T'),
                        data.appVersion,
                        data.expenses.size,
                        data.trades.size,
                        data.cryptoTransfers.size,
                        data.categories.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    restore(data)
                }) { Text(stringResource(R.string.backup_confirm_restore), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.import_cancel)) }
            },
        )
    }

    val asked = picked
    val inFile = found
    if (asked != null && inFile != null) {
        fun drop() {
            picked = null
            found = null
        }
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { drop() },
            title = { Text(stringResource(R.string.backup_replace_title)) },
            text = {
                val data = inFile.data
                val question =
                    if (data == null) {
                        stringResource(R.string.backup_replace_newer)
                    } else {
                        stringResource(
                            R.string.backup_replace_text,
                            data.created.substringBefore('T'),
                            data.expenses.size,
                            data.trades.size,
                            data.cryptoTransfers.size,
                        )
                    }
                Text(if (appEmpty) question + " " + stringResource(R.string.backup_replace_empty) else question)
            },
            confirmButton = {
                TextButton(onClick = { useFile(asked) }) {
                    Text(stringResource(R.string.backup_replace_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    drop()
                    autoPicker.launch(AUTO_FILE_NAME)
                }) { Text(stringResource(R.string.backup_replace_other)) }
            },
        )
    }

    if (showDriveGuide) DriveGuideDialog(onClose = { showDriveGuide = false })
    if (moving && oldApp != OldAppState.NONE) {
        MoveFlow(state = oldApp, repository = repository, onClose = {
            moving = false
            oldApp = OldApp.state(context)
        })
    }

    val t = appColors()
    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(stringResource(R.string.backup_title), onBack)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            // Export and Restore have no header: the header would repeat the button text right below it.
            Column(Modifier.screenPadding().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.backup_export_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textSecondary,
                )
                PillButton(
                    text = stringResource(R.string.backup_export),
                    onClick = { exportPicker.launch("accounting-backup-${LocalDate.now()}.zip") },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(32.dp))
            Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.backup_restore_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textSecondary,
                )
                PillButton(
                    text = stringResource(R.string.backup_restore),
                    onClick = { restorePicker.launch(arrayOf(BackupZip.ZIP_MIME, XLSX_MIME, "application/octet-stream")) },
                    primary = false,
                    tonal = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (oldApp != OldAppState.NONE) {
                ValueRow(
                    label = stringResource(R.string.move_row),
                    value = "",
                    chevron = true,
                    onClick = {
                        oldApp = OldApp.state(context) // the previous app may have been updated since this page opened
                        moving = true
                    },
                )
            }

            SectionHeader(stringResource(R.string.backup_auto_title), top = 32.dp)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.screenPadding()) {
                    Text(
                        stringResource(R.string.backup_auto_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = t.textSecondary,
                    )
                }
                ValueRow(
                    label = stringResource(R.string.backup_drive_row),
                    value = "",
                    chevron = true,
                    onClick = { showDriveGuide = true },
                )
                Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.selectableGroup()) {
                        listOf(
                            AutoBackupFrequency.OFF to R.string.backup_auto_off,
                            AutoBackupFrequency.DAILY to R.string.backup_auto_daily,
                            AutoBackupFrequency.WEEKLY to R.string.backup_auto_weekly,
                            AutoBackupFrequency.MONTHLY to R.string.backup_auto_monthly,
                        ).forEach { (value, label) ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .selectable(
                                        selected = auto.frequency == value,
                                        enabled = !busy,
                                        role = Role.RadioButton,
                                        onClick = { chooseAuto(value) },
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = auto.frequency == value, onClick = null, enabled = !busy)
                                Text(stringResource(label), Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    if (auto.frequency != AutoBackupFrequency.OFF) {
                        Text(
                            stringResource(R.string.backup_auto_file, autoFileName.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary,
                        )
                        PillButton(
                            text = stringResource(R.string.backup_auto_now),
                            onClick = { runAutoNow() },
                            primary = false,
                            tonal = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PillButton(
                            text = stringResource(R.string.backup_auto_change),
                            onClick = {
                                autoWanted = auto.frequency
                                autoPicker.launch(AUTO_FILE_NAME)
                            },
                            primary = false,
                            tonal = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val lastSuccess = auto.lastSuccess
                        val lastFailure = auto.lastFailure
                        if (lastSuccess != null) {
                            Text(
                                stringResource(R.string.backup_auto_last, formatWhen(lastSuccess)),
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary,
                            )
                        } else {
                            Text(
                                stringResource(R.string.backup_auto_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary,
                            )
                        }
                        auto.kept?.let {
                            Text(stringResource(R.string.backup_auto_kept, formatWhen(it)))
                        }
                        if (lastFailure != null && (lastSuccess == null || lastFailure > lastSuccess)) {
                            Text(
                                stringResource(R.string.backup_auto_failed, formatWhen(lastFailure)),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            Column(Modifier.screenPadding().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (busy) CircularProgressIndicator()

                errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                message?.let { Text(it) }
            }
        }
    }
}

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val AUTO_FILE_NAME = "accounting-backup.zip"

/** How to save the automatic backup to Google Drive, through the file picker of the Drive app. */
@Composable
private fun DriveGuideDialog(onClose: () -> Unit) {
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.backup_drive_title)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.backup_drive_step_1))
                Text(stringResource(R.string.backup_drive_step_2))
                Text(stringResource(R.string.backup_drive_step_3))
                Text(stringResource(R.string.backup_drive_step_4))
                Text(stringResource(R.string.backup_drive_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.tour_close)) } },
    )
}

/** What the automatic backup section shows; read again after every action. */
private data class AutoState(
    val frequency: AutoBackupFrequency,
    val uri: Uri?,
    val lastSuccess: Long?,
    val lastFailure: Long?,
    val kept: Long?,
)

private fun autoState(context: Context) = AutoState(
    frequency = AutoBackup.frequency(context),
    uri = AutoBackup.uri(context),
    lastSuccess = AutoBackup.lastSuccess(context),
    lastFailure = AutoBackup.lastFailure(context),
    kept = AutoBackup.kept(context),
)

/** The file name the system picker gave; falls back to the last path segment. */
private fun displayName(context: Context, uri: Uri): String {
    val name = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        null
    }
    return name ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')
}

private fun formatWhen(epochMillis: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))
