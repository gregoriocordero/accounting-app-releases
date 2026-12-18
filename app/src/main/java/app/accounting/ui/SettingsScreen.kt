package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.accounting.ui.components.ValueRow
import app.accounting.update.UpdateChecker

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
    onCheckUpdates: () -> Unit,
    updateCheck: Boolean = false,
    onUpdateCheck: (Boolean) -> Unit = {},
    investmentsTab: Boolean,
    onInvestmentsTab: (Boolean) -> Unit,
    budgets: Boolean = true,
    onBudgets: (Boolean) -> Unit = {},
    marketPrices: Boolean = false,
    onMarketPrices: (Boolean) -> Unit = {},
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
            SettingsSwitchRow(
                label = stringResource(R.string.settings_budgets),
                supporting = stringResource(R.string.settings_budgets_supporting),
                checked = budgets,
                onCheckedChange = onBudgets,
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
