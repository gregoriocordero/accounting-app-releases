package app.accounting.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.RateFetch
import app.accounting.market.SymbolMatch
import app.accounting.market.fetchPriceCents
import app.accounting.market.searchSymbols
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.OtherInvestmentKind
import app.accounting.model.TxKind
import app.accounting.move.OldApp
import app.accounting.move.OldAppState
import app.accounting.update.Outcome
import app.accounting.update.Release
import app.accounting.update.UpdateChecker
import app.accounting.update.WhatsNew
import app.accounting.ui.components.BarChartIcon
import app.accounting.ui.components.HomeIcon
import app.accounting.ui.components.InvestmentsIcon
import app.accounting.ui.components.ListIcon
import app.accounting.ui.components.LocalTapHaptics
import app.accounting.ui.components.commonLabelSize
import app.accounting.ui.components.horizontalSwipe
import app.accounting.ui.components.slideTransform
import app.accounting.ui.components.tapHaptics
import app.accounting.ui.components.PieChartIcon
import app.accounting.ui.components.PotIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class Tab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, HomeIcon),
    SUMMARY(R.string.summary_title, PieChartIcon),
    TRENDS(R.string.trends_title, BarChartIcon),
    ACTIVITY(R.string.activity_title, ListIcon),
    INVESTMENTS(R.string.inv_title, InvestmentsIcon),
    POTS(R.string.pots_title, PotIcon),
}

/** Double taps on the shown tab: its counter, which a page watches to scroll to its top (see [ScrollToTopOnReset]). */
internal val LocalTabReset = compositionLocalOf { 0 }

/**
 * Runs [toTop] when the shown tab was double-tapped, i.e. its counter in [LocalTabReset] changed. The counter is read at
 * the first composition, so entering a tab or coming back after a rotation does not scroll.
 */
@Composable
internal fun ScrollToTopOnReset(toTop: suspend () -> Unit) {
    val reset = LocalTabReset.current
    var seen by remember { mutableIntStateOf(reset) }
    LaunchedEffect(reset) {
        if (reset != seen) {
            seen = reset
            toTop()
        }
    }
}

/** Full-screen destinations that replace the tab content (no bottom bar). */
private enum class Opened {
    NONE, TRANSACTION_EDIT, TRADE_EDIT, SETTINGS, ACCOUNTS, CATEGORIES, OPENING_BALANCES, IMPORT, BACKUP, CATEGORY_ENTRIES,
    OTHER_INVESTMENTS, STOCK_TRADES, MOVEMENTS, CRYPTO_CASH, CRYPTO_TRANSFER_EDIT, ACCOUNT_TRANSFER_EDIT, BUDGETS, CASHEW_IMPORT,
    POT, POT_MOVE,
}

private val IdListSaver = listSaver<List<Long>, Long>(save = { it }, restore = { it })

