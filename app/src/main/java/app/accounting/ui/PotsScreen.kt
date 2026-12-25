package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AccountEntity
import app.accounting.data.PotPart
import app.accounting.ui.components.EmptyState
import app.accounting.ui.components.FormField
import app.accounting.ui.components.HeroAmount
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.ScreenTitle
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/** The parts of one pot as "Bank €300.00 · Cash €50.00": each account's short name and its amount, in account order. */
@Composable
internal fun potWhere(parts: List<PotPart>, accounts: List<AccountEntity>): String {
    val sorted = parts.sortedBy { p -> accounts.indexOfFirst { it.store == p.store }.let { if (it < 0) Int.MAX_VALUE else it } }
    val pieces = sorted.map { p -> storeLabel(p.store, accounts, short = true) + " " + formatCents(p.cents, currency = p.currency) }
    return pieces.joinToString(" · ")
}

/**
 * The Pots tab: the money set aside, in total and per pot. A tap opens a pot; "New pot" asks for a name, then opens
 * the new pot. Figures wait for the database: no zero shows before the parts have loaded.
 */
@Composable
fun PotsScreen(repository: AccountingRepository, onOpenPot: (Long) -> Unit, onShowTour: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val accounts = rememberAccounts(repository)
    // Null until the database answers.
    val pots by remember { repository.observePots() }.collectAsState(initial = null)
    val parts by remember { repository.observePotParts() }.collectAsState(initial = null)
    val latest by remember { repository.observeLatestRates() }.collectAsState(initial = null)
    val loaded = pots != null && parts != null && latest != null
    val main = mainCurrencyCode
    val allParts = parts.orEmpty()
    val rates = latest.orEmpty()
    val total = allParts.sumOf { mainValueOf(it.cents, it.currency, main, rates) ?: 0L }
    val missing = allParts.map { it.currency }.distinct().filter { it != main && rates[it] == null }.sorted()
    val missingText = missing.map { stringResource(R.string.cur_no_rate, it) }.joinToString("\n")
    var newOpen by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    ScrollToTopOnReset { list.animateScrollToItem(0) }

    Column(Modifier.fillMaxSize().background(appColors().background)) {
        LazyColumn(Modifier.weight(1f), state = list) {
            item {
                ScreenTitle(text = stringResource(R.string.pots_title), onHelp = onShowTour)
            }
            item {
                Column(Modifier.fillMaxWidth().tourTarget(TourKeys.POTS_TOTAL)) {
                    HeroAmount(
                        caption = stringResource(R.string.pots_total),
                        amount = if (loaded) formatCents(total) else "",
                    )
                    if (loaded && missing.isNotEmpty()) {
                        Text(
                            missingText,
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors().textSecondary,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
            if (loaded && pots.orEmpty().isEmpty()) {
                item { EmptyState(stringResource(R.string.pots_empty)) }
            }
            if (loaded) {
                items(pots.orEmpty(), key = { it.id }) { pot ->
                    val mine = allParts.filter { it.potId == pot.id }
                    ValueRow(
                        label = pot.name,
                        value = formatCents(mine.sumOf { mainValueOf(it.cents, it.currency, main, rates) ?: 0L }),
                        supporting = potWhere(mine, accounts).ifEmpty { null },
                        onClick = { onOpenPot(pot.id) },
                    )
                }
            }
        }
        // Fixed at the bottom, like Home's buttons.
        Box(Modifier.screenPadding().fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
            PillButton(
                text = stringResource(R.string.pots_new),
                onClick = { newOpen = true },
                modifier = Modifier.fillMaxWidth().tourTarget(TourKeys.POTS_NEW),
            )
        }
    }

    if (newOpen) {
        val taken = pots.orEmpty().map { it.name }
        PotNameDialog(
            title = stringResource(R.string.pots_new),
            initial = "",
            taken = taken,
            onSave = { name ->
                // A second tap before the dialog leaves composition finds it closed: one pot only.
                if (newOpen) {
                    newOpen = false
                    // The screen's scope, not the dialog's: the new pot is written even though the dialog closes first.
                    scope.launch { onOpenPot(repository.addPot(name)) }
                }
            },
            onDismiss = { newOpen = false },
        )
    }
}

/**
 * A dialog with one name field, for a new pot or a rename. [taken] are the other pots' names (ignoring case); a blank or
 * taken name is refused in the dialog. [onDelete] adds a Delete button (the caller shows its confirmation).
 */
@Composable
internal fun PotNameDialog(
    title: String,
    initial: String,
    taken: List<String>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    // The message's resource id, so the saved state stays in the app's language.
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                FormField(
                    value = text,
                    onValueChange = {
                        text = clampAccountName(it)
                        error = null
                    },
                    label = stringResource(R.string.pot_name),
                    error = error?.let { stringResource(it) },
                )
                // Not in the button row: three buttons do not fit a small screen in Italian.
                if (onDelete != null) {
                    // No start padding: the text lines up with the field.
                    TextButton(onClick = onDelete, contentPadding = PaddingValues(end = 12.dp)) {
                        Text(stringResource(R.string.pot_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = text.trim()
                val problem = when {
                    clean.isEmpty() -> R.string.cat_name_blank
                    taken.any { it.equals(clean, ignoreCase = true) } -> R.string.pot_name_taken
                    else -> null
                }
                if (problem == null) onSave(clean) else error = problem
            }) { Text(stringResource(R.string.edit_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
}
