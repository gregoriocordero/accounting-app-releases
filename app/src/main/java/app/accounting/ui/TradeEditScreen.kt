package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.ForeignAmount
import app.accounting.data.RateQuote
import app.accounting.data.TradeEntity
import app.accounting.data.isGift
import app.accounting.model.AssetClass
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.ui.components.FormField
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Add ([id] null) or edit a trade. A new trade starts as [asset] with [initialTicker] (a crypto coin page opens crypto).
 * Stock trades have an account movement; crypto trades have none (their money is the exchange cash). Imported trades
 * (workbook rows, no movement) are read-only and can only be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TradeEditScreen(
    repository: AccountingRepository,
    id: Long?,
    onDone: () -> Unit,
    asset: AssetClass = AssetClass.STOCK,
    initialTicker: String = "",
    /** Makes sure the rate of a currency on a date is stored (see AccountingRepository.ensureRates); the default uses no network. */
    ensureRates: suspend (currency: String, date: LocalDate) -> Boolean = { currency, date ->
        repository.ensureRates(currency, date, fetch = NO_NETWORK)
    },
) {
    val scope = rememberCoroutineScope()
    val accounts = rememberAccounts(repository)

    // The loaded trade; null until loaded in edit mode, so that Save cannot insert over an unloaded trade.
    var original by remember(id) { mutableStateOf<TradeEntity?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var assetClass by rememberSaveable { mutableStateOf(asset) }
    var side by rememberSaveable { mutableStateOf(TradeSide.BUY) }
    var ticker by rememberSaveable { mutableStateOf(initialTicker) }
    var quantityText by rememberSaveable { mutableStateOf("") }
    var priceText by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf(Store.BANK) }
    // Account of the stored movement: offered in the chips even when that account is closed.
    var storedStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var gift by rememberSaveable { mutableStateOf(false) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var note by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    // Currency of the amount, null = main. A stock trade takes its account's; a coin trade any the exchange holds.
    var currency by rememberSaveable { mutableStateOf<String?>(null) }
    var startedCcy by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable(id, stateSaver = TypedMainSaver) { mutableStateOf<TypedMain?>(null) }
    var showTyped by rememberSaveable { mutableStateOf(false) }
    var quote by remember { mutableStateOf<RateQuote?>(null) }
    var checking by remember { mutableStateOf(false) }
    val mainCode by remember { repository.observeMainCurrency() }.collectAsState(initial = mainCurrencyCode)
    val accountCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())

    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val t = repository.getTrade(id)
        if (t == null) {
            onDone()
            return@LaunchedEffect
        }
        original = t
        if (!prefilled) {
            assetClass = t.asset
            side = t.side
            ticker = t.ticker
            quantityText = formatQuantity(t.quantity)
            priceText = priceInputOf(t)
            amountText = amountInputText(nativeOf(t), t.currency ?: mainCode)
            currency = t.currency
            // A typed main value is kept as typed: the stored row says it was typed.
            if (t.rateState == RateState.MANUAL && t.currency != null) typed = TypedMain(t.amountCents, nativeOf(t), t.currency, t.date)
            dateEpochDay = t.date.toEpochDay()
            note = t.note
            // Account of the linked movement; imported trades have none and keep the default.
            t.movementId?.let { movement -> repository.getExpense(movement)?.let { store = it.store; storedStore = it.store } }
            gift = t.isGift
            prefilled = true
        }
    }

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val quantity = parseQuantity(quantityText)
    val price = parseDecimalInput(priceText)
    val crypto = assetClass == AssetClass.CRYPTO
    // Coin trades only: the exchange cash per currency, read to warn when a buy would take a currency's cash below zero.
    val exchange by remember(repository, crypto) { if (crypto) repository.observeExchangeCash() else flowOf(null) }
        .collectAsState(initial = null)
    val amount = parseDecimalInput(amountText)?.let(::decimalToCents)
    val tickerError = submitted && ticker.isBlank()
    val quantityError = (submitted || quantityText.isNotBlank()) && quantity == null
    val priceError = !crypto && (submitted || priceText.isNotBlank()) && (price == null || price.signum() <= 0)
    val amountError = crypto && (submitted || amountText.isNotBlank()) && (amount == null || amount <= 0L)
    val loaded = id == null || original != null
    val existing = original
    // Open accounts, plus the account of the stored movement even when it is closed.
    val offered = accounts.filter { !it.closed || it.store == storedStore }
    // Imported rows are the workbook's; manual trades (stock with a movement, crypto without one) are editable.
    val imported = existing != null && existing.source == Source.IMPORT && existing.movementId == null
    // A gift is a stock purchase with no account movement; the switch is offered only for purchases of manual trades.
    val giftShown = !crypto && side == TradeSide.BUY && (existing == null || existing.source == Source.MANUAL)
    val giftOn = giftShown && gift
    fun codesOf(s: Store): List<String> = accountCurrencies[s] ?: listOf(mainCode)
    // The currency of the stored row is always offered, even when the account no longer lists it.
    val storedCode = existing?.let { it.currency ?: mainCode }
    // The currencies offered: a stock trade's account, a coin trade's exchange cash (main first). A gift has none.
    val codes: List<String> = when {
        giftOn -> emptyList()
        crypto -> (listOf(mainCode) + (exchange?.byCurrency?.keys ?: emptySet<String>()) + listOfNotNull(currency, storedCode)).distinct()
        else -> (codesOf(store) + listOfNotNull(currency, storedCode)).distinct()
    }
    // The currency the amount is in. A gift is always in the main currency.
    val tradeCode = if (giftOn) mainCode else currency ?: mainCode
    val foreignTrade = tradeCode != mainCode
    // Quantity and price untouched since loading: keep the stored total, so rounding cannot change it.
    // Crypto has no price field: its amount is typed, so only the quantity decides.
    val kept = existing?.takeIf {
        currency == it.currency && quantityText == formatQuantity(it.quantity) && (crypto || priceText == priceInputOf(it))
    }
    val savedQuantity = kept?.quantity ?: quantity
    val totalCents: Long? = if (crypto) {
        amount?.takeIf { it > 0L }
    } else {
        (kept?.let { nativeOf(it) } ?: tradeTotalCents(quantityText, priceText))?.let { if (isWholeCurrency(tradeCode)) roundToWholeUnit(it) else it }
    }
    // The amount in the trade's currency: a stock total or a coin amount.
    val native: Long? = if (crypto) amount else totalCents
    val amountDecimals = crypto && isWholeCurrency(tradeCode) && hasDecimalPart(amountText)
    val pricePerCoin = if (crypto && totalCents != null && savedQuantity != null) perSharePriceCents(totalCents, savedQuantity) else null
    // The rate of a foreign currency on the trade date: made sure first (it may fetch), then read.
    LaunchedEffect(tradeCode, dateEpochDay) {
        quote = null
        if (tradeCode == mainCode) {
            checking = false
            return@LaunchedEffect
        }
        checking = true
        val day = LocalDate.ofEpochDay(dateEpochDay)
        quote = if (ensureRates(tradeCode, day)) repository.quote(tradeCode, day) else null
        checking = false
    }
    val typedMain = typed.forAmount(native, tradeCode, date)
    val mainBooked: Long? = when {
        !foreignTrade -> native
        else -> typedMain ?: native?.let { quote?.mainCents(it) }
    }?.takeIf { it > 0L }
    // A foreign amount with no main value (no rate, nothing typed) cannot be saved.
    val foreignMissing = foreignTrade && mainBooked == null
    val foreign: ForeignAmount? = if (foreignTrade && native != null) ForeignAmount(tradeCode, native, typedMain) else null
    // Coin trades only: the cash of the trade's currency after saving, only when negative: a warning, not a block.
    val cashOfCurrency = exchange?.byCurrency?.get(tradeCode)?.cashCents ?: 0L
    val negativeCashAfter = if (crypto && loaded && side == TradeSide.BUY && amount != null && exchange != null) {
        val same = existing?.takeIf { (it.currency ?: mainCode) == tradeCode }
        cashAfterCoinTrade(cashOfCurrency, same?.side, same?.let { nativeOf(it) } ?: 0L, side, amount)
            .takeIf { it < 0L }
    } else {
        null
    }

    fun keepCurrency(s: Store, wanted: String?): String? = currencyOfAccount(codesOf(s), wanted).takeIf { it != mainCode }

    // A new stock trade starts on the first currency of its account. A new coin trade starts on the first currency the
    // exchange holds when the main one holds none; it waits for the exchange cash to load.
    LaunchedEffect(assetClass, accountCurrencies, exchange) {
        if (id == null && !startedCcy) {
            if (crypto) {
                val held = exchange?.byCurrency?.keys ?: return@LaunchedEffect
                currency = if (mainCode in held) null else held.firstOrNull()
                startedCcy = true
            } else if (accountCurrencies.isNotEmpty()) {
                currency = keepCurrency(store, null)
                startedCcy = true
            }
        }
    }

    fun save() {
        submitted = true
        if (!loaded || ticker.isBlank() || savedQuantity == null || totalCents == null) return
        if (amountDecimals || foreignMissing) return
        val tradeStore = if (giftOn) null else store
        scope.launch {
            if (crypto) {
                if (existing == null) {
                    repository.addCryptoTrade(date, ticker, side, savedQuantity, totalCents, note, foreign)
                } else {
                    repository.updateCryptoTrade(existing.id, date, ticker, side, savedQuantity, totalCents, note, foreign)
                }
            } else if (existing == null) {
                repository.addTrade(date, ticker, side, savedQuantity, totalCents, note, tradeStore, foreign)
            } else {
                repository.updateTrade(existing.id, date, ticker, side, savedQuantity, totalCents, note, tradeStore, foreign)
            }
            onDone()
        }
    }

    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(
            title = stringResource(if (id == null) R.string.inv_add_trade else R.string.inv_title_edit),
            onBack = onDone,
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (imported) {
                val t = requireNotNull(existing)
                Text(
                    text = stringResource(R.string.inv_imported_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColors().textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp),
                )
                ValueRow(
                    label = stringResource(if (crypto) R.string.inv_coin else R.string.inv_ticker),
                    value = t.ticker,
                )
                ValueRow(label = stringResource(R.string.inv_quantity), value = formatQuantity(t.quantity))
                ValueRow(
                    label = stringResource(if (crypto) R.string.inv_crypto_price_label else R.string.inv_price_label, currencySymbol(tradeCode)),
                    value = formatCents(perSharePriceCents(nativeOf(t), t.quantity) ?: 0L, currency = tradeCode),
                )
                ValueRow(label = stringResource(R.string.inv_total), value = formatCents(nativeOf(t), currency = tradeCode))
                ValueRow(
                    label = stringResource(R.string.inv_date),
                    value = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(t.date),
                )
                if (t.note.isNotBlank()) {
                    ValueRow(label = stringResource(R.string.inv_note), value = t.note)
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
                    if (id == null) {
                        Segmented(
                            options = listOf(stringResource(R.string.inv_asset_stock), stringResource(R.string.inv_asset_crypto)),
                            selected = assetClass.ordinal,
                            onSelect = {
                                assetClass = AssetClass.entries[it]
                                startedCcy = false
                                currency = null
                            },
                        )
                    }
                    Segmented(
                        options = listOf(stringResource(R.string.inv_buy), stringResource(R.string.inv_sell)),
                        selected = side.ordinal,
                        onSelect = { side = TradeSide.entries[it] },
                    )
                    FormField(
                        value = ticker,
                        onValueChange = { ticker = it },
                        label = stringResource(if (crypto) R.string.inv_coin else R.string.inv_ticker),
                        error = if (tickerError) stringResource(R.string.inv_error_ticker) else null,
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (crypto) KeyboardCapitalization.Words else KeyboardCapitalization.Characters,
                        ),
                    )
                    FormField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = stringResource(R.string.inv_quantity),
                        error = if (quantityError) stringResource(R.string.inv_error_quantity) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (crypto) {
                        FormField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = stringResource(R.string.inv_crypto_amount, currencySymbol(tradeCode)),
                            error = when {
                                amountDecimals -> stringResource(R.string.edit_amount_no_decimals)
                                amountError -> stringResource(R.string.inv_error_amount)
                                else -> null
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        negativeCashAfter?.let {
                            Text(
                                text = stringResource(R.string.inv_crypto_cash_warning, formatCents(it, currency = tradeCode)),
                                style = MaterialTheme.typography.bodySmall,
                                color = appColors().textSecondary,
                            )
                        }
                    } else {
                        FormField(
                            value = priceText,
                            onValueChange = { priceText = it },
                            label = stringResource(R.string.inv_price_label, currencySymbol(tradeCode)),
                            error = if (priceError) stringResource(R.string.inv_error_price) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }
                if (crypto) {
                    ValueRow(
                        label = stringResource(R.string.inv_crypto_price_label, currencySymbol(tradeCode)),
                        value = pricePerCoin?.let { formatCents(it, currency = tradeCode) } ?: "—",
                    )
                } else {
                    ValueRow(
                        label = stringResource(R.string.inv_total),
                        value = totalCents?.let { formatCents(it, currency = tradeCode) } ?: "—",
                    )
                }
                if (foreignTrade) {
                    MainValueRow(
                        currency = tradeCode,
                        mainCode = mainCode,
                        value = mainBooked,
                        quote = quote,
                        typed = typedMain != null,
                        checking = checking,
                        // Nothing to type for an empty or zero amount.
                        onTap = if (native != null && native > 0L) ({ showTyped = true }) else null,
                    )
                }
                Column(Modifier.screenPadding().padding(top = 12.dp)) {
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

                if (giftShown) {
                    SettingsSwitchRow(
                        label = stringResource(R.string.inv_gift_switch),
                        supporting = stringResource(R.string.inv_gift_switch_supporting),
                        checked = gift,
                        onCheckedChange = { on ->
                            gift = on
                            if (!on) currency = keepCurrency(store, currency ?: mainCode)
                        },
                    )
                }

                if (crypto) {
                    Text(
                        text = stringResource(R.string.inv_crypto_trade_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors().textSecondary,
                        modifier = Modifier.screenPadding(),
                    )
                } else if (!giftOn) {
                    SectionHeader(stringResource(R.string.inv_account))
                    Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Segmented(
                            options = offered.map { storeLabel(it.store, accounts) },
                            selected = offered.indexOfFirst { it.store == store },
                            onSelect = {
                                val picked = offered[it].store
                                store = picked
                                currency = keepCurrency(picked, currency ?: mainCode)
                                startedCcy = true
                            },
                        )
                        Text(
                            text = stringResource(R.string.inv_account_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors().textSecondary,
                        )
                    }
                }

                InvestmentCurrencyChoice(codes, tradeCode) {
                    currency = it.takeIf { c -> c != mainCode }
                    // A pick is the user's: the default of a new trade no longer applies.
                    startedCcy = true
                }

                Column(Modifier.screenPadding().padding(top = 32.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(
                        text = stringResource(R.string.inv_save),
                        onClick = { save() },
                        enabled = loaded && !amountDecimals && !foreignMissing,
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

    if (showTyped && foreignTrade) {
        TypedMainDialog(
            mainCode = mainCode,
            initial = mainBooked?.let { centsToInputText(it) }.orEmpty(),
            onSave = { cents ->
                native?.let { typed = TypedMain(cents, it, tradeCode, date) }
                showTyped = false
            },
            onUseRate = if (typedMain != null) ({ typed = null; showTyped = false }) else null,
            onDismiss = { showTyped = false },
        )
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.inv_delete_title)) },
            text = {
                Text(
                    stringResource(
                        when {
                            imported -> R.string.inv_delete_imported
                            crypto -> R.string.inv_crypto_delete_trade
                            else -> R.string.inv_delete_manual
                        },
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repository.deleteTrade(existing.id)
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

/**
 * The currency chips of a trade or a deposit under a "Currency" header; shown only when there are several to choose
 * from (the account's currencies, or the ones the exchange holds).
 */
@Composable
internal fun InvestmentCurrencyChoice(codes: List<String>, code: String, onPick: (String) -> Unit) {
    if (codes.size < 2) return
    SectionHeader(stringResource(R.string.edit_currency))
    Box(Modifier.screenPadding().fillMaxWidth()) {
        Segmented(options = codes, selected = codes.indexOf(code), onSelect = { onPick(codes[it]) })
    }
}

/** Total in cents: quantity × price per share, rounded half up to cents; null if invalid or not positive. */
fun tradeTotalCents(quantityText: String, priceText: String): Long? {
    val quantity = parseDecimalInput(quantityText) ?: return null
    val price = parseDecimalInput(priceText) ?: return null
    return decimalToCents(quantity.multiply(price))
}

/**
 * Exchange cash after a coin trade is saved: [cashCents] minus the trade it replaces ([replacedSide] null for a new
 * trade) plus the typed trade. A buy takes its amount out of the cash, a sell puts it back.
 */
fun cashAfterCoinTrade(cashCents: Long, replacedSide: TradeSide?, replacedCents: Long, side: TradeSide, amountCents: Long): Long =
    cashCents - coinTradeCashEffect(replacedSide, replacedCents) + coinTradeCashEffect(side, amountCents)

private fun coinTradeCashEffect(side: TradeSide?, amountCents: Long): Long = when (side) {
    null -> 0L
    TradeSide.BUY -> -amountCents
    TradeSide.SELL -> amountCents
}

/** The amount of a stored trade in its own currency (the main amount when it has none). */
private fun nativeOf(t: TradeEntity): Long = t.nativeCents ?: t.amountCents

/** Price per share typed for a stored trade: its total divided by the quantity, up to 8 decimals, no trailing zeros. */
private fun priceInputOf(t: TradeEntity): String =
    if (t.quantity <= 0.0) ""
    else BigDecimal.valueOf(nativeOf(t), 2)
        .divide(BigDecimal.valueOf(t.quantity), 8, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