/** The "Investments tab" setting (SharedPreferences "settings"); on by default. */
internal object InvestmentsSetting {
    private const val PREFS = "settings"
    private const val KEY = "investments_tab"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The "Market prices" setting (SharedPreferences "settings"); off by default: prices are fetched only when Investments opens or Refresh is tapped. */
internal object MarketPricesSetting {
    private const val PREFS = "settings"
    private const val KEY = "market_prices"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The "Button vibration" setting (SharedPreferences "settings"); on by default. */
internal object ButtonHapticsSetting {
    private const val PREFS = "settings"
    private const val KEY = "button_haptics"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The "Check for updates automatically" setting (SharedPreferences "settings"); off by default: no update request unless the user asks. */
internal object AutoUpdateCheckSetting {
    private const val PREFS = "settings"
    private const val KEY = "update_check"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The "Budgets" setting (SharedPreferences "settings"); on by default. Off keeps the budgets stored, shows none. */
internal object BudgetsSetting {
    private const val PREFS = "settings"
    private const val KEY = "budgets"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The "Pots" setting (SharedPreferences "settings"); off by default. Off hides the Pots tab; the pots and their money stay stored. */
internal object PotsSetting {
    private const val PREFS = "settings"
    private const val KEY = "pots"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

@Composable
fun AppShell(
    repository: AccountingRepository,
    fetchPrices: suspend (Collection<String>) -> Map<String, Long?> = { fetchPriceCents(it, mainCurrencyCode) },
    search: suspend (String, Boolean) -> List<SymbolMatch>? = { query, crypto -> searchSymbols(query, crypto) },
    checkUpdates: suspend (Context) -> Outcome = { UpdateChecker.check(it) },
    // The real network fetch comes from MainActivity; tests keep NO_NETWORK, so they never reach the network.
    rateFetch: RateFetch = NO_NETWORK,
) {
    val context = LocalContext.current
    var buttonHapticsOn by rememberSaveable { mutableStateOf(ButtonHapticsSetting.isOn(context)) }
    val onButtonHaptics = { on: Boolean ->
        buttonHapticsOn = on
        ButtonHapticsSetting.set(context, on)
    }
    // App lock: the switch in Settings. On needs a screen lock on the phone and one successful unlock first.
    var appLockOn by rememberSaveable { mutableStateOf(AppLockSetting.isOn(context)) }
    val activity = LocalActivity.current
    // FLAG_SECURE hides the app in recent apps and blocks screenshots while the lock is on.
    SideEffect {
        activity?.window?.let {
            if (appLockOn) it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    val onAppLock: (Boolean) -> Unit = { on ->
        if (!on) {
            appLockOn = false
            AppLockSetting.set(context, false)
        } else if (!canUseAppLock(context)) {
            Toast.makeText(context, R.string.app_lock_no_screen_lock, Toast.LENGTH_LONG).show()
        } else {
            (activity as? FragmentActivity)?.let { showUnlockPrompt(it) {
                AppLockState.unlock()
                appLockOn = true
                AppLockSetting.set(context, true)
            } }
        }
    }
    val unlock = { (activity as? FragmentActivity)?.let { showUnlockPrompt(it) { AppLockState.unlock() } }; Unit }
    // Keeps the screen and half-typed forms while the lock screen replaces them.
    val saveableHolder = rememberSaveableStateHolder()
    if (appLockOn && !AppLockState.unlocked) {
        LockScreen(onUnlock = unlock)
    } else {
        saveableHolder.SaveableStateProvider("app") {
            CompositionLocalProvider(LocalTapHaptics provides buttonHapticsOn) {
                // The modifier reads LocalTapHaptics where it is applied, so it sits inside the provider.
                Box(Modifier.fillMaxSize().tapHaptics()) {
                    AppContent(repository, buttonHapticsOn, onButtonHaptics, appLockOn, onAppLock, fetchPrices, search, checkUpdates, rateFetch)
                }
            }
        }
    }
}

@Composable
private fun AppContent(
    repository: AccountingRepository,
    buttonHapticsOn: Boolean,
    onButtonHaptics: (Boolean) -> Unit,
    appLockOn: Boolean,
    onAppLock: (Boolean) -> Unit,
    fetchPrices: suspend (Collection<String>) -> Map<String, Long?>,
    search: suspend (String, Boolean) -> List<SymbolMatch>?,
    checkUpdates: suspend (Context) -> Outcome,
    rateFetch: RateFetch,
) {
    LaunchedEffect(Unit) { repository.ensureDefaultCategories() }
    // Every screen formats money in the main currency; the database is the source.
    LaunchedEffect(repository) { repository.observeMainCurrency().collect { mainCurrencyCode = it } }
    val scope = rememberCoroutineScope()
    val mainCurrencyActions = MainCurrencyActions(
        scope = scope,
        hasStoredData = { repository.hasStoredData() },
        change = { code -> repository.changeMainCurrency(code, fetch = rateFetch) },
    )

    val context = LocalContext.current
    // Practice rows of an interrupted tour go at every start; the tour opens only on an empty ledger.
    var tourChecked by rememberSaveable { mutableStateOf(false) }
    var tutorial by rememberSaveable { mutableStateOf<TutorialStep?>(null) }
    // Stop shown by the first-run tour (TutorialStep.TOUR) or the open tab tour (tabTour): its index in that list.
    var tourIndex by rememberSaveable { mutableIntStateOf(0) }
    // The tab whose help button opened its tour; null when no tab tour runs.
    var tabTour by rememberSaveable { mutableStateOf<Tab?>(null) }
    val tourTargets = remember { TourTargets() }
    // True only when the tour started by itself (first start): the options dialog follows its Welcome dialog.
    var askOptions by rememberSaveable { mutableStateOf(false) }
    // null: no options dialog; true: the dialog, then the tour; false: the dialog, then nothing (the tour was skipped).
    var optionsThenTour by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // "Check for updates automatically" (Settings, options dialog): off by default, then the weekly reminder applies.
    var updateCheckOn by rememberSaveable { mutableStateOf(AutoUpdateCheckSetting.isOn(context)) }
    val onUpdateCheck = { on: Boolean ->
        updateCheckOn = on
        AutoUpdateCheckSetting.set(context, on)
    }
    // Weekly reminder dialog (only while the automatic check is off): shown at start, never over the tour or the move.
    var reminderDue by rememberSaveable { mutableStateOf(false) }
    // What's new after an update (WhatsNew): shown at start, never over the tour or the move; the code is stored when it closes.
    var whatsNewOn by rememberSaveable { mutableStateOf(false) }
    // Move from the previous app, offered on an empty ledger before the tour; NONE when there is nothing to offer.
    var moveFirst by rememberSaveable { mutableStateOf(OldAppState.NONE) }
    LaunchedEffect(Unit) {
        if (tourChecked) return@LaunchedEffect
        tourChecked = true
        repository.deleteTutorialRows()
        var tourStarts = false
        if (Tutorial.autoStartEnabled && !Tutorial.isDone(context)) {
            val old = OldApp.state(context)
            if (repository.hasLedgerRows()) Tutorial.markDone(context) else if (old != OldAppState.NONE) {
                moveFirst = old
            } else {
                tutorial = TutorialStep.WELCOME
                askOptions = true
                tourStarts = true
            }
        }
        // A start with the tour records the date but shows nothing, so the reminder waits for the next start.
        // What's new: a start with the tour or the move shows nothing, and a version without notes shows nothing; the code is stored at once.
        val notes = WhatsNew.notesFor(context)
        if (tourStarts || moveFirst != OldAppState.NONE || notes.isEmpty()) WhatsNew.markSeen(context) else whatsNewOn = true
        reminderDue = UpdateChecker.remindDue(context, updateCheckOn) && !tourStarts && moveFirst == OldAppState.NONE && !whatsNewOn
    }
    val currentVersion = remember { UpdateChecker.currentVersion(context) }
    // Release to offer in UpdateDialog: from the daily check (switch on) or from "Check for updates" in Settings.
    var offered by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(Unit) {
        if (UpdateChecker.autoCheckEnabled && updateCheckOn) offered = UpdateChecker.autoCheck(context, checkUpdates)
    }
    val onCheckUpdates = {
        scope.launch {
            when (val outcome = checkUpdates(context)) {
                is Outcome.Newer -> offered = outcome.release
                Outcome.UpToDate -> Toast.makeText(context, R.string.update_latest, Toast.LENGTH_SHORT).show()
                Outcome.Failed -> Toast.makeText(context, R.string.update_failed, Toast.LENGTH_SHORT).show()
            }
        }
        Unit
    }
    offered?.takeIf { moveFirst == OldAppState.NONE && !whatsNewOn }?.let { release ->
        UpdateDialog(
            release = release,
            currentVersion = currentVersion,
            onDownload = {
                offered = null
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.link))) }
            },
            onLater = {
                UpdateChecker.skip(context, release.tag)
                offered = null
            },
        )
    }

