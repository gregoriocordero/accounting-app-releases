package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import app.accounting.R
import app.accounting.ui.components.PillButton

/** The steps of the first-run tour. Practice rows are saved with Source.TUTORIAL and deleted at its end. */
enum class TutorialStep { WELCOME, ADD_EXPENSE, FILL_FORM, TOUR }

object Tutorial {
    /** Tests set this to false so the tour never opens on its own. */
    @Volatile
    var autoStartEnabled = true

    private const val PREFS = "tutorial"
    private const val KEY_DONE = "done"

    fun isDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

    fun markDone(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, true).apply()
    }
}

/** Dialog shown once, on an empty ledger. */
@Composable
fun TutorialWelcome(onStart: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onSkip,
        title = { Text(stringResource(R.string.tutorial_welcome_title)) },
        text = { Text(stringResource(R.string.tutorial_welcome_text)) },
        confirmButton = { TextButton(onClick = onStart) { Text(stringResource(R.string.tutorial_start)) } },
        dismissButton = { TextButton(onClick = onSkip) { Text(stringResource(R.string.tutorial_skip)) } },
    )
}

/** First start only: the Settings switches, right after the Welcome dialog. */
@Composable
fun TutorialOptions(
    investmentsTab: Boolean, onInvestmentsTab: (Boolean) -> Unit,
    budgets: Boolean, onBudgets: (Boolean) -> Unit,
    pots: Boolean = false, onPots: (Boolean) -> Unit = {},
    marketPrices: Boolean, onMarketPrices: (Boolean) -> Unit,
    buttonHaptics: Boolean, onButtonHaptics: (Boolean) -> Unit,
    appLock: Boolean, onAppLock: (Boolean) -> Unit,
    updateCheck: Boolean, onUpdateCheck: (Boolean) -> Unit,
    onContinue: () -> Unit,
) {
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onContinue,
        title = { Text(stringResource(R.string.tutorial_options_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.tutorial_options_text))
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_investments_tab),
                    supporting = stringResource(R.string.settings_investments_tab_supporting),
                    checked = investmentsTab,
                    onCheckedChange = onInvestmentsTab,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_budgets),
                    supporting = stringResource(R.string.settings_budgets_supporting),
                    checked = budgets,
                    onCheckedChange = onBudgets,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_pots),
                    supporting = stringResource(R.string.settings_pots_supporting),
                    checked = pots,
                    onCheckedChange = onPots,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_market_prices),
                    supporting = stringResource(R.string.settings_market_prices_supporting),
                    checked = marketPrices,
                    onCheckedChange = onMarketPrices,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_button_haptics),
                    supporting = stringResource(R.string.settings_button_haptics_supporting),
                    checked = buttonHaptics,
                    onCheckedChange = onButtonHaptics,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_app_lock),
                    supporting = stringResource(R.string.settings_app_lock_supporting),
                    checked = appLock,
                    onCheckedChange = onAppLock,
                    horizontalPadding = 0.dp,
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.update_auto_title),
                    supporting = stringResource(R.string.update_auto_supporting),
                    checked = updateCheck,
                    onCheckedChange = onUpdateCheck,
                    horizontalPadding = 0.dp,
                )
            }
        },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.tutorial_continue)) } },
    )
}

