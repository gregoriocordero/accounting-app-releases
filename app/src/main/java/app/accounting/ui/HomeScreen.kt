package app.accounting.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.model.PortfolioTotals
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.Hint
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.commonLabelSize
import app.accounting.ui.components.SettingsIcon
import app.accounting.ui.components.HelpIcon
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

@Composable
fun HomeScreen(
    repository: AccountingRepository,
    onAddExpense: () -> Unit,
    onAddEarning: () -> Unit,
    onAddTransfer: () -> Unit,
    onAddTrade: () -> Unit,
    onOpenInvestments: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMovements: (MovementsTarget) -> Unit,
    showInvestments: Boolean = true,
    // The help button opens the tour of this tab; no button when null.
    onShowTour: (() -> Unit)? = null,
) {
    val accounts = rememberAccounts(repository)
    // Null until the database answers: the figures stay blank instead of showing a false zero.
    val currencyBalances by remember { repository.observeCurrencyBalances() }.collectAsState(initial = null)
    val total by remember { repository.observeTotalBalance() }.collectAsState(initial = null)
    val latest by remember { repository.observeLatestRates() }.collectAsState(initial = emptyMap())
    val ratesDate by remember { repository.observeRatesDate() }.collectAsState(initial = null)
    val listedCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())
    val portfolio by remember { repository.observePortfolioTotals() }.collectAsState(initial = null)
    val loaded = currencyBalances != null && total != null
    val balances = currencyBalances.orEmpty()
    val main = mainCurrencyCode
    val balanceLabel = stringResource(R.string.movements_balance)
    // A closed account is listed only while one of its balances is not zero; before the balances load, the open ones.
    val shown = accounts.filter { !it.closed || (loaded && balances[it.store].orEmpty().values.any { v -> v != 0L }) }
    // The rates note shows only when a currency other than the main one is in use, so a main-currency Home is unchanged.
    val foreignInUse = (listedCurrencies.values.flatten() + balances.values.flatMap { it.keys }).any { it != main }
    val ratesFormat = DateTimeFormatter.ofPattern(stringResource(R.string.cur_rates_date_pattern), Locale.getDefault())
    val ratesLines = buildList {
        ratesDate?.let { add(stringResource(R.string.cur_rates_date, it.format(ratesFormat))) }
        total?.missing?.sorted()?.forEach { add(stringResource(R.string.cur_no_rate, it)) }
    }

    val earning = stringResource(R.string.home_earning)
    val transfer = stringResource(R.string.home_transfer)
    val trade = stringResource(R.string.home_trade)
    val earningName = stringResource(R.string.home_add_earning)
    val transferName = stringResource(R.string.transfer_title_add)
    val tradeName = stringResource(R.string.inv_add_trade)
    val quiet = if (showInvestments) listOf(earning, transfer, trade) else listOf(earning, transfer)

    Column(Modifier.fillMaxSize()) {
        val scroll = rememberScrollState()
        ScrollToTopOnReset { scroll.animateScrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onShowTour != null) {
                        val help = stringResource(R.string.tour_tab_open)
                        Hint(help) {
                            IconButton(onClick = onShowTour, modifier = Modifier.size(48.dp).tourTarget(TourKeys.HOME_HELP)) {
                                Icon(
                                    HelpIcon,
                                    contentDescription = help,
                                    tint = appColors().textPrimary,
                                )
                            }
                        }
                    }
                    val settings = stringResource(R.string.tab_settings)
                    Hint(settings) {
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp).tourTarget(TourKeys.HOME_SETTINGS)) {
                            Icon(
                                SettingsIcon,
                                contentDescription = settings,
                                tint = appColors().textPrimary,
                            )
                        }
                    }
                }
            }
            // Landscape phones have little height: the gap is small on wide screens.
            BoxWithConstraints { Spacer(Modifier.height(if (maxWidth >= 600.dp) 8.dp else 56.dp)) }
            Column(Modifier.fillMaxWidth().tourTarget(TourKeys.HOME_ACCOUNTS)) {
                HeroAmount(
                    caption = stringResource(R.string.home_total),
                    amount = if (loaded) formatCents(total?.cents ?: 0L) else "",
                )
                if (foreignInUse && ratesLines.isNotEmpty()) {
                    Text(
                        ratesLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors().textSecondary,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp),
                    )
                }
                Spacer(Modifier.height(32.dp))
                shown.forEach { account ->
                    val store = account.store
                    val label = storeLabel(store, accounts)
                    val line = if (loaded) {
                        accountLine(balances[store].orEmpty(), ((listedCurrencies[store] ?: listOf(main)) + balances[store].orEmpty().keys).distinct(), main, latest)
                    } else {
                        AccountLine("", null)
                    }
                    ValueRow(
                        label = label,
                        value = line.value,
                        supporting = line.supporting,
                        // One description with the name, the total and the amounts, for TalkBack.
                        modifier = Modifier.semantics {
                            contentDescription = listOfNotNull(label, line.value, line.supporting).joinToString(", ")
                        },
                        onClick = {
                            onOpenMovements(
                                MovementsTarget(label, "", MovementsTarget.FIRST_DAY, MovementsTarget.LAST_DAY, store, false, emptyList(), balanceLabel),
                            )
                        },
                    )
                }
                if (showInvestments) {
                    ValueRow(
                        label = stringResource(R.string.home_investments),
                        value = portfolio?.let { investmentsValue(it) }.orEmpty(),
                        onClick = onOpenInvestments,
                    )
                }
            }
        }
        // Fixed at the bottom. Wide screens (landscape) put all buttons in one row; the width is the screen's, before the margins.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).tourTarget(TourKeys.HOME_BUTTONS)) {
            val expense = stringResource(R.string.add_expense)
            val wide = maxWidth >= 600.dp
            val n = quiet.size
            // Width left for the label of one quiet button: the screen less the side padding and gaps, shared as the layout shares it.
            val cell = if (wide) {
                (maxWidth - 48.dp - 12.dp * n) / (n + 2) - 16.dp
            } else {
                (maxWidth - 48.dp - 4.dp * (n - 1)) / n - 16.dp
            }
            val labelSize = commonLabelSize(quiet, MaterialTheme.typography.titleMedium, cell)
            if (wide) {
                Row(Modifier.screenPadding().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(expense, onAddExpense, Modifier.weight(2f).tourTarget(TourKeys.HOME_ADD_EXPENSE))
                    QuietButton(earning, earningName, labelSize, onAddEarning, Modifier.weight(1f))
                    QuietButton(transfer, transferName, labelSize, onAddTransfer, Modifier.weight(1f))
                    if (showInvestments) QuietButton(trade, tradeName, labelSize, onAddTrade, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.screenPadding().fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(expense, onAddExpense, Modifier.fillMaxWidth().tourTarget(TourKeys.HOME_ADD_EXPENSE))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        QuietButton(earning, earningName, labelSize, onAddEarning, Modifier.weight(1f))
                        QuietButton(transfer, transferName, labelSize, onAddTransfer, Modifier.weight(1f))
                        if (showInvestments) QuietButton(trade, tradeName, labelSize, onAddTrade, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A quiet Home button whose content description is the full name ([description]), its label [text] may be short. */
@Composable
private fun QuietButton(
    text: String,
    description: String,
    fontSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    PillButton(
        text = text,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        primary = false,
        fontSize = fontSize,
    )
}

/** What an account row shows: its value, and the line under its name (converted amount, amounts per currency, missing rate). */
internal data class AccountLine(val value: String, val supporting: String?)

/**
 * The row of an account from its native balance per currency. Only the main currency: the amount, as before. One other
 * currency: its own amount, with the main-currency value under it. Several: the total in the main currency, with the
 * amount of each currency under it. A currency without a rate is left out of the total and named under it.
 */
@Composable
internal fun accountLine(native: Map<String, Long>, codes: List<String>, main: String, latest: Map<String, Double>): AccountLine {
    val others = codes.filter { it != main }
    if (others.isEmpty()) return AccountLine(formatCents(native[main] ?: 0L, currency = main), null)
    // The main-currency value of one currency, or null without a rate; zero stays zero.
    fun mainValue(code: String): Long? {
        val cents = native[code] ?: 0L
        return when {
            code == main -> cents
            cents == 0L -> 0L
            else -> latest[code]?.let { (cents * it).roundToLong() }
        }
    }
    val missing = codes.filter { mainValue(it) == null }
    val noRate = missing.map { stringResource(R.string.cur_no_rate, it) }
    if (codes.size == 1) {
        val code = codes.single()
        val converted = mainValue(code)
        val approx = converted?.let { stringResource(R.string.cur_approx, formatCents(it)) }
        return AccountLine(formatCents(native[code] ?: 0L, currency = code), (listOfNotNull(approx) + noRate).joinToString("\n").ifEmpty { null })
    }
    val amounts = codes.joinToString(" · ") { formatCents(native[it] ?: 0L, currency = it) }
    val total = codes.sumOf { mainValue(it) ?: 0L }
    return AccountLine(formatCents(total), (listOf(amounts) + noRate).joinToString("\n"))
}

/** Market value of priced open holdings plus cost of unpriced ones; null when nothing is open. */
internal fun investmentsValue(totals: PortfolioTotals): String? =
    if (totals.openCostCents > 0L) formatCents(totals.marketValueCents + totals.unpricedCostCents) else null