    if (moveFirst != OldAppState.NONE) {
        MoveFlow(state = moveFirst, repository = repository, onClose = {
            moveFirst = OldAppState.NONE
            tutorial = TutorialStep.WELCOME
            askOptions = true
        })
    }

    if (whatsNewOn) {
        WhatsNewDialog(notes = remember { WhatsNew.notesFor(context) }, currentVersion = currentVersion, onClose = {
            WhatsNew.markSeen(context)
            whatsNewOn = false
        })
    }

    if (reminderDue) {
        // Check now runs the Settings check; both answers count as the reminder.
        UpdateReminderDialog(
            onCheckNow = {
                UpdateChecker.recordReminder(context)
                reminderDue = false
                onCheckUpdates()
            },
            onLater = {
                UpdateChecker.recordReminder(context)
                reminderDue = false
            },
        )
    }

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // Pots switch (Settings): off hides the Pots tab and the pot entries on the account pages.
    var potsOn by rememberSaveable { mutableStateOf(PotsSetting.isOn(context)) }
    val onPots = { on: Boolean ->
        potsOn = on
        PotsSetting.set(context, on)
    }
    // Settings switch: off hides the Investments tab and its Home entries; the data stays.
    var investmentsOn by rememberSaveable { mutableStateOf(InvestmentsSetting.isOn(context)) }
    val onInvestmentsOn = { on: Boolean ->
        investmentsOn = on
        InvestmentsSetting.set(context, on)
    }
    // Budgets switch: off hides every budget figure; the budgets stay stored.
    var budgetsOn by rememberSaveable { mutableStateOf(BudgetsSetting.isOn(context)) }
    val onBudgets = { on: Boolean ->
        budgetsOn = on
        BudgetsSetting.set(context, on)
    }
    // Language setting: a change is stored and the Activity is recreated, so every string and format follows it.
    var language by remember { mutableStateOf(LanguageSetting.get(context)) }
    val languageActivity = LocalActivity.current
    val onLanguage = { tag: String? ->
        if (tag != language) {
            language = tag
            LanguageSetting.set(context, tag)
            languageActivity?.recreate()
        }
    }
    var marketPricesOn by rememberSaveable { mutableStateOf(MarketPricesSetting.isOn(context)) }
    // Prices are fetched once per entry to the Investments tab: entries counts the entries, fetchedEntry the last one fetched.
    var investmentsEntries by rememberSaveable { mutableStateOf(0) }
    var investmentsFetchedEntry by rememberSaveable { mutableStateOf(0) }
    // The market prices status line: kept here, so it survives opening a stock page.
    val priceStatus = remember { mutableStateOf<PriceStatus?>(null) }
    val onMarketPrices = { on: Boolean ->
        marketPricesOn = on
        MarketPricesSetting.set(context, on)
    }
    val tabs = Tab.entries.filter { (it != Tab.INVESTMENTS || investmentsOn) && (it != Tab.POTS || potsOn) }
    if (!investmentsOn && tab == Tab.INVESTMENTS) tab = Tab.HOME
    if (!potsOn && tab == Tab.POTS) tab = Tab.HOME
    // Tab change as a tap or a tour step does it: entering Investments counts as an entry (prices are fetched once per entry).
    val showTab = { target: Tab ->
        if (target == Tab.INVESTMENTS && tab != Tab.INVESTMENTS) investmentsEntries++
        tab = target
    }
    val goToStop = { stops: List<TourStop>, i: Int ->
        tourIndex = i
        showTab(stops[i].tab)
    }
    val fullStops = fullTourStops(tabs, marketPricesOn, budgetsOn)
    val tabStops = tabTour?.let { tabTourStops(it, marketPricesOn, budgetsOn) }
    val stop: TourStop? = if (tutorial == TutorialStep.TOUR) fullStops.getOrNull(tourIndex) else tabStops?.getOrNull(tourIndex)
    // The Add expense step spotlights its button on Home; the other Home buttons are locked meanwhile (homeLocked).
    SideEffect {
        tourTargets.active = when {
            stop != null -> stop.targets
            tutorial == TutorialStep.ADD_EXPENSE -> listOf(TourKeys.HOME_ADD_EXPENSE)
            else -> emptyList()
        }
    }
    val closeTabTour = { tabTour = null; tourIndex = 0 }
    val startTabTour = { t: Tab -> if (tutorial == null) { tabTour = t; tourIndex = 0 } }
    // An index past the end (a setting turned a stop off): the tab tour closes, the first-run tour goes to its last stop.
    LaunchedEffect(stop) {
        if (stop == null && tabTour != null) closeTabTour()
        if (stop == null && tutorial == TutorialStep.TOUR) goToStop(fullStops, fullStops.lastIndex)
    }
    var opened by rememberSaveable { mutableStateOf(Opened.NONE) }
    // Where the open destination goes back to: NONE is the tab, SETTINGS for the pages opened from Settings.
    var returnTo by rememberSaveable { mutableStateOf(Opened.NONE) }
    // Row id for TRANSACTION_EDIT, trade id for TRADE_EDIT; null means a new row.
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editKind by rememberSaveable { mutableStateOf(TxKind.EXPENSE) }
    // Stored row a new entry starts from (Duplicate in TRANSACTION_EDIT); null for a plain new or edited row.
    var copyId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Asset class and ticker a new trade starts with (TRADE_EDIT): stock and empty unless a crypto coin page opens it.
    var tradeAsset by rememberSaveable { mutableStateOf(AssetClass.STOCK) }
    var tradeTicker by rememberSaveable { mutableStateOf("") }
    // Crypto transfer id for CRYPTO_TRANSFER_EDIT; null means a new deposit or withdrawal.
    var transferId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Row id of a transfer between accounts for ACCOUNT_TRANSFER_EDIT (either of its rows); null means a new transfer.
    var accountTransferId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Period of the Summary tab: kept here, because the tab leaves composition while a category is open.
    val summaryPeriod = rememberSaveable(saver = BreakdownPeriod.Saver) { BreakdownPeriod() }
    // Spent (false) or Earned (true) on the Summary tab.
    var summaryEarned by rememberSaveable { mutableStateOf(false) }
    // Category opened from the By category chart of the Trends tab: its own period, and whether it is the open entries list.
    val trendsEntriesPeriod = rememberSaveable(saver = BreakdownPeriod.Saver) { BreakdownPeriod() }
    var entriesFromTrends by rememberSaveable { mutableStateOf(false) }
    // Monthly or yearly, account and year of the Trends tab: kept here, because the tab leaves composition while a movements list is open.
    val trendsState = rememberSaveable(saver = TrendsState.Saver) { TrendsState() }
    // Month and filter of the Activity tab: kept here, because the tab leaves composition while an entry is open.
    val activityState = rememberSaveable(saver = ActivityState.Saver) { ActivityState() }
    // The open legend row (CATEGORY_ENTRIES): kind, title and category ids.
    var entriesKind by rememberSaveable { mutableStateOf(CategoryKind.EXPENSE) }
    var entriesTitle by rememberSaveable { mutableStateOf("") }
    var entriesIds by rememberSaveable(stateSaver = IdListSaver) { mutableStateOf(emptyList<Long>()) }
    // The open other-investment kind (OTHER_INVESTMENTS), as its ordinal.
    var otherKindIndex by rememberSaveable { mutableStateOf(0) }
    // The open stock (STOCK_TRADES): its ticker as shown in the holdings.
    var stockTicker by rememberSaveable { mutableStateOf("") }
    // Asset class of the open stock page: a stock, or a crypto coin.
    var stockAsset by rememberSaveable { mutableStateOf(AssetClass.STOCK) }
    // The sub-tab of the Investments tab (kept across the pages it opens).
    var investmentsSection by rememberSaveable { mutableStateOf(InvestmentsSection.STOCKS) }
    // The open movements list (MOVEMENTS).
    var movementsTarget by rememberSaveable(stateSaver = MovementsTarget.Saver) { mutableStateOf(MovementsTarget.NONE) }
    val openMovements = { target: MovementsTarget ->
        movementsTarget = target
        opened = Opened.MOVEMENTS
    }
    // The open pot (POT, POT_MOVE) and the page it was opened from (NONE: the Pots tab, MOVEMENTS: an account page).
    // Back from the pot goes to potFrom; returnTo is one level, so it is not used for the pot itself.
    var potId by rememberSaveable { mutableStateOf(0L) }
    var potFrom by rememberSaveable { mutableStateOf(Opened.NONE) }
    // The move of POT_MOVE: null for a new one; takeOut picks the screen (add or take out).
    var potMoveId by rememberSaveable { mutableStateOf<Long?>(null) }
    var potMoveTakeOut by rememberSaveable { mutableStateOf(false) }
    val openPot = { id: Long, from: Opened ->
        potId = id
        potFrom = from
        opened = Opened.POT
    }
    val openPotMove = { id: Long?, takeOut: Boolean ->
        potMoveId = id
        potMoveTakeOut = takeOut
        // Save or Back in the move screen returns to the pot.
        returnTo = Opened.POT
        opened = Opened.POT_MOVE
    }
    val closePot = { opened = potFrom }

