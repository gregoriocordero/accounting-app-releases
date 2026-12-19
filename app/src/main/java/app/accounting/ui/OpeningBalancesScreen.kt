package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.RateQuote
import app.accounting.model.Store
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/**
 * Opening balance per open account (bank, cash and the user's open accounts) and per currency it holds: a signed amount
 * (0 clears it) and the date of the account. A foreign amount takes the main value of its date's rate, or the value
 * typed in the main currency. Saved together. Closed accounts are not shown and keep their opening.
 */
@Composable
fun OpeningBalancesScreen(
    repository: AccountingRepository,
    onBack: () -> Unit,
    /** Makes sure the rate of a currency on a date is stored (see AccountingRepository.ensureRates); the default uses no network. */
    ensureRates: suspend (currency: String, date: LocalDate) -> Boolean = { currency, date ->
        repository.ensureRates(currency, date, fetch = NO_NETWORK)
    },
) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    // Amount text per account and currency, the date per account, the value typed in the main currency per foreign amount.
    val amounts = remember { mutableStateMapOf<Pair<Store, String>, String>() }
    val typed = remember { mutableStateMapOf<Pair<Store, String>, TypedMain>() }
    val quotes = remember { mutableStateMapOf<Pair<Store, String>, RateQuote>() }
    val dates = remember { mutableStateMapOf<Store, LocalDate>() }
    var prefilled by remember { mutableStateOf(false) }
    var mainCode by remember { mutableStateOf(mainCurrencyCode) }
    var pickingFor by remember { mutableStateOf<Store?>(null) }
    var pickingTyped by remember { mutableStateOf<Pair<Store, String>?>(null) }
    // The accounts shown and their currencies, loaded once with the stored openings.
    var shown by remember { mutableStateOf<List<AccountEntity>>(emptyList()) }
    var currencies by remember { mutableStateOf<Map<Store, List<String>>>(emptyMap()) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        shown = repository.observeAccounts().first().filter { !it.closed }
        mainCode = repository.observeMainCurrency().first()
        currencies = repository.observeAccountCurrencies().first()
        repository.observeManualOpenings().first().forEach { (store, byCurrency) ->
            byCurrency.forEach { (code, stored) ->
                val key = store to code
                amounts[key] = amountInputText(stored.first, code)
                dates[store] = stored.second
                if (code != mainCode) {
                    // A typed main value keeps its amount: the stored row says so when it is MANUAL.
                    repository.manualOpeningMain(store, code)?.let {
                        typed[key] = TypedMain(abs(it), stored.first, code, stored.second)
                    }
                }
            }
        }
        prefilled = true
    }

    fun codesOf(store: Store): List<String> = currencies[store] ?: listOf(mainCode)
    val rows = shown.flatMap { account -> codesOf(account.store).map { account.store to it } }
    val foreignRows = rows.filter { it.second != mainCode }

    // The rate of each foreign amount on its account's date: made sure first (it may fetch), then read.
    LaunchedEffect(foreignRows, dates.toMap()) {
        // A page of the main currency only has nothing to wait for.
        checking = foreignRows.isNotEmpty()
        for ((store, code) in foreignRows) {
            val day = dates[store] ?: LocalDate.now()
            val quote = if (ensureRates(code, day)) repository.quote(code, day) else null
            if (quote != null) quotes[store to code] = quote else quotes.remove(store to code)
        }
        checking = false
    }

    fun dateOf(store: Store): LocalDate = dates[store] ?: LocalDate.now()

    // The main value of a row: the native amount itself in the main currency, else the typed one or the rate's.
    fun mainFor(store: Store, code: String, native: Long?): Long? {
        if (native == null) return null
        if (code == mainCode) return native
        val manual = typed[store to code].forAmount(native, code, dateOf(store))
        return manual?.let { if (native < 0) -it else it } ?: quotes[store to code]?.mainCents(native)
    }

    val parsed = rows.associateWith { (store, code) -> parseSignedCents(amounts[store to code].orEmpty()) }
    // Zero clears the currency and needs no rate; a missing rate blocks any other amount.
    val wholeError = { key: Pair<Store, String> -> isWholeCurrency(key.second) && hasDecimalPart(amounts[key].orEmpty()) }
    val valid = prefilled && !checking && parsed.all { (key, native) ->
        native != null && !wholeError(key) && (native == 0L || mainFor(key.first, key.second, native) != null)
    }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = stringResource(R.string.opening_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.opening_help),
                style = MaterialTheme.typography.bodyMedium,
                color = t.textSecondary,
                modifier = Modifier.screenPadding().padding(top = 8.dp),
            )

            shown.forEach { account ->
                val store = account.store
                val codes = codesOf(store)
                codes.forEach { code ->
                    val key = store to code
                    val native = parsed[key]
                    // "Bank · USD" when the account holds other currencies than the main one.
                    val label = storeLabel(store, shown)
                    SectionHeader(if (codes.size > 1 || code != mainCode) "$label · $code" else label)
                    Box(Modifier.screenPadding().fillMaxWidth()) {
                        val text = amounts[key].orEmpty()
                        if (text.isEmpty()) {
                            Text("0.00", style = MaterialTheme.typography.displaySmall, color = t.textSecondary)
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { amounts[key] = it },
                            textStyle = MaterialTheme.typography.displaySmall.copy(
                                color = t.textPrimary,
                                fontFeatureSettings = "tnum",
                            ),
                            cursorBrush = SolidColor(t.textPrimary),
                            // Text keyboard so the minus sign can be typed.
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (prefilled && (native == null || wholeError(key))) {
                        Text(
                            stringResource(if (wholeError(key)) R.string.edit_amount_no_decimals else R.string.edit_amount_invalid),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.screenPadding().padding(top = 4.dp),
                        )
                    }
                    if (code != mainCode) {
                        MainValueRow(
                            currency = code,
                            mainCode = mainCode,
                            value = mainFor(store, code, native),
                            quote = quotes[key],
                            typed = typed[key].forAmount(native, code, dateOf(store)) != null,
                            checking = checking,
                            onTap = if (native != null && native != 0L) ({ pickingTyped = key }) else null,
                        )
                    }
                }
                ValueRow(
                    label = stringResource(R.string.edit_date),
                    value = dateFormat.format(dateOf(store)),
                    onClick = { pickingFor = store },
                    chevron = true,
                )
            }

            Box(Modifier.screenPadding().padding(top = 32.dp, bottom = 24.dp).fillMaxWidth()) {
                PillButton(
                    text = stringResource(R.string.edit_save),
                    onClick = {
                        scope.launch {
                            parsed.forEach { (key, native) ->
                                val (store, code) = key
                                if (native != null) {
                                    // A typed value is saved as typed, with the sign of the amount; else the rate gives it.
                                    val typedMain = typed[key].forAmount(native, code, dateOf(store))
                                        ?.let { if (native < 0) -it else it }
                                    repository.setOpeningBalance(store, native, dateOf(store), currency = code, mainCents = typedMain)
                                }
                            }
                            onBack()
                        }
                    },
                    enabled = valid,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    pickingFor?.let { store ->
        PickDateDialog(
            initial = dateOf(store),
            onPicked = { dates[store] = it },
            onDismiss = { pickingFor = null },
        )
    }

    pickingTyped?.let { key ->
        val (store, code) = key
        val native = parsed[key]
        TypedMainDialog(
            mainCode = mainCode,
            initial = mainFor(store, code, native)?.let { centsToInputText(abs(it)) }.orEmpty(),
            onSave = { cents ->
                native?.let { typed[key] = TypedMain(cents, it, code, dateOf(store)) }
                pickingTyped = null
            },
            onUseRate = if (typed[key].forAmount(native, code, dateOf(store)) != null) ({ typed.remove(key); pickingTyped = null }) else null,
            onDismiss = { pickingTyped = null },
        )
    }
}
