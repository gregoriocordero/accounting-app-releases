package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotPart
import app.accounting.data.potCover
import app.accounting.data.potPartCents
import app.accounting.data.RateFetch
import app.accounting.data.RateQuote
import app.accounting.model.CategoryKind
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.CheckIcon
import app.accounting.ui.components.FormField
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/**
 * Add or edit one row. New rows use [kind] (EXPENSE or INCOME); an existing row keeps its own kind
 * and [kind] is only the fallback while it loads.
 */
@Composable
fun TransactionEditScreen(
    repository: AccountingRepository,
    id: Long?,
    kind: TxKind,
    onDone: () -> Unit,
    /** New rows saved while the first-run tour runs are practice rows (Source.TUTORIAL). */
    practice: Boolean = false,
    /** Called after a successful save of a new row, before [onDone]. */
    onSaved: () -> Unit = {},
    /** Shown at the top of the form (the tour's hint). */
    banner: (@Composable () -> Unit)? = null,
    /** New row (id null) that starts from this stored row (Duplicate); nothing is stored until Save. */
    copyOf: Long? = null,
    /** Duplicate button of a stored EXPENSE or INCOME row: the id and kind of the row to copy. */
    onDuplicate: ((Long, TxKind) -> Unit)? = null,
    /** Makes sure the rate of a currency on a date is stored (see AccountingRepository.ensureRates); the default uses no network. */
    ensureRates: suspend (currency: String, date: LocalDate) -> Boolean = { currency, date ->
        repository.ensureRates(currency, date, fetch = NO_NETWORK)
    },
    /** Pots are shown (the Settings switch): the form offers "Paid from". Off keeps a stored pot as it is. */
    potsOn: Boolean = false,
) {
    val once = rememberWriteOnce()
    val context = LocalContext.current
    val t = appColors()
    val accounts = rememberAccounts(repository)
    val mainCode by remember { repository.observeMainCurrency() }.collectAsState(initial = mainCurrencyCode)
    val accountCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())

    // The loaded row; null until loaded (edit mode) so that Save cannot insert over an unloaded row.
    var original by remember(id) { mutableStateOf<ExpenseEntity?>(null) }
    val editKind = original?.kind ?: kind
    val catKind = categoryKindOf(editKind)
    val categories by remember(catKind) {
        catKind?.let { repository.observeCategories(it) } ?: flowOf(emptyList<CategoryEntity>())
    }.collectAsState(initial = emptyList())
    val sortedCategories = remember(categories) { categories.sortedForDisplay(context) }

    var prefilled by rememberSaveable { mutableStateOf(false) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var refund by rememberSaveable { mutableStateOf(false) }
    var description by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var store by rememberSaveable { mutableStateOf(Store.BANK) }
    // The currency of the amount; null is the main currency.
    var currency by rememberSaveable { mutableStateOf<String?>(null) }
    var method by rememberSaveable { mutableStateOf(PaymentMethod.DIRECT) }
    // The pot the user chose for "Paid from"; null is No pot. Kept while it is hidden (refund, other account), so a change back restores it.
    var pot by rememberSaveable { mutableStateOf<Long?>(null) }
    var showPots by rememberSaveable { mutableStateOf(false) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showTyped by rememberSaveable { mutableStateOf(false) }
    // A main-currency value typed by the user for a foreign amount; it counts only for the amount, currency and date it was typed for.
    var typed by rememberSaveable(id, stateSaver = TypedMainSaver) { mutableStateOf<TypedMain?>(null) }
    // A new entry starts once, on the first currency of its account (see the effect below).
    var startedCurrency by rememberSaveable { mutableStateOf(false) }

    // The form fields of a row; the edit branch and a copy (Duplicate) share it. The date is not part of it.
    // The amount field shows the amount in the row's own currency; whole units for a currency without decimals.
    fun fillFrom(e: ExpenseEntity, wholeUnits: Boolean) {
        val native = e.nativeCents ?: e.amountCents
        val shown = if (e.kind == TxKind.EXPENSE) abs(native) else native
        amountText = if (wholeUnits) (shown / 100).toString() else centsToInputText(shown)
        refund = e.kind == TxKind.EXPENSE && native < 0
        description = e.description
        categoryId = e.categoryId
        store = e.store
        method = e.method
        currency = e.currency
        pot = e.potId
    }

    LaunchedEffect(id, copyOf) {
        // A copy is loaded but not kept as original, so Save inserts a new row.
        val loadId = id ?: copyOf ?: return@LaunchedEffect
        val e = repository.getExpense(loadId)
        if (e == null) {
            onDone()
            return@LaunchedEffect
        }
        if (id != null) original = e
        if (!prefilled) {
            // A new entry offers open accounts only: a copy of a closed account starts on Bank, in Bank's first currency.
            // Decided before any field is set, so no suspension point sits between the fills.
            val mainNow = repository.observeMainCurrency().first()
            val moved = id == null && repository.observeAccounts().first().any { it.store == e.store && it.closed }
            // Bank keeps the row's currency when it lists it, else its first one.
            val bankCodes = if (moved) repository.observeAccountCurrencies().first()[Store.BANK] ?: listOf(mainNow) else emptyList()
            val kept = if (moved) currencyOfAccount(bankCodes, e.currency ?: mainNow).takeIf { it != mainNow } else e.currency
            val changedCcy = kept != e.currency
            // A new currency has no native amount of the row: the main value stays for the main currency, the field is empty otherwise.
            val start = if (changedCcy) e.copy(store = Store.BANK, currency = kept, nativeCents = null, rateState = null) else e.copy(store = if (moved) Store.BANK else e.store)
            fillFrom(start, isWholeCurrency(start.currency ?: mainNow))
            if (changedCcy && kept != null) amountText = ""
            if (id != null) {
                dateEpochDay = e.date.toEpochDay()
                if (e.rateState == RateState.MANUAL) {
                    typed = TypedMain(abs(e.amountCents), e.nativeCents ?: e.amountCents, e.currency.orEmpty(), e.date)
                }
            }
            prefilled = true
        }
    }

    // A new entry takes the first currency of its account, not the main one (Bank may list only a foreign currency).
    LaunchedEffect(accountCurrencies) {
        if (id == null && copyOf == null && !startedCurrency && accountCurrencies.isNotEmpty()) {
            currency = currencyOfAccount(accountCurrencies[store] ?: listOf(mainCode), null).takeIf { it != mainCode }
            startedCurrency = true
        }
    }

    // Default category until the user picks one: the Other of the row's kind.
    val otherKey = if (catKind == CategoryKind.INCOME) OTHER_INCOME_CATEGORY_KEY else OTHER_CATEGORY_KEY
    val selectedCategory = sortedCategories.firstOrNull {
        it.id == (categoryId ?: sortedCategories.firstOrNull { c -> c.key == otherKey }?.id)
    }
    val date = LocalDate.ofEpochDay(dateEpochDay)
    val amountCents = amountCentsFor(editKind, amountText, refund)
    val chosen = currency ?: mainCode
    val foreign = chosen != mainCode
    val decimalsError = isWholeCurrency(chosen) && hasDecimalPart(amountText)
    val amountError = amountText.isNotBlank() && amountCents == null && !decimalsError
    val currenciesOf = { s: Store -> accountCurrencies[s] ?: listOf(mainCode) }
    // The chips of the account; a stored row keeps its own currency even when the account no longer lists it.
    val codes = currenciesOf(store).let { if (chosen in it) it else it + chosen }

    // Paid from: the pots and their parts are read before the row shows, so a row never flashes in or out on load.
    val pots by remember { repository.observePots() }.collectAsState(initial = null)
    val potParts by remember { repository.observePotParts() }.collectAsState(initial = null)
    val potsLoaded = ((id == null && copyOf == null) || prefilled) && pots != null && potParts != null
    fun potAvailable(p: Long): Long = potAvailableCents(potParts.orEmpty(), original, p, store, chosen, mainCode)
    val showPaidFrom = potsOn && potsLoaded && editKind == TxKind.EXPENSE && !refund && !practice &&
        pots.orEmpty().any { potAvailable(it.id) > 0L }
    // The pot that pays this row: only when the row shows it and the pot holds money in this account and currency.
    val paidPot = pot?.takeIf { showPaidFrom && potAvailable(it) > 0L }
    val savedPot = potToSave(potsOn, potsLoaded, chosen = pot, paid = paidPot, original = original)
    val paidNative = amountCents
    val paidCover = if (paidPot != null && paidNative != null) {
        potCoverFor(potParts.orEmpty(), original, paidPot, store, chosen, mainCode, paidNative)
    } else {
        null
    }

    // The rate of a foreign amount on its date: made sure first (it may fetch), then read.
    var quote by remember { mutableStateOf<RateQuote?>(null) }
    var checking by remember { mutableStateOf(true) }
    LaunchedEffect(chosen, dateEpochDay) {
        quote = null
        checking = foreign
        if (foreign) {
            val day = LocalDate.ofEpochDay(dateEpochDay)
            quote = if (ensureRates(chosen, day)) repository.quote(chosen, day) else null
            checking = false
        }
    }
    val typedNow = typed.forAmount(amountCents, chosen, date)
    // The main value shown under the amount: the typed one, else the rate's, with the sign of the amount.
    val mainShown = if (!foreign) {
        null
    } else {
        typedNow?.let { if ((amountCents ?: 0L) < 0) -it else it } ?: amountCents?.let { quote?.mainCents(it) }
    }
    val mainOk = !foreign || typedNow != null || (quote != null && !checking)
    val ready = (id == null || original != null) && amountCents != null && !decimalsError && mainOk &&
        (catKind == null || selectedCategory != null)

    fun save() {
        val built = buildExpense(
            original, editKind, amountText, refund, description, selectedCategory?.id, store, method, date,
            foreign = chosen.takeIf { foreign }, typedMainCents = typedNow, potId = savedPot,
        ) ?: return
        val row = if (practice && original == null) built.copy(source = Source.TUTORIAL) else built
        once.launch {
            if (original == null) {
                repository.addExpense(row)
                onSaved()
            } else {
                repository.updateExpense(row)
            }
            onDone()
        }
    }

    val title = stringResource(
        when {
            id == null && editKind == TxKind.INCOME -> R.string.edit_title_add_income
            id == null -> R.string.edit_title_add
            editKind == TxKind.EXPENSE -> R.string.edit_title_edit
            editKind == TxKind.INCOME -> R.string.edit_title_edit_income
            else -> R.string.edit_title_edit_move
        },
    )
    // Open accounts, plus the account of the loaded row even when it is closed.
    val offered = accounts.filter { !it.closed || it.store == original?.store }
    val methodNames = listOf(
        stringResource(R.string.edit_seg_direct),
        stringResource(R.string.edit_seg_credit),
        stringResource(R.string.edit_seg_corporate),
    )
    val signed = editKind == TxKind.TRANSFER || editKind == TxKind.OPENING
    val typeNames = listOf(
        stringResource(R.string.edit_type_expense),
        stringResource(R.string.edit_type_refund),
    )

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = title, onBack = onDone)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            banner?.invoke()
            val importNote = when (original?.source) {
                app.accounting.model.Source.IMPORT -> R.string.edit_import_note
                app.accounting.model.Source.CASHEW -> R.string.edit_cashew_note
                else -> null
            }
            importNote?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp),
                )
            }

            if (editKind == TxKind.EXPENSE) {
                Box(Modifier.screenPadding().fillMaxWidth().padding(top = 16.dp)) {
                    Segmented(
                        options = typeNames,
                        selected = if (refund) 1 else 0,
                        onSelect = { refund = it == 1 },
                    )
                }
            }

            // Amount: large and light, numeric keyboard unless the sign must be typed.
            Text(
                stringResource(
                    if (refund) R.string.edit_refund_label else R.string.edit_amount_label,
                    currencySymbol(chosen),
                ),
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
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal,
                    ),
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
            if (foreign) {
                MainValueRow(
                    currency = chosen,
                    mainCode = mainCode,
                    value = mainShown,
                    quote = quote,
                    typed = typedNow != null,
                    checking = checking,
                    // Nothing to type for an empty or zero amount.
                    onTap = if (amountCents != null && amountCents != 0L) ({ showTyped = true }) else null,
                )
            }
            Column(Modifier.screenPadding().fillMaxWidth().padding(top = 24.dp)) {
                FormField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.edit_description),
                )
            }

            if (catKind != null) {
                ValueRow(
                    label = stringResource(R.string.edit_category),
                    value = selectedCategory?.let { categoryLabel(it) }.orEmpty(),
                    onClick = { showCategories = true },
                    chevron = true,
                )
            }

            SectionHeader(stringResource(R.string.edit_account))
            Box(Modifier.screenPadding().fillMaxWidth()) {
                Segmented(
                    options = offered.map { storeLabel(it.store, accounts, short = true) },
                    selected = offered.indexOfFirst { it.store == store },
                    onSelect = {
                        val picked = offered[it].store
                        val list = currenciesOf(picked)
                        store = picked
                        // The chosen currency stays when the new account has it, else the account's first one.
                        currency = currencyOfAccount(list, chosen).takeIf { c -> c != mainCode }
                    },
                )
            }

            if (codes.size > 1) {
                SectionHeader(stringResource(R.string.edit_currency))
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    Segmented(
                        options = codes,
                        selected = codes.indexOf(chosen),
                        onSelect = { currency = codes[it].takeIf { c -> c != mainCode } },
                    )
                }
            }

            if (editKind == TxKind.EXPENSE && store == Store.BANK) {
                SectionHeader(stringResource(R.string.edit_method))
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    Segmented(
                        options = methodNames,
                        selected = PaymentMethod.entries.indexOf(method),
                        onSelect = { method = PaymentMethod.entries[it] },
                    )
                }
            }

            if (showPaidFrom) {
                ValueRow(
                    label = stringResource(R.string.pot_paid_from),
                    value = paidPot?.let { p -> pots.orEmpty().firstOrNull { it.id == p }?.name } ?: stringResource(R.string.pot_none),
                    onClick = { showPots = true },
                    chevron = true,
                )
                if (paidCover != null && paidNative != null && paidNative > paidCover) {
                    Text(
                        stringResource(
                            R.string.pot_covers_part,
                            formatCents(paidCover, currency = chosen),
                            formatCents(paidNative - paidCover, currency = chosen),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary,
                        modifier = Modifier.screenPadding().padding(top = 4.dp),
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
                original?.let { row ->
                    if (catKind != null && onDuplicate != null) {
                        PillButton(
                            text = stringResource(R.string.edit_duplicate),
                            onClick = { onDuplicate(row.id, editKind) },
                            primary = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (original != null) {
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

    if (showCategories) {
        CategoryPickerDialog(
            categories = sortedCategories,
            selectedId = selectedCategory?.id,
            onPick = {
                categoryId = it
                showCategories = false
            },
            onDismiss = { showCategories = false },
        )
    }

    // Same look as the category picker: No pot first, then every pot with what it holds in this account and currency.
    if (showPots) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showPots = false },
            title = { Text(stringResource(R.string.pot_paid_from)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    item {
                        CategoryOption(
                            label = stringResource(R.string.pot_none),
                            selected = paidPot == null,
                            onClick = {
                                pot = null
                                showPots = false
                            },
                        )
                    }
                    items(pots.orEmpty().filter { potAvailable(it.id) > 0L }, key = { it.id }) { p ->
                        CategoryOption(
                            label = "${p.name} · ${formatCents(potAvailable(p.id), currency = chosen)}",
                            selected = paidPot == p.id,
                            onClick = {
                                pot = p.id
                                showPots = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPots = false }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }

    if (showDatePicker) {
        PickDateDialog(
            initial = date,
            onPicked = { dateEpochDay = it.toEpochDay() },
            onDismiss = { showDatePicker = false },
        )
    }

    if (showTyped && foreign) {
        TypedMainDialog(
            mainCode = mainCode,
            initial = mainShown?.let { centsToInputText(abs(it)) }.orEmpty(),
            onSave = { cents -> amountCents?.let { typed = TypedMain(cents, it, chosen, date) }; showTyped = false },
            onUseRate = if (typedNow != null) { { typed = null; showTyped = false } } else null,
            onDismiss = { showTyped = false },
        )
    }

    val toDelete = original
    if (showDeleteConfirm && toDelete != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.edit_delete_title)) },
            text = { Text(stringResource(R.string.edit_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        once.launch {
                            repository.deleteExpense(toDelete)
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

/**
 * The category list of the form, with a search field above it: a piece of a name, `*` and `?` as in Activity search.
 * The query starts empty each time: the dialog is in the tree only while it is open. The keyboard does not open by itself.
 */
@Composable
internal fun CategoryPickerDialog(
    categories: List<CategoryEntity>,
    selectedId: Long?,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
    // Set by the Activity search only: a first "All" line while the query is blank; the forms pass none.
    onAll: (() -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    // A new query starts at the top, so the "All" line is seen (Activity search only; the forms keep their list).
    LaunchedEffect(query) { if (onAll != null) listState.requestScrollToItem(0) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_category)) },
        text = {
            val pattern = remember(query) { SearchPattern(query) }
            val shown = categories.filter { pattern.matches(listOf(categoryLabel(it))) }
            Column {
                FormField(value = query, onValueChange = { query = it }, label = stringResource(R.string.search_categories))
                if (shown.isEmpty()) {
                    Text(
                        stringResource(R.string.search_no_results),
                        style = MaterialTheme.typography.bodyLarge,
                        color = appColors().textSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp), state = listState) {
                    if (onAll != null && query.isBlank()) {
                        item {
                            CategoryOption(label = stringResource(R.string.activity_filter_all), selected = selectedId == null, onClick = onAll)
                        }
                    }
                    items(shown, key = { it.id }) { c ->
                        CategoryOption(label = categoryLabel(c), selected = c.id == selectedId, onClick = { onPick(c.id) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
}

/** One category in the picker: the selected one has a check at the end and is announced as selected. */
@Composable
internal fun CategoryOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = appColors().textPrimary, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(CheckIcon, contentDescription = null, tint = appColors().textPrimary, modifier = Modifier.padding(start = 12.dp).size(20.dp))
        }
    }
}

/**
 * Money a pot can give to an expense in [store] and [currency]: its part there, plus the cover of [stored] when [stored]
 * was paid from this pot in the same account and currency (the repository adds it back too).
 */
internal fun potAvailableCents(
    parts: List<PotPart>,
    stored: ExpenseEntity?,
    pot: Long,
    store: Store,
    currency: String,
    mainCode: String,
): Long = potPartCents(parts, pot, store, currency) + (sameSlotRow(stored, pot, store, currency, mainCode)?.potCents ?: 0L)

/**
 * The pot a save writes. Pots off: an existing row keeps its own pot; a new row or a copy has none. Pots on, not loaded
 * yet: the pot as chosen (the repository decides the cover); loaded: the pot that pays (null when it is not shown).
 */
internal fun potToSave(potsOn: Boolean, loaded: Boolean, chosen: Long?, paid: Long?, original: ExpenseEntity?): Long? = when {
    !potsOn -> original?.potId
    !loaded -> chosen
    else -> paid
}

/** [stored] when it was paid from [pot] in [store] and [currency], else null. */
private fun sameSlotRow(stored: ExpenseEntity?, pot: Long, store: Store, currency: String, mainCode: String): ExpenseEntity? =
    stored?.takeIf { it.potId == pot && it.store == store && (it.currency ?: mainCode) == currency }

/**
 * What [pot] covers of an expense of [native] (positive) in [store] and [currency]. The same rule as the repository's
 * cover: the stored cover is kept when nothing that matters changed, else what the pot holds there, at most [native].
 */
internal fun potCoverFor(
    parts: List<PotPart>,
    stored: ExpenseEntity?,
    pot: Long,
    store: Store,
    currency: String,
    mainCode: String,
    native: Long,
): Long {
    val same = sameSlotRow(stored, pot, store, currency, mainCode)
    if (same != null && (same.nativeCents ?: same.amountCents) == native) return same.potCents ?: 0L
    return potCover(native, potAvailableCents(parts, stored, pot, store, currency, mainCode))
}
