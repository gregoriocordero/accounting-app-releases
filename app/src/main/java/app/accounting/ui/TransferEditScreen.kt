package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.model.Store
import app.accounting.ui.components.FormField
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Add or edit a transfer between two accounts, which is two linked rows (either row opens it). A new transfer
 * goes from bank to cash. Choosing in one section the account the other section has swaps the two. The two
 * accounts of the stored transfer stay offered even when closed.
 */
@Composable
fun AccountTransferEditScreen(
    repository: AccountingRepository,
    rowId: Long?,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val accounts = rememberAccounts(repository)

    // The loaded transfer; null until loaded in edit mode, so that Save cannot write over an unloaded one.
    var original by remember(rowId) { mutableStateOf<AccountTransfer?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(Store.BANK) }
    var to by rememberSaveable { mutableStateOf(Store.CASH) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(rowId) {
        if (rowId == null) return@LaunchedEffect
        // Null: the row is no longer a transfer between accounts (deleted, or not one), so the form closes.
        val transfer = repository.getAccountTransfer(rowId)
        if (transfer == null) {
            onDone()
            return@LaunchedEffect
        }
        original = transfer
        if (!prefilled) {
            amountText = centsToInputText(transfer.amountCents)
            description = transfer.description
            from = transfer.from
            to = transfer.to
            dateEpochDay = transfer.date.toEpochDay()
            prefilled = true
        }
    }

    // Open accounts, plus the two of the stored transfer when one of them is closed.
    val kept = listOfNotNull(original?.from, original?.to)
    val offered = accounts.filter { !it.closed || it.store in kept }
    val labels = offered.map { storeLabel(it.store, accounts, short = true) }

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val amountCents = parseAmountToCents(amountText)
    val amountError = amountText.isNotBlank() && amountCents == null
    val ready = (rowId == null || original != null) && amountCents != null && from != to

    fun save() {
        val amount = amountCents ?: return
        val transfer = AccountTransfer(date, amount, description, from, to)
        scope.launch {
            if (rowId == null) repository.addAccountTransfer(transfer) else repository.updateAccountTransfer(rowId, transfer)
            onDone()
        }
    }

    val title = stringResource(if (rowId == null) R.string.transfer_title_add else R.string.transfer_title_edit)
    val loadedRow = original

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = title, onBack = onDone)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Amount: large and light, as on the expense form.
            Text(
                stringResource(R.string.edit_amount_label),
                style = MaterialTheme.typography.labelMedium,
                color = t.textSecondary,
                modifier = Modifier.screenPadding().padding(top = 24.dp),
            )
            Box(Modifier.screenPadding().fillMaxWidth()) {
                if (amountText.isEmpty()) {
                    Text("0.00", style = MaterialTheme.typography.displayLarge, color = t.textSecondary)
                }
                BasicTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    textStyle = MaterialTheme.typography.displayLarge.copy(
                        color = t.textPrimary,
                        fontFeatureSettings = "tnum",
                    ),
                    cursorBrush = SolidColor(t.textPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (amountError) {
                Text(
                    stringResource(R.string.edit_amount_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.screenPadding().padding(top = 4.dp),
                )
            }
            Column(Modifier.screenPadding().fillMaxWidth().padding(top = 24.dp)) {
                FormField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.edit_description),
                )
            }

            SectionHeader(stringResource(R.string.transfer_from))
            Box(Modifier.screenPadding().fillMaxWidth()) {
                Segmented(
                    options = labels,
                    selected = offered.indexOfFirst { it.store == from },
                    onSelect = { index ->
                        val picked = offered[index].store
                        if (picked == to) to = from
                        from = picked
                    },
                )
            }

            SectionHeader(stringResource(R.string.transfer_to))
            Box(Modifier.screenPadding().fillMaxWidth()) {
                Segmented(
                    options = labels,
                    selected = offered.indexOfFirst { it.store == to },
                    onSelect = { index ->
                        val picked = offered[index].store
                        if (picked == from) from = to
                        to = picked
                    },
                )
            }

            Spacer(Modifier.height(16.dp))
            ValueRow(
                label = stringResource(R.string.edit_date),
                value = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date),
                onClick = { showDatePicker = true },
                chevron = true,
            )

            Column(
                Modifier.screenPadding().padding(top = 32.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = stringResource(R.string.edit_save),
                    onClick = { save() },
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (loadedRow != null) {
                    PillButton(
                        text = stringResource(R.string.edit_delete),
                        onClick = { showDeleteConfirm = true },
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        PickDateDialog(
            initial = date,
            onPicked = { dateEpochDay = it.toEpochDay() },
            onDismiss = { showDatePicker = false },
        )
    }

    if (showDeleteConfirm && rowId != null && loadedRow != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.edit_delete_title)) },
            text = { Text(stringResource(R.string.transfer_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteAccountTransfer(rowId)
                            onDone()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.edit_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }
}