/** Keys of the elements a tour stop can spotlight; each is set on one element with Modifier.tourTarget. */
object TourKeys {
    const val HOME_HELP = "home_help"; const val HOME_ADD_EXPENSE = "home_add_expense"; const val HOME_ACCOUNTS = "home_accounts"; const val HOME_BUTTONS = "home_buttons"; const val HOME_SETTINGS = "home_settings"
    const val SUMMARY_HELP = "summary_help"; const val SUMMARY_KIND = "summary_kind"; const val SUMMARY_PERIOD = "summary_period"; const val SUMMARY_CHART = "summary_chart"; const val SUMMARY_LEGEND = "summary_legend"; const val SUMMARY_METHODS = "summary_methods"; const val SUMMARY_BUDGETS = "summary_budgets"
    const val TRENDS_HELP = "trends_help"; const val TRENDS_VIEW = "trends_view"; const val TRENDS_ACCOUNTS = "trends_accounts"; const val TRENDS_CHART = "trends_chart"; const val TRENDS_CATEGORY = "trends_category"
    const val ACTIVITY_HELP = "activity_help"; const val ACTIVITY_MONTH = "activity_month"; const val ACTIVITY_SEARCH = "activity_search"; const val ACTIVITY_FILTER = "activity_filter"; const val ACTIVITY_ROWS = "activity_rows"
    const val INV_HELP = "inv_help"; const val INV_SECTION = "inv_section"; const val INV_HERO = "inv_hero"; const val INV_STATUS = "inv_status"; const val INV_REFRESH = "inv_refresh"; const val INV_ADD_TRADE = "inv_add_trade"
    const val POTS_TOTAL = "pots_total"; const val POTS_NEW = "pots_new"
}

/** One stop of a tour: the tab it shows, its text, and the elements it may spotlight (the first one on screen; none: the card alone). */
internal data class TourStop(val tab: Tab, @StringRes val text: Int, val targets: List<String> = emptyList())

/** The stops of one tab's tour. */
internal fun tabTourStops(tab: Tab, marketPricesOn: Boolean, budgetsOn: Boolean): List<TourStop> = when (tab) {
    Tab.HOME -> listOf(
        TourStop(tab, R.string.tour_home_accounts, listOf(TourKeys.HOME_ACCOUNTS)),
        TourStop(tab, R.string.tour_home_buttons, listOf(TourKeys.HOME_BUTTONS)),
        TourStop(tab, R.string.tour_home_settings, listOf(TourKeys.HOME_SETTINGS)),
    )
    Tab.SUMMARY -> buildList {
        add(TourStop(tab, R.string.tour_summary_kind, listOf(TourKeys.SUMMARY_KIND)))
        add(TourStop(tab, R.string.tour_summary_period, listOf(TourKeys.SUMMARY_PERIOD)))
        add(TourStop(tab, R.string.tour_summary_chart, listOf(TourKeys.SUMMARY_CHART, TourKeys.SUMMARY_LEGEND)))
        add(TourStop(tab, R.string.tour_summary_methods, listOf(TourKeys.SUMMARY_METHODS)))
        if (budgetsOn) add(TourStop(tab, R.string.tour_summary_budgets, listOf(TourKeys.SUMMARY_BUDGETS)))
    }
    Tab.TRENDS -> listOf(
        TourStop(tab, R.string.tour_trends_view, listOf(TourKeys.TRENDS_VIEW)),
        TourStop(tab, R.string.tour_trends_accounts, listOf(TourKeys.TRENDS_ACCOUNTS)),
        TourStop(tab, R.string.tour_trends_chart, listOf(TourKeys.TRENDS_CHART)),
        TourStop(tab, R.string.tour_trends_category, listOf(TourKeys.TRENDS_CATEGORY)),
    )
    Tab.ACTIVITY -> listOf(
        TourStop(tab, R.string.tour_activity_month, listOf(TourKeys.ACTIVITY_MONTH)),
        TourStop(tab, R.string.tour_activity_search, listOf(TourKeys.ACTIVITY_SEARCH)),
        TourStop(tab, R.string.tour_activity_filter, listOf(TourKeys.ACTIVITY_FILTER)),
        TourStop(tab, R.string.tour_activity_rows, listOf(TourKeys.ACTIVITY_ROWS)),
    )
    Tab.POTS -> listOf(
        TourStop(tab, R.string.tour_pots_text, listOf(TourKeys.POTS_TOTAL)),
        TourStop(tab, R.string.tour_pots_new_text, listOf(TourKeys.POTS_NEW)),
    )
    Tab.INVESTMENTS -> buildList {
        add(TourStop(tab, R.string.tour_inv_section, listOf(TourKeys.INV_SECTION)))
        add(TourStop(tab, R.string.tour_inv_hero, listOf(TourKeys.INV_HERO)))
        if (marketPricesOn) {
            add(TourStop(tab, R.string.tour_inv_prices, listOf(TourKeys.INV_STATUS, TourKeys.INV_REFRESH)))
        } else {
            add(TourStop(tab, R.string.tour_inv_prices_off))
        }
        add(TourStop(tab, R.string.tour_inv_add_trade, listOf(TourKeys.INV_ADD_TRADE)))
    }
}

