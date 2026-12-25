package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.CloseIcon
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.FormField
import app.accounting.ui.components.Hint
import app.accounting.ui.components.ScreenTitle
import app.accounting.ui.components.horizontalSwipe
import app.accounting.ui.components.slideTransform
import app.accounting.ui.components.SearchIcon
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.flowOf
import java.text.Normalizer
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Segments of the Activity screen, in display order. */
enum class ActivityFilter { ALL, SPENT, EARNED, MOVES }

/** Spent = expenses, Earned = incomes, Moves = transfers and opening balances. */
internal fun ActivityFilter.matches(kind: TxKind): Boolean = when (this) {
    ActivityFilter.ALL -> true
    ActivityFilter.SPENT -> kind == TxKind.EXPENSE
    ActivityFilter.EARNED -> kind == TxKind.INCOME
    ActivityFilter.MOVES -> kind == TxKind.TRANSFER || kind == TxKind.OPENING
}

/**
 * "−" for money out (spending, balance movements below zero), "+" for money in (earnings, refunds, money in), then the
 * amount in the row's own currency (the main one unless the row has a currency).
 */
internal fun signedAmountText(e: ExpenseEntity): String {
    val amount = e.nativeCents ?: e.amountCents
    val out = when (e.kind) {
        TxKind.EXPENSE -> amount > 0
        TxKind.INCOME -> false
        TxKind.TRANSFER, TxKind.OPENING -> amount < 0
    }
    return (if (out) "−" else "+") + formatCents(abs(amount), currency = e.currency ?: mainCurrencyCode)
}

/** Signed total of the listed rows in the main currency: "+" for a positive total, else [formatCents] (its own "−"). */
internal fun signedTotalText(cents: Long): String = (if (cents > 0) "+" else "") + formatCents(cents)

/** Money coming in ("+" amounts) is the accent colour; every other amount is ink. */
@Composable
internal fun amountColor(text: String): Color = if (text.startsWith("+")) appColors().accent else Color.Unspecified

/** Month, filter and search of the Activity tab. AppShell keeps it while an entry is open. */
class ActivityState(
    month: YearMonth = YearMonth.now(),
    filterIndex: Int = ActivityFilter.ALL.ordinal,
    query: String = "",
    searchOpen: Boolean = false,
    yearsOpen: Boolean = false,
    categoryId: Long? = null,
) {
    var month by mutableStateOf(month)
    var filterIndex by mutableStateOf(filterIndex)
    var query by mutableStateOf(query)
    var searchOpen by mutableStateOf(searchOpen)
    // The search total's year rows are shown (the Total row opens them).
    var yearsOpen by mutableStateOf(yearsOpen)
    // The category the search results are narrowed to; null is all categories. Not stored anywhere else.
    var categoryId by mutableStateOf(categoryId)

    /** Back to the values of a new state: this month, all entries, no search. */
    fun reset() {
        val fresh = ActivityState()
        month = fresh.month
        filterIndex = fresh.filterIndex
        query = fresh.query
        searchOpen = fresh.searchOpen
        yearsOpen = fresh.yearsOpen
        categoryId = fresh.categoryId
    }

    companion object {
        val Saver = listSaver<ActivityState, Any>(
            // The category is the sixth value, left out when no category is chosen.
            save = { listOfNotNull(it.month.toString(), it.filterIndex, it.query, it.searchOpen, it.yearsOpen, it.categoryId) },
            restore = {
                // Four values come from the version before yearsOpen: they restore with the years closed.
                ActivityState(
                    YearMonth.parse(it[0] as String), it[1] as Int, it[2] as String, it[3] as Boolean,
                    it.getOrNull(4) as? Boolean ?: false, it.getOrNull(5) as? Long,
                )
            },
        )
    }
}

private val combiningMarks = "\\p{Mn}+".toRegex()

/** Lower case with the accents removed, so "Caffè" and "caffe" compare equal. */
internal fun foldForSearch(text: String): String =
    combiningMarks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

