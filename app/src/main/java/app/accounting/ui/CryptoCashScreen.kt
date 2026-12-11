package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CryptoTransferEntity
import app.accounting.model.CryptoCash
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.FormField
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/**
 * The cash on the crypto exchange: deposited, withdrawn, bought, sold and the cash left, then the deposits and
 * withdrawals newest first, grouped by day. Tapping one calls [onOpenTransfer] with its id; the button adds one.
 */
@Composable
fun CryptoCashScreen(
    repository: AccountingRepository,
    onBack: () -> Unit,
    onOpenTransfer: (Long) -> Unit,
    onAddTransfer: () -> Unit,
) {
    val t = appColors()
    // Null until loaded: the figures stay blank and the empty text waits for the transfers.
    val cashOrNull by remember(repository) { repository.observeCryptoCash() }.collectAsState(initial = null)
    val transfersOrNull by remember(repository) { repository.observeCryptoTransfers() }.collectAsState(initial = null)
    val loaded = cashOrNull != null && transfersOrNull != null
    val cash = cashOrNull ?: CryptoCash(0, 0, 0, 0)
    val transfers = transfersOrNull.orEmpty()
    // observeCryptoTransfers is newest first, and groupBy keeps that order.
    val groups = remember(transfers) { transfers.groupBy { it.date } }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = stringResource(R.string.inv_crypto_cash), onBack = onBack)
        HeroAmount(
            caption = stringResource(R.string.movements_balance),
            amount = if (loaded) formatCents(cash.cashCents) else "",
            modifier = Modifier.padding(vertical = 8.dp),
            small = true,
        )
        ValueRow(label = stringResource(R.string.inv_crypto_deposited), value = cashText(loaded, cash.depositedCents))
        ValueRow(label = stringResource(R.string.inv_crypto_withdrawn), value = cashText(loaded, cash.withdrawnCents))
        ValueRow(label = stringResource(R.string.inv_crypto_bought), value = cashText(loaded, cash.boughtCents))
        ValueRow(label = stringResource(R.string.inv_crypto_sold), value = cashText(loaded, cash.soldCents))
        LazyColumn(Modifier.weight(1f)) {
            item { SectionHeader(stringResource(R.string.inv_crypto_transfers)) }
            if (loaded && groups.isEmpty()) {
                item { EmptyState(stringResource(R.string.entries_empty)) }
            }
            groups.forEach { (day, dayRows) ->
                item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                items(dayRows, key = { it.id }) { row ->
                    ValueRow(
                        label = stringResource(if (row.amountCents > 0) R.string.inv_crypto_deposit else R.string.inv_crypto_withdrawal),
                        supporting = row.note.ifBlank { null },
                        value = formatSignedCents(row.amountCents),
                        onClick = { onOpenTransfer(row.id) },
                    )
                }
            }
        }
        Column(Modifier.screenPadding().fillMaxWidth().padding(top = 16.dp, bottom = 24.dp)) {
            PillButton(
                text = stringResource(R.string.inv_crypto_add_transfer),
                onClick = onAddTransfer,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A cash figure, blank until the cash has loaded. */
private fun cashText(loaded: Boolean, cents: Long): String = if (loaded) formatCents(cents) else ""

/**
 * Add ([id] null) or edit a crypto deposit (money out of an account into the exchange) or withdrawal (back to it).
 * Manual transfers have an account movement on [Store] and change with it; imported ones (no movement) are read-only
 * and can only be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CryptoTransferEditScreen(repository: AccountingRepository, id: Long?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accounts = rememberAccounts(repository)

    // The loaded transfer; null until loaded in edit mode, so that Save cannot insert over an unloaded row.
    var original by remember(id) { mutableStateOf<CryptoTransferEntity?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var deposit by rememberSaveable { mutableStateOf(true) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf(Store.BANK) }
    // Account of the stored movement: offered in the chips even when that account is closed.
    var storedStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var note by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val row = repository.getCryptoTransfer(id)
        if (row == null) {
            onDone()
            return@LaunchedEffect
        }
        original = row
        if (!prefilled) {
            deposit = row.amountCents > 0
            amountText = centsToInputText(abs(row.amountCents))
            dateEpochDay = row.date.toEpochDay()
            note = row.note
            // Account of the linked movement; imported transfers have none and keep the default.
            row.movementId?.let { movement -> repository.getExpense(movement)?.let { store = it.store; storedStore = it.store } }
            prefilled = true
        }
    }

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val amount = parseAmountToCents(amountText)
    val amountError = (submitted || amountText.isNotBlank()) && (amount == null || amount <= 0L)
    val loaded = id == null || original != null
    val existing = original
    // Open accounts, plus the account of the stored movement even when it is closed.
    val offered = accounts.filter { !it.closed || it.store == storedStore }
    // Imported transfers have no account movement: they are the workbook's and cannot change here.
    val imported = existing != null && existing.source == Source.IMPORT && existing.movementId == null

    fun save() {
        submitted = true
        if (!loaded || amount == null || amount <= 0L) return
        val signed = if (deposit) amount else -amount
        scope.launch {
            if (existing == null) {
                repository.addCryptoTransfer(date, signed, note, store)
            } else {
                repository.updateCryptoTransfer(existing.id, date, signed, note, store)
            }
            onDone()
        }
    }

    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(
            title = stringResource(if (id == null) R.string.inv_crypto_add_transfer else R.string.inv_crypto_edit_transfer),
            onBack = onDone,
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (imported) {
                val row = requireNotNull(existing)
                Text(
                    text = stringResource(R.string.inv_imported_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColors().textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp),
                )
                ValueRow(
                    label = stringResource(if (row.amountCents > 0) R.string.inv_crypto_deposit else R.string.inv_crypto_withdrawal),
                    value = formatSignedCents(row.amountCents),
                )
                ValueRow(
                    label = stringResource(R.string.inv_date),
                    value = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(row.date),
                )
                if (row.note.isNotBlank()) {
                    ValueRow(label = stringResource(R.string.inv_note), value = row.note)
                }
                PillButton(
                    text = stringResource(R.string.inv_delete),
                    onClick = { showDeleteConfirm = true },
                    primary = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .screenPadding()
                        .padding(top = 32.dp, bottom = 32.dp),
                )
            } else {
                Column(
                    Modifier.screenPadding().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Segmented(
                        options = listOf(stringResource(R.string.inv_crypto_deposit), stringResource(R.string.inv_crypto_withdrawal)),
                        selected = if (deposit) 0 else 1,
                        onSelect = { deposit = it == 0 },
                    )
                    FormField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = stringResource(R.string.inv_crypto_amount),
                        error = if (amountError) stringResource(R.string.inv_error_amount) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    FormField(
                        value = note,
                        onValueChange = { note = it },
                        label = stringResource(R.string.inv_note),
                    )
                }

                ValueRow(
                    label = stringResource(R.string.inv_date),
                    value = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date),
                    onClick = { showDatePicker = true },
                    chevron = true,
                )

                SectionHeader(stringResource(R.string.inv_account))
                Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Segmented(
                        options = offered.map { storeLabel(it.store, accounts) },
                        selected = offered.indexOfFirst { it.store == store },
                        onSelect = { store = offered[it].store },
                    )
                    Text(
                        text = stringResource(R.string.inv_crypto_account_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors().textSecondary,
                    )
                }

                Column(Modifier.screenPadding().padding(top = 32.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(
                        text = stringResource(R.string.inv_save),
                        onClick = { save() },
                        enabled = loaded,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (existing != null) {
                        PillButton(
                            text = stringResource(R.string.inv_delete),
                            onClick = { showDeleteConfirm = true },
                            primary = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.toUtcMillis())
        DatePickerDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { dateEpochDay = utcMillisToLocalDate(it).toEpochDay() }
                    showDatePicker = false
                }) { Text(stringResource(R.string.inv_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.inv_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.inv_delete_title)) },
            text = {
                Text(
                    stringResource(
                        if (imported) R.string.inv_crypto_delete_imported_transfer else R.string.inv_crypto_delete_transfer,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repository.deleteCryptoTransfer(existing.id)
                        onDone()
                    }
                }) { Text(stringResource(R.string.inv_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.inv_cancel)) }
            },
        )
    }
}
