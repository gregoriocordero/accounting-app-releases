package app.accounting.ui

import android.net.Uri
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.cashewAccountName
import app.accounting.data.displayName
import app.accounting.importer.CashewCsv
import app.accounting.importer.CashewFile
import app.accounting.importer.CashewFormatException
import app.accounting.importer.CashewRow
import app.accounting.importer.SkipReason
import app.accounting.model.CategoryKind
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CashewImportScreen(
    repository: AccountingRepository,
    onBack: () -> Unit,
    history: HistoryFetch = { codes, oldest -> repository.ensureHistory(codes, oldest) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var fileName by rememberSaveable { mutableStateOf<String?>(null) }
    var imported by rememberSaveable { mutableStateOf<Int?>(null) }
    var file by remember { mutableStateOf<CashewFile?>(null) }
    // The user's account choices for the file on screen: a null value is a new account. A new file clears them.
    var choices by rememberSaveable(stateSaver = ChoicesSaver) { mutableStateOf<Map<String, Store?>>(emptyMap()) }
    // Counts the picks, so that choosing the same file again (the same uri) reads it again.
    var picks by rememberSaveable { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    var readingRates by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    var choosingFor by remember { mutableStateOf<String?>(null) }
    val accounts by remember { repository.observeAccounts() }.collectAsState(initial = null)
    val categories by remember { repository.observeCategories() }.collectAsState(initial = null)
    val main by remember { repository.observeMainCurrency() }.collectAsState(initial = null)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            picks++
            fileName = context.displayName(picked)
            file = null
            choices = emptyMap()
            errorText = null
            imported = null
        }
    }

    // Reads the chosen file as soon as it is chosen, and again after a rotation (the uri is saved, the parse is not).
    LaunchedEffect(uri, picks) {
        val chosen = uri ?: return@LaunchedEffect
        reading = true
        errorText = null
        try {
            file = withContext(Dispatchers.IO) {
                CashewCsv.parse(context.openOrThrow(chosen).bufferedReader(Charsets.UTF_8).use { it.readText() })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CashewFormatException) {
            errorText = context.getString(R.string.cashew_not_cashew, e.missing.joinToString(", "))
        } catch (e: Exception) {
            errorText = e.message ?: context.getString(R.string.import_failed)
        } finally {
            reading = false
        }
    }

    fun importNow(rows: List<CashewRow>, accountMap: Map<String, Store?>) {
        scope.launch {
            busy = true
            errorText = null
            try {
                val mainCode = repository.observeMainCurrency().first()
                readingRates = true
                val failed = try {
                    fetchImportRates(rows.map { it.currency }.toSet() - mainCode, mainCode, rows.minOfOrNull { it.date }, history)
                } finally {
                    readingRates = false
                }
                if (failed.isNotEmpty()) {
                    errorText = context.getString(R.string.import_rates_failed, failed.sorted().joinToString(", "))
                    return@launch
                }
                withContext(Dispatchers.IO) { repository.replaceCashew(rows, accountMap) }
                imported = rows.size
                // Forget the file, so a rotation does not offer the same import again.
                uri = null
                fileName = null
                file = null
                choices = emptyMap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = e.message ?: context.getString(R.string.import_failed)
            } finally {
                busy = false
            }
        }
    }

    val loadedFile = file
    val loadedAccounts = accounts
    val loadedCategories = categories
    val rows: List<CashewRow> = if (loadedFile != null && loadedCategories != null) {
        toAppCategories(loadedFile.rows, loadedCategories) { it.displayName(context) }
    } else {
        emptyList()
    }
    val ready = loadedFile != null && loadedAccounts != null && loadedCategories != null
    val canImport = ready && rows.isNotEmpty() && !busy && !reading

    if (confirming && loadedFile != null && loadedAccounts != null) {
        val accountMap = accountChoices(loadedFile, loadedAccounts, choices)
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.cashew_title)) },
            text = { Text(stringResource(R.string.cashew_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    importNow(rows, accountMap)
                }) { Text(stringResource(R.string.import_import)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.import_cancel)) }
            },
        )
    }

    val chosen = choosingFor
    if (chosen != null && loadedFile != null && loadedAccounts != null) {
        val current = accountChoices(loadedFile, loadedAccounts, choices).getValue(chosen)
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { choosingFor = null },
            title = { Text(chosen.ifBlank { stringResource(R.string.cashew_default_name) }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    loadedAccounts.filter { !it.closed || it.store == current }.forEach { account ->
                        CategoryOption(
                            label = storeLabel(account.store, loadedAccounts),
                            selected = current == account.store,
                            onClick = {
                                choices = choices + (chosen to account.store)
                                choosingFor = null
                            },
                        )
                    }
                    CategoryOption(
                        label = stringResource(R.string.cashew_new_account),
                        selected = current == null,
                        onClick = {
                            choices = choices + (chosen to null)
                            choosingFor = null
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingFor = null }) { Text(stringResource(R.string.import_cancel)) }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(stringResource(R.string.cashew_title), onBack)
        // Plain text and buttons take the page margin themselves; SectionHeader and ValueRow bring their own (as in BackupScreen).
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    stringResource(R.string.cashew_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColors().textSecondary,
                )

                // The file name sits 4 dp under its button, 20 dp from the next one.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PillButton(
                        text = stringResource(R.string.cashew_choose),
                        onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
                        primary = false,
                        tonal = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        fileName ?: stringResource(R.string.import_no_file),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors().textSecondary,
                    )
                }
            }

            if (reading || busy) Column(Modifier.screenPadding()) { CircularProgressIndicator() }
            if (readingRates) Column(Modifier.screenPadding()) { Text(stringResource(R.string.import_rates_reading)) }

            errorText?.let { Column(Modifier.screenPadding()) { Text(it, color = MaterialTheme.colorScheme.error) } }

            imported?.let { n ->
                Column(Modifier.screenPadding()) {
                    Text(context.resources.getQuantityString(R.plurals.cashew_done, n, n), style = MaterialTheme.typography.titleMedium)
                }
            }

            if (loadedFile != null && loadedAccounts != null && loadedCategories != null) {
                val accountMap = accountChoices(loadedFile, loadedAccounts, choices)
                val newNames = newCategoryNames(rows, loadedCategories)
                Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (rows.isEmpty()) Text(stringResource(R.string.cashew_empty)) else CashewCounts(rows)
                }
                if (loadedFile.accounts.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.cashew_accounts), top = 0.dp)
                    Column {
                        loadedFile.accounts.forEach { name ->
                            val store = accountMap[name]
                            val codes = loadedFile.rows.filter { it.account.equals(name, ignoreCase = true) }.map { it.currency }.distinct()
                            ValueRow(
                                label = name.ifBlank { stringResource(R.string.cashew_default_name) },
                                value = if (store == null) stringResource(R.string.cashew_new_account) else storeLabel(store, loadedAccounts),
                                supporting = if (main != null && codes.any { it != main }) {
                                    stringResource(R.string.cashew_account_currencies, codes.joinToString(", "))
                                } else {
                                    null
                                },
                                chevron = true,
                                onClick = { choosingFor = name },
                            )
                        }
                    }
                }
                if (main != null && loadedFile.rows.any { it.currency != main }) {
                    Column(Modifier.screenPadding()) {
                        Text(
                            stringResource(R.string.cur_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors().textSecondary,
                        )
                    }
                }
                if (newNames.isNotEmpty() || hasSkipped(loadedFile)) {
                    Column(Modifier.screenPadding(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (newNames.isNotEmpty()) {
                            Text(stringResource(R.string.cashew_new_categories, newNames.joinToString(", ")))
                        }
                        CashewSkipped(loadedFile)
                    }
                }
            }

            Column(Modifier.screenPadding()) {
                PillButton(
                    text = stringResource(R.string.import_import),
                    onClick = { confirming = true },
                    primary = canImport,
                    tonal = !canImport,
                    enabled = canImport,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CashewCounts(rows: List<CashewRow>) {
    Text(stringResource(R.string.import_to_import, rows.size), style = MaterialTheme.typography.titleMedium)
    val expenses = rows.filter { it.kind == TxKind.EXPENSE }
    Text(stringResource(R.string.import_count_expenses, expenses.size, expenses.count { it.amountCents < 0 }))
    Text(stringResource(R.string.import_count_income, rows.count { it.kind == TxKind.INCOME }))
    Text(stringResource(R.string.cashew_count_transfers, rows.count { it.kind == TxKind.TRANSFER }))
}

private fun hasSkipped(file: CashewFile): Boolean =
    file.skipped.values.any { it > 0 } || file.badDates > 0 || file.otherCurrencies.isNotEmpty()

@Composable
private fun CashewSkipped(file: CashewFile) {
    if (!hasSkipped(file)) return
    Text(stringResource(R.string.import_skipped_title), style = MaterialTheme.typography.titleSmall)
    SkipReason.entries.forEach { reason ->
        file.skipped[reason]?.takeIf { it > 0 }?.let { Text(stringResource(R.string.import_skip_row, skipLabel(reason), it)) }
    }
    if (file.badDates > 0) {
        Text(stringResource(R.string.import_skip_row, stringResource(R.string.cashew_bad_dates), file.badDates))
    }
    if (file.otherCurrencies.isNotEmpty()) {
        val codes = file.otherCurrencies.entries.joinToString(", ") { "${it.key} ${it.value}" }
        Text(stringResource(R.string.cashew_other_currency, codes))
    }
}

/**
 * The account each Cashew account name goes to: the user's choice, else the app account whose full or short label
 * equals the name (ignoring case and surrounding spaces; closed accounts count), else null (a new account).
 */
@Composable
private fun accountChoices(file: CashewFile, accounts: List<AccountEntity>, choices: Map<String, Store?>): Map<String, Store?> {
    val labels = accounts.associate { account ->
        account.store to listOf(storeLabel(account.store, accounts), storeLabel(account.store, accounts, short = true))
    }
    return file.accounts.associateWith { name ->
        if (name in choices) {
            choices.getValue(name)
        } else {
            val clean = cashewAccountName(name)
            labels.entries.firstOrNull { (_, texts) ->
                texts.any { it.trim().equals(name.trim(), ignoreCase = true) || it.trim().equals(clean, ignoreCase = true) }
            }?.key
        }
    }
}

/** Saves the account choices as a flat list: name, then the store name (null for a new account). */
private val ChoicesSaver = Saver<Map<String, Store?>, List<String?>>(
    save = { choices -> choices.flatMap { (name, store) -> listOf(name, store?.name) } },
    restore = { flat -> flat.chunked(2).associate { (name, store) -> checkNotNull(name) to store?.let { Store(it) } } },
)

/**
 * Rows whose category name is the shown name of a default category of their kind (without a custom name) take that
 * category's key as their target, so they use the default category. Other rows are unchanged.
 */
internal fun toAppCategories(rows: List<CashewRow>, categories: List<CategoryEntity>, shownName: (CategoryEntity) -> String): List<CashewRow> {
    val defaults = categories.filter { it.key != null && it.customName == null }
    return rows.map { row ->
        val name = row.category ?: return@map row
        val kind = if (row.kind == TxKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val key = defaults.firstOrNull { it.kind == kind && shownName(it).trim().equals(name.trim(), ignoreCase = true) }?.key
            ?: return@map row
        row.copy(category = key)
    }
}

/** The category names [replaceCashew] would create for [rows] (already through [toAppCategories]): distinct ignoring case, file order, blank ones left out. */
internal fun newCategoryNames(rows: List<CashewRow>, categories: List<CategoryEntity>): List<String> {
    val keys = categories.mapNotNull { c -> c.key?.let { c.kind to it } }.toSet()
    val names = categories.mapNotNull { c -> c.customName?.let { c.kind to it.lowercase() } }.toSet()
    return rows.mapNotNull { row ->
        val name = row.category?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val kind = when (row.kind) {
            TxKind.INCOME -> CategoryKind.INCOME
            TxKind.EXPENSE -> CategoryKind.EXPENSE
            else -> return@mapNotNull null
        }
        if ((kind to name) in keys || (kind to name.lowercase()) in names) null else name
    }.distinctBy { it.lowercase() }
}
