package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.ValueRow
import java.time.LocalDate

/**
 * The Summary tab: spent or earned by category for a month or a year, in one donut and legend.
 * [earned] picks the kind; the period stays when it changes. Spent also lists the payment methods.
 */
@Composable
fun SummaryScreen(
    repository: AccountingRepository,
    period: BreakdownPeriod,
    earned: Boolean,
    onEarned: (Boolean) -> Unit,
    onOpenEntries: (CategoryEntriesTarget) -> Unit,
    onOpenMovements: (MovementsTarget) -> Unit,
    budgetsOn: Boolean = false,
    onShowTour: (() -> Unit)? = null,
) {
    CategoryBreakdownScreen(
        repository = repository,
        kind = if (earned) CategoryKind.INCOME else CategoryKind.EXPENSE,
        period = period,
        onOpenEntries = onOpenEntries,
        titleRes = R.string.summary_title,
        centerRes = if (earned) R.string.earned_label else R.string.spent_label,
        otherRes = if (earned) R.string.earnings_other else R.string.spending_other,
        emptyRes = if (earned) R.string.earnings_empty else R.string.spending_empty,
        trailing = {
            // ScreenTitle ends its slot 12 dp from the edge; the chips keep the 24 dp page margin.
            Segmented(
                options = listOf(stringResource(R.string.spent_label), stringResource(R.string.earned_label)),
                selected = if (earned) 1 else 0,
                onSelect = { onEarned(it == 1) },
                modifier = Modifier.padding(end = 12.dp).tourTarget(TourKeys.SUMMARY_KIND),
            )
        },
        footer = if (earned) null else { range ->
            Column(Modifier.fillMaxWidth().tourTarget(TourKeys.SUMMARY_METHODS)) {
                PaymentMethodSection(repository, range, period, onOpenMovements)
            }
        },
        // Budgets are a month's figure: the Spent side only, and not in Year mode.
        budgets = if (!budgetsOn || earned || period.yearly) null else { range -> BudgetSection(repository, range) },
        onShowTour = onShowTour,
    )
}

/** "Budgets" under the legend: one row per budgeted expense category, the most of its budget used first. Nothing when none has a budget. */
@Composable
private fun BudgetSection(repository: AccountingRepository, range: ClosedRange<LocalDate>) {
    val categories by remember { repository.observeCategories(CategoryKind.EXPENSE) }.collectAsState(initial = null)
    val totals by remember(range) { repository.observeTotalsByCategory(range.start, range.endInclusive) }
        .collectAsState(initial = null)
    val usage = budgetUsageOf(totals ?: return, categories ?: return)
    if (usage.isEmpty()) return
    // The tour's budgets stop targets this section only while it has rows.
    Column(Modifier.fillMaxWidth().tourTarget(TourKeys.SUMMARY_BUDGETS)) {
        SectionHeader(stringResource(R.string.budgets_section))
        usage.forEach { BudgetRow(it) }
    }
}

/** Name, "€spent of €budget", a thin bar (spent over budget, capped at full), then "€x left" or "€x over" in the error colour. */
@Composable
private fun BudgetRow(usage: BudgetUsage) {
    val t = appColors()
    val over = usage.spentCents > usage.budgetCents
    val note = if (over) {
        stringResource(R.string.budgets_over, formatCents(usage.spentCents - usage.budgetCents))
    } else {
        stringResource(R.string.budgets_left, formatCents(usage.budgetCents - usage.spentCents))
    }
    val fraction = (usage.spentCents.toFloat() / usage.budgetCents).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                categoryLabel(usage.category),
                style = MaterialTheme.typography.bodyLarge,
                color = t.textPrimary,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(
                stringResource(R.string.budgets_spent_of, formatCents(usage.spentCents), formatCents(usage.budgetCents)),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = t.textSecondary,
            )
        }
        Box(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(t.separator),
        ) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(t.barPair[1]))
        }
        Text(
            note,
            style = MaterialTheme.typography.bodySmall,
            color = if (over) MaterialTheme.colorScheme.error else t.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** "By payment method": the rows of the period's spending; a row opens its expenses. Nothing shows until totals and accounts load. */
@Composable
private fun PaymentMethodSection(
    repository: AccountingRepository,
    range: ClosedRange<LocalDate>,
    period: BreakdownPeriod,
    onOpenMovements: (MovementsTarget) -> Unit,
) {
    // Null until loaded: the rows stay away instead of showing a false zero.
    val storeTotals by remember(range) { repository.observeTotalsByStoreMethod(range.start, range.endInclusive) }
        .collectAsState(initial = null)
    val accounts by remember { repository.observeAccounts() }.collectAsState(initial = null)
    val subtitle = if (period.yearly) period.year.toString() else monthLabel(period.month)
    val totalLabel = stringResource(R.string.entries_total)
    SectionHeader(stringResource(R.string.by_payment_method))
    val totals = storeTotals ?: return
    val loaded = accounts ?: return
    paymentBuckets(totals, loaded).forEach { (bucket, total) ->
        val name = bucketName(bucket, loaded)
        val methods = listOfNotNull(bucket.method)
        ValueRow(
            label = name,
            value = formatCents(total),
            onClick = {
                onOpenMovements(
                    MovementsTarget(name, subtitle, range.start, range.endInclusive, bucket.store, true, methods, totalLabel),
                )
            },
        )
    }
}

@Composable
private fun bucketName(bucket: PaymentBucket, accounts: List<AccountEntity>): String = when (bucket.method) {
    PaymentMethod.DIRECT -> stringResource(R.string.payment_bank_direct)
    PaymentMethod.CREDIT_CARD -> stringResource(R.string.payment_credit_card)
    PaymentMethod.CORPORATE_CARD -> stringResource(R.string.payment_corporate_card)
    null -> storeLabel(bucket.store, accounts)
}