    // Ends the tour: practice rows go, the tour never opens on its own again. Skip ends it quietly, Finish says so.
    val endTour = { finished: Boolean ->
        scope.launch {
            repository.deleteTutorialRows()
            Tutorial.markDone(context)
            tutorial = null
            tourIndex = 0
            tab = Tab.HOME
            if (finished) withContext(Dispatchers.Main) { Toast.makeText(context, R.string.tutorial_done, Toast.LENGTH_LONG).show() }
        }
        Unit
    }
    val close = {
        // Leaving the form without saving goes back to the "add" hint.
        if (tutorial == TutorialStep.FILL_FORM) tutorial = TutorialStep.ADD_EXPENSE
        opened = returnTo
        returnTo = Opened.NONE
    }
    val openTransaction = { id: Long?, kind: TxKind ->
        editId = id
        editKind = kind
        copyId = null
        if (id == null && kind == TxKind.EXPENSE && tutorial == TutorialStep.ADD_EXPENSE) tutorial = TutorialStep.FILL_FORM
        opened = Opened.TRANSACTION_EDIT
    }
    val openTrade = { id: Long?, from: Opened, asset: AssetClass, ticker: String ->
        editId = id
        returnTo = from
        tradeAsset = asset
        tradeTicker = ticker
        opened = Opened.TRADE_EDIT
    }
    val openTransfer = { id: Long?, from: Opened ->
        transferId = id
        returnTo = from
        opened = Opened.CRYPTO_TRANSFER_EDIT
    }
    val openAccountTransfer = { id: Long?, from: Opened ->
        accountTransferId = id
        returnTo = from
        opened = Opened.ACCOUNT_TRANSFER_EDIT
    }
    val openEntries = { target: CategoryEntriesTarget ->
        entriesFromTrends = false
        entriesKind = target.kind
        entriesTitle = target.title
        entriesIds = target.categoryIds
        opened = Opened.CATEGORY_ENTRIES
    }
    // A bar of the By category chart: the list opens on that bar's period (copied before openEntries, which resets the flag).
    val openTrendsEntries = { target: CategoryEntriesTarget, period: BreakdownPeriod ->
        trendsEntriesPeriod.yearly = period.yearly
        trendsEntriesPeriod.month = period.month
        trendsEntriesPeriod.year = period.year
        openEntries(target)
        entriesFromTrends = true
    }
    // A movement row that belongs to a trade opens the trade, one that belongs to a crypto transfer opens the
    // deposit or withdrawal form; either row of a transfer between accounts opens the transfer form; any other row opens the transaction form.
    // from: where Back or Save in the trade, transfer or edit screen returns to (Opened.NONE for the tab).
    val openActivityRow = { id: Long, from: Opened ->
        scope.launch {
            val trade = repository.tradeIdForMovement(id)
            val transfer = if (trade == null) repository.cryptoTransferIdForMovement(id) else null
            val accountTransfer = if (trade == null && transfer == null && repository.getAccountTransfer(id) != null) id else null
            if (trade != null) {
                openTrade(trade, from, AssetClass.STOCK, "")
            } else if (transfer != null) {
                openTransfer(transfer, from)
            } else if (accountTransfer != null) {
                openAccountTransfer(accountTransfer, from)
            } else {
                returnTo = from
                openTransaction(id, TxKind.EXPENSE)
            }
        }
        Unit
    }

