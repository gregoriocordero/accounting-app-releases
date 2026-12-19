package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.importer.SkipReason
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

@Composable
fun ImportScreen(
    repository: AccountingRepository,
    onBack: () -> Unit,
    history: HistoryFetch = { codes, oldest -> repository.ensureHistory(codes, oldest) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var excelUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var excelName by rememberSaveable { mutableStateOf<String?>(null) }
    var rulesUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var rulesName by rememberSaveable { mutableStateOf<String?>(null) }
    var imported by rememberSaveable { mutableStateOf<Int?>(null) }
    var plan by remember { mutableStateOf<ImportPlan?>(null) }
    var replacedOpenings by remember { mutableStateOf<List<Store>>(emptyList()) }
    val accounts = rememberAccounts(repository)
    var errorText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var readingRates by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    val excelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            excelUri = uri
            excelName = context.displayName(uri)
            plan = null
            errorText = null
            imported = null
        }
    }
    val rulesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            rulesUri = uri
            rulesName = context.displayName(uri)
            plan = null
            errorText = null
        }
    }

    fun analyze() {
        val excel = excelUri ?: return
        val rules = rulesUri
        scope.launch {
            busy = true
            plan = null
            errorText = null
            imported = null
            try {
                val analyzed = withContext(Dispatchers.IO) {
                    val saved = repository.currentRules()
                    val incomeNames = repository.customIncomeNames()
                    val csv = rules?.let { context.openOrThrow(it).bufferedReader(Charsets.UTF_8).use { r -> r.readText() } }
                    context.openOrThrow(excel).use { analyzeImport(it, csv, saved, incomeNames) }
                }
                plan = analyzed
                val manual = repository.observeManualOpenings().first()
                replacedOpenings = analyzed.result.expenses
                    .filter { it.kind == TxKind.OPENING }
                    .map { it.store }
                    .distinct()
                    .filter { it in manual }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = e.message ?: context.getString(R.string.import_failed)
            } finally {
                busy = false
            }
        }
    }

    fun importNow(current: ImportPlan) {
        scope.launch {
            busy = true
            errorText = null
            try {
                // The workbook is in euro: its rates, and the main currency's, are needed from the oldest row.
                val mainCode = repository.observeMainCurrency().first()
                val oldest = listOfNotNull(
                    current.result.expenses.minOfOrNull { it.date },
                    current.trades.minOfOrNull { it.date },
                    current.cryptoTrades.minOfOrNull { it.date },
                    current.cryptoTransfers.minOfOrNull { it.date },
                ).minOrNull()
                readingRates = true
                val failed = try {
                    fetchImportRates(setOf("EUR") - mainCode, mainCode, oldest, history)
                } finally {
                    readingRates = false
                }
                if (failed.isNotEmpty()) {
                    errorText = context.getString(R.string.import_rates_failed, failed.sorted().joinToString(", "))
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    repository.replaceImported(
                        current.result.expenses,
                        current.rules,
                        current.trades,
                        current.tradeRows,
                        current.cryptoTrades,
                        current.cryptoTransfers,
                    )
                }
                imported = current.result.expenses.size
                plan = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = e.message ?: context.getString(R.string.import_failed)
            } finally {
                busy = false
            }
        }
    }

    if (confirming) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.import_from_excel)) },
            text = { Text(stringResource(R.string.import_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    plan?.let { importNow(it) }
                }) { Text(stringResource(R.string.import_import)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.import_cancel)) }
            },
        )
    }

    // Analyze is the main step until there is a plan; then Import is.
    val hasPlan = plan != null
    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(stringResource(R.string.import_from_excel), onBack)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .screenPadding()
                .padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                stringResource(R.string.import_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = appColors().textSecondary,
            )

            // The file name sits 4 dp under its button, 20 dp from the next one.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PillButton(
                    text = stringResource(R.string.import_choose_excel),
                    onClick = { excelPicker.launch(arrayOf(EXCEL_MIME, "application/octet-stream")) },
                    primary = false,
                    tonal = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    excelName ?: stringResource(R.string.import_no_file),
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors().textSecondary,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PillButton(
                    text = stringResource(R.string.import_choose_rules),
                    onClick = { rulesPicker.launch(arrayOf("text/*", "application/csv", "application/octet-stream")) },
                    primary = false,
                    tonal = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    rulesName ?: stringResource(R.string.import_no_file),
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors().textSecondary,
                )
            }

            PillButton(
                text = stringResource(R.string.import_analyze),
                onClick = { analyze() },
                primary = !hasPlan,
                tonal = hasPlan,
                enabled = excelUri != null && !busy,
                modifier = Modifier.fillMaxWidth(),
            )

            if (busy) CircularProgressIndicator()
            if (readingRates) Text(stringResource(R.string.import_rates_reading))

            errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            imported?.let { n ->
                Text(context.resources.getQuantityString(R.plurals.import_done, n, n), style = MaterialTheme.typography.titleMedium)
            }

            plan?.let { PlanPreview(it, replacedOpenings, accounts) }

            PillButton(
                text = stringResource(R.string.import_import),
                onClick = { confirming = true },
                primary = hasPlan,
                tonal = !hasPlan,
                enabled = hasPlan && !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlanPreview(plan: ImportPlan, replacedOpenings: List<Store>, accounts: List<AccountEntity>) {
    val summary = plan.result.summary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.import_to_import, summary.imported),
            style = MaterialTheme.typography.titleMedium,
        )
        val kinds = summary.countsByKind
        Text(stringResource(R.string.import_count_expenses, kinds[TxKind.EXPENSE] ?: 0, summary.refunds))
        Text(stringResource(R.string.import_count_income, kinds[TxKind.INCOME] ?: 0))
        Text(stringResource(R.string.import_count_transfers, kinds[TxKind.TRANSFER] ?: 0))
        val purchases = plan.trades.count { it.side == TradeSide.BUY }
        Text(stringResource(R.string.import_count_trades, plan.trades.size, purchases, plan.trades.size - purchases))
        Text(stringResource(R.string.import_count_linked, plan.linkedTrades))
        if (plan.titoliSkippedRows.isNotEmpty()) {
            Text(
                stringResource(
                    R.string.import_titoli_skipped,
                    plan.titoliSkippedRows.size,
                    plan.titoliSkippedRows.joinToString(", "),
                ),
            )
        }
        if (plan.cryptoTrades.isNotEmpty() || plan.cryptoTransfers.isNotEmpty()) {
            Text(stringResource(R.string.import_count_crypto, plan.cryptoTrades.size, plan.cryptoTransfers.size))
        }
        if (plan.krakenDatesFromAbove > 0) {
            Text(stringResource(R.string.import_crypto_dates_from_above, plan.krakenDatesFromAbove))
        }
        if (plan.krakenSkippedRows.isNotEmpty()) {
            Text(
                stringResource(
                    R.string.import_kraken_skipped,
                    plan.krakenSkippedRows.size,
                    plan.krakenSkippedRows.joinToString(", "),
                ),
            )
        }
        Text(stringResource(R.string.import_count_opening, summary.openingAdjustments.size))
        replacedOpenings.forEach { store ->
            Text(stringResource(R.string.import_opening_replaced, storeLabel(store, accounts)))
        }
        if (summary.skipped.isNotEmpty()) {
            Text(stringResource(R.string.import_skipped_title), style = MaterialTheme.typography.titleSmall)
            SkipReason.entries.forEach { reason ->
                Text(stringResource(R.string.import_skip_row, skipLabel(reason), summary.skipped[reason] ?: 0))
            }
        }
        if (summary.dateFixes.isNotEmpty()) {
            Text(
                stringResource(
                    R.string.import_date_fixes,
                    summary.dateFixes.size,
                    summary.dateFixes.joinToString(", "),
                ),
            )
        }
        Text(stringResource(R.string.import_unmatched, summary.unmatched))
        Text(
            if (plan.rulesFromFile) {
                stringResource(R.string.import_rules_from_file, plan.rules.size)
            } else {
                stringResource(R.string.import_rules_saved, plan.rules.size)
            },
        )
    }
}

@Composable
internal fun skipLabel(reason: SkipReason): String = stringResource(
    when (reason) {
        SkipReason.INVALID_AMOUNT -> R.string.import_skip_invalid_amount
        SkipReason.ZERO_AMOUNT -> R.string.import_skip_zero_amount
    },
)

private const val EXCEL_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

internal fun Context.openOrThrow(uri: Uri): InputStream =
    contentResolver.openInputStream(uri) ?: throw IOException(getString(R.string.import_error_open))

internal fun Context.displayName(uri: Uri): String? =
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment
