package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.ExchangeCash
import app.accounting.data.isGift
import app.accounting.market.MarketSymbols
import app.accounting.market.SymbolMatch
import app.accounting.market.searchSymbols
import app.accounting.market.defaultSymbol
import app.accounting.market.fetchPriceCents
import app.accounting.market.normalizeMarketSymbol
import app.accounting.market.quotePageUrl
import app.accounting.model.AssetClass
import app.accounting.model.CryptoCash
import app.accounting.model.Holding
import app.accounting.model.OtherInvestmentKind
import app.accounting.model.TradeSide
import app.accounting.model.otherInvestmentKind
import app.accounting.model.normalizeTicker
import app.accounting.model.otherInvestmentTotals
import app.accounting.model.portfolioTotals
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.FormField
import app.accounting.ui.components.Hint
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.RefreshIcon
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.ScreenTitle
import app.accounting.ui.components.ChevronRightIcon
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** Which value the hero figure shows. */
enum class HeroKind { MARKET_VALUE, MARKET_VALUE_PARTIAL, INVESTED }

/** The sub-tabs of the Investments tab: the stocks, or the crypto section. */
enum class InvestmentsSection { STOCKS, CRYPTO }

/**
 * Portfolio figures. [unrealizedCents] and [pricedCostCents] cover priced open holdings only;
 * [openCostCents] covers all open holdings.
 */
data class PortfolioSummary(
    val heroKind: HeroKind,
    val heroCents: Long,
    val openCostCents: Long,
    val pricedCostCents: Long,
    val unrealizedCents: Long?,
    val realizedCents: Long,
)

fun portfolioSummary(holdings: List<Holding>): PortfolioSummary {
    val totals = portfolioTotals(holdings)
    val priced = holdings.filter { it.quantity > 0.0 && it.marketValueCents != null }
    val kind = when {
        priced.isEmpty() -> HeroKind.INVESTED
        totals.hasUnpricedOpen -> HeroKind.MARKET_VALUE_PARTIAL
        else -> HeroKind.MARKET_VALUE
    }
    return PortfolioSummary(
        heroKind = kind,
        // Same figure as the Home row: unpriced open holdings count at cost.
        heroCents = totals.marketValueCents + totals.unpricedCostCents,
        openCostCents = totals.openCostCents,
        pricedCostCents = priced.sumOf { it.costCents },
        unrealizedCents = if (priced.isEmpty()) null else priced.sumOf { it.unrealizedGainCents ?: 0L },
        realizedCents = totals.realizedGainCents,
    )
}

/** Gain as percent of cost; null when the cost is not positive. */
fun gainPercent(gainCents: Long, costCents: Long): Double? =
    if (costCents <= 0L) null else gainCents * 100.0 / costCents

/** Average price per share in cents, rounded half up; null when the quantity is zero. */
fun perSharePriceCents(totalCents: Long, quantity: Double): Long? =
    if (quantity <= 0.0) null
    else BigDecimal.valueOf(totalCents).divide(BigDecimal.valueOf(quantity), 0, RoundingMode.HALF_UP).longValueExact()

/** Quantity with up to 8 decimals, "." or "," as decimal separator ([parseDecimalInput]); null if not positive. */
fun parseQuantity(text: String): Double? = parseDecimalInput(text, 8)?.toDouble()

fun formatQuantity(quantity: Double, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 8
        isGroupingUsed = false
    }.format(quantity)

/** Plural text of a quantity: "one" only for exactly 1.0, since Android plurals take an Int (0.05, 1.5 and 2 get "other"). */
fun quantityString(resources: Resources, id: Int, quantity: Double, vararg args: Any): String =
    resources.getQuantityString(id, if (quantity == 1.0) 1 else 2, *args)

/** Signed percent with one decimal, e.g. "+12.5%". */
fun formatPercent(percent: Double, locale: Locale = Locale.getDefault()): String =
    String.format(locale, "%+.1f%%", percent).replace('-', '−')

fun formatSignedCents(cents: Long, currency: String = mainCurrencyCode): String =
    (if (cents > 0) "+" else "") + formatCents(cents, currency = currency)