    if (opened != Opened.NONE) {
        BackHandler(onBack = if (opened == Opened.POT) closePot else close)
        // One background under every full-screen page; its buttons and forms clear the navigation bar and the keyboard.
        Box(
            Modifier
                .fillMaxSize()
                .background(appColors().background)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .imePadding(),
        ) {
            when (opened) {
                // key: a Duplicate starts a new form with fresh state (the form state is saved per screen).
                Opened.TRANSACTION_EDIT -> key(editId, copyId) {
                    TransactionEditScreen(
                        repository, editId, editKind, onDone = close,
                        ensureRates = { currency, date -> repository.ensureRates(currency, date, fetch = rateFetch) },
                        // Expenses saved during the tour are practice rows; the form shows the hint on top.
                        practice = tutorial != null,
                        potsOn = potsOn,
                        // Only the tour moves to Home after a save; otherwise Back returns where the row was opened.
                        onSaved = {
                            if (tutorial == TutorialStep.FILL_FORM) {
                                tutorial = TutorialStep.TOUR
                                summaryEarned = false
                                goToStop(fullStops, 0)
                            }
                        },
                        banner = if (tutorial == TutorialStep.FILL_FORM) {
                            {
                                TourCard(
                                    2, fullStops.size + 2, R.string.tutorial_fill_form,
                                    R.string.tutorial_skip, { endTour(false) }, onBack = null, nextLabel = null, onNext = null,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        } else {
                            null
                        },
                        // Duplicate: the form reopens as a new entry from this row; Back and Save still return to returnTo.
                        copyOf = copyId,
                        onDuplicate = { id, kind ->
                            editId = null
                            editKind = kind
                            copyId = id
                        },
                    )
                }
                Opened.TRADE_EDIT -> TradeEditScreen(
                    repository, editId, onDone = close,
                    asset = tradeAsset, initialTicker = tradeTicker,
                    ensureRates = { currency, date -> repository.ensureRates(currency, date, fetch = rateFetch) },
                )
                Opened.CATEGORY_ENTRIES -> CategoryEntriesScreen(
                    repository,
                    target = CategoryEntriesTarget(entriesKind, entriesTitle, entriesIds),
                    period = if (entriesFromTrends) trendsEntriesPeriod else summaryPeriod,
                    onBack = close,
                    onOpenEntry = { id ->
                        // Save or Back in the edit screen returns to this list.
                        returnTo = Opened.CATEGORY_ENTRIES
                        openTransaction(id, if (entriesKind == CategoryKind.INCOME) TxKind.INCOME else TxKind.EXPENSE)
                    },
                    onOpenTrade = { id -> openTrade(id, Opened.CATEGORY_ENTRIES, AssetClass.STOCK, "") },
                    budgetsOn = budgetsOn,
                )
                Opened.OTHER_INVESTMENTS -> OtherInvestmentEntriesScreen(
                    repository,
                    kind = OtherInvestmentKind.entries[otherKindIndex],
                    onBack = close,
                    onOpenEntry = { id ->
                        // Save or Back in the edit screen returns to this list.
                        returnTo = Opened.OTHER_INVESTMENTS
                        openTransaction(id, TxKind.EXPENSE)
                    },
                )
                Opened.STOCK_TRADES -> StockTradesScreen(
                    repository,
                    ticker = stockTicker,
                    asset = stockAsset,
                    marketPricesOn = marketPricesOn,
                    search = search,
                    fetchPrices = fetchPrices,
                    onBack = close,
                    priceStatus = priceStatus,
                    // Save or Back in the trade screen returns to this list.
                    onOpenTrade = { id -> openTrade(id, Opened.STOCK_TRADES, stockAsset, "") },
                    onAddTrade = if (stockAsset == AssetClass.CRYPTO) {
                        { openTrade(null, Opened.STOCK_TRADES, AssetClass.CRYPTO, stockTicker) }
                    } else {
                        null
                    },
                )
                Opened.MOVEMENTS -> MovementsScreen(
                    repository,
                    movementsTarget,
                    onBack = close,
                    // Save or Back in the edit screen returns to this list.
                    onOpen = { id -> openActivityRow(id, Opened.MOVEMENTS) },
                    potsOn = potsOn,
                    onOpenPot = { id -> openPot(id, Opened.MOVEMENTS) },
                )
                Opened.POT -> PotScreen(
                    repository,
                    potId = potId,
                    onBack = closePot,
                    onAddMoney = { openPotMove(null, false) },
                    onTakeOut = { openPotMove(null, true) },
                    onOpenMove = { id ->
                        scope.launch { repository.getPotMove(id)?.let { openPotMove(id, it.cents < 0) } }
                    },
                    onOpenExpense = { id ->
                        // Save or Back in the expense form returns to the pot.
                        returnTo = Opened.POT
                        openTransaction(id, TxKind.EXPENSE)
                    },
                )
                Opened.POT_MOVE -> key(potId, potMoveId, potMoveTakeOut) {
                    PotMoveScreen(repository, potId, potMoveId, potMoveTakeOut, onDone = close)
                }
                Opened.SETTINGS -> SettingsScreen(
                    currentVersion = currentVersion,
                    onBack = close,
                    onAccounts = { returnTo = Opened.SETTINGS; opened = Opened.ACCOUNTS },
                    onCategories = { returnTo = Opened.SETTINGS; opened = Opened.CATEGORIES },
                    onMonthlyBudgets = { returnTo = Opened.SETTINGS; opened = Opened.BUDGETS },
                    onOpeningBalances = { returnTo = Opened.SETTINGS; opened = Opened.OPENING_BALANCES },
                    onImport = { returnTo = Opened.SETTINGS; opened = Opened.IMPORT },
                    onImportCashew = { returnTo = Opened.SETTINGS; opened = Opened.CASHEW_IMPORT },
                    onBackup = { returnTo = Opened.SETTINGS; opened = Opened.BACKUP },
                    mainCurrency = mainCurrencyActions,
                    onCheckUpdates = onCheckUpdates,
                    updateCheck = updateCheckOn,
                    onUpdateCheck = onUpdateCheck,
                    investmentsTab = investmentsOn,
                    onInvestmentsTab = onInvestmentsOn,
                    budgets = budgetsOn,
                    onBudgets = onBudgets,
                    pots = potsOn,
                    onPots = onPots,
                    marketPrices = marketPricesOn,
                    onMarketPrices = onMarketPrices,
                    language = language,
                    onLanguage = onLanguage,
                    buttonHaptics = buttonHapticsOn,
                    onButtonHaptics = onButtonHaptics,
                    appLock = appLockOn,
                    onAppLock = onAppLock,
                    onShowTour = {
                        opened = Opened.NONE
                        tabTour = null
                        tutorial = TutorialStep.WELCOME
                        tab = Tab.HOME
                    },
                )
                Opened.CRYPTO_CASH -> CryptoCashScreen(
                    repository,
                    onBack = close,
                    onOpenTransfer = { id -> openTransfer(id, Opened.CRYPTO_CASH) },
                    onAddTransfer = { openTransfer(null, Opened.CRYPTO_CASH) },
                )
                Opened.CRYPTO_TRANSFER_EDIT -> CryptoTransferEditScreen(
                    repository, transferId, onDone = close,
                    ensureRates = { currency, date -> repository.ensureRates(currency, date, fetch = rateFetch) },
                )
                Opened.ACCOUNT_TRANSFER_EDIT -> AccountTransferEditScreen(
                    repository, accountTransferId, onDone = close,
                    ensureRates = { currency, date -> repository.ensureRates(currency, date, fetch = rateFetch) },
                )
                Opened.ACCOUNTS -> AccountsScreen(repository, onBack = close, onCurrencyAdded = {
                    // In the app's scope, not the page's: a refresh already running goes on after the user leaves.
                    scope.launch {
                        try {
                            repository.refreshRates(fetch = rateFetch)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Silent: the rates stay as they were; the next try is the next currency added, or the next start.
                        }
                    }
                })
                Opened.CATEGORIES -> CategoriesScreen(repository, onBack = close)
                Opened.BUDGETS -> BudgetsScreen(repository, onBack = close)
                Opened.OPENING_BALANCES -> OpeningBalancesScreen(
                    repository, onBack = close,
                    ensureRates = { currency, date -> repository.ensureRates(currency, date, fetch = rateFetch) },
                )
                Opened.IMPORT -> ImportScreen(
                    repository, onBack = close,
                    history = { codes, oldest -> repository.ensureHistory(codes, oldest, fetch = rateFetch) },
                )
                Opened.CASHEW_IMPORT -> CashewImportScreen(
                    repository, onBack = close,
                    history = { codes, oldest -> repository.ensureHistory(codes, oldest, fetch = rateFetch) },
                )
                Opened.BACKUP -> BackupScreen(repository, appVersion = currentVersion, onBack = close)
                Opened.NONE -> Unit
            }
        }
        return
    }

    if (tutorial == TutorialStep.WELCOME) {
        TutorialWelcome(
            onStart = if (askOptions) {
                { askOptions = false; tutorial = null; optionsThenTour = true }
            } else {
                {
                    tutorial = TutorialStep.ADD_EXPENSE
                    tab = Tab.HOME
                }
            },
            onSkip = {
                endTour(false)
                if (askOptions) { askOptions = false; optionsThenTour = false }
            },
        )
    }
    optionsThenTour?.let { thenTour ->
        TutorialOptions(
            investmentsTab = investmentsOn, onInvestmentsTab = onInvestmentsOn,
            budgets = budgetsOn, onBudgets = onBudgets,
            pots = potsOn, onPots = onPots,
            marketPrices = marketPricesOn, onMarketPrices = onMarketPrices,
            buttonHaptics = buttonHapticsOn, onButtonHaptics = onButtonHaptics,
            appLock = appLockOn, onAppLock = onAppLock,
            updateCheck = updateCheckOn, onUpdateCheck = onUpdateCheck,
            onContinue = {
                optionsThenTour = null
                if (thenTour) {
                    tutorial = TutorialStep.ADD_EXPENSE
                    tab = Tab.HOME
                }
            },
        )
    }

    // While a tour runs no tab can be tapped or swiped to (the content takes no touch either, see TourSpotlight).
    // On Home during Add expense only the Add expense button works (the other Home callbacks are ignored below).
    val tourLocked = tutorial == TutorialStep.ADD_EXPENSE || tutorial == TutorialStep.TOUR || tabTour != null
    val homeLocked = tutorial == TutorialStep.ADD_EXPENSE
    val allowedTabs: Set<Tab> = if (tourLocked) emptySet() else tabs.toSet()

    val onSelectTab = { target: Tab -> if (target in allowedTabs) showTab(target) }

    // The double-tap counter of each tab; the shown tab's value goes to its page through LocalTabReset.
    val tabResets = remember { mutableStateMapOf<Tab, Int>() }
    // Back to the default layout of a tab, as on a fresh start. The Bars or Lines choice of Trends is a saved preference: kept.
    val resetTab = { target: Tab ->
        when (target) {
            Tab.HOME -> Unit
            Tab.SUMMARY -> {
                summaryPeriod.reset()
                summaryEarned = false
            }
            Tab.TRENDS -> trendsState.reset()
            Tab.ACTIVITY -> activityState.reset()
            Tab.INVESTMENTS -> investmentsSection = InvestmentsSection.STOCKS
            Tab.POTS -> Unit
        }
        tabResets[target] = (tabResets[target] ?: 0) + 1
    }
    // Two taps on the same tab within the system double-tap time reset it. The first tap opens the tab at once.
    // A swipe on the bar is no tap: it forgets the stored tap, so a tap, a swipe and a tap do not count as a double tap.
    val doubleTapTimeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTap by remember { mutableStateOf<Pair<Tab, Long>?>(null) }
    val onTapTab = { target: Tab ->
        if (target in allowedTabs) {
            val now = SystemClock.uptimeMillis()
            val last = lastTap
            if (last != null && last.first == target && now - last.second < doubleTapTimeout) {
                lastTap = null
                resetTab(target)
            } else {
                lastTap = target to now
            }
            showTab(target)
        }
    }

    // Swipe left goes to the next tab in the visible list, right to the previous one; no wrap-around. Off during the tour.
    val stepTab = { step: Int ->
        lastTap = null
        if (!tourLocked) tabs.getOrNull(tabs.indexOf(tab) + step)?.let(onSelectTab)
    }

    // Tab tour: system Back closes it. First-run tour: Back goes to the previous stop.
    BackHandler(enabled = tabTour != null) { closeTabTour() }
    BackHandler(enabled = tutorial == TutorialStep.TOUR && tourIndex > 0) { goToStop(fullStops, tourIndex - 1) }
    CompositionLocalProvider(LocalTourTargets provides tourTargets) {
        Scaffold(
            bottomBar = { BottomTabs(tabs, allowed = allowedTabs, selected = tab, onSelect = onTapTab, onStep = stepTab) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("tab-content")) {
                    // Every tab change slides the page, by swipe or tap; the page leaving keeps its own tab (shownTab).
                    AnimatedContent(
                        targetState = tab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { slideTransform(tabs.indexOf(targetState) > tabs.indexOf(initialState)) },
                    ) { shownTab ->
                        CompositionLocalProvider(LocalTabReset provides (tabResets[shownTab] ?: 0)) {
                            when (shownTab) {
                                Tab.HOME -> HomeScreen(
                                    repository,
                                    onAddExpense = { openTransaction(null, TxKind.EXPENSE) },
                                    onAddEarning = { if (!homeLocked) openTransaction(null, TxKind.INCOME) },
                                    onAddTransfer = { if (!homeLocked) openAccountTransfer(null, Opened.NONE) },
                                    onAddTrade = { if (!homeLocked) openTrade(null, Opened.NONE, AssetClass.STOCK, "") },
                                    showInvestments = investmentsOn,
                                    onOpenInvestments = {
                                        if (!homeLocked) {
                                            if (shownTab != Tab.INVESTMENTS) investmentsEntries++
                                            tab = Tab.INVESTMENTS
                                        }
                                    },
                                    onOpenSettings = { if (!homeLocked) opened = Opened.SETTINGS },
                                    onOpenMovements = { target -> if (!homeLocked) openMovements(target) },
                                    onShowTour = { startTabTour(Tab.HOME) },
                                )
                                Tab.SUMMARY -> SummaryScreen(
                                    repository,
                                    summaryPeriod,
                                    earned = summaryEarned,
                                    onEarned = { summaryEarned = it },
                                    onOpenEntries = openEntries,
                                    onOpenMovements = openMovements,
                                    budgetsOn = budgetsOn,
                                    // Back from the page returns to the tab: returnTo stays NONE.
                                    onOpenBudgets = { opened = Opened.BUDGETS },
                                    onShowTour = { startTabTour(Tab.SUMMARY) },
                                )
                                Tab.TRENDS -> TrendsScreen(repository, trendsState, onOpenMovements = openMovements, onOpenCategoryEntries = openTrendsEntries, onShowTour = { startTabTour(Tab.TRENDS) })
                                Tab.ACTIVITY -> ActivityScreen(repository, onOpen = { id -> openActivityRow(id, Opened.NONE) }, state = activityState, onShowTour = { startTabTour(Tab.ACTIVITY) })
                                Tab.POTS -> PotsScreen(
                                    repository,
                                    onOpenPot = { id -> openPot(id, Opened.NONE) },
                                    onShowTour = { startTabTour(Tab.POTS) },
                                )
                                Tab.INVESTMENTS -> InvestmentsScreen(
                                    repository,
                                    marketPricesOn = marketPricesOn,
                                    fetchOnEntry = marketPricesOn && investmentsFetchedEntry != investmentsEntries,
                                    onEntryFetch = { investmentsFetchedEntry = investmentsEntries },
                                    fetchPrices = fetchPrices,
                                    search = search,
                                    priceStatus = priceStatus,
                                    // The new trade starts with the asset of the sub-tab: Crypto on the Crypto sub-tab.
                                    onAddTrade = {
                                        val asset = if (investmentsSection == InvestmentsSection.CRYPTO) AssetClass.CRYPTO else AssetClass.STOCK
                                        openTrade(null, Opened.NONE, asset, "")
                                    },
                                    section = investmentsSection,
                                    onSection = { investmentsSection = it },
                                    onOpenTrade = { id -> openTrade(id, Opened.NONE, AssetClass.STOCK, "") },
                                    onOpenStock = { ticker ->
                                        stockTicker = ticker
                                        stockAsset = AssetClass.STOCK
                                        opened = Opened.STOCK_TRADES
                                    },
                                    onOpenCoin = { coin ->
                                        stockTicker = coin
                                        stockAsset = AssetClass.CRYPTO
                                        opened = Opened.STOCK_TRADES
                                    },
                                    onOpenOther = { kind ->
                                        otherKindIndex = kind.ordinal
                                        opened = Opened.OTHER_INVESTMENTS
                                    },
                                    onOpenCryptoCash = { opened = Opened.CRYPTO_CASH },
                                    onShowTour = { startTabTour(Tab.INVESTMENTS) },
                                )
                            }
                        }
                    }
                    // A tour stop dims the content and takes its touches (the card and the bottom bar stay outside).
                    if (stop != null) {
                        TourSpotlight(tourTargets)
                    } else if (tutorial == TutorialStep.ADD_EXPENSE) {
                        // Touches pass through: the button itself works, the rest of Home is locked.
                        TourSpotlight(tourTargets, blockTouches = false)
                    }
                }
                // The card of the current stop, under the tab content and above the bottom bar: it never covers content.
                val cardModifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                val total = fullStops.size + 2
                when {
                    tutorial == TutorialStep.ADD_EXPENSE -> TourCard(
                        1, total, R.string.tutorial_add_expense, R.string.tutorial_skip, { endTour(false) },
                        onBack = null, nextLabel = null, onNext = null, modifier = cardModifier,
                    )
                    tutorial == TutorialStep.TOUR && stop != null -> {
                        val fullLast = tourIndex == fullStops.lastIndex
                        TourCard(
                            tourIndex + 3, total, stop.text, R.string.tutorial_skip, { endTour(false) },
                            onBack = if (tourIndex > 0) ({ goToStop(fullStops, tourIndex - 1) }) else null,
                            nextLabel = if (fullLast) R.string.tutorial_finish else R.string.tour_next,
                            onNext = if (fullLast) ({ endTour(true) }) else ({ goToStop(fullStops, tourIndex + 1) }),
                            modifier = cardModifier,
                        )
                    }
                    tabTour != null && stop != null && tabStops != null -> {
                        val tabLast = tourIndex == tabStops.lastIndex
                        TourCard(
                            tourIndex + 1, tabStops.size, stop.text, R.string.tour_close, closeTabTour,
                            onBack = if (tourIndex > 0) ({ goToStop(tabStops, tourIndex - 1) }) else null,
                            nextLabel = if (tabLast) R.string.tour_done else R.string.tour_next,
                            onNext = if (tabLast) closeTabTour else ({ goToStop(tabStops, tourIndex + 1) }),
                            modifier = cardModifier,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Flat tab bar: no line above it. One equal cell per visible tab, 72 dp high, and one font size for all labels
 * (the largest that fits every name in its cell, measured in Medium so the selected one fits too; 9 dp minimum).
 * A horizontal swipe on the bar calls [onStep] (+1 next tab, -1 previous).
 */
@Composable
private fun BottomTabs(tabs: List<Tab>, allowed: Set<Tab>, selected: Tab, onSelect: (Tab) -> Unit, onStep: (Int) -> Unit) {
    val t = appColors()
    val labelStyle = MaterialTheme.typography.labelSmall
    val labels = tabs.map { stringResource(it.labelRes) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .background(t.background)
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .testTag("bottom-tabs")
            .horizontalSwipe(onSwipeLeft = { onStep(1) }, onSwipeRight = { onStep(-1) }),
    ) {
        // Measured 8 dp narrower than the cell: a label never touches its neighbour or the screen edge.
        val size = commonLabelSize(labels, labelStyle.copy(fontWeight = FontWeight.Medium), maxWidth / tabs.size - 8.dp)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = tab == selected
                val color = if (isSelected) t.textPrimary else t.textSecondary
                Column(
                    Modifier
                        .weight(1f)
                        .height(72.dp)
                        // A tab not allowed by the tour keeps its look but takes no tap.
                        .selectable(selected = isSelected, enabled = tab in allowed, role = Role.Tab, onClick = { onSelect(tab) })
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = labels[index],
                        modifier = Modifier.fillMaxWidth(),
                        style = labelStyle.copy(
                            fontSize = size,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = color,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
