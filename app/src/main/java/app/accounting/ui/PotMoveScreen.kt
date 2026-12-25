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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.PotMoveEntity
import app.accounting.data.PotPart
import app.accounting.data.PotProblem
import app.accounting.data.freeCents
import app.accounting.data.potMoveProblem
import app.accounting.data.potPartCents
import app.accounting.data.setAsideCents
import app.accounting.model.Store
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.tapHaptics
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/**
 * Adds money to a pot or takes it out (moveId null = new), or edits or deletes a stored move. Save is off while
 * [potMoveProblem] refuses the change, and the reason shows under the amount. Money taken out goes to the account
 * the pot holds it in; adding takes free money from the account. The figures under the amount are the ones before
 * this move (a stored move is taken out of them).
 */
@Composable
fun PotMoveScreen(repository: AccountingRepository, potId: Long, moveId: Long?, takeOut: Boolean, onDone: () -> Unit) {
    val t = appColors()
    val accounts = rememberAccounts(repository)
    // Null until the database answers: Save and the figures wait for them.
    val pots by remember { repository.observePots() }.collectAsState(initial = null)
    val partsOrNull by remember { repository.observePotParts() }.collectAsState(initial = null)
    val balancesOrNull by remember { repository.observeCurrencyBalances() }.collectAsState(initial = null)
    val listed by remember { repository.observeAccountCurrencies() }.collectAsState(initial = null)
    val mainCode by remember { repository.observeMainCurrency() }.collectAsState(initial = mainCurrencyCode)

    // The stored move when editing; null until loaded, so Save cannot write over an unloaded move.
    var original by remember(moveId) { mutableStateOf<PotMoveEntity?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var outMode by rememberSaveable { mutableStateOf(takeOut) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(Store.BANK) }
    // Null: the first currency offered for the account.
    var ccy by rememberSaveable { mutableStateOf<String?>(null) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    // The reason Delete is refused: the message's resource id (null: no refusal).
    var deleteRefusal by rememberSaveable { mutableStateOf<Int?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    // A refusal of Delete describes the move as it was; a change of the form clears it.
    LaunchedEffect(outMode, amountText, from, ccy) { deleteRefusal = null }

    LaunchedEffect(moveId) {
        if (moveId == null) return@LaunchedEffect
        // Null: the move is gone, so the page closes.
        val move = repository.getPotMove(moveId)
        if (move == null) {
            onDone()
            return@LaunchedEffect
        }
        original = move
        if (!prefilled) {
            outMode = move.cents < 0L
            amountText = amountInputText(abs(move.cents), move.currency)
            from = move.store
            ccy = move.currency
            dateEpochDay = move.date.toEpochDay()
            prefilled = true
        }
    }

    val pot = pots.orEmpty().firstOrNull { it.id == potId }
    val loaded = partsOrNull != null && balancesOrNull != null && listed != null && pots != null &&
        (moveId == null || original != null)
    val parts = partsOrNull.orEmpty()
    val balances = balancesOrNull.orEmpty()
    val stored = original
    // The figures before this move: a stored move is taken out of the parts.
    val before = if (stored != null) parts + PotPart(stored.potId, stored.store, stored.currency, -stored.cents) else parts
    val myParts = parts.filter { it.potId == potId }

    // The accounts offered: open ones to add to; where the pot holds money to take out of. A stored move keeps its own.
    val candidates = (if (outMode) myParts.filter { it.cents > 0L }.map { it.store } else accounts.filter { !it.closed }.map { it.store }) +
        listOfNotNull(stored?.store)
    val options = accounts.map { it.store }.distinct().filter { it in candidates }
    val store = if (from in options) from else options.firstOrNull() ?: from
    fun codesOf(s: Store): List<String> {
        val own = if (outMode) myParts.filter { it.store == s }.map { it.currency } else listed?.get(s) ?: listOf(mainCode)
        return (own + listOfNotNull(stored?.takeIf { it.store == s }?.currency)).distinct()
    }
    val codes = codesOf(store)
    val code = ccy?.takeIf { it in codes } ?: codes.firstOrNull() ?: mainCode

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val cents = parseAmountToCents(amountText)
    val decimalsError = isWholeCurrency(code) && hasDecimalPart(amountText)
    val amountError = amountText.isNotBlank() && cents == null && !decimalsError
    val signed = cents?.let { if (outMode) -it else it }
    val move = if (signed != null && signed != 0L && !decimalsError && options.isNotEmpty()) {
        PotMoveEntity(id = moveId ?: 0L, potId = potId, date = date, cents = signed, store = store, currency = code)
    } else {
        null
    }
    val problem: PotProblem? = if (loaded && move != null) potMoveProblem(balances, parts, stored, move) else null
    val ready = loaded && move != null && problem == null && (moveId == null || stored != null)

    val balance = balances[store]?.get(code) ?: 0L
    val setAside = setAsideCents(before, store, code)
    val heldHere = potPartCents(before, potId, store, code)
    val where = storeLabel(store, accounts, short = true)

    val once = rememberWriteOnce()

    fun save() {
        val m = move ?: return
        // A refused move keeps the page open; the reason is the problem line, which the database flows update.
        once.launch(refused = {}) {
            if (moveId == null) repository.addPotMove(m) else repository.updatePotMove(m)
            onDone()
        }
    }

    // Delete asks first; a refused delete shows its reason at once, without the question.
    fun askDelete(old: PotMoveEntity) {
        // Deleting an add whose money left the pot is refused as a pot refusal; deleting a take-out needs free money back in the account.
        val refusal = potMoveProblem(balances, parts, old, null)
        if (refusal != null) {
            deleteRefusal = when (refusal) {
                PotProblem.NOT_ENOUGH_IN_POT -> R.string.pot_delete_refused
                PotProblem.NOT_ENOUGH_FREE -> R.string.pot_error_free
            }
        } else {
            showDeleteConfirm = true
        }
    }

    fun delete(old: PotMoveEntity) {
        once.launch(refused = { deleteRefusal = R.string.pot_delete_refused }) {
            repository.deletePotMove(old.id)
            onDone()
        }
    }

    val labels = options.map { storeLabel(it, accounts, short = true) }
    val selectedStore = options.indexOf(store)
    val dateText = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = pot?.name.orEmpty(), onBack = onDone)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Segmented(
                options = listOf(stringResource(R.string.pot_switch_add), stringResource(R.string.pot_take_out)),
                selected = if (outMode) 1 else 0,
                onSelect = { outMode = it == 1 },
                modifier = Modifier.screenPadding().padding(top = 16.dp),
            )
            Text(
                stringResource(R.string.edit_amount_label, currencySymbol(code)),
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
                    textStyle = MaterialTheme.typography.displayLarge.copy(color = t.textPrimary, fontFeatureSettings = "tnum"),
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
            if (loaded && options.isNotEmpty()) {
                val line = if (outMode) {
                    stringResource(R.string.pot_held_in, where, formatCents(heldHere, currency = code))
                } else {
                    stringResource(R.string.pot_free_in, where, formatCents(freeCents(balance, setAside), currency = code))
                }
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp),
                )
            }
            val reason = when (problem) {
                PotProblem.NOT_ENOUGH_FREE -> R.string.pot_error_free
                PotProblem.NOT_ENOUGH_IN_POT -> R.string.pot_error_held
                null -> null
            }
            if (reason != null) {
                Text(
                    stringResource(reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.screenPadding().padding(top = 4.dp),
                )
            }

            SectionHeader(stringResource(R.string.edit_account))
            if (options.isNotEmpty()) {
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    Segmented(
                        options = labels,
                        selected = selectedStore,
                        onSelect = { index ->
                            from = options[index]
                            ccy = null
                        },
                    )
                }
            }
            if (codes.size > 1) {
                Box(Modifier.screenPadding().fillMaxWidth().padding(top = 4.dp)) {
                    Segmented(
                        options = codes,
                        selected = codes.indexOf(code),
                        onSelect = { index -> ccy = codes[index] },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            ValueRow(
                label = stringResource(R.string.edit_date),
                value = dateText,
                onClick = { showDatePicker = true },
                chevron = true,
            )
            deleteRefusal?.let { refusal ->
                Text(
                    stringResource(refusal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.screenPadding().padding(top = 16.dp),
                )
            }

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
                if (stored != null) {
                    PillButton(
                        text = stringResource(R.string.edit_delete),
                        onClick = { askDelete(stored) },
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && stored != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.edit_delete_title)) },
            text = { Text(stringResource(R.string.edit_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    if (showDeleteConfirm) {
                        showDeleteConfirm = false
                        delete(stored)
                    }
                }) { Text(stringResource(R.string.edit_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.edit_cancel)) }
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
}