/** [text] with the main-currency value of a row in another currency ([currency] not null) in front of it. */
@Composable
internal fun withMainValue(currency: String?, mainCents: Long, text: String): String =
    listOfNotNull(
        currency?.let { stringResource(R.string.cur_approx, formatCents(mainCents)) },
        text.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")

/**
 * The line under the cash row: the amount of each currency when one that is not the main one is in use, else the
 * deposits and withdrawals when there is crypto data; a currency without a rate is named under it.
 */
@Composable
internal fun exchangeCashLine(cash: ExchangeCash, hasCrypto: Boolean, main: String): String? {
    val lines = mutableListOf<String>()
    val foreign = cash.byCurrency.keys.any { it != main }
    if (cash.byCurrency.size > 1 || foreign) {
        val order = cash.byCurrency.keys.sortedWith(compareBy({ it != main }, { it }))
        lines += order.joinToString(" · ") { formatCents(cash.byCurrency.getValue(it).cashCents, currency = it) }
    } else if (hasCrypto) {
        for ((code, c) in cash.byCurrency.ifEmpty { mapOf(main to CryptoCash(0, 0, 0, 0)) }) {
            lines += stringResource(R.string.inv_crypto_cash_detail, formatCents(c.depositedCents, currency = code), formatCents(c.withdrawnCents, currency = code))
        }
    }
    lines += cash.missing.sorted().map { stringResource(R.string.cur_no_rate, it) }
    return lines.joinToString("\n").ifEmpty { null }
}

@Composable
fun tradeSideLabel(side: TradeSide, gift: Boolean = false): String = stringResource(
    when {
        gift -> R.string.inv_gift
        side == TradeSide.BUY -> R.string.inv_buy
        else -> R.string.inv_sell
    },
)

@Composable
fun otherKindName(kind: OtherInvestmentKind): String = stringResource(
    when (kind) {
        OtherInvestmentKind.PENSION_FUND -> R.string.inv_other_pension
        OtherInvestmentKind.CRYPTO -> R.string.inv_other_crypto
        OtherInvestmentKind.OTHER_SECURITIES -> R.string.inv_other_securities
    },
)

@Composable
fun InvestmentsScreen(
    repository: AccountingRepository,
    onAddTrade: () -> Unit,
    onOpenTrade: (Long) -> Unit,
    onOpenStock: (String) -> Unit,
    onOpenOther: (OtherInvestmentKind) -> Unit,
    section: InvestmentsSection,
    onSection: (InvestmentsSection) -> Unit,
    onOpenCoin: (String) -> Unit = {},
    onOpenCryptoCash: () -> Unit = {},
    // Market prices setting: when on, the tab fetches prices on entry and on the Refresh button.
    marketPricesOn: Boolean = false,
    // True once per entry to the tab (AppShell decides): the tab then fetches, and calls onEntryFetch.
    fetchOnEntry: Boolean = false,
    onEntryFetch: () -> Unit = {},
    fetchPrices: suspend (Collection<String>) -> Map<String, Long?> = { fetchPriceCents(it, mainCurrencyCode) },
    // Yahoo symbol search for the tickers without a price (query, crypto) to matches; null when it fails.
    search: suspend (String, Boolean) -> List<SymbolMatch>? = { query, crypto -> searchSymbols(query, crypto) },
    // Kept by AppShell, so the line survives opening a stock page and Back.
    priceStatus: MutableState<PriceStatus?> = remember { mutableStateOf(null) },
    // The help button opens the tour of this tab; no button when null.
    onShowTour: (() -> Unit)? = null,
) {
    // Null until loaded: figures and the empty text wait for their flows. The other flows only fill lists.
    val holdingsOrNull by remember(repository) { repository.observeHoldings() }.collectAsState(initial = null)
    val tradesOrNull by remember(repository) { repository.observeTrades() }.collectAsState(initial = null)
    val otherRows by remember(repository) { repository.observeOtherInvestmentRows() }.collectAsState(initial = emptyList())
    val cryptoHoldingsOrNull by remember(repository) { repository.observeHoldings(AssetClass.CRYPTO) }.collectAsState(initial = null)
    val cryptoTrades by remember(repository) { repository.observeTrades(AssetClass.CRYPTO) }.collectAsState(initial = emptyList())
    val cryptoTransfers by remember(repository) { repository.observeCryptoTransfers() }.collectAsState(initial = emptyList())
    val exchangeOrNull by remember(repository) { repository.observeExchangeCash() }.collectAsState(initial = null)
    val holdings = holdingsOrNull.orEmpty()
    val trades = tradesOrNull.orEmpty()
    val cryptoHoldings = cryptoHoldingsOrNull.orEmpty()
    val stocksLoaded = holdingsOrNull != null && tradesOrNull != null
    val cryptoLoaded = cryptoHoldingsOrNull != null && exchangeOrNull != null

    val hasCrypto = cryptoTrades.isNotEmpty() || cryptoTransfers.isNotEmpty()
    // The bank rows that went to the exchange are the same money as the crypto deposits: hidden while crypto data exists.
    val otherTotals = otherInvestmentTotals(otherRows.map { it.description to it.amountCents })
        .filter { it.kind != OtherInvestmentKind.CRYPTO || !hasCrypto }
    val openCoins = cryptoHoldings.filter { it.quantity > 0.0 }
    val closedCoins = cryptoHoldings.filter { it.quantity <= 0.0 }
    // Crypto hero: the coins at the Stocks hero figure, plus the cash on the exchange.
    val cryptoSummary = portfolioSummary(cryptoHoldings)
    val cryptoHero = cryptoSummary.heroCents + (exchangeOrNull?.totalCents ?: 0L)
    val cryptoUnpriced = openCoins.any { it.marketValueCents == null }
    val summary = portfolioSummary(holdings)
    val open = holdings.filter { it.quantity > 0.0 }
    val closed = holdings.filter { it.quantity <= 0.0 }
    val heroCaption = stringResource(
        when (summary.heroKind) {
            HeroKind.MARKET_VALUE -> R.string.inv_hero_market_value
            HeroKind.MARKET_VALUE_PARTIAL -> R.string.inv_hero_partial
            HeroKind.INVESTED -> R.string.inv_hero_invested
        },
    )

    val crypto = section == InvestmentsSection.CRYPTO
    // Each sub-tab starts at its top, whatever the other one scrolled to.
    val scroll = rememberScrollState()
    LaunchedEffect(section) { scroll.scrollTo(0) }
    ScrollToTopOnReset { scroll.animateScrollTo(0) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fetching by remember { mutableStateOf(false) }
    var missingOpen by remember { mutableStateOf(false) }
    var searchFor by remember { mutableStateOf<Pair<String, AssetClass>?>(null) }
    // One fetch at a time: the refresh button is disabled while it runs.
    val refreshPrices = {
        if (!fetching) {
            fetching = true
            priceStatus.value = PriceStatus.Updating
            scope.launch {
                try {
                    val missing = updateMarketPrices(repository, context, fetchPrices)
                    priceStatus.value = if (missing.isEmpty()) PriceStatus.Updated else PriceStatus.Missing(missing)
                } catch (e: CancellationException) {
                    // The fetch stops when a page opens over the tab: no line stays on "Updating".
                    priceStatus.value = null
                    throw e
                } finally {
                    fetching = false
                }
            }
        }
    }
    // Not on every recomposition, nor when a page opened from the tab returns: AppShell sets fetchOnEntry once per entry.
    LaunchedEffect(fetchOnEntry) {
        if (fetchOnEntry) {
            onEntryFetch()
            refreshPrices()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(appColors().background)) {
        // Short windows (under 480 dp high, such as a tablet in split screen) have little height: the Add trade button then scrolls with the content instead of taking a fixed row.
        val shortScreen = maxHeight < 480.dp
        val addTrade: @Composable () -> Unit = {
            Column(Modifier.screenPadding().fillMaxWidth().padding(top = 16.dp, bottom = 24.dp)) {
                PillButton(
                    text = stringResource(R.string.inv_add_trade),
                    onClick = onAddTrade,
                    modifier = Modifier.fillMaxWidth().tourTarget(TourKeys.INV_ADD_TRADE),
                )
            }
        }
        Column(Modifier.fillMaxSize()) {
            // The title and the sub-tab switch stay on top while the section scrolls.
            ScreenTitle(
                stringResource(R.string.inv_title),
                onHelp = onShowTour, helpModifier = Modifier.tourTarget(TourKeys.INV_HELP),
                trailing = {
                    // ScreenTitle ends its slot 12 dp from the edge; the chips keep the 24 dp page margin.
                    Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (marketPricesOn) {
                            val refresh = stringResource(R.string.inv_refresh_prices)
                            Hint(refresh) {
                                IconButton(onClick = refreshPrices, enabled = !fetching, modifier = Modifier.size(48.dp).tourTarget(TourKeys.INV_REFRESH)) {
                                    Icon(
                                        RefreshIcon,
                                        contentDescription = refresh,
                                        tint = appColors().textPrimary,
                                    )
                                }
                            }
                        }
                        Segmented(
                            options = listOf(stringResource(R.string.inv_section_stocks), stringResource(R.string.inv_section_crypto)),
                            selected = section.ordinal,
                            onSelect = { onSection(InvestmentsSection.entries[it]) },
                            modifier = Modifier.tourTarget(TourKeys.INV_SECTION),
                        )
                    }
                },
            )
            priceStatus.value?.takeIf { marketPricesOn }?.let { status ->
                if (status is PriceStatus.Missing) {
                    // A tappable card, so users see that the missing tickers can be fixed.
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = appColors().fill,
                        modifier = Modifier.screenPadding().padding(top = 4.dp).fillMaxWidth().testTag("price-status")
                            .clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { missingOpen = true }
                            .tourTarget(TourKeys.INV_STATUS),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.inv_prices_missing, status.items.joinToString(", ") { it.first }),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = appColors().textPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.inv_prices_missing_action),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appColors().textSecondary,
                                )
                            }
                            Icon(ChevronRightIcon, contentDescription = null, tint = appColors().textSecondary)
                        }
                    }
                } else {
                    Text(
                        text = when (status) {
                            PriceStatus.Updating -> stringResource(R.string.inv_prices_updating)
                            else -> stringResource(R.string.inv_prices_updated)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors().textSecondary,
                        modifier = Modifier.screenPadding().padding(top = 4.dp).tourTarget(TourKeys.INV_STATUS),
                    )
                }
            }
            val missing = (priceStatus.value as? PriceStatus.Missing)?.items.orEmpty()
            if (missingOpen && missing.isNotEmpty()) {
                MissingPricesDialog(
                    items = missing,
                    onPick = { item ->
                        missingOpen = false
                        searchFor = item
                    },
                    onDismiss = { missingOpen = false },
                )
            }
            searchFor?.let { (ticker, asset) ->
                SymbolSearchDialog(
                    ticker = ticker,
                    asset = asset,
                    initialQuery = ticker,
                    search = search,
                    onPick = { match ->
                        MarketSymbols.set(context, ticker, normalizeMarketSymbol(match.symbol))
                        searchFor = null
                        refreshPrices()
                    },
                    onDismiss = { searchFor = null },
                )
            }
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                Spacer(Modifier.height(16.dp))
                if (!crypto) {
                    HeroAmount(
                        caption = heroCaption,
                        amount = if (stocksLoaded) formatCents(summary.heroCents) else "",
                        modifier = Modifier.tourTarget(TourKeys.INV_HERO),
                    )
                    if (stocksLoaded) PortfolioStats(summary, showInvested = summary.heroKind != HeroKind.INVESTED)

                    if (stocksLoaded && trades.isEmpty()) {
                        EmptyState(stringResource(R.string.inv_empty))
                    } else if (stocksLoaded) {
                        if (open.isNotEmpty()) {
                            SectionHeader(stringResource(R.string.inv_holdings))
                            open.forEach { h ->
                                ValueRow(
                                    label = h.ticker,
                                    supportingAnnotated = holdingListSupporting(h, R.plurals.inv_shares_short),
                                    value = formatCents(h.marketValueCents ?: h.costCents),
                                    onClick = { onOpenStock(h.ticker) },
                                )
                            }
                        }
                        if (closed.isNotEmpty()) {
                            SectionHeader(stringResource(R.string.inv_closed))
                            closed.forEach { h ->
                                ValueRow(
                                    label = h.ticker,
                                    supportingAnnotated = realizedSupporting(h),
                                    value = formatSignedCents(h.realizedGainCents),
                                    valueColor = appColors().gainColor(h.realizedGainCents.toDouble(), Color.Unspecified),
                                    onClick = { onOpenStock(h.ticker) },
                                )
                            }
                        }
                        SectionHeader(stringResource(R.string.inv_trades))
                        trades.forEach { t ->
                            ValueRow(
                                label = stringResource(R.string.inv_trade_label, tradeSideLabel(t.side, gift = t.isGift), t.ticker),
                                supporting = quantityString(
                                    LocalContext.current.resources,
                                    R.plurals.inv_trade_detail,
                                    t.quantity,
                                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(t.date),
                                    formatQuantity(t.quantity),
                                ).let { withMainValue(t.currency, t.amountCents, it) },
                                value = formatCents(t.nativeCents ?: t.amountCents, currency = t.currency ?: mainCurrencyCode),
                                onClick = { onOpenTrade(t.id) },
                            )
                        }
                    }
                }
                if (crypto) {
                    // Shown with zero figures too when there is no crypto data yet, so the user sees where to start.
                    HeroAmount(
                        caption = stringResource(if (cryptoUnpriced) R.string.inv_crypto_hero_partial else R.string.inv_crypto_hero),
                        amount = if (cryptoLoaded) formatCents(cryptoHero) else "",
                        modifier = Modifier.tourTarget(TourKeys.INV_HERO),
                    )
                    if (cryptoLoaded) PortfolioStats(cryptoSummary, showInvested = true)
                    SectionHeader(stringResource(R.string.inv_holdings))
                    openCoins.forEach { h ->
                        ValueRow(
                            label = h.ticker,
                            supportingAnnotated = holdingListSupporting(h, R.plurals.inv_coins_short),
                            value = formatCents(h.marketValueCents ?: h.costCents),
                            onClick = { onOpenCoin(h.ticker) },
                        )
                    }
                    ValueRow(
                        label = stringResource(R.string.inv_crypto_cash),
                        supporting = exchangeOrNull?.let { exchangeCashLine(it, hasCrypto, mainCurrencyCode) },
                        value = exchangeOrNull?.let { formatCents(it.totalCents) }.orEmpty(),
                        onClick = onOpenCryptoCash,
                    )
                    if (closedCoins.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.inv_closed))
                        closedCoins.forEach { h ->
                            ValueRow(
                                label = h.ticker,
                                supportingAnnotated = realizedSupporting(h),
                                value = formatSignedCents(h.realizedGainCents),
                                valueColor = appColors().gainColor(h.realizedGainCents.toDouble(), Color.Unspecified),
                                onClick = { onOpenCoin(h.ticker) },
                            )
                        }
                    }
                    if (cryptoTrades.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.inv_trades))
                        cryptoTrades.forEach { t ->
                            val perCoin = perSharePriceCents(t.nativeCents ?: t.amountCents, t.quantity)?.let { formatCents(it, currency = t.currency ?: mainCurrencyCode) } ?: ""
                            ValueRow(
                                label = stringResource(R.string.inv_trade_label, tradeSideLabel(t.side), t.ticker),
                                supporting = withMainValue(
                                    t.currency,
                                    t.amountCents,
                                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(t.date) +
                                        " · " + quantityString(LocalContext.current.resources, R.plurals.inv_crypto_trade_detail, t.quantity, formatQuantity(t.quantity), perCoin),
                                ),
                                value = formatCents(t.nativeCents ?: t.amountCents, currency = t.currency ?: mainCurrencyCode),
                                onClick = { onOpenTrade(t.id) },
                            )
                        }
                    }
                }
                if (!crypto && otherTotals.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.inv_other_title))
                    otherTotals.forEach { total ->
                        ValueRow(
                            label = otherKindName(total.kind),
                            supporting = stringResource(
                                R.string.inv_other_detail,
                                formatCents(total.paidInCents),
                                formatCents(total.takenOutCents),
                            ),
                            value = formatSignedCents(total.netCents),
                            onClick = { onOpenOther(total.kind) },
                        )
                    }
                }
                if (shortScreen) addTrade()
            }
            if (!shortScreen) addTrade()
        }
    }
}

