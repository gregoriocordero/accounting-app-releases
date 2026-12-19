package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The rows behind a total: [store] null means every store; [expensesOnly] keeps spending rows (refunds included);
 * an empty [methods] means every payment method. The page total is the spending of the rows when [expensesOnly],
 * else their signed balance change. [subtitle] is blank when there is none.
 */
data class MovementsTarget(
    val title: String,
    val subtitle: String,
    val from: LocalDate,
    val to: LocalDate,
    val store: Store?,
    val expensesOnly: Boolean,
    val methods: List<PaymentMethod>,
    val totalLabel: String,
) {
    companion object {
        /** Bounds for "all dates": dates are stored as ISO text, so these compare correctly. */
        val FIRST_DAY: LocalDate = LocalDate.of(1900, 1, 1)
        val LAST_DAY: LocalDate = LocalDate.of(9999, 12, 31)
        val NONE = MovementsTarget("", "", FIRST_DAY, LAST_DAY, null, false, emptyList(), "")
        val Saver = listSaver<MovementsTarget, String>(
            save = {
                listOf(
                    it.title,
                    it.subtitle,
                    it.from.toString(),
                    it.to.toString(),
                    it.store?.name.orEmpty(),
                    it.expensesOnly.toString(),
                    it.methods.joinToString(",") { m -> m.name },
                    it.totalLabel,
                )
            },
            restore = {
                MovementsTarget(
                    title = it[0],
                    subtitle = it[1],
                    from = LocalDate.parse(it[2]),
                    to = LocalDate.parse(it[3]),
                    store = it[4].takeIf { s -> s.isNotEmpty() }?.let { s -> Store(s) },
                    expensesOnly = it[5].toBoolean(),
                    methods = it[6].split(',').filter { s -> s.isNotEmpty() }.map { s -> PaymentMethod.valueOf(s) },
                    totalLabel = it[7],
                )
            },
        )
    }
}

/** Total of a movements page: spending (refunds lower it) when [expensesOnly], else the signed balance change. */
internal fun movementsTotal(rows: List<ExpenseEntity>, expensesOnly: Boolean): Long =
    if (expensesOnly) rows.sumOf { it.amountCents }
    else rows.sumOf { if (it.kind == TxKind.EXPENSE) -it.amountCents else it.amountCents }

/**
 * The rows behind one total (see [MovementsTarget]), newest first, with the page total. Tapping a row calls
 * [onOpen] with its id. Categories label the rows as in the category entries list.
 */
@Composable
fun MovementsScreen(
    repository: AccountingRepository,
    target: MovementsTarget,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val t = appColors()
    // Null until loaded: the total and the empty text wait for the rows, and transfer rows for their accounts and other account.
    val rowsOrNull by remember(target) {
        repository.observeMovements(target.from, target.to, target.store, target.expensesOnly, target.methods)
    }.collectAsState(initial = null)
    val accountsOrNull by remember { repository.observeAccounts() }.collectAsState(initial = null)
    val peersOrNull by remember { repository.observeTransferPeers() }.collectAsState(initial = null)
    val loaded = rowsOrNull != null && accountsOrNull != null && peersOrNull != null
    val rows = if (loaded) rowsOrNull.orEmpty() else emptyList()
    val accounts = accountsOrNull.orEmpty()
    val peers = peersOrNull.orEmpty()
    val categories by remember { repository.observeCategories() }.collectAsState(initial = emptyList())
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val currencyBalances by remember { repository.observeCurrencyBalances() }.collectAsState(initial = null)
    val latest by remember { repository.observeLatestRates() }.collectAsState(initial = emptyMap())
    val listedCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())

    val total = movementsTotal(rows, target.expensesOnly)
    // Opened from a Home account row: the whole account, every movement. The hero is that row's value on Home.
    val store = target.store
    val wholeAccount = store != null && target.from == MovementsTarget.FIRST_DAY && target.to == MovementsTarget.LAST_DAY && !target.expensesOnly
    val homeLine = if (wholeAccount && store != null && currencyBalances != null) {
        val balances = currencyBalances.orEmpty()[store].orEmpty()
        accountLine(balances, ((listedCurrencies[store] ?: listOf(mainCurrencyCode)) + balances.keys).distinct(), mainCurrencyCode, latest)
    } else {
        null
    }
    // An account with another currency shows the sum of each currency under the total, in that currency (not on Home's account page).
    val perCurrency = if (!wholeAccount && target.store != null && rows.any { it.currency != null }) {
        rows.groupBy { it.currency ?: mainCurrencyCode }
    } else {
        emptyMap()
    }
    // groupBy keeps the newest-first order of the query, so days are newest first too.
    val groups = remember(rows) { rows.groupBy { it.date } }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = target.title, onBack = onBack, subtitle = target.subtitle.takeIf { it.isNotBlank() })
        HeroAmount(
            caption = target.totalLabel,
            amount = when {
                wholeAccount -> homeLine?.value.orEmpty()
                loaded -> formatCents(total)
                else -> ""
            },
            modifier = Modifier.padding(vertical = 8.dp),
            small = true,
        )
        homeLine?.supporting?.let { supporting ->
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
        }
        perCurrency.forEach { (code, group) ->
            ValueRow(
                label = code,
                value = formatCents(movementsTotal(group.map { it.copy(amountCents = it.nativeCents ?: it.amountCents) }, target.expensesOnly), currency = code),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            if (loaded && groups.isEmpty()) {
                item { EmptyState(stringResource(R.string.entries_empty)) }
            }
            groups.forEach { (day, dayRows) ->
                item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                items(dayRows, key = { it.id }) { e ->
                    ActivityRow(e, categoriesById[e.categoryId]?.let { categoryLabel(it) }, onOpen, accounts, peers[e.id])
                }
            }
        }
    }
}
