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
import androidx.compose.runtime.collectAsState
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
import app.accounting.data.ForeignAmount
import app.accounting.data.RateQuote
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
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Add or edit a transfer between two accounts, which is two linked rows (either row opens it). A new transfer
 * goes from bank to cash. Choosing in one section the account the other section has swaps the two, unless the account
 * has several currencies: then both sections may show it, in two different currencies. The two accounts of the stored
 * transfer stay offered even when closed.
 *
 * Amounts: the sent amount is in the From currency. With one currency on both sides there is one amount. With two,
 * the received amount follows the cross rate until it is typed. When one side is in the main currency, both rows book
 * that side's amount, so the transfer changes no total by itself; the foreign row is then MANUAL. When neither side
 * is, the sent side is converted with its rate and the received row books the same main value with the opposite sign.
 */
@Composable
fun AccountTransferEditScreen(
    repository: AccountingRepository,
    rowId: Long?,
    onDone: () -> Unit,
    /** Makes sure the rate of a currency on a date is stored (see AccountingRepository.ensureRates); the default uses no network. */
    ensureRates: suspend (currency: String, date: LocalDate) -> Boolean = { currency, date ->
        repository.ensureRates(currency, date, fetch = NO_NETWORK)
    },
) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val accounts = rememberAccounts(repository)
    val mainCode by remember { repository.observeMainCurrency() }.collectAsState(initial = mainCurrencyCode)
    val accountCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())

    // The loaded transfer; null until loaded in edit mode, so that Save cannot write over an unloaded one.
    var original by remember(rowId) { mutableStateOf<AccountTransfer?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var receivedText by rememberSaveable { mutableStateOf("") }
    // False while the received amount still follows the rate.
    var receivedTyped by rememberSaveable { mutableStateOf(false) }
    var description by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(Store.BANK) }
    var to by rememberSaveable { mutableStateOf(Store.CASH) }
    // Currencies of the two sides; null is the main currency.
    var fromCcy by rememberSaveable { mutableStateOf<String?>(null) }
    var toCcy by rememberSaveable { mutableStateOf<String?>(null) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showTyped by rememberSaveable { mutableStateOf(false) }
    // The main value typed when neither side is in the main currency; it counts only for the amount it was typed for.
    var typed by rememberSaveable(rowId, stateSaver = TypedMainSaver) { mutableStateOf<TypedMain?>(null) }
    // A new transfer takes the first currency of each account, once.
    var startedCcys by rememberSaveable { mutableStateOf(false) }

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
            val sent = transfer.sent
            val received = transfer.received
            // Without a foreign amount on a side, the row's own amount is the one in the main currency.
            amountText = amountInputText(sent?.nativeCents ?: transfer.amountCents, sent?.currency ?: mainCode)
            (received?.nativeCents ?: if (sent != null) transfer.amountCents else null)?.let {
                receivedText = amountInputText(it, received?.currency ?: mainCode)
                receivedTyped = true
            }
            if (sent?.currency != null && received?.currency != null) {
                sent.mainCents?.let { typed = TypedMain(it, sent.nativeCents, sent.currency, transfer.date) }
            }
            description = transfer.description
            from = transfer.from
            to = transfer.to
            fromCcy = sent?.currency
            toCcy = received?.currency
            dateEpochDay = transfer.date.toEpochDay()
            prefilled = true
        }
    }

    // Open accounts, plus the two of the stored transfer when one of them is closed.
    val kept = listOfNotNull(original?.from, original?.to)
    val offered = accounts.filter { !it.closed || it.store in kept }
    val labels = offered.map { storeLabel(it.store, accounts, short = true) }
    fun codesOf(s: Store): List<String> = accountCurrencies[s] ?: listOf(mainCode)

    // A new transfer starts on the first currency of its accounts (a foreign-only account has no main one).
    LaunchedEffect(accountCurrencies) {
        if (rowId == null && !startedCcys && accountCurrencies.isNotEmpty()) {
            fromCcy = currencyOfAccount(codesOf(from), null).takeIf { it != mainCode }
            toCcy = currencyOfAccount(codesOf(to), null).takeIf { it != mainCode }
            startedCcys = true
        }
    }
    val sentCode = fromCcy ?: mainCode
    val recvCode = toCcy ?: mainCode
    val sameCode = sentCode == recvCode
    // The chips of each account; a stored transfer keeps its own currency even when the account no longer lists it.
    val fromCodes = codesOf(from).let { if (sentCode in it) it else it + sentCode }
    val toCodes = codesOf(to).let { if (recvCode in it) it else it + recvCode }

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val sentNative = parseAmountToCents(amountText)
    val sentDecimals = isWholeCurrency(sentCode) && hasDecimalPart(amountText)
    val recvDecimals = !sameCode && receivedTyped && isWholeCurrency(recvCode) && hasDecimalPart(receivedText)
    val decimalsError = sentDecimals || recvDecimals
    val amountError = amountText.isNotBlank() && sentNative == null && !decimalsError

    // Rates of the foreign sides on the date: made sure first (it may fetch), then read.
    var rates by remember { mutableStateOf<Map<String, RateQuote>>(emptyMap()) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(sentCode, recvCode, dateEpochDay) {
        checking = true
        val day = LocalDate.ofEpochDay(dateEpochDay)
        rates = listOf(sentCode, recvCode).distinct().filter { it != mainCode }.mapNotNull { c ->
            if (ensureRates(c, day)) repository.quote(c, day)?.let { c to it } else null
        }.toMap()
        checking = false
    }
    val sentQuote = rates[sentCode]
    val recvQuote = rates[recvCode]
    // Neither side in the main currency: the main value is typed, or the sent side's rate gives it.
    // Neither side in the main currency, the same foreign currency on both sides included: the main value can be typed.
    val foreignPair = sentCode != mainCode && recvCode != mainCode
    val typedMain = if (foreignPair) typed.forAmount(sentNative, sentCode, date) else null
    val sentRateMain = sentNative?.let { sentQuote?.mainCents(it) }
    val sentMainValue = if (sentCode == mainCode) sentNative else typedMain ?: sentRateMain
    // The received amount: typed, else the sent value at the received currency's rate (or the sent value itself in the main currency).
    val autoReceived = when {
        recvCode == mainCode -> sentRateMain
        else -> sentMainValue?.let { m -> recvQuote?.let { BigDecimal.valueOf(m).divide(it.rate, 0, RoundingMode.HALF_UP).longValueExact() } }
    }?.let { if (isWholeCurrency(recvCode)) roundToWholeUnit(it) else it }
    val receivedNow = if (receivedTyped) parseAmountToCents(receivedText) else autoReceived
    // The main value both rows book when the sides differ.
    val mainBooked = when {
        sentCode == mainCode -> sentNative
        recvCode == mainCode -> receivedNow
        else -> sentMainValue
    }?.takeIf { it > 0 }

    val ready = (rowId == null || original != null) && sentNative != null && !decimalsError && (from != to || !sameCode) && when {
        sameCode -> sentCode == mainCode || sentQuote != null || typedMain != null
        else -> receivedNow != null && receivedNow > 0 && mainBooked != null
    } && !checking

    fun save() {
        val amount = sentNative ?: return
        val transfer = when {
            sameCode && sentCode == mainCode -> AccountTransfer(date, amount, description, from, to)
            // One foreign currency on both sides: both rows take the rate of their date, so they match.
            // Without a rate the typed main value (if any) is on both legs, so they match as MANUAL.
            sameCode -> AccountTransfer(
                date, typedMain ?: amount, description, from, to,
                sent = ForeignAmount(sentCode, amount, typedMain),
                received = ForeignAmount(sentCode, amount, typedMain),
            )
            else -> {
                val received = receivedNow ?: return
                when {
                    sentCode == mainCode -> AccountTransfer(
                        date, amount, description, from, to,
                        received = ForeignAmount(recvCode, received, mainCents = amount),
                    )
                    recvCode == mainCode -> AccountTransfer(
                        date, received, description, from, to,
                        sent = ForeignAmount(sentCode, amount, mainCents = received),
                    )
                    else -> {
                        val main = mainBooked ?: return
                        AccountTransfer(
                            date, main, description, from, to,
                            sent = ForeignAmount(sentCode, amount, typedMain),
                            received = ForeignAmount(recvCode, received, mainCents = main),
                        )
                    }
                }
            }
        }
        scope.launch {
            if (rowId == null) repository.addAccountTransfer(transfer) else repository.updateAccountTransfer(rowId, transfer)
            onDone()
        }
    }

    // A currency change makes the received amount follow the rate again.
    fun setFromCcy(c: String?) {
        if (c != fromCcy) receivedTyped = false
        fromCcy = c
    }

    fun setToCcy(c: String?) {
        if (c != toCcy) receivedTyped = false
        toCcy = c
    }

    fun keepCcy(s: Store, c: String?): String? = currencyOfAccount(codesOf(s), c ?: mainCode).takeIf { it != mainCode }

    // The other currency of an account, for when both sides would show the same one.
    // The other currency among those shown on that side; null when there is none, and the present one stays.
    fun otherCcy(shown: List<String>, avoid: String): String? = shown.firstOrNull { it != avoid }

    fun swapSides() {
        val (f, fc, tc) = Triple(from, fromCcy, toCcy)
        from = to
        setFromCcy(tc)
        to = f
        setToCcy(fc)
    }

    fun pickFrom(picked: Store) {
        // One currency: the account can be on one side only, so the two swap.
        if (picked == to && codesOf(picked).size == 1) return swapSides()
        from = picked
        setFromCcy(keepCcy(picked, fromCcy))
        if (from == to && (fromCcy ?: mainCode) == (toCcy ?: mainCode)) otherCcy(toCodes, fromCcy ?: mainCode)?.let { setToCcy(it.takeIf { c -> c != mainCode }) }
    }

    fun pickTo(picked: Store) {
        if (picked == from && codesOf(picked).size == 1) return swapSides()
        to = picked
        setToCcy(keepCcy(picked, toCcy))
        if (from == to && (fromCcy ?: mainCode) == (toCcy ?: mainCode)) otherCcy(fromCodes, toCcy ?: mainCode)?.let { setFromCcy(it.takeIf { c -> c != mainCode }) }
    }

    val title = stringResource(if (rowId == null) R.string.transfer_title_add else R.string.transfer_title_edit)
    val loadedRow = original
    val displayedReceived = if (receivedTyped) receivedText else autoReceived?.let { amountInputText(it, recvCode) }.orEmpty()

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = title, onBack = onDone)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Amount: large and light, as on the expense form. The sent one, and the received one when the currencies differ.
            Text(
                if (sameCode) {
                    stringResource(R.string.edit_amount_label, currencySymbol(sentCode))
                } else {
                    stringResource(R.string.transfer_amount_sent, currencySymbol(sentCode))
                },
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
            if (amountError || decimalsError) {
                Text(
                    stringResource(if (decimalsError) R.string.edit_amount_no_decimals else R.string.edit_amount_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.screenPadding().padding(top = 4.dp),
                )
            }
            if (!sameCode) {
                Text(
                    stringResource(R.string.transfer_amount_received, currencySymbol(recvCode)),
                    style = MaterialTheme.typography.labelMedium,
                    color = t.textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 16.dp),
                )
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    if (displayedReceived.isEmpty()) {
                        Text("0.00", style = MaterialTheme.typography.displaySmall, color = t.textSecondary)
                    }
                    BasicTextField(
                        value = displayedReceived,
                        onValueChange = {
                            receivedText = it
                            receivedTyped = true
                        },
                        textStyle = MaterialTheme.typography.displaySmall.copy(color = t.textPrimary, fontFeatureSettings = "tnum"),
                        cursorBrush = SolidColor(t.textPrimary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (foreignPair) {
                MainValueRow(
                    currency = sentCode,
                    mainCode = mainCode,
                    value = mainBooked,
                    quote = sentQuote,
                    typed = typedMain != null,
                    checking = checking,
                    // Nothing to type for an empty or zero amount.
                    onTap = if (sentNative != null && sentNative != 0L) ({ showTyped = true }) else null,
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
                    onSelect = { index -> pickFrom(offered[index].store) },
                )
            }
            if (fromCodes.size > 1) {
                Box(Modifier.screenPadding().fillMaxWidth().padding(top = 4.dp)) {
                    Segmented(
                        options = fromCodes,
                        selected = fromCodes.indexOf(sentCode),
                        onSelect = { index ->
                            val code = fromCodes[index]
                            setFromCcy(code.takeIf { it != mainCode })
                            if (from == to && code == recvCode) otherCcy(toCodes, code)?.let { setToCcy(it.takeIf { c -> c != mainCode }) }
                        },
                    )
                }
            }

            SectionHeader(stringResource(R.string.transfer_to))
            Box(Modifier.screenPadding().fillMaxWidth()) {
                Segmented(
                    options = labels,
                    selected = offered.indexOfFirst { it.store == to },
                    onSelect = { index -> pickTo(offered[index].store) },
                )
            }
            if (toCodes.size > 1) {
                Box(Modifier.screenPadding().fillMaxWidth().padding(top = 4.dp)) {
                    Segmented(
                        options = toCodes,
                        selected = toCodes.indexOf(recvCode),
                        onSelect = { index ->
                            val code = toCodes[index]
                            setToCcy(code.takeIf { it != mainCode })
                            if (from == to && code == sentCode) otherCcy(fromCodes, code)?.let { setFromCcy(it.takeIf { c -> c != mainCode }) }
                        },
                    )
                }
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

    if (showTyped && foreignPair) {
        TypedMainDialog(
            mainCode = mainCode,
            initial = mainBooked?.let { centsToInputText(it) }.orEmpty(),
            onSave = { cents ->
                sentNative?.let { typed = TypedMain(cents, it, sentCode, date) }
                showTyped = false
            },
            onUseRate = if (typedMain != null) ({ typed = null; showTyped = false }) else null,
            onDismiss = { showTyped = false },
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