/**
 * The trades of one stock (purchases and sales), newest first, under its holding figures.
 * Tapping a trade calls [onOpenTrade] with its id; tapping the price row of an open holding types its price.
 */
@Composable
fun StockTradesScreen(
    repository: AccountingRepository,
    ticker: String,
    asset: AssetClass = AssetClass.STOCK,
    onBack: () -> Unit,
    onOpenTrade: (Long) -> Unit,
    onAddTrade: (() -> Unit)? = null,
    marketPricesOn: Boolean = false,
    search: suspend (String, Boolean) -> List<SymbolMatch>? = { query, crypto -> searchSymbols(query, crypto) },
    fetchPrices: suspend (Collection<String>) -> Map<String, Long?> = { fetchPriceCents(it, mainCurrencyCode) },
    priceStatus: MutableState<PriceStatus?> = remember { mutableStateOf(null) },
) {
    val t = appColors()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val crypto = asset == AssetClass.CRYPTO
    // Null until loaded: the empty text waits for both flows.
    val holdingsOrNull by remember(repository, asset) { repository.observeHoldings(asset) }.collectAsState(initial = null)
    val tradesOrNull by remember(repository, asset) { repository.observeTrades(asset) }.collectAsState(initial = null)
    val loaded = holdingsOrNull != null && tradesOrNull != null
    val holdings = holdingsOrNull.orEmpty()
    val trades = tradesOrNull.orEmpty()
    val priceLabel = stringResource(if (crypto) R.string.inv_crypto_price_label else R.string.inv_price_label, currencySymbol(mainCurrencyCode))
    val key = normalizeTicker(ticker)
    val holding = holdings.firstOrNull { normalizeTicker(it.ticker) == key }
    // observeTrades is newest first, and groupBy keeps that order.
    val rows = remember(trades, key) { trades.filter { normalizeTicker(it.ticker) == key } }
    val groups = remember(rows) { rows.groupBy { it.date } }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    var priceTarget by remember { mutableStateOf<Holding?>(null) }
    var symbol by remember(ticker, asset) { mutableStateOf(MarketSymbols.symbolFor(context, ticker, asset)) }
    var symbolDialog by remember(ticker) { mutableStateOf(false) }
    var symbolSearch by remember(ticker) { mutableStateOf(false) }
    // A saved symbol is priced at once; a newer save cancels the check still running.
    var symbolJob by remember(ticker) { mutableStateOf<Job?>(null) }
    var symbolFetching by remember(ticker) { mutableStateOf(false) }
    var symbolNotFound by remember(ticker) { mutableStateOf(false) }
    val checkSymbol = { saved: String ->
        symbolJob?.cancel()
        symbolNotFound = false
        symbolFetching = true
        symbolJob = scope.launch {
            val found = refreshOnePrice(repository, ticker, saved, fetchPrices)
            symbolNotFound = !found
            if (found) priceStatus.value = priceStatus.value.withoutTicker(ticker, asset)
            symbolFetching = false
        }
    }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = ticker, onBack = onBack)
        if (holding != null && holding.quantity > 0.0) {
            HeroAmount(
                caption = stringResource(R.string.inv_stock_value),
                amount = formatCents(holding.marketValueCents ?: holding.costCents),
                modifier = Modifier.padding(vertical = 8.dp),
                small = true,
            )
            Text(
                text = if (crypto) cryptoHoldingSupporting(holding) else holdingSupporting(holding),
                style = MaterialTheme.typography.bodyMedium,
                color = t.textSecondary,
                modifier = Modifier.screenPadding(),
            )
            // No typed or market price: show the average purchase price instead of "Not set".
            val averageCents = if (holding.priceCents == null) perSharePriceCents(holding.costCents, holding.quantity)?.takeIf { it > 0L } else null
            ValueRow(
                label = priceLabel,
                value = holding.priceCents?.let { formatCents(it) }
                    ?: averageCents?.let { formatCents(it) }
                    ?: stringResource(R.string.inv_stock_no_price),
                supporting = if (averageCents != null) stringResource(R.string.inv_price_average_note) else null,
                onClick = { priceTarget = holding },
                chevron = true,
            )
            holding.unrealizedGainCents?.let { gain ->
                ValueRow(
                    label = stringResource(R.string.inv_unrealized_gain),
                    supportingAnnotated = gainPercent(gain, holding.costCents)?.let { coloredPercent(it) },
                    value = formatSignedCents(gain),
                    valueColor = appColors().gainColor(gain.toDouble(), Color.Unspecified),
                )
            }
        }
        if (marketPricesOn) {
            ValueRow(
                label = stringResource(R.string.inv_market_symbol),
                value = symbol,
                supporting = when {
                    symbolFetching -> stringResource(R.string.inv_prices_updating)
                    symbolNotFound -> stringResource(R.string.inv_symbol_no_price)
                    else -> null
                },
                onClick = { symbolDialog = true },
                chevron = true,
            )
        }
        if (holding != null && (holding.quantity <= 0.0 || holding.realizedGainCents != 0L)) {
            ValueRow(
                label = stringResource(R.string.inv_closed_realized),
                supportingAnnotated = gainPercent(holding.realizedGainCents, holding.realizedCostCents)?.let { coloredPercent(it) },
                value = formatSignedCents(holding.realizedGainCents),
                valueColor = t.gainColor(holding.realizedGainCents.toDouble(), Color.Unspecified),
            )
        }
        ValueRow(
            label = stringResource(R.string.inv_open_yahoo),
            value = "",
            onClick = { runCatching { uriHandler.openUri(quotePageUrl(symbol)) } },
            chevron = true,
        )
        LazyColumn(Modifier.weight(1f)) {
            if (loaded && groups.isEmpty()) {
                item { EmptyState(stringResource(R.string.entries_empty)) }
            }
            groups.forEach { (day, dayRows) ->
                item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                items(dayRows, key = { it.id }) { t2 ->
                    val perUnit = perSharePriceCents(t2.nativeCents ?: t2.amountCents, t2.quantity)?.let { formatCents(it, currency = t2.currency ?: mainCurrencyCode) } ?: ""
                    ValueRow(
                        label = tradeSideLabel(t2.side, gift = t2.isGift),
                        supporting = quantityString(
                            LocalContext.current.resources,
                            if (crypto) R.plurals.inv_crypto_trade_detail else R.plurals.inv_stock_trade_detail,
                            t2.quantity,
                            formatQuantity(t2.quantity),
                            perUnit,
                        ).let { withMainValue(t2.currency, t2.amountCents, it) },
                        value = formatCents(t2.nativeCents ?: t2.amountCents, currency = t2.currency ?: mainCurrencyCode),
                        onClick = { onOpenTrade(t2.id) },
                    )
                }
            }
        }
        if (onAddTrade != null) {
            Column(Modifier.screenPadding().fillMaxWidth().padding(top = 16.dp, bottom = 24.dp)) {
                PillButton(
                    text = stringResource(R.string.inv_add_trade),
                    onClick = onAddTrade,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (symbolDialog) {
        MarketSymbolDialog(
            ticker = ticker,
            defaultSymbol = defaultSymbol(ticker, asset),
            initial = MarketSymbols.userSymbol(context, ticker).orEmpty(),
            onDismiss = { symbolDialog = false },
            onSave = { typed ->
                MarketSymbols.set(context, ticker, normalizeMarketSymbol(typed))
                symbol = MarketSymbols.symbolFor(context, ticker, asset)
                checkSymbol(symbol)
                symbolDialog = false
            },
            onSearch = { symbolSearch = true },
        )
    }
    if (symbolSearch) {
        SymbolSearchDialog(
            ticker = ticker,
            asset = asset,
            initialQuery = ticker,
            search = search,
            onPick = { match ->
                MarketSymbols.set(context, ticker, normalizeMarketSymbol(match.symbol))
                symbol = MarketSymbols.symbolFor(context, ticker, asset)
                checkSymbol(symbol)
                symbolSearch = false
                symbolDialog = false
            },
            onDismiss = { symbolSearch = false },
        )
    }

    priceTarget?.let { holding ->
        PriceDialog(
            holding = holding,
            label = priceLabel,
            onDismiss = { priceTarget = null },
            onSave = { cents ->
                scope.launch {
                    repository.setPrice(holding.ticker, cents, LocalDate.now())
                    priceTarget = null
                }
            },
        )
    }
}

/**
 * The movements of one other-investment kind, newest first, with the net (paid in − taken out).
 * Tapping one calls [onOpenEntry] with its id, which opens the transaction form as in Activity.
 */
@Composable
fun OtherInvestmentEntriesScreen(
    repository: AccountingRepository,
    kind: OtherInvestmentKind,
    onBack: () -> Unit,
    onOpenEntry: (Long) -> Unit,
) {
    val t = appColors()
    val accounts = rememberAccounts(repository)
    // Null until loaded: the total and the empty text wait for the rows.
    val allRowsOrNull by remember(repository) { repository.observeOtherInvestmentRows() }.collectAsState(initial = null)
    val loaded = allRowsOrNull != null
    val rows = remember(allRowsOrNull, kind) { allRowsOrNull.orEmpty().filter { otherInvestmentKind(it.description) == kind } }
    // Net = paid in − taken out, and money out is negative in the ledger.
    val net = -rows.sumOf { it.amountCents }
    // groupBy keeps the newest-first order of the query, so days are newest first too.
    val groups = remember(rows) { rows.groupBy { it.date } }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = otherKindName(kind), onBack = onBack)
        HeroAmount(
            caption = stringResource(R.string.entries_total),
            amount = if (loaded) formatSignedCents(net) else "",
            modifier = Modifier.padding(vertical = 8.dp),
            small = true,
        )
        LazyColumn(Modifier.weight(1f)) {
            if (loaded && groups.isEmpty()) {
                item { EmptyState(stringResource(R.string.entries_empty)) }
            }
            groups.forEach { (day, dayRows) ->
                item(key = "day-$day") { SectionHeader(day.format(dayFormat)) }
                items(dayRows, key = { it.id }) { e -> ActivityRow(e, null, onOpenEntry, accounts) }
            }
        }
    }
}

