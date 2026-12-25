package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.tapHaptics
import app.accounting.ui.components.ValueRow
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(
    currentVersion: String,
    onBack: () -> Unit,
    onAccounts: () -> Unit,
    onCategories: () -> Unit,
    onMonthlyBudgets: () -> Unit = {},
    onOpeningBalances: () -> Unit,
    onImport: () -> Unit,
    onImportCashew: () -> Unit,
    onBackup: () -> Unit,
    mainCurrency: MainCurrencyActions? = null,
    onCheckUpdates: () -> Unit,
    updateCheck: Boolean = false,
    onUpdateCheck: (Boolean) -> Unit = {},
    investmentsTab: Boolean,
    onInvestmentsTab: (Boolean) -> Unit,
    budgets: Boolean = true,
    onBudgets: (Boolean) -> Unit = {},
    pots: Boolean = false,
    onPots: (Boolean) -> Unit = {},
    marketPrices: Boolean = false,
    onMarketPrices: (Boolean) -> Unit = {},
    language: String? = null,
    onLanguage: (String?) -> Unit = {},
    buttonHaptics: Boolean = true,
    onButtonHaptics: (Boolean) -> Unit = {},
    appLock: Boolean = false,
    onAppLock: (Boolean) -> Unit = {},
    onShowTour: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val releasesUrl = "https://github.com/${UpdateChecker.RELEASES_REPO}"
    // A device without a browser or a link handler shows nothing, as the update Download button does.
    fun open(url: String) {
        runCatching { uriHandler.openUri(url) }
    }
    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(stringResource(R.string.tab_settings), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionHeader(stringResource(R.string.settings_group_data), top = 16.dp)
            ValueRow(label = stringResource(R.string.acc_title), value = "", chevron = true, onClick = onAccounts)
            if (mainCurrency != null) MainCurrencyRow(mainCurrency, onBackup)
            ValueRow(label = stringResource(R.string.categories), value = "", chevron = true, onClick = onCategories)
            if (budgets) ValueRow(label = stringResource(R.string.budgets_title), value = "", chevron = true, onClick = onMonthlyBudgets)
            ValueRow(label = stringResource(R.string.opening_title), value = "", chevron = true, onClick = onOpeningBalances)
            ValueRow(label = stringResource(R.string.import_from_excel), value = "", chevron = true, onClick = onImport)
            ValueRow(label = stringResource(R.string.cashew_title), value = "", chevron = true, onClick = onImportCashew)
            ValueRow(label = stringResource(R.string.backup_title), value = "", chevron = true, onClick = onBackup)

            SectionHeader(stringResource(R.string.inv_title))
            SettingsSwitchRow(
                label = stringResource(R.string.settings_investments_tab),
                supporting = stringResource(R.string.settings_investments_tab_supporting),
                checked = investmentsTab,
                onCheckedChange = onInvestmentsTab,
            )
            SettingsSwitchRow(
                label = stringResource(R.string.settings_market_prices),
                supporting = stringResource(R.string.settings_market_prices_supporting),
                checked = marketPrices,
                onCheckedChange = onMarketPrices,
            )
            Text(
                stringResource(R.string.settings_market_prices_note),
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = appColors().textSecondary,
            )

            SectionHeader(stringResource(R.string.settings_group_app))
            LanguageRow(language, onLanguage)
            SettingsSwitchRow(
                label = stringResource(R.string.settings_budgets),
                supporting = stringResource(R.string.settings_budgets_supporting),
                checked = budgets,
                onCheckedChange = onBudgets,
            )
            SettingsSwitchRow(
                label = stringResource(R.string.settings_pots),
                supporting = stringResource(R.string.settings_pots_supporting),
                checked = pots,
                onCheckedChange = onPots,
            )
            SettingsSwitchRow(
                label = stringResource(R.string.settings_button_haptics),
                supporting = stringResource(R.string.settings_button_haptics_supporting),
                checked = buttonHaptics,
                onCheckedChange = onButtonHaptics,
            )
            SettingsSwitchRow(
                label = stringResource(R.string.settings_app_lock),
                supporting = stringResource(R.string.settings_app_lock_supporting),
                checked = appLock,
                onCheckedChange = onAppLock,
            )

            SectionHeader(stringResource(R.string.settings_group_help))
            ValueRow(label = stringResource(R.string.settings_tutorial), value = "", chevron = true, onClick = onShowTour)
            ValueRow(
                label = stringResource(R.string.settings_manual),
                value = "",
                supporting = stringResource(R.string.settings_docs_supporting),
                chevron = true,
                onClick = { open(manualUrl(currentVersion, "how-to.pdf")) },
            )
            ValueRow(
                label = stringResource(R.string.settings_reference),
                value = "",
                supporting = stringResource(R.string.settings_docs_supporting),
                chevron = true,
                onClick = { open(manualUrl(currentVersion, "app-documentation.pdf")) },
            )

            SectionHeader(stringResource(R.string.settings_about))
            ValueRow(
                label = stringResource(R.string.app_name),
                value = stringResource(R.string.update_version, currentVersion),
            )
            ValueRow(label = stringResource(R.string.update_check), value = "", chevron = true, onClick = onCheckUpdates)
            SettingsSwitchRow(
                label = stringResource(R.string.update_auto_title),
                supporting = stringResource(R.string.update_auto_supporting),
                checked = updateCheck,
                onCheckedChange = onUpdateCheck,
            )
            ValueRow(
                label = stringResource(R.string.settings_releases),
                value = "",
                supporting = "github.com/${UpdateChecker.RELEASES_REPO}",
                chevron = true,
                modifier = Modifier.semantics { role = Role.Button },
                onClick = { open(releasesUrl) },
            )
            Text(
                stringResource(R.string.settings_data_local),
                modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                style = MaterialTheme.typography.bodySmall,
                color = appColors().textSecondary,
            )
        }
    }
}