/**
 * The texts of one row that a search query is matched against; [category], [where] and [peer] are the labels the row
 * shows. [nativeCents] is the amount in the row's own currency, if it has one.
 */
internal data class SearchFields(
    val description: String,
    val category: String?,
    val where: String?,
    val peer: String?,
    val amountCents: Long,
    val nativeCents: Long? = null,
)

/**
 * A search query, compiled once per query. It is split into words at spaces; every word must match, in any order.
 * A word matches a text when the text holds it as a piece (case and accents ignored); `*` in it stands for any text
 * (also none) and `?` for one character, every other character is literal. A word also matches an amount it parses
 * to. The whole query also matches an amount it parses to. A blank query matches everything.
 */
internal class SearchPattern(query: String) {
    private val whole = query.trim()
    private val wholeAmount = parseAmountToCents(whole)
    // Each word as its pieces between the stars.
    private val words: List<Pair<List<String>, Long?>> = whole.split(' ').filter { it.isNotEmpty() }.map { word ->
        foldForSearch(word).split('*').filter { it.isNotEmpty() } to parseAmountToCents(word)
    }

    /** True when the query matches one of [texts] (null ones are skipped) or one of [amounts] (absolute cents). */
    fun matches(texts: List<String?>, amounts: List<Long> = emptyList()): Boolean {
        if (whole.isEmpty()) return true
        if (wholeAmount != null && wholeAmount in amounts) return true
        val folded = texts.mapNotNull { it?.let(::foldForSearch) }
        return words.all { (pieces, amount) -> folded.any { holds(it, pieces) } || (amount != null && amount in amounts) }
    }

    /**
     * True when [text] holds the [pieces] in order without overlap. Taking the first place of each is enough, so there
     * is no backtracking (a regex with several `.*` could run for minutes and froze the app).
     */
    private fun holds(text: String, pieces: List<String>): Boolean {
        var from = 0
        for (piece in pieces) {
            from = (from..text.length).firstNotNullOfOrNull { endOfPiece(text, piece, it) } ?: return false
        }
        return true
    }

    /** Where [piece] ends when it starts at [start] of [text], or null. `?` is one character, also an emoji. */
    private fun endOfPiece(text: String, piece: String, start: Int): Int? {
        var i = start
        for (c in piece) {
            if (i >= text.length) return null
            i += when {
                c == '?' -> Character.charCount(text.codePointAt(i))
                c == text[i] -> 1
                else -> return null
            }
        }
        return i
    }
}

/** Matches one row's [fields] against a compiled [pattern]: its texts, and its amount in the main and the own currency. */
internal fun matchesSearch(pattern: SearchPattern, fields: SearchFields): Boolean = pattern.matches(
    texts = listOf(fields.description, fields.category, fields.where, fields.peer),
    amounts = listOfNotNull(abs(fields.amountCents), fields.nativeCents?.let { abs(it) }),
)

/** [matchesSearch] for one query and one row; the Activity list compiles the query once instead. */
internal fun matchesSearch(query: String, fields: SearchFields): Boolean = matchesSearch(SearchPattern(query), fields)