/**
 * Stats under a hero figure, a caption over a value: Invested (only when [showInvested]), Unrealized when known,
 * Realized when not zero.
 */
@Composable
private fun PortfolioStats(summary: PortfolioSummary, showInvested: Boolean) {
    val t = appColors()
    val stats = buildList<Pair<String, AnnotatedString>> {
        if (showInvested) add(stringResource(R.string.inv_hero_invested) to AnnotatedString(formatCents(summary.openCostCents)))
        summary.unrealizedCents?.let { gain ->
            val parts = mutableListOf<Pair<String, Color?>>(formatSignedCents(gain) to t.gainColor(gain.toDouble(), t.textPrimary))
            gainPercent(gain, summary.pricedCostCents)?.let { parts += formatPercent(it) to t.gainColor(it, t.textPrimary) }
            add(stringResource(R.string.inv_unrealized) to joinColoredParts(parts))
        }
        if (summary.realizedCents != 0L) {
            val realized = formatSignedCents(summary.realizedCents) to t.gainColor(summary.realizedCents.toDouble(), t.textPrimary)
            add(stringResource(R.string.inv_realized_label) to joinColoredParts(listOf(realized)))
        }
    }
    if (stats.isEmpty()) return
    FlowRow(
        Modifier.screenPadding().padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        stats.forEach { (caption, value) ->
            Column {
                Text(caption, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                    color = t.textPrimary,
                )
            }
        }
    }
}