/** The first-run tour after the practice expense: every visible tab in order, then the end stop on Home. */
internal fun fullTourStops(tabs: List<Tab>, marketPricesOn: Boolean, budgetsOn: Boolean): List<TourStop> =
    tabs.flatMap { tabTourStops(it, marketPricesOn, budgetsOn) } + TourStop(Tab.HOME, R.string.tour_end, listOf(TourKeys.HOME_HELP))

/** Where the tour targets are (window coordinates) and which ones the current stop spotlights. AppShell provides one. */
class TourTargets {
    val rects = mutableStateMapOf<String, Rect>()
    var active by mutableStateOf<List<String>>(emptyList())

    /** The first active key that is on screen, or null. */
    fun current(): String? = active.firstOrNull { it in rects }
}

val LocalTourTargets = staticCompositionLocalOf<TourTargets?> { null }

/** Marks this element as the tour target [key]: it records its bounds, and scrolls into view when its stop is shown. */
fun Modifier.tourTarget(key: String): Modifier = composed {
    val targets = LocalTourTargets.current ?: return@composed this
    if (targets.active.isEmpty()) return@composed this
    val requester = remember { BringIntoViewRequester() }
    DisposableEffect(key) { onDispose { targets.rects.remove(key) } }
    val isCurrent by remember(key, targets) { derivedStateOf { targets.current() == key } }
    LaunchedEffect(isCurrent) { if (isCurrent) requester.bringIntoView() }
    this.bringIntoViewRequester(requester).onGloballyPositioned { targets.rects[key] = it.boundsInWindow() }
}

/**
 * Over the tab content during a tour stop: takes every touch unless [blockTouches] is false, and dims the rest. Every
 * active target on screen is a rounded hole 6 dp larger than the target. With no target on screen it draws nothing.
 */
@Composable
fun TourSpotlight(targets: TourTargets, modifier: Modifier = Modifier, blockTouches: Boolean = true) {
    var own by remember { mutableStateOf(Rect.Zero) }
    val dark = isSystemInDarkTheme()
    val touches = if (blockTouches) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { own = it.boundsInWindow() }
            .then(touches)
            .drawBehind {
                val holes = targets.active.filter { it in targets.rects }
                if (holes.isEmpty()) return@drawBehind
                val path = Path().apply {
                    for (key in holes) {
                        val r = targets.rects[key] ?: continue
                        addRoundRect(RoundRect(r.translate(-own.topLeft).inflate(6.dp.toPx()), CornerRadius(12.dp.toPx())))
                    }
                }
                clipPath(path, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = if (dark) 0.6f else 0.45f)) }
            }
            .testTag("tour-spotlight"),
    )
}

/**
 * The card of a tour stop, under the tab content. [step] and [count] give "Step x of y". [closeLabel] is Skip in the
 * first-run tour, Close in a tab tour. Back shows only when [onBack] is set; the pill shows only when [onNext] is set.
 */
@Composable
fun TourCard(
    step: Int, count: Int, @StringRes text: Int,
    @StringRes closeLabel: Int, onClose: () -> Unit,
    onBack: (() -> Unit)?, @StringRes nextLabel: Int?, onNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("tutorial_hint"),
        shape = MaterialTheme.shapes.medium,
        color = appColors().fill,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tutorial_step, step, count),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose) { Text(stringResource(closeLabel)) }
            }
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (onBack != null || (onNext != null && nextLabel != null)) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.tour_back)) }
                    Spacer(Modifier.weight(1f))
                    if (onNext != null && nextLabel != null) {
                        PillButton(text = stringResource(nextLabel), onClick = onNext)
                    }
                }
            }
        }
    }
}
