package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.ui.components.PillButton

/** The steps of the first-run tour. Practice rows are saved with Source.TUTORIAL and deleted at its end. */
enum class TutorialStep { WELCOME, ADD_EXPENSE, FILL_FORM, SEE_HOME, SEE_SPENDING, SEE_ACTIVITY }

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

/** Hint card for one step. Finish replaces Skip on the last step. */
@Composable
fun TutorialHint(step: TutorialStep, onSkip: () -> Unit, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    val last = step == TutorialStep.SEE_ACTIVITY
    Surface(
        modifier = modifier.fillMaxWidth().testTag("tutorial_hint"),
        shape = MaterialTheme.shapes.medium,
        color = appColors().fill,
    ) {
        // The 4 dp top keeps the Skip button close to the card's edge; the last card has no Skip.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = if (last) 16.dp else 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tutorial_step, step.ordinal, TutorialStep.entries.size - 1),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                if (!last) TextButton(onClick = onSkip) { Text(stringResource(R.string.tutorial_skip)) }
            }
            Text(
                stringResource(hintText(step)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (last) {
                PillButton(
                    text = stringResource(R.string.tutorial_finish),
                    onClick = onFinish,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private fun hintText(step: TutorialStep): Int = when (step) {
    TutorialStep.WELCOME -> R.string.tutorial_welcome_text
    TutorialStep.ADD_EXPENSE -> R.string.tutorial_add_expense
    TutorialStep.FILL_FORM -> R.string.tutorial_fill_form
    TutorialStep.SEE_HOME -> R.string.tutorial_see_home
    TutorialStep.SEE_SPENDING -> R.string.tutorial_see_spending
    TutorialStep.SEE_ACTIVITY -> R.string.tutorial_see_activity
}