@Composable
fun ActivityScreen(
    repository: AccountingRepository,
    onOpen: (Long) -> Unit,
    state: ActivityState = rememberSaveable(saver = ActivityState.Saver) { ActivityState() },
    // The help button opens the tour of this tab; no button when null.
    onShowTour: (() -> Unit)? = null,
) {
    val t = appColors()
    val month = state.month
    val filter = ActivityFilter.entries[state.filterIndex]
    val query = state.query.trim()
    val searching = query.isNotEmpty()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Set by the search icon, so the field takes focus when it opens (not when the screen comes back after an entry).
    var focusOnOpen by remember { mutableStateOf(false) }

    val categoriesOrNull by remember { repository.observeCategories() }.collectAsState(initial = null)
    val categories = categoriesOrNull.orEmpty()
    // Every month's rows, collected only while a query is typed.
    val allRowsOrNull by remember(searching) {
        if (searching) repository.observeAllRows() else flowOf<List<ExpenseEntity>?>(null)
    }.collectAsState(initial = null)
    val accountsOrNull by remember { repository.observeAccounts() }.collectAsState(initial = null)
    val peersOrNull by remember { repository.observeTransferPeers() }.collectAsState(initial = null)
    val accountsReady = accountsOrNull != null && peersOrNull != null
    val accounts = accountsOrNull.orEmpty()
    val peers = peersOrNull.orEmpty()
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val context = LocalContext.current
    val sortedCategories = remember(categories) { categories.sortedForDisplay(context) }
    val searchLoaded = allRowsOrNull != null && accountsReady && categoriesOrNull != null
    // Matched on the labels the rows show, which need the string resources, so this runs in composition.
    val pattern = remember(query) { SearchPattern(query) }
    val matches = if (searching && searchLoaded) {
        allRowsOrNull.orEmpty().filter { e ->
            filter.matches(e.kind) && matchesSearch(
                pattern,
                SearchFields(
                    description = e.description,
                    category = categoriesById[e.categoryId]?.let { categoryLabel(it) },
                    where = whereLabel(e, accounts),
                    peer = peers[e.id]?.let { storeLabel(it, accounts, short = true) },
                    amountCents = e.amountCents,
                    nativeCents = e.nativeCents,
                ),
            )
        }
    } else {
        emptyList()
    }
    // The categories of the matches. A chosen category that is not among them is not applied, so the results never empty by it.
    val present = matches.map { it.categoryId }.distinct()
    val category = state.categoryId?.takeIf { it in present }
    val hits = if (category == null) matches else matches.filter { it.categoryId == category }
    val searchDayFormat = remember { DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()) }
    val filterNames = listOf(
        stringResource(R.string.activity_filter_all),
        stringResource(R.string.activity_filter_spent),
        stringResource(R.string.activity_filter_earned),
        stringResource(R.string.activity_filter_moves),
    )

    LaunchedEffect(focusOnOpen) {
        if (focusOnOpen) {
            focus.requestFocus()
            focusOnOpen = false
        }
    }

    // A swipe anywhere on the page steps the month like the chevrons; not while the search field is open.
    Column(
        Modifier.fillMaxSize().background(t.background).then(
            if (state.searchOpen) Modifier else Modifier.horizontalSwipe(
                onSwipeLeft = { state.month = month.plusMonths(1) },
                onSwipeRight = { state.month = month.minusMonths(1) },
            ),
        ),
    ) {
        ScreenTitle(
            stringResource(R.string.activity_title),
            trailing = {
                if (!state.searchOpen) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val searchOpen = stringResource(R.string.search_open)
                        Hint(searchOpen) {
                            IconButton(
                                onClick = {
                                    focusOnOpen = true
                                    state.searchOpen = true
                                },
                                modifier = Modifier.size(48.dp).tourTarget(TourKeys.ACTIVITY_SEARCH),
                            ) {
                                Icon(SearchIcon, contentDescription = searchOpen)
                            }
                        }
                        Box(Modifier.tourTarget(TourKeys.ACTIVITY_MONTH)) {
                            MonthSelector(month, onChange = { state.month = it })
                        }
                    }
                }
            },
            onHelp = onShowTour, helpModifier = Modifier.tourTarget(TourKeys.ACTIVITY_HELP),
        )
        if (state.searchOpen) {
            Row(Modifier.screenPadding(), verticalAlignment = Alignment.CenterVertically) {
                FormField(
                    value = state.query,
                    onValueChange = { state.query = it },
                    label = stringResource(R.string.search_hint),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
                val searchClose = stringResource(R.string.search_close)
                Hint(searchClose) {
                    IconButton(
                        onClick = {
                            state.query = ""
                            state.searchOpen = false
                            state.yearsOpen = false
                            state.categoryId = null
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(CloseIcon, contentDescription = searchClose)
                    }
                }
            }
        }
        Segmented(
            options = filterNames,
            selected = state.filterIndex,
            onSelect = { state.filterIndex = it },
            modifier = Modifier.screenPadding().tourTarget(TourKeys.ACTIVITY_FILTER),
        )

        if (searching) {
            // The rows by calendar year, newest first (hits are newest first too). Two or more years make the total open.
            val years = hits.groupBy { it.date.year }
            val byYear = years.size > 1
            val searchListState = rememberLazyListState()
            // Opening moves the list to its top, so the year rows are not hidden above a scrolled list.
            val toggleYears = {
                state.yearsOpen = !state.yearsOpen
                if (state.yearsOpen) searchListState.requestScrollToItem(0)
            }
            // The category filter shows only when the matches hold two or more categories (null counts as one).
            var categoryPickerOpen by rememberSaveable { mutableStateOf(false) }
            if (present.size > 1) {
                ValueRow(
                    label = stringResource(R.string.edit_category),
                    value = category?.let { id -> categoriesById[id]?.let { categoryLabel(it) } } ?: stringResource(R.string.activity_filter_all),
                    onClick = { categoryPickerOpen = true },
                    chevron = true,
                )
            }
            if (categoryPickerOpen) {
                val pickAll = {
                    state.categoryId = null
                    categoryPickerOpen = false
                    searchListState.requestScrollToItem(0)
                }
                CategoryPickerDialog(
                    categories = sortedCategories.filter { it.id in present },
                    selectedId = category,
                    onPick = {
                        state.categoryId = it
                        categoryPickerOpen = false
                        searchListState.requestScrollToItem(0)
                    },
                    onDismiss = { categoryPickerOpen = false },
                    onAll = pickAll,
                )
            }
            if (hits.isNotEmpty()) {
                val total = signedTotalText(movementsTotal(hits, expensesOnly = false))
                ValueRow(
                    label = pluralStringResource(R.plurals.search_total, hits.size, hits.size),
                    value = total,
                    valueColor = amountColor(total),
                    onClick = if (byYear) toggleYears else null,
                    chevron = byYear,
                    chevronRotation = if (state.yearsOpen) 270f else 90f,
                    // TalkBack says expanded or collapsed, with no new string.
                    modifier = if (byYear) {
                        Modifier.semantics {
                            if (state.yearsOpen) collapse { toggleYears(); true } else expand { toggleYears(); true }
                        }
                    } else {
                        Modifier
                    },
                )
            }
            LazyColumn(Modifier.weight(1f), state = searchListState) {
                if (searchLoaded && hits.isEmpty()) {
                    item { EmptyState(stringResource(R.string.search_no_results)) }
                }
                if (byYear && state.yearsOpen) {
                    item(key = "hit-years") {
                        Column {
                            years.entries.sortedByDescending { it.key }.forEach { (year, yearRows) ->
                                val yearTotal = signedTotalText(movementsTotal(yearRows, expensesOnly = false))
                                ValueRow(
                                    label = pluralStringResource(R.plurals.search_year_total, yearRows.size, year, yearRows.size),
                                    value = yearTotal,
                                    valueColor = amountColor(yearTotal),
                                    modifier = Modifier.padding(start = 16.dp),
                                )
                            }
                        }
                    }
                }
                hits.groupBy { it.date }.forEach { (day, dayRows) ->
                    item(key = "hit-day-$day") {
                        SectionHeader(day.format(searchDayFormat).replaceFirstChar { it.uppercaseChar() }, top = 20.dp)
                    }
                    items(dayRows, key = { it.id }) { e ->
                        ActivityRow(e, categoriesById[e.categoryId]?.let { categoryLabel(it) }, onOpen, accounts, peers[e.id])
                    }
                }
            }
        } else {
            // A change of month slides only the list; the title, search and filters stay. No slide while search is open.
            AnimatedContent(
                targetState = month,
                modifier = Modifier.weight(1f).clipToBounds().tourTarget(TourKeys.ACTIVITY_ROWS),
                transitionSpec = {
                    if (state.searchOpen) EnterTransition.None togetherWith ExitTransition.None
                    else slideTransform(targetState > initialState)
                },
            ) { shownMonth ->
                ActivityMonthRows(repository, shownMonth, filter, accountsReady, accounts, peers, categoriesById, onOpen)
            }
        }
    }
}