/**
 * What the main currency row needs from the app. [scope] is the app's scope, not the page's: a change goes on when the
 * user leaves Settings. [change] converts everything and returns the codes whose rate is missing (nothing changed then).
 */
class MainCurrencyActions(
    val scope: CoroutineScope,
    val hasStoredData: suspend () -> Boolean,
    val change: suspend (String) -> Set<String>,
)

/**
 * The main currency row and its dialogs. Choosing another currency changes it at once when nothing is stored; otherwise
 * it asks first. While the change runs, a dialog that cannot be dismissed shows the progress.
 */
@Composable
private fun MainCurrencyRow(actions: MainCurrencyActions, onBackup: () -> Unit) {
    val current = mainCurrencyCode
    var picking by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var converting by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf<Set<String>?>(null) }
    val convert: suspend (String) -> Unit = { code ->
        converting = code
        try {
            val lacking = actions.change(code)
            if (lacking.isNotEmpty()) missing = lacking.sorted().toSet()
        } finally {
            converting = null
        }
    }

    ValueRow(label = stringResource(R.string.settings_main_currency), value = current, chevron = true, onClick = { picking = true })
    if (picking) {
        CurrencyPickerDialog(
            chosen = listOf(current),
            locked = emptySet(),
            single = true,
            title = stringResource(R.string.settings_main_currency),
            onDone = { codes ->
                picking = false
                val code = codes.single()
                if (code != current) actions.scope.launch { if (actions.hasStoredData()) pending = code else convert(code) }
            },
            onDismiss = { picking = false },
        )
    }
    pending?.let { code ->
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.settings_main_change_title, code)) },
            text = { Text(stringResource(R.string.settings_main_change_text, current, code)) },
            confirmButton = {
                TextButton(onClick = { pending = null; actions.scope.launch { convert(code) } }) {
                    Text(stringResource(R.string.settings_main_change))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { pending = null; onBackup() }) { Text(stringResource(R.string.settings_main_backup)) }
                    TextButton(onClick = { pending = null }) { Text(stringResource(R.string.edit_cancel)) }
                }
            },
        )
    }
    if (converting != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.settings_main_converting))
                }
            },
            confirmButton = {},
        )
    }
    missing?.let { codes ->
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { missing = null },
            text = { Text(stringResource(R.string.settings_main_missing, codes.joinToString(", "))) },
            confirmButton = { TextButton(onClick = { missing = null }) { Text(stringResource(R.string.settings_main_ok)) } },
        )
    }
}

/**
 * The language row and its dialog: the phone's language, English or Italiano. Each language is named in itself. Choosing one
 * closes the dialog; [onLanguage] stores it and recreates the Activity when it changed.
 */
@Composable
private fun LanguageRow(language: String?, onLanguage: (String?) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val systemLabel = stringResource(R.string.settings_language_system)
    val english = stringResource(R.string.settings_language_en)
    val italian = stringResource(R.string.settings_language_it)
    ValueRow(
        label = stringResource(R.string.settings_language),
        value = when (language) {
            "en" -> english
            "it" -> italian
            else -> systemLabel
        },
        chevron = true,
        onClick = { choosing = true },
    )
    if (choosing) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    LanguageOption(systemLabel, selected = language == null) { choosing = false; onLanguage(null) }
                    LanguageOption(english, selected = language == "en") { choosing = false; onLanguage("en") }
                    LanguageOption(italian, selected = language == "it") { choosing = false; onLanguage("it") }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.edit_cancel)) } },
        )
    }
}

/** One radio choice: the whole row is selectable, the RadioButton is only its visual. */
@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge, color = appColors().textPrimary)
    }
}

/** Link to a PDF attached to the GitHub release of [version] (the installed name, without a "v"). */
internal fun manualUrl(version: String, file: String): String =
    "https://github.com/${UpdateChecker.RELEASES_REPO}/releases/download/v$version/$file"

/** A label, a supporting line and a switch. The whole row toggles; the Switch is only its visual, so TalkBack reads one switch with its label. */
@Composable
internal fun SettingsSwitchRow(
    label: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    horizontalPadding: Dp = 24.dp,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = appColors().textPrimary)
            Text(supporting, style = MaterialTheme.typography.bodySmall, color = appColors().textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
