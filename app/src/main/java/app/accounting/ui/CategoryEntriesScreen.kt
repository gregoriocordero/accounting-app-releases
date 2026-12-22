package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.model.CategoryKind
import app.accounting.model.TxKind
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A legend row opened from a breakdown tab: its kind, its title, and the categories whose entries it lists. */
data class CategoryEntriesTarget(val kind: CategoryKind, val title: String, val categoryIds: List<Long>)

/**
 * The entries of one legend row for the period the tab shows (month or year), newest first, with their total.
 * Tapping an entry calls [onOpenEntry] with its id. The sale gains of the Investment income row are listed
 * too (tapping one calls [onOpenTrade] with the trade id). For one expense category and [budgetsOn], a row under
 * the total shows its monthly budget and opens [BudgetEditor] to change it.
 */
@Composable
fun CategoryEntriesScreen(
    repository: AccountingRepository,
    target: CategoryEntriesTarget,
    period: BreakdownPeriod,
    onBack: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenTrade: (Long) -> Unit,
    budgetsOn: Boolean = false,
) {
    val t = appColors()
    val range = spendingRange(period.yearly, period.month, period.year)
    val txKind = if (target.kind == CategoryKind.INCOME) TxKind.INCOME else TxKind.EXPENSE
    // Null until loaded: the total and the empty text wait for both flows.
    val rowsOrNull by remember(target, range) {
        repository.observeEntries(txKind, range.start, range.endInclusive, target.categoryIds)
    }.collectAsState(initial = null)
    val gainsOrNull by remember(target, range) {
        repository.observeGainEntries(range.start, range.endInclusive, target.categoryIds)
    }.collectAsState(initial = null)
    val loaded = rowsOrNull != null && gainsOrNull != null
    val rows = rowsOrNull.orEmpty()
    val gains = gainsOrNull.orEmpty()
    val accounts = rememberAccounts(repository)
    val categories by remember { repository.observeCategories() }.collectAsState(initial = emptyList())
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    var editingBudget by rememberSaveable { mutableStateOf(false) }
    // Top level, not inside the budget row's if: the write must outlive the dialog that closes after it.
    val scope = rememberCoroutineScope()
    // The budget row is for one expense category only: a single id on the Expense side.
    val budgetCategory = target.categoryIds.singleOrNull()
        ?.takeIf { budgetsOn && target.kind == CategoryKind.EXPENSE }
        ?.let { categoriesById[it] }

    val total = rows.sumOf { it.amountCents } + gains.sumOf { it.gain.gainCents }
    // Days newest first; each day lists its rows, then its sale gains.
    val days = remember(rows, gains) { (rows.map { it.date } + gains.map { it.gain.date }).distinct().sortedDescending() }
    val rowsByDay = remember(rows) { rows.groupBy { it.date } }
    val gainsByDay = remember(gains) { gains.groupBy { it.gain.date } }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val periodText = if (period.yearly) period.year.toString() else monthLabel(period.month)

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = target.title, onBack = onBack, subtitle = periodText)
        HeroAmount(
            caption = stringResource(R.string.entries_total),
            amount = if (loaded) formatCents(total) else "",
            modifier = Modifier.padding(vertical = 8.dp),
            small = true,
        )
        if (budgetCategory != null) {
            ValueRow(
                label = stringResource(R.string.budgets_monthly),
                value = budgetCategory.budgetCents?.let { formatCents(it) }.orEmpty(),
                supporting = if (budgetCategory.budgetCents == null) stringResource(R.string.budgets_no_budget) else null,
                chevron = true,
                onClick = { editingBudget = true },
            )
        }
        if (editingBudget && budgetCategory != null) {
            BudgetEditor(repository, budgetCategory, scope, onDismiss = { editingBudget = false })
        }
        LazyColumn(Modifier.weight(1f)) {
            if (loaded && days.isEmpty()) {
                item { EmptyState(stringResource(R.string.entries_empty)) }
            }
            days.forEach { day ->
                item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                items(rowsByDay[day].orEmpty(), key = { "e${it.id}" }) { e ->
                    ActivityRow(e, categoriesById[e.categoryId]?.let { categoryLabel(it) }, onOpenEntry, accounts)
                }
                items(gainsByDay[day].orEmpty(), key = { "g${it.gain.tradeId}" }) { g ->
                    ValueRow(
                        label = stringResource(
                            if (g.gain.gainCents < 0) R.string.gain_sale_loss else R.string.gain_sale_gain,
                            g.gain.ticker,
                        ),
                        value = formatCents(g.gain.gainCents),
                        onClick = { onOpenTrade(g.gain.tradeId) },
                    )
                }
            }
        }
    }
}
