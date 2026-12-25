package app.accounting.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.model.CategoryKind
import app.accounting.ui.charts.DonutChart
import app.accounting.ui.charts.DonutSlice
import app.accounting.ui.charts.donutSlices
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.horizontalSwipe
import app.accounting.ui.components.ScreenTitle
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.ValueRow
import androidx.compose.runtime.saveable.listSaver
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

/** Month or year mode and the selected period of a breakdown tab. AppShell keeps it while a category is open. */
class BreakdownPeriod(
    yearly: Boolean = false,
    month: YearMonth = YearMonth.now(),
    year: Int = LocalDate.now().year,
) {
    var yearly by mutableStateOf(yearly)
    var month by mutableStateOf(month)
    var year by mutableStateOf(year)

    /** Back to the values of a new period: Month, this month, this year. */
    fun reset() {
        val fresh = BreakdownPeriod()
        yearly = fresh.yearly
        month = fresh.month
        year = fresh.year
    }

    companion object {
        val Saver = listSaver<BreakdownPeriod, Any>(
            save = { listOf(it.yearly, it.month.toString(), it.year) },
            restore = { BreakdownPeriod(it[0] as Boolean, YearMonth.parse(it[1] as String), it[2] as Int) },
        )
    }
}

/** Legend slices shown at most; the categories beyond the first (slices - 1) form one "other" slice. */
private const val LEGEND_SLICES = 6

/** Categories behind each legend slice, in slice order: the last one is the grouped "other" when there is one. */
internal fun legendGroups(rows: List<Pair<CategoryEntity, Long>>): List<List<CategoryEntity>> {
    val keep = LEGEND_SLICES - 1
    val named = rows.take(keep).map { listOf(it.first) }
    return if (rows.size > keep) named + listOf(rows.drop(keep).map { it.first }) else named
}

/**
 * Donut and legend of one kind of row (spent or earned) per category, by month or by year.
 * Tapping a legend row calls [onOpenEntries] with that row's categories. [trailing] goes in the title row.
 * [footer] adds a section under the legend; it is shown only when the period has rows.
 * [budgets] adds a section under the legend or the empty text, whether or not the period has rows.
 */
@Composable
fun CategoryBreakdownScreen(
    repository: AccountingRepository,
    kind: CategoryKind,
    period: BreakdownPeriod,
    titleRes: Int,
    centerRes: Int,
    otherRes: Int,
    emptyRes: Int,
    onOpenEntries: (CategoryEntriesTarget) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    footer: (@Composable (ClosedRange<LocalDate>) -> Unit)? = null,
    budgets: (@Composable (ClosedRange<LocalDate>) -> Unit)? = null,
    onShowTour: (() -> Unit)? = null,
) {
    CategoryBreakdownPage(repository, kind, period, titleRes, centerRes, otherRes, emptyRes, onOpenEntries, trailing, footer, budgets, onShowTour)
}

