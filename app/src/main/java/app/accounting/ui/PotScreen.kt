package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.data.potPartCents
import app.accounting.data.setAsideCents
import app.accounting.data.uncoveredCents
import app.accounting.ui.components.EditIcon
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.Hint
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One line of a pot's activity: a move in or out, or an expense it paid (newest first, like the account's activity). */
private sealed interface PotActivity {
    val date: LocalDate
    val id: Long
    val key: String

    data class Moved(val move: PotMoveEntity) : PotActivity {
        override val date: LocalDate get() = move.date
        override val id: Long get() = move.id
        override val key: String get() = "m${move.id}"
    }

    data class Spent(val expense: ExpenseEntity) : PotActivity {
        override val date: LocalDate get() = expense.date
        override val id: Long get() = expense.id
        override val key: String get() = "e${expense.id}"
    }
}

/**
 * One pot: its money per account, the line for money not covered by the balance, and its activity, newest first. Its
 * edit icon renames or deletes it. A pot that is gone (deleted here) closes the page through [onBack], once.
 */
@Composable
fun PotScreen(
    repository: AccountingRepository,
    potId: Long,
    onBack: () -> Unit,
    onAddMoney: () -> Unit,
    onTakeOut: () -> Unit,
    onOpenMove: (Long) -> Unit,
    onOpenExpense: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val accounts = rememberAccounts(repository)
    // Null until the database answers; each figure waits for its flow.
    val pots by remember { repository.observePots() }.collectAsState(initial = null)
    val parts by remember { repository.observePotParts() }.collectAsState(initial = null)
    val moves by remember(potId) { repository.observePotMoves(potId) }.collectAsState(initial = null)
    val expenses by remember(potId) { repository.observePotExpenses(potId) }.collectAsState(initial = null)
    val balances by remember { repository.observeCurrencyBalances() }.collectAsState(initial = null)
    val latest by remember { repository.observeLatestRates() }.collectAsState(initial = null)
    val categories by remember { repository.observeCategories() }.collectAsState(initial = null)
    val pot = pots.orEmpty().firstOrNull { it.id == potId }
    val potGone = pots != null && pot == null
    LaunchedEffect(potGone) { if (potGone) onBack() }

    val loaded = pot != null && parts != null && moves != null && expenses != null && balances != null &&
        latest != null && categories != null
    val main = mainCurrencyCode
    val allParts = parts.orEmpty()
    val bal = balances.orEmpty()
    val rates = latest.orEmpty()
    val categoriesById = remember(categories) { categories.orEmpty().associateBy { it.id } }
    val myParts = allParts.filter { it.potId == potId }
    val held = myParts.sumOf { mainValueOf(it.cents, it.currency, main, rates) ?: 0L }
    val missing = myParts.map { it.currency }.distinct().filter { it != main && rates[it] == null }.sorted()
    val missingText = missing.map { stringResource(R.string.cur_no_rate, it) }.joinToString("\n")
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val activity = remember(moves, expenses) {
        (moves.orEmpty().map { PotActivity.Moved(it) } + expenses.orEmpty().map { PotActivity.Spent(it) })
            // Same day: expenses above moves (money is put in before it is spent), each kind newest first. The two
            // tables number their rows apart, so ids only compare within a kind.
            .sortedWith(compareByDescending<PotActivity> { it.date }.thenBy { it is PotActivity.Moved }.thenByDescending { it.id })
    }
    val groups = remember(activity) { activity.groupBy { it.date } }
    // Accounts and currencies of the pot's money, with the line for the money the balance no longer covers.
    val slots = myParts.map { it.store to it.currency }.distinct()
    val shortNames = accounts.associate { it.store to storeLabel(it.store, accounts, short = true) }
    val list = rememberLazyListState()
    var editOpen by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    ScrollToTopOnReset { list.animateScrollToItem(0) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(
            title = pot?.name.orEmpty(),
            onBack = onBack,
            trailing = {
                val edit = stringResource(R.string.pot_edit)
                Hint(edit) {
                    IconButton(onClick = { editOpen = true }) {
                        Icon(EditIcon, contentDescription = edit, tint = t.textPrimary)
                    }
                }
            },
        )
        LazyColumn(Modifier.weight(1f), state = list) {
            item {
                HeroAmount(
                    caption = stringResource(R.string.pot_balance),
                    amount = if (loaded) formatCents(held) else "",
                    modifier = Modifier.padding(vertical = 8.dp),
                    small = true,
                )
                if (loaded && missing.isNotEmpty()) {
                    Text(
                        missingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                    )
                }
            }
            if (loaded && slots.size > 1) {
                items(slots, key = { "${it.first.name}/${it.second}" }) { (store, code) ->
                    ValueRow(
                        label = shortNames[store].orEmpty(),
                        value = formatCents(potPartCents(allParts, potId, store, code), currency = code),
                    )
                }
            }
            if (loaded) {
                // Money the balance no longer covers, per account and currency where this pot holds money.
                val uncovered = slots.mapNotNull { (store, code) ->
                    val setAside = setAsideCents(allParts, store, code)
                    val cents = uncoveredCents(bal[store]?.get(code) ?: 0L, setAside)
                    if (cents > 0L) Triple(store, code, cents) else null
                }
                items(uncovered, key = { "u${it.first.name}/${it.second}" }) { (store, code, cents) ->
                    Text(
                        stringResource(R.string.pot_uncovered, shortNames[store].orEmpty(), formatCents(cents, currency = code)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.screenPadding().padding(bottom = 8.dp),
                    )
                }
            }
            if (loaded && activity.isEmpty()) {
                item { EmptyState(stringResource(R.string.pot_activity_empty)) }
            }
            if (loaded) {
                groups.forEach { (day, rows) ->
                    item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is PotActivity.Moved -> {
                                val m = row.move
                                ValueRow(
                                    label = if (m.cents > 0L) {
                                        stringResource(R.string.pot_move_added, shortNames[m.store].orEmpty())
                                    } else {
                                        stringResource(R.string.pot_move_taken, shortNames[m.store].orEmpty())
                                    },
                                    value = formatSignedCents(m.cents, m.currency),
                                    onClick = { onOpenMove(m.id) },
                                )
                            }
                            is PotActivity.Spent -> {
                                val e = row.expense
                                val code = e.currency ?: main
                                val covered = e.potCents ?: 0L
                                val native = e.nativeCents ?: e.amountCents
                                val category = categoriesById[e.categoryId]?.let { categoryLabel(it) }
                                val label = e.description.ifBlank { category ?: stringResource(R.string.no_description) }
                                val partOf = if (covered < native) {
                                    stringResource(R.string.pot_part_of, formatCents(covered, currency = code), formatCents(native, currency = code))
                                } else {
                                    null
                                }
                                ValueRow(
                                    label = label,
                                    value = formatSignedCents(-covered, code),
                                    supporting = listOfNotNull(
                                        category.takeIf { e.description.isNotBlank() },
                                        partOf,
                                        shortNames[e.store],
                                    ).joinToString(" · ").ifEmpty { null },
                                    onClick = { onOpenExpense(e.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.screenPadding().fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(text = stringResource(R.string.pot_add), onClick = onAddMoney, modifier = Modifier.fillMaxWidth())
            PillButton(
                text = stringResource(R.string.pot_take_out),
                onClick = onTakeOut,
                primary = false,
                enabled = loaded && myParts.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (editOpen && pot != null) {
        PotNameDialog(
            title = stringResource(R.string.pot_edit),
            initial = pot.name,
            taken = pots.orEmpty().filter { it.id != potId }.map { it.name },
            onSave = { name ->
                // A second tap finds the dialog closed: one rename only.
                if (editOpen) {
                    editOpen = false
                    scope.launch { repository.renamePot(potId, name) }
                }
            },
            onDismiss = { editOpen = false },
            onDelete = {
                editOpen = false
                confirmDelete = true
            },
        )
    }
    if (confirmDelete && pot != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.pot_delete_title, pot.name)) },
            text = { Text(stringResource(R.string.pot_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        // A second tap finds the dialog closed: the pot is deleted once.
                        if (confirmDelete) {
                            confirmDelete = false
                            // The page closes itself once the pot is gone from the flows (see LaunchedEffect above).
                            scope.launch { repository.deletePot(potId) }
                        }
                    },
                ) { Text(stringResource(R.string.pot_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }
}
