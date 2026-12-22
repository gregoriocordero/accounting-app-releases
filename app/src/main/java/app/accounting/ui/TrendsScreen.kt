package app.accounting.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.rotate
import app.accounting.ui.components.ChevronRightIcon
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.CardTotals
import app.accounting.data.CategoryEntity
import app.accounting.data.CategoryPeriodTotal
import app.accounting.data.PeriodTotals
import app.accounting.data.savedCents
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.ui.charts.BarChart
import app.accounting.ui.charts.BarGroup
import app.accounting.ui.charts.ChartStyle
import app.accounting.ui.charts.BarSeries
import app.accounting.ui.components.BarChartIcon
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.FormField
import app.accounting.ui.components.IconSegmented
import app.accounting.ui.components.LineChartIcon
import app.accounting.ui.components.ScreenTitle
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.tapHaptics
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.horizontalSwipe
import app.accounting.ui.components.slideTransform
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private const val PREFS = "trends"
private const val KEY_LINES = "lines"

/** Lines stop at the current month in the current year; every other chart shows all its groups. */
internal fun lineEndIndex(yearly: Boolean, year: Int, today: LocalDate): Int =
    if (!yearly && year == today.year) today.monthValue - 1 else Int.MAX_VALUE

/** Dates of one chart group: month [period] of [year], or the whole year [period] when [yearly]. */
internal fun trendPeriodRange(yearly: Boolean, year: Int, period: Int): ClosedRange<LocalDate> =
    if (yearly) LocalDate.of(period, 1, 1)..LocalDate.of(period, 12, 31)
    else YearMonth.of(year, period).let { it.atDay(1)..it.atEndOfMonth() }

/** Title of the movements list of one chart group: the year, or the month name and year. */
internal fun trendPeriodTitle(yearly: Boolean, year: Int, period: Int): String =
    if (yearly) period.toString() else monthLabel(YearMonth.of(year, period))

/**
 * Monthly or yearly, account (null store: every account), cards view, year and the category of the By category chart
 * (0 = none chosen yet: the expense with the most spending in the year, else the first category of the dropdown).
 * AppShell keeps it while a movements list is open.
 */
class TrendsState(
    yearly: Boolean = false,
    store: Store? = null,
    cards: Boolean = false,
    year: Int = LocalDate.now().year,
    categoryId: Long = 0L,
) {
    var yearly by mutableStateOf(yearly)
    var store by mutableStateOf(store)
    var cards by mutableStateOf(cards)
    var year by mutableStateOf(year)
    var categoryId by mutableStateOf(categoryId)

    /** Back to the values of a new state: Month, all accounts, no cards, this year, no category chosen. */
    fun reset() {
        val fresh = TrendsState()
        yearly = fresh.yearly
        store = fresh.store
        cards = fresh.cards
        year = fresh.year
        categoryId = fresh.categoryId
    }

    companion object {
        // The account key is saved as text: "" is every account.
        val Saver = listSaver<TrendsState, Any>(
            save = { listOf(it.yearly, it.store?.name.orEmpty(), it.cards, it.year, it.categoryId) },
            restore = {
                TrendsState(
                    yearly = it[0] as Boolean,
                    store = (it[1] as String).takeIf { key -> key.isNotEmpty() }?.let { key -> Store(key) },
                    cards = it[2] as Boolean,
                    year = it[3] as Int,
                    categoryId = it[4] as Long,
                )
            },
        )
    }
}

/** What a chart's data was loaded for: its period, account (ledger; null is every account) or cards, and category (category chart). */
private data class ChartTag(
    val yearly: Boolean,
    val year: Int,
    val store: Store? = null,
    val cards: Boolean = false,
    val category: CategoryEntity? = null,
)