@Composable
private fun CategoryBreakdownPage(
    repository: AccountingRepository,
    kind: CategoryKind,
    period: BreakdownPeriod,
    titleRes: Int,
    centerRes: Int,
    otherRes: Int,
    emptyRes: Int,
    onOpenEntries: (CategoryEntriesTarget) -> Unit,
    trailing: (@Composable () -> Unit)?,
    footer: (@Composable (ClosedRange<LocalDate>) -> Unit)?,
    budgets: (@Composable (ClosedRange<LocalDate>) -> Unit)?,
    onShowTour: (() -> Unit)?,
) {
    val range = spendingRange(period.yearly, period.month, period.year)
    val from = range.start
    val to = range.endInclusive

    // Each list is tagged with the kind it was loaded for, so a switch between spent and earned never shows the other kind.
    // A new period keeps the previous rows until the new ones arrive (collectAsState keeps the last value).
    val totalsState by remember(kind, from, to) {
        val totals = if (kind == CategoryKind.INCOME) {
            repository.observeIncomeTotalsByCategory(from, to)
        } else {
            repository.observeTotalsByCategory(from, to)
        }
        totals.map { kind to it }
    }.collectAsState(initial = null)
    val categoriesState by remember(kind) { repository.observeCategories(kind).map { kind to it } }
        .collectAsState(initial = null)
    val categoryTotals = totalsState?.takeIf { it.first == kind }?.second
    val categories = categoriesState?.takeIf { it.first == kind }?.second
    val loaded = categoryTotals != null && categories != null

    val total = categoryTotals.orEmpty().sumOf { it.total }
    val rows = categoryRowsOf(categoryTotals.orEmpty(), categories.orEmpty())
    val slices = donutSlices(
        items = rows.map { (category, amount) -> categoryLabel(category) to amount },
        otherLabel = stringResource(otherRes),
        maxSlices = LEGEND_SLICES,
        colors = appColors().donutSeries,
        otherColor = appColors().donutOther,
    )
    val groups = legendGroups(rows)

    // A swipe anywhere on the page steps the period like the chevrons (one month or year). The scrolling
    // list sits inside, so its vertical drags are not swipes; a chart's own horizontal scroll takes its drag first.
    val stepPeriod = { delta: Int ->
        if (period.yearly) {
            period.year += delta
        } else {
            period.month = period.month.plusMonths(delta.toLong())
        }
    }
    Column(Modifier.fillMaxSize().horizontalSwipe(onSwipeLeft = { stepPeriod(1) }, onSwipeRight = { stepPeriod(-1) })) {
        ScreenTitle(
            stringResource(titleRes), trailing = trailing,
            onHelp = onShowTour, helpModifier = Modifier.tourTarget(TourKeys.SUMMARY_HELP),
        )
        val scroll = rememberScrollState()
        ScrollToTopOnReset { scroll.animateScrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).animateContentSize().padding(bottom = 24.dp)) {
            Spacer(Modifier.height(8.dp))
            // The period: Month or Year on the left, the selector on the right (it wraps when the width is short).
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp)
                    .tourTarget(TourKeys.SUMMARY_PERIOD),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center,
            ) {
                Segmented(
                    options = listOf(stringResource(R.string.tab_month), stringResource(R.string.tab_year)),
                    selected = if (period.yearly) 1 else 0,
                    onSelect = { period.yearly = it == 1 },
                )
                if (period.yearly) {
                    YearSelector(period.year, onChange = { period.year = it })
                } else {
                    MonthSelector(period.month, onChange = { period.month = it })
                }
            }
            // Nothing but the controls until the totals and categories of this kind have arrived. Until the new
            // period loads, the last figures stay (the flows keep their last value), so the page never blanks.
            if (loaded) {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp).tourTarget(TourKeys.SUMMARY_CHART), contentAlignment = Alignment.Center) {
                    DonutChart(
                        slices = slices,
                        centerTop = stringResource(centerRes),
                        centerValue = formatCents(total),
                        centerCents = total,
                    )
                }
                Spacer(Modifier.height(24.dp))
                if (rows.isEmpty()) {
                    EmptyState(stringResource(emptyRes))
                } else {
                    Column(Modifier.tourTarget(TourKeys.SUMMARY_LEGEND)) {
                        slices.forEachIndexed { i, slice ->
                            SliceRow(slice, total, onClick = {
                                onOpenEntries(CategoryEntriesTarget(kind, slice.label, groups[i].map { it.id }))
                            })
                        }
                    }
                    footer?.invoke(range)
                }
                budgets?.invoke(range)
            }
        }
    }
}

/** Legend row: swatch, category, amount and its share of [total] (e.g. "21%"). Tap opens its entries. */
@Composable
internal fun SliceRow(slice: DonutSlice, total: Long, onClick: (() -> Unit)? = null, currency: String = mainCurrencyCode) {
    ValueRow(
        label = slice.label,
        value = formatCents(slice.valueCents, currency = currency),
        valueNote = stringResource(R.string.percent, percent(slice.valueCents, total)),
        leadingSwatch = slice.color,
        onClick = onClick,
    )
}

/** Inclusive date range of the selected period: one month, or the whole calendar year. */
internal fun spendingRange(yearly: Boolean, month: YearMonth, year: Int): ClosedRange<LocalDate> =
    if (yearly) {
        LocalDate.of(year, 1, 1)..LocalDate.of(year, 12, 31)
    } else {
        month.atDay(1)..month.atEndOfMonth()
    }
