package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotEntity
import app.accounting.data.PotPart
import app.accounting.data.freeCents
import app.accounting.data.setAsideCents
import app.accounting.data.uncoveredCents
import app.accounting.ui.charts.DonutChart
import app.accounting.ui.charts.DonutSlice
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
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToLong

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

/** One row of an account's donut legend: a pot ([potId] set), "Other pots" ([potId] null, not [free]) or Free ([free]). */
internal data class PotRow(val potId: Long?, val label: String, val cents: Long, val color: Color, val free: Boolean = false)

/** What an account's donut shows: its currency, the centre total, the legend rows and the currencies whose set-aside money the balance no longer covers. */
internal data class AccountPots(val currency: String, val centreCents: Long, val rows: List<PotRow>, val uncovered: List<Pair<String, Long>>)

/** [cents] of [code] in the main currency at its newest rate; null without a rate. Zero is zero. */
internal fun mainValueOf(cents: Long, code: String, main: String, latest: Map<String, Double>): Long? = when {
    code == main -> cents
    cents == 0L -> 0L
    else -> latest[code]?.let { (cents * it).roundToLong() }
}

/**
 * Legend rows of a donut: pots by value, largest first, then Free. Zero and negative values are left out. At most five pot
 * rows: with more than five pots the largest four stay and the rest form "Other pots", the fifth. Pot rows take [colors] in
 * order, "Other pots" the fifth colour, Free [freeColor].
 */
internal fun potRows(
    pots: List<Pair<Long, Long>>,
    names: Map<Long, String>,
    freeValue: Long,
    otherLabel: String,
    freeLabel: String,
    colors: List<Color>,
    freeColor: Color,
): List<PotRow> {
    val sorted = pots.filter { it.second > 0 }.sortedByDescending { it.second }
    val named = sorted.take(if (sorted.size > 5) 4 else 5)
    val rest = sorted.drop(named.size)
    val rows = named.mapIndexed { i, (id, cents) -> PotRow(id, names[id].orEmpty(), cents, colors[i]) } +
        listOfNotNull(
            if (rest.isEmpty()) null else PotRow(null, otherLabel, rest.sumOf { it.second }, colors[named.size]),
            if (freeValue > 0) PotRow(null, freeLabel, freeValue, freeColor, free = true) else null,
        )
    return rows
}

/**
 * The donut of one whole account, or null when no pot holds money there (or no row has a value). [codes] are the account's
 * currencies as Home lists them. One currency: its own amounts. Several: main-currency values at the newest rate, a currency
 * without a rate left out. Free is the balance not set aside, per currency.
 */
internal fun accountPots(
    store: Store,
    codes: List<String>,
    balances: Map<String, Long>,
    parts: List<PotPart>,
    names: Map<Long, String>,
    main: String,
    latest: Map<String, Double>,
    otherLabel: String,
    freeLabel: String,
    colors: List<Color>,
    freeColor: Color,
): AccountPots? {
    val mine = parts.filter { it.store == store && it.cents != 0L }
    if (mine.isEmpty()) return null
    val single = codes.size == 1
    val currency = if (single) codes.single() else main
    // A value in the shown currency; another currency than the one shown (single) is not shown at all.
    fun shown(cents: Long, code: String): Long? =
        if (single) cents.takeIf { code == currency } ?: 0L else mainValueOf(cents, code, main, latest)
    val currencies = (codes + mine.map { it.currency }).distinct()
    val setAside = currencies.associateWith { setAsideCents(mine, store, it) }
    val free = currencies.sumOf { c -> shown(freeCents(balances[c] ?: 0L, setAside.getValue(c)), c) ?: 0L }
    val uncovered = currencies.mapNotNull { c ->
        uncoveredCents(balances[c] ?: 0L, setAside.getValue(c)).takeIf { it > 0 }?.let { c to it }
    }
    val potValues = mine.groupBy { it.potId }.map { (id, ps) -> id to ps.sumOf { shown(it.cents, it.currency) ?: 0L } }
    val rows = potRows(potValues, names, free, otherLabel, freeLabel, colors, freeColor)
    if (rows.isEmpty()) return null
    val centre = if (single) balances[currency] ?: 0L else codes.sumOf { shown(balances[it] ?: 0L, it) ?: 0L }
    return AccountPots(currency, centre, rows, uncovered)
}