/**
 * Parts joined with " · ", each drawn in its colour when it has one (null keeps the Text colour).
 * The text is the plain join of the parts.
 */
internal fun joinColoredParts(parts: List<Pair<String, Color?>>): AnnotatedString = buildAnnotatedString {
    parts.forEachIndexed { i, (text, color) ->
        if (i > 0) append(" · ")
        if (color == null) append(text) else withStyle(SpanStyle(color = color)) { append(text) }
    }
}

/** A gain percent in its gain or loss colour (neutral at zero). */
@Composable
private fun coloredPercent(percent: Double): AnnotatedString {
    val t = appColors()
    return joinColoredParts(listOf(formatPercent(percent) to t.gainColor(percent, t.textSecondary)))
}

/** Quantity of the holding, then its gain amount and percent when known: the short line of the Investments lists. */
@Composable
private fun holdingListSupporting(h: Holding, plural: Int): AnnotatedString {
    val t = appColors()
    val parts = mutableListOf<Pair<String, Color?>>(quantityString(LocalContext.current.resources, plural, h.quantity, formatQuantity(h.quantity)) to null)
    h.unrealizedGainCents?.let { gain ->
        parts += formatSignedCents(gain) to t.gainColor(gain.toDouble(), t.textSecondary)
        gainPercent(gain, h.costCents)?.let { parts += formatPercent(it) to t.gainColor(it, t.textSecondary) }
    }
    return joinColoredParts(parts)
}