/** The rows of one month, filtered. Its rows are loaded for [month] itself, so the copy on its way out keeps its rows. */
@Composable
private fun ActivityMonthRows(
    repository: AccountingRepository,
    month: YearMonth,
    filter: ActivityFilter,
    accountsReady: Boolean,
    accounts: List<AccountEntity>,
    peers: Map<Long, Store>,
    categoriesById: Map<Long, CategoryEntity>,
    onOpen: (Long) -> Unit,
) {
    // Null until loaded: the empty text waits for the rows, and transfer rows wait for their accounts and other account.
    val rowsOrNull by remember(month) {
        repository.observeMonthRows(month.year, month.monthValue)
    }.collectAsState(initial = null)
    val loaded = rowsOrNull != null && accountsReady
    val rows = if (loaded) rowsOrNull.orEmpty() else emptyList()
    // groupBy keeps the newest-first order of the query, so days are newest first too.
    val groups = remember(rows, filter) { rows.filter { filter.matches(it.kind) }.groupBy { it.date } }
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE d", Locale.getDefault()) }
    val listState = rememberLazyListState()
    ScrollToTopOnReset { listState.animateScrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        if (loaded && groups.isEmpty()) {
            item { EmptyState(stringResource(R.string.activity_empty)) }
        }
        groups.forEach { (day, dayRows) ->
            item(key = "day-$day") {
                SectionHeader(day.format(dayFormat).replaceFirstChar { it.uppercaseChar() }, top = 20.dp)
            }
            items(dayRows, key = { it.id }) { e ->
                ActivityRow(e, categoriesById[e.categoryId]?.let { categoryLabel(it) }, onOpen, accounts, peers[e.id])
            }
        }
    }
}