@Composable
fun TrendsScreen(
    repository: AccountingRepository,
    state: TrendsState = rememberSaveable(saver = TrendsState.Saver) { TrendsState() },
    onOpenMovements: (MovementsTarget) -> Unit = {},
    onOpenCategoryEntries: (CategoryEntriesTarget, BreakdownPeriod) -> Unit = { _, _ -> },
    // The help button opens the tour of this tab; no button when null.
    onShowTour: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var lines by remember { mutableStateOf(prefs.getBoolean(KEY_LINES, false)) }
    val style = if (lines) ChartStyle.LINES else ChartStyle.BARS

    val years by remember { repository.observeYears() }.collectAsState(initial = emptyList())
    // Null until loaded: no account is judged gone before the accounts are known. Until then the chips use startingAccounts.
    val accounts by remember { repository.observeAccounts() }.collectAsState(initial = null)
    val loadedAccounts = accounts ?: startingAccounts
    LaunchedEffect(accounts) {
        val known = accounts ?: return@LaunchedEffect
        val chosen = state.store
        if (chosen != null && known.none { it.store == chosen }) state.store = null
    }

    val allLabel = stringResource(R.string.trends_all)
    val cardsLabel = stringResource(R.string.trends_cards)
    // Chip and chart names of the accounts, short as in the chips.
    val accountNames = loadedAccounts.associate { it.store to storeLabel(it.store, loadedAccounts, short = true) }
    // Segments: All, one per account (closed ones too), then Cards. Until the accounts load, only All and Cards.
    val segmentLabels = listOf(allLabel) + loadedAccounts.map { accountNames.getValue(it.store) } + cardsLabel
    val selectedSegment = when {
        state.cards -> segmentLabels.lastIndex
        state.store == null -> 0
        else -> loadedAccounts.indexOfFirst { it.store == state.store }.let { if (it < 0) -1 else it + 1 }
    }

    // The year selector sits in the title row for the monthly view. A swipe on that row uses the same bounds as the arrows.
    val canPrevYear = state.year > (years.firstOrNull() ?: state.year)
    val canNextYear = state.year < (years.lastOrNull() ?: state.year)
    val yearSelector: @Composable () -> Unit = {
        YearSelector(state.year, onChange = { state.year = it }, canPrev = canPrevYear, canNext = canNextYear)
    }
    val barsLabel = stringResource(R.string.trends_bars)
    val linesLabel = stringResource(R.string.trends_lines)

    // A swipe anywhere on the monthly page steps the year with the same bounds as the arrows; the yearly view has none.
    Column(
        Modifier.fillMaxSize().then(
            if (state.yearly) Modifier else Modifier.horizontalSwipe(
                onSwipeLeft = { if (canNextYear) state.year += 1 },
                onSwipeRight = { if (canPrevYear) state.year -= 1 },
            ),
        ),
    ) {
        ScreenTitle(
            stringResource(R.string.trends_title),
            trailing = if (state.yearly) null else yearSelector,
            onHelp = onShowTour, helpModifier = Modifier.tourTarget(TourKeys.TRENDS_HELP),
        )
        val scroll = rememberScrollState()
        ScrollToTopOnReset { scroll.animateScrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 24.dp)) {
            Spacer(Modifier.height(8.dp))
            FlowRow(Modifier.screenPadding().fillMaxWidth().tourTarget(TourKeys.TRENDS_VIEW), horizontalArrangement = Arrangement.SpaceBetween) {
                Segmented(
                    options = listOf(stringResource(R.string.tab_month), stringResource(R.string.tab_year)),
                    selected = if (state.yearly) 1 else 0,
                    onSelect = { state.yearly = it == 1 },
                )
                IconSegmented(
                    icons = listOf(BarChartIcon, LineChartIcon),
                    labels = listOf(barsLabel, linesLabel),
                    selected = if (lines) 1 else 0,
                    onSelect = {
                        lines = it == 1
                        prefs.edit().putBoolean(KEY_LINES, lines).apply()
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            Segmented(
                options = segmentLabels,
                selected = selectedSegment,
                onSelect = { i ->
                    when (i) {
                        0 -> { state.store = null; state.cards = false }
                        segmentLabels.lastIndex -> state.cards = true
                        else -> { state.store = loadedAccounts[i - 1].store; state.cards = false }
                    }
                },
                modifier = Modifier.screenPadding().tourTarget(TourKeys.TRENDS_ACCOUNTS),
            )
            // A change of year slides only the charts and the By category section below; the header rows stay put.
            AnimatedContent(
                targetState = state.year,
                modifier = Modifier.clipToBounds(),
                transitionSpec = { slideTransform(targetState > initialState) using SizeTransform(clip = true) },
            ) { shownYear ->
                TrendsCharts(repository, state, shownYear, accounts, style, onOpenMovements, onOpenCategoryEntries)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrendsCharts(
    repository: AccountingRepository,
    state: TrendsState,
    year: Int,
    accounts: List<AccountEntity>?,
    style: ChartStyle,
    onOpenMovements: (MovementsTarget) -> Unit,
    onOpenCategoryEntries: (CategoryEntriesTarget, BreakdownPeriod) -> Unit,
) {
    val today = LocalDate.now()
    val loadedAccounts = accounts ?: startingAccounts
    val isCards = state.cards

    // Each list is tagged with the period and account it was loaded for. While new data loads, the old list keeps
    // its own tag, so its name, title and target stay those of the old data.
    val viewTag = ChartTag(state.yearly, year, state.store, state.cards)
    val ledgerState by remember(viewTag) {
        when {
            isCards -> flowOf(viewTag to emptyList<PeriodTotals>())
            viewTag.yearly -> repository.observeYearlyLedger(viewTag.store).map { viewTag to it }
            else -> repository.observeMonthlyLedger(viewTag.year, viewTag.store).map { viewTag to it }
        }
    }.collectAsState(initial = null)
    val cardsState by remember(viewTag) {
        when {
            !isCards -> flowOf(viewTag to emptyList<CardTotals>())
            viewTag.yearly -> repository.observeYearlyCardSpending().map { viewTag to it }
            else -> repository.observeMonthlyCardSpending(viewTag.year).map { viewTag to it }
        }
    }.collectAsState(initial = null)
    // Only the data of the view on screen: the other view's list is never drawn.
    val ledgerShown = ledgerState?.takeIf { !it.first.cards }
    val cardsShown = cardsState?.takeIf { it.first.cards }
    // The charts wait for the accounts too: their names come from them.
    val chartsReady = accounts != null && (if (isCards) cardsShown != null else ledgerShown != null)
    val (ledgerTag, ledger) = ledgerShown ?: (viewTag to emptyList<PeriodTotals>())
    val (cardsTag, cards) = cardsShown ?: (viewTag to emptyList<CardTotals>())

    // By category: the dropdown lists expenses, then income, each sorted by name. Nothing chosen means the expense
    // with the most spending in the year shown, else the first one.
    val categories by remember { repository.observeCategories() }.collectAsState(initial = emptyList())
    val categoryNames = categories.associate { it.id to categoryLabel(it) }
    val expenseCategories = categories.filter { it.kind == CategoryKind.EXPENSE }.sortedBy { categoryNames[it.id].orEmpty() }
    val incomeCategories = categories.filter { it.kind == CategoryKind.INCOME }.sortedBy { categoryNames[it.id].orEmpty() }
    val yearSpend by remember(year) {
        repository.observeTotalsByCategory(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }.collectAsState(initial = emptyList())
    val spendByCategory = yearSpend.associate { it.categoryId to it.total }
    val topSpend = expenseCategories.maxByOrNull { spendByCategory[it.id] ?: 0L }?.takeIf { (spendByCategory[it.id] ?: 0L) > 0L }
    val chosen = (expenseCategories + incomeCategories).let { all ->
        all.firstOrNull { it.id == state.categoryId } ?: topSpend ?: all.firstOrNull()
    }
    // The category chart is tagged with the category it was loaded for, like the others.
    val categoryTag = ChartTag(state.yearly, year, category = chosen)
    val categoryState by remember(categoryTag) {
        val category = categoryTag.category
        if (category == null) {
            flowOf<Pair<ChartTag, List<CategoryPeriodTotal>>?>(null)
        } else {
            repository.observeCategoryTrend(category.id, categoryTag.yearly, categoryTag.year).map { categoryTag to it }
        }
    }.collectAsState(initial = null)

    val allLabel = stringResource(R.string.trends_all)
    val cardsLabel = stringResource(R.string.trends_cards)
    // Chip and chart names of the accounts, short as in the chips.
    val accountNames = loadedAccounts.associate { it.store to storeLabel(it.store, loadedAccounts, short = true) }

    fun accountName(store: Store?): String = if (store == null) allLabel else accountNames[store].orEmpty()
    val seeMovements = stringResource(R.string.trends_see_movements)
    val movementsChange = stringResource(R.string.movements_change)
    val spentLabel = stringResource(R.string.spent_label)
    // Targets of a chart group (its period number): the account's rows, or the card spending of the group.
    val accountTarget = { tag: ChartTag, period: Int ->
        val range = trendPeriodRange(tag.yearly, tag.year, period)
        MovementsTarget(
            trendPeriodTitle(tag.yearly, tag.year, period), accountName(tag.store),
            range.start, range.endInclusive, tag.store, false, emptyList(), movementsChange,
        )
    }
    val cardsTarget = { tag: ChartTag, period: Int ->
        val range = trendPeriodRange(tag.yearly, tag.year, period)
        MovementsTarget(
            trendPeriodTitle(tag.yearly, tag.year, period), cardsLabel,
            range.start, range.endInclusive, null, true,
            listOf(PaymentMethod.CREDIT_CARD, PaymentMethod.CORPORATE_CARD), spentLabel,
        )
    }

    val colors = appColors()
    val hasData = if (isCards) {
        hasAnyValue(cards.flatMap { listOf(it.creditCardCents, it.corporateCardCents) })
    } else {
        hasAnyValue(ledger.flatMap { listOf(it.earnedCents, it.spentCents, it.endBalanceCents) })
    }

    Column(Modifier.fillMaxWidth()) {
        if (!chartsReady) {
            // The view's first data is still loading: no chart and no empty text yet.
        } else if (!hasData) {
            EmptyState(stringResource(R.string.trends_empty))
        } else if (isCards) {
            Spacer(Modifier.height(16.dp))
            BarChart(
                groups = cards.map {
                    BarGroup(
                        trendGroupLabel(it.period, cardsTag.yearly),
                        listOf(it.creditCardCents, it.corporateCardCents),
                        trendGroupName(it.period, cardsTag.yearly, cardsTag.year),
                    )
                },
                series = listOf(
                    BarSeries(stringResource(R.string.payment_credit_card), colors.barPair[0]),
                    BarSeries(stringResource(R.string.payment_corporate_card), colors.barPair[1]),
                ),
                formatValue = { formatCents(it) },
                title = stringResource(R.string.trends_cards_header),
                modifier = Modifier.screenPadding(),
                style = style,
                lastPointIndex = lineEndIndex(cardsTag.yearly, cardsTag.year, today),
                openLabel = seeMovements,
                onOpen = { i -> onOpenMovements(cardsTarget(cardsTag, cards[i].period)) },
            )
        } else {
            Spacer(Modifier.height(16.dp))
            BarChart(
                groups = ledger.map { BarGroup(trendGroupLabel(it.period, ledgerTag.yearly), listOf(it.endBalanceCents), trendGroupName(it.period, ledgerTag.yearly, ledgerTag.year)) },
                series = listOf(BarSeries(stringResource(R.string.trends_balance), colors.barPair[0])),
                formatValue = { formatCents(it) },
                title = stringResource(R.string.trends_balance),
                modifier = Modifier.screenPadding().tourTarget(TourKeys.TRENDS_CHART),
                style = style,
                lastPointIndex = lineEndIndex(ledgerTag.yearly, ledgerTag.year, today),
                openLabel = seeMovements,
                onOpen = { i -> onOpenMovements(accountTarget(ledgerTag, ledger[i].period)) },
            )
            Spacer(Modifier.height(40.dp))
            BarChart(
                groups = ledger.map {
                    BarGroup(trendGroupLabel(it.period, ledgerTag.yearly), listOf(it.earnedCents, it.spentCents), trendGroupName(it.period, ledgerTag.yearly, ledgerTag.year))
                },
                series = listOf(
                    BarSeries(stringResource(R.string.earned_label), colors.barPair[0]),
                    BarSeries(stringResource(R.string.spent_label), colors.barPair[1]),
                ),
                formatValue = { formatCents(it) },
                title = stringResource(R.string.trends_flow),
                modifier = Modifier.screenPadding(),
                style = style,
                lastPointIndex = lineEndIndex(ledgerTag.yearly, ledgerTag.year, today),
                openLabel = seeMovements,
                onOpen = { i -> onOpenMovements(accountTarget(ledgerTag, ledger[i].period)) },
            )
            Spacer(Modifier.height(40.dp))
            BarChart(
                groups = ledger.map { BarGroup(trendGroupLabel(it.period, ledgerTag.yearly), listOf(it.savedCents()), trendGroupName(it.period, ledgerTag.yearly, ledgerTag.year)) },
                series = listOf(BarSeries(stringResource(R.string.trends_saved), colors.barPair[0])),
                formatValue = { formatCents(it) },
                title = stringResource(R.string.trends_saved),
                modifier = Modifier.screenPadding(),
                style = style,
                lastPointIndex = lineEndIndex(ledgerTag.yearly, ledgerTag.year, today),
                openLabel = seeMovements,
                onOpen = { i -> onOpenMovements(accountTarget(ledgerTag, ledger[i].period)) },
            )
        }

        if (chosen != null) {
            SectionHeader(stringResource(R.string.trends_by_category))
            var menuOpen by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = menuOpen,
                onExpandedChange = { menuOpen = it },
                modifier = Modifier.screenPadding().tourTarget(TourKeys.TRENDS_CATEGORY),
            ) {
                FormField(
                    value = categoryNames[chosen.id].orEmpty(),
                    onValueChange = {},
                    label = stringResource(R.string.trends_category),
                    readOnly = true,
                    trailingIcon = {
                        Icon(
                            ChevronRightIcon, contentDescription = null, tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp).rotate(if (menuOpen) 270f else 90f),
                        )
                    },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier.tapHaptics(),
                ) {
                    if (expenseCategories.isNotEmpty()) {
                        Text(
                            stringResource(R.string.spending_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    expenseCategories.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(categoryNames[c.id].orEmpty()) },
                            onClick = { state.categoryId = c.id; menuOpen = false },
                        )
                    }
                    if (incomeCategories.isNotEmpty()) {
                        Text(
                            stringResource(R.string.earnings_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    incomeCategories.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(categoryNames[c.id].orEmpty()) },
                            onClick = { state.categoryId = c.id; menuOpen = false },
                        )
                    }
                }
            }
            // The chart keeps the category, name and period it was loaded for until the new ones arrive.
            categoryState?.let { (tag, categoryTotals) ->
                val category = tag.category ?: return@let
                val categoryName = categoryLabel(category)
                if (!hasAnyValue(categoryTotals.map { it.totalCents })) {
                    EmptyState(stringResource(R.string.trends_category_empty))
                } else {
                    Spacer(Modifier.height(16.dp))
                    BarChart(
                        groups = categoryTotals.map {
                            BarGroup(trendGroupLabel(it.period, tag.yearly), listOf(it.totalCents), trendGroupName(it.period, tag.yearly, tag.year))
                        },
                        series = listOf(
                            BarSeries(categoryName, if (category.kind == CategoryKind.INCOME) colors.barPair[0] else colors.barPair[1]),
                        ),
                        formatValue = { formatCents(it) },
                        title = categoryName,
                        modifier = Modifier.screenPadding(),
                        style = style,
                        lastPointIndex = lineEndIndex(tag.yearly, tag.year, today),
                        openLabel = seeMovements,
                        onOpen = { i ->
                            val period = categoryTotals[i].period
                            val yearly = tag.yearly
                            onOpenCategoryEntries(
                                CategoryEntriesTarget(category.kind, categoryName, listOf(category.id)),
                                BreakdownPeriod(
                                    yearly = yearly,
                                    month = YearMonth.of(if (yearly) period else tag.year, if (yearly) 1 else period),
                                    year = if (yearly) period else tag.year,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Group label: narrow month name (J, F, ...) for monthly, the year for yearly. */
internal fun trendGroupLabel(period: Int, yearly: Boolean, locale: Locale = Locale.getDefault()): String =
    if (yearly) period.toString() else Month.of(period).getDisplayName(TextStyle.NARROW, locale)

/** Period name in a chart header: the year, or the short month ("Dec"; the year is in the title row). */
internal fun trendGroupName(period: Int, yearly: Boolean, year: Int): String =
    if (yearly) period.toString() else shortMonthName(YearMonth.of(year, period))

/** True when any value is non-zero; an all-zero chart is shown as empty. */
internal fun hasAnyValue(values: Iterable<Long>): Boolean = values.any { it != 0L }

private fun shortMonthName(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(java.time.format.DateTimeFormatter.ofPattern("LLL", locale)).replaceFirstChar { it.uppercaseChar() }