/** Quantity and average price of a holding; its gain percent (coloured) when known. */
@Composable
private fun holdingSupporting(h: Holding, plural: Int = R.plurals.inv_holding_base): AnnotatedString {
    val t = appColors()
    val avg = perSharePriceCents(h.costCents, h.quantity)?.let { formatCents(it) } ?: ""
    val parts = mutableListOf<Pair<String, Color?>>(quantityString(LocalContext.current.resources, plural, h.quantity, formatQuantity(h.quantity), avg) to null)
    h.unrealizedGainCents?.let { gain ->
        gainPercent(gain, h.costCents)?.let { parts += formatPercent(it) to t.gainColor(it, t.textSecondary) }
    }
    return joinColoredParts(parts)
}

/** Holding figures of a coin: quantity and average price per coin, then the gain percent when known. */
@Composable
private fun cryptoHoldingSupporting(h: Holding): AnnotatedString = holdingSupporting(h, R.plurals.inv_crypto_holding_base)

/** "Realized gain", followed by its percent (coloured) of the cost of the shares sold when that cost is positive. */
@Composable
private fun realizedSupporting(h: Holding): AnnotatedString {
    val t = appColors()
    val label = stringResource(R.string.inv_closed_realized)
    val parts = mutableListOf<Pair<String, Color?>>(label to null)
    gainPercent(h.realizedGainCents, h.realizedCostCents)?.let { parts += formatPercent(it) to t.gainColor(it, t.textSecondary) }
    return joinColoredParts(parts)
}