/**
 * One movement row. [peer] is the other account of a transfer between accounts (null for any other row): its title
 * names that account when the description is blank.
 */
@Composable
internal fun ActivityRow(
    e: ExpenseEntity,
    categoryName: String?,
    onOpen: (Long) -> Unit,
    accounts: List<AccountEntity>,
    peer: Store? = null,
) {
    val label = when {
        e.description.isNotBlank() -> e.description
        // The own amount decides: a small foreign amount has amountCents 0 in the main currency.
        peer != null && (e.nativeCents ?: e.amountCents) < 0 -> stringResource(R.string.transfer_row_to, storeLabel(peer, accounts, short = true))
        peer != null -> stringResource(R.string.transfer_row_from, storeLabel(peer, accounts, short = true))
        e.kind == TxKind.OPENING -> stringResource(R.string.activity_opening_balance)
        else -> categoryName ?: stringResource(R.string.no_description)
    }
    val supporting = listOfNotNull(
        categoryName.takeIf { e.description.isNotBlank() },
        whereLabel(e, accounts),
    ).joinToString(" · ")
    val value = signedAmountText(e)
    ValueRow(
        label = label,
        value = value,
        // A row in another currency: its main-currency value leads the supporting line.
        supporting = listOfNotNull(
            e.currency?.let { stringResource(R.string.cur_approx, formatCents(abs(e.amountCents))) },
            supporting.takeIf { it.isNotEmpty() },
        ).joinToString(" · "),
        supportingMaxLines = 1,
        valueColor = amountColor(value),
        onClick = { onOpen(e.id) },
    )
}

/** The card an expense was paid with, else the account the money moved through. */
@Composable
private fun whereLabel(e: ExpenseEntity, accounts: List<AccountEntity>): String {
    val card = when {
        e.kind != TxKind.EXPENSE -> null
        e.method == PaymentMethod.CREDIT_CARD -> R.string.edit_seg_credit
        e.method == PaymentMethod.CORPORATE_CARD -> R.string.edit_seg_corporate
        else -> null
    }
    return card?.let { stringResource(it) } ?: storeLabel(e.store, accounts, short = true)
}