/** Donut, legend and the not-covered lines of a whole account with money set aside: the top of its activity. */
@Composable
private fun AccountPotsChart(pots: AccountPots, accountName: String, centreTop: String, supporting: String?, onOpenPot: (Long) -> Unit) {
    val total = pots.rows.sumOf { it.cents }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DonutChart(
            slices = pots.rows.map { DonutSlice(it.label, it.cents, it.color) },
            centerTop = centreTop,
            centerValue = formatCents(pots.centreCents, currency = pots.currency),
            centerCents = pots.centreCents,
            currency = pots.currency,
        )
        Spacer(Modifier.height(24.dp))
        // The account's line under its hero on other pages: the amount of each currency, the main value, missing rates.
        supporting?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = appColors().textSecondary,
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
        }
        Column(Modifier.fillMaxWidth()) {
            pots.rows.forEach { row ->
                SliceRow(
                    DonutSlice(row.label, row.cents, row.color),
                    total,
                    onClick = row.potId?.let { id -> { onOpenPot(id) } },
                    currency = pots.currency,
                )
            }
        }
        pots.uncovered.forEach { (code, cents) ->
            Text(
                stringResource(R.string.pot_uncovered, accountName, formatCents(cents, currency = code)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }
}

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
    /** Pots are shown: a whole account with money set aside opens with its donut. Unused until the pots screens land. */
    potsOn: Boolean = false,
    /** Opens a pot from the account's donut legend. */
    onOpenPot: (Long) -> Unit = {},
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
    // Null until loaded: with pots on, a whole account waits for them (the values of several currencies need both).
    val latestOrNull by remember { repository.observeLatestRates() }.collectAsState(initial = null)
    val listedOrNull by remember { repository.observeAccountCurrencies() }.collectAsState(initial = null)
    val latest = latestOrNull ?: emptyMap()
    val listedCurrencies = listedOrNull ?: emptyMap()
    // Pot names and parts are read only with the Pots tab on, so a page with pots off reads nothing new.
    val potsOrNull by remember(potsOn) { if (potsOn) repository.observePots() else flowOf(emptyList<PotEntity>()) }.collectAsState(initial = null)
    val partsOrNull by remember(potsOn) { if (potsOn) repository.observePotParts() else flowOf(emptyList<PotPart>()) }.collectAsState(initial = null)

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
    // While pots load, neither the hero nor the chart shows: the page never shows one and then swaps it for the other.
    val potsLoading = potsOn && wholeAccount &&
        (potsOrNull == null || partsOrNull == null || currencyBalances == null || latestOrNull == null || listedOrNull == null)
    val donut = if (potsOn && wholeAccount && !potsLoading && store != null) {
        val balances = currencyBalances.orEmpty()[store].orEmpty()
        accountPots(
            store = store,
            codes = ((listedCurrencies[store] ?: listOf(mainCurrencyCode)) + balances.keys).distinct(),
            balances = balances,
            parts = partsOrNull.orEmpty(),
            names = potsOrNull.orEmpty().associate { it.id to it.name },
            main = mainCurrencyCode,
            latest = latest,
            otherLabel = stringResource(R.string.pot_other),
            freeLabel = stringResource(R.string.pot_free),
            colors = appColors().donutSeries,
            freeColor = appColors().donutOther,
        )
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
        if (!potsLoading && donut == null) {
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
        }
        perCurrency.forEach { (code, group) ->
            ValueRow(
                label = code,
                value = formatCents(movementsTotal(group.map { it.copy(amountCents = it.nativeCents ?: it.amountCents) }, target.expensesOnly), currency = code),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            donut?.let { pots ->
                item(key = "pots-chart") { AccountPotsChart(pots, target.title, target.totalLabel, homeLine?.supporting, onOpenPot) }
            }
            // The activity waits while pots load, so the chart is the first item laid out (not inserted above rows already shown).
            if (!potsLoading) {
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
}