/** Status line of the market prices fetch. [Missing] carries the (ticker, asset) pairs that got no price. */
sealed interface PriceStatus {
    data object Updating : PriceStatus
    data object Updated : PriceStatus
    data class Missing(val items: List<Pair<String, AssetClass>>) : PriceStatus
}

/** The status after [ticker] got a price: it leaves the Missing list, and the list empty means Updated. */
fun PriceStatus?.withoutTicker(ticker: String, asset: AssetClass): PriceStatus? {
    val missing = this as? PriceStatus.Missing ?: return this
    val rest = missing.items.filterNot { (t, a) -> t == ticker && a == asset }
    return if (rest.isEmpty()) PriceStatus.Updated else PriceStatus.Missing(rest)
}

/**
 * Fetches the prices of the open holdings (stocks, then coins) and saves each one found, dated today.
 * Returns the tickers that got no price. Symbols: the user's, else [defaultSymbol]; one symbol is fetched once.
 */
suspend fun updateMarketPrices(
    repository: AccountingRepository,
    context: Context,
    fetch: suspend (Collection<String>) -> Map<String, Long?>,
): List<Pair<String, AssetClass>> {
    val open = repository.observeHoldings().first().filter { it.quantity > 0.0 }.map { it.ticker to AssetClass.STOCK } +
        repository.observeHoldings(AssetClass.CRYPTO).first().filter { it.quantity > 0.0 }.map { it.ticker to AssetClass.CRYPTO }
    val bySymbol = open.groupBy { (ticker, asset) -> MarketSymbols.symbolFor(context, ticker, asset) }
    val prices = if (bySymbol.isEmpty()) emptyMap() else fetch(bySymbol.keys)
    val missing = LinkedHashSet<Pair<String, AssetClass>>()
    bySymbol.forEach { (symbol, holdings) ->
        val cents = prices[symbol]
        holdings.forEach { (ticker, asset) ->
            if (cents == null) missing += ticker to asset else repository.setPrice(ticker, cents, LocalDate.now())
        }
    }
    return missing.toList()
}

/** Fetches the price of one saved [symbol] and stores it for [ticker], dated today. False when no price is found. */
suspend fun refreshOnePrice(
    repository: AccountingRepository,
    ticker: String,
    symbol: String,
    fetch: suspend (Collection<String>) -> Map<String, Long?>,
): Boolean {
    val cents = fetch(listOf(symbol))[symbol] ?: return false
    repository.setPrice(ticker, cents, LocalDate.now())
    return true
}

@Composable
private fun MarketSymbolDialog(
    ticker: String,
    defaultSymbol: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onSearch: () -> Unit,
) {
    var text by remember(ticker) { mutableStateOf(initial) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inv_market_symbol_title, ticker)) },
        text = {
            Column {
                FormField(value = text, onValueChange = { text = it }, label = stringResource(R.string.inv_market_symbol))
                Text(
                    stringResource(R.string.inv_market_symbol_default, defaultSymbol),
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors().textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                TextButton(onClick = onSearch) { Text(stringResource(R.string.inv_search_yahoo)) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.inv_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.inv_cancel)) } },
    )
}

/** The tickers without a price: a tap on one opens [SymbolSearchDialog] for it. */
@Composable
private fun MissingPricesDialog(items: List<Pair<String, AssetClass>>, onPick: (Pair<String, AssetClass>) -> Unit, onDismiss: () -> Unit) {
    val t = appColors()
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inv_prices_not_found)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.inv_prices_not_found_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                items.forEach { item ->
                    Text(
                        item.first,
                        style = MaterialTheme.typography.bodyLarge,
                        color = t.textPrimary,
                        modifier = Modifier.fillMaxWidth().testTag("missing-price").clickable(role = Role.Button) { onPick(item) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.inv_cancel)) } },
    )
}

private sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Done(val matches: List<SymbolMatch>) : SearchState
    data object Failed : SearchState
}

/**
 * Searches Yahoo Finance for [initialQuery] (a ticker, name or ISIN) and lists the hits; a tap on one calls [onPick].
 * Nothing is chosen automatically. [search] takes (query, crypto) and returns null when the search fails.
 */
@Composable
fun SymbolSearchDialog(
    ticker: String,
    asset: AssetClass,
    initialQuery: String,
    search: suspend (String, Boolean) -> List<SymbolMatch>?,
    onPick: (SymbolMatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = appColors()
    val scope = rememberCoroutineScope()
    var query by remember(ticker) { mutableStateOf(initialQuery) }
    var state by remember(ticker) { mutableStateOf<SearchState>(SearchState.Idle) }
    val runSearch = {
        if (query.isNotBlank() && state != SearchState.Loading) {
            state = SearchState.Loading
            scope.launch {
                val found = search(query.trim(), asset == AssetClass.CRYPTO)
                state = found?.let { SearchState.Done(it) } ?: SearchState.Failed
            }
        }
    }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inv_search_symbol_title, ticker)) },
        text = {
            Column {
                FormField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.inv_search_symbol_label),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                )
                when (val current = state) {
                    SearchState.Idle -> Unit
                    SearchState.Loading -> Text(
                        stringResource(R.string.inv_search_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    SearchState.Failed -> Text(
                        stringResource(R.string.inv_search_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    is SearchState.Done -> if (current.matches.isEmpty()) {
                        Text(
                            stringResource(R.string.inv_search_nothing),
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else {
                        Column(Modifier.padding(top = 8.dp).heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                            current.matches.forEach { match ->
                                Text(
                                    listOf(match.symbol, match.name, match.exchange).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = t.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().testTag("symbol-search-result").clickable(role = Role.Button) { onPick(match) }.padding(vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = runSearch, enabled = query.isNotBlank() && state != SearchState.Loading) { Text(stringResource(R.string.inv_search)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.inv_cancel)) } },
    )
}

@Composable
internal fun PriceDialog(holding: Holding, label: String, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    // A main currency without decimals (yen) takes whole units only; every other keeps the default precision.
    val wholeUnits = Currency.getInstance(mainCurrencyCode).defaultFractionDigits == 0
    var text by remember(holding.ticker) {
        mutableStateOf(holding.priceCents?.let { if (wholeUnits) (it / 100).toString() else centsToInputText(it) } ?: "")
    }
    val cents = parseDecimalInput(text, if (wholeUnits) 0 else 8)?.let(::decimalToCents)
    val invalid = text.isNotBlank() && cents == null
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inv_price_title, holding.ticker)) },
        text = {
            FormField(
                value = text,
                onValueChange = { text = it },
                label = label,
                error = if (invalid) stringResource(R.string.inv_error_price) else null,
                keyboardOptions = KeyboardOptions(keyboardType = if (wholeUnits) KeyboardType.Number else KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { cents?.let(onSave) }, enabled = cents != null) {
                Text(stringResource(R.string.inv_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.inv_cancel)) }
        },
    )
}
