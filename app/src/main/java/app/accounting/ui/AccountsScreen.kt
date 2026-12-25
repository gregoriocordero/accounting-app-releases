package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.MAX_ACCOUNT_NAME
import app.accounting.model.Store
import app.accounting.ui.components.FormField
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.launch

/**
 * Bank and cash, the user's open accounts and the closed ones. A tap on an open account opens its dialog: the name
 * (the user's accounts only) and its currencies. Close and Delete show only after the balances and the used stores
 * have loaded, so the wrong one never flashes. [onCurrencyAdded] runs when a save adds a currency to an account.
 */
@Composable
fun AccountsScreen(
    repository: AccountingRepository,
    onBack: () -> Unit,
    onCurrencyAdded: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val accounts = rememberAccounts(repository)
    val currencyBalances by remember { repository.observeCurrencyBalances() }.collectAsState(initial = null)
    val listedCurrencies by remember { repository.observeAccountCurrencies() }.collectAsState(initial = emptyMap())
    val entryCurrencies by remember { repository.observeEntryCurrencies() }.collectAsState(initial = emptyMap())
    val used by remember { repository.observeUsedStores() }.collectAsState(initial = null)
    val potParts by remember { repository.observePotParts() }.collectAsState(initial = emptyList())
    val ready = currencyBalances != null && used != null
    val main = mainCurrencyCode
    val open = accounts.filter { !it.closed }
    val closed = accounts.filter { it.closed }

    var addOpen by rememberSaveable { mutableStateOf(false) }
    var editStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var closeStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var notEmptyStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var deleteStore by rememberSaveable { mutableStateOf<Store?>(null) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    val blankMsg = stringResource(R.string.cat_name_blank)
    val duplicateMsg = stringResource(R.string.acc_name_duplicate)
    // The names each account shows, full and short: a new name must not equal any of them, closed accounts included.
    val shownNames = accounts.associate {
        it.store to listOf(storeLabel(it.store, accounts), storeLabel(it.store, accounts, short = true))
    }

    /** The currencies of an account: the listed ones, else the main currency alone. */
    fun currenciesOf(store: Store): List<String> = listedCurrencies[store] ?: listOf(main)
    /** Currencies with a non-zero balance: an account closes only when all of them are zero. */
    fun nonZeroOf(store: Store): Map<String, Long> = currencyBalances?.get(store).orEmpty().filterValues { it != 0L }

    fun closeNameDialog() {
        addOpen = false
        editStore = null
        dialogError = null
    }

    /** A typed name's error message for the dialog, or null when it is fine. */
    fun nameError(typed: String, exceptStore: Store?): String? =
        accountNameProblem(typed, exceptStore, shownNames)?.let { if (it == AccountNameProblem.BLANK) blankMsg else duplicateMsg }

    /** Runs a save of a dialog and closes it; the repository's messages show in the dialog. */
    fun save(addedCurrency: Boolean, write: suspend () -> Unit) {
        scope.launch {
            try {
                write()
                closeNameDialog()
            } catch (e: IllegalArgumentException) {
                dialogError = e.message
                return@launch
            }
            if (addedCurrency) onCurrencyAdded()
        }
    }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = stringResource(R.string.acc_title), onBack = onBack)

        LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    stringResource(R.string.acc_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp, bottom = 8.dp),
                )
            }
            items(open, key = { it.store.name }) { account ->
                val label = storeLabel(account.store, accounts)
                val codes = currenciesOf(account.store)
                val supporting = codes.joinToString(", ").takeIf { codes != listOf(main) }
                if (isBuiltIn(account)) {
                    AccountRow(label = label, supporting = supporting, onClick = { dialogError = null; editStore = account.store }, action = null)
                } else {
                    val isUsed = used?.contains(account.store) == true
                    val closeDesc = stringResource(R.string.acc_close_named, label)
                    val deleteDesc = stringResource(R.string.cat_delete_named, label)
                    AccountRow(
                        label = label,
                        supporting = supporting,
                        onClick = {
                            dialogError = null
                            editStore = account.store
                        },
                        action = if (!ready) {
                            null
                        } else if (isUsed) {
                            {
                                TextButton(
                                    onClick = {
                                        if (nonZeroOf(account.store).isEmpty()) {
                                            closeStore = account.store
                                        } else {
                                            notEmptyStore = account.store
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = closeDesc },
                                ) { Text(stringResource(R.string.acc_close)) }
                            }
                        } else {
                            {
                                TextButton(
                                    onClick = { deleteStore = account.store },
                                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = deleteDesc },
                                ) { Text(stringResource(R.string.edit_delete)) }
                            }
                        },
                    )
                }
            }

            if (closed.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.acc_closed)) }
                items(closed, key = { it.store.name }) { account ->
                    val label = storeLabel(account.store, accounts)
                    val reopenDesc = stringResource(R.string.acc_reopen_named, label)
                    AccountRow(
                        label = label,
                        supporting = null,
                        onClick = null,
                        action = {
                            TextButton(
                                onClick = { scope.launch { repository.reopenAccount(account.store) } },
                                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = reopenDesc },
                            ) { Text(stringResource(R.string.acc_reopen)) }
                        },
                    )
                }
            }
        }

        Box(Modifier.screenPadding().padding(vertical = 24.dp).fillMaxWidth()) {
            PillButton(
                text = stringResource(R.string.acc_add),
                onClick = {
                    dialogError = null
                    addOpen = true
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (addOpen) {
        AccountDialog(
            title = stringResource(R.string.acc_add),
            initialName = "",
            initialCurrencies = listOf(main),
            locked = emptySet(),
            error = dialogError,
            onConfirm = { typed, codes ->
                val name = typed.orEmpty().trim()
                val problem = nameError(name, null)
                if (problem != null) {
                    dialogError = problem
                } else {
                    save(addedCurrency = codes != listOf(main)) {
                        val store = repository.addAccount(name)
                        repository.setAccountCurrencies(store, codes)
                    }
                }
            },
            onDismiss = ::closeNameDialog,
        )
    }

    val editing = editStore
    if (editing != null) {
        val shownName = storeLabel(editing, accounts)
        val userAccount = editing != Store.BANK && editing != Store.CASH
        AccountDialog(
            title = if (userAccount) stringResource(R.string.acc_rename_title) else shownName,
            // Bank and cash have no name to change; the postal account keeps its shown (localized) name unless the user types another.
            initialName = if (userAccount) shownName else null,
            initialCurrencies = currenciesOf(editing),
            locked = entryCurrencies[editing].orEmpty(),
            error = dialogError,
            onConfirm = { typed, codes ->
                val newName = typed?.trim()?.takeIf { it != shownName }
                val problem = newName?.let { nameError(it, editing) }
                if (problem != null) {
                    dialogError = problem
                } else {
                    save(addedCurrency = codes.any { it !in currenciesOf(editing) }) {
                        if (newName != null) repository.renameAccount(editing, newName)
                        if (codes != currenciesOf(editing)) repository.setAccountCurrencies(editing, codes)
                    }
                }
            },
            onDismiss = ::closeNameDialog,
        )
    }

    closeStore?.let { store ->
        val name = storeLabel(store, accounts)
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { closeStore = null },
            title = { Text(stringResource(R.string.acc_close_title, name)) },
            text = {
                Column {
                    Text(stringResource(R.string.acc_close_message))
                    // Closing takes the money set aside here out of its pots, so the dialog says so.
                    if (potParts.any { it.store == store && it.cents != 0L }) {
                        Text(stringResource(R.string.pots_close_account_note), modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // The dialog closes before the repository call, so it never shows a name the account no longer has.
                    closeStore = null
                    scope.launch { repository.closeAccount(store) }
                }) { Text(stringResource(R.string.acc_close)) }
            },
            dismissButton = {
                TextButton(onClick = { closeStore = null }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }

    notEmptyStore?.let { store ->
        val name = storeLabel(store, accounts)
        // Every currency with a balance: the account closes only at zero in each of them.
        val balance = nonZeroOf(store).entries.joinToString(" · ") { formatCents(it.value, currency = it.key) }
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { notEmptyStore = null },
            title = { Text(stringResource(R.string.acc_not_empty_title, name)) },
            text = { Text(stringResource(R.string.acc_not_empty_message, balance)) },
            confirmButton = {
                TextButton(onClick = { notEmptyStore = null }) { Text(stringResource(R.string.inv_ok)) }
            },
        )
    }

    deleteStore?.let { store ->
        val name = storeLabel(store, accounts)
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { deleteStore = null },
            title = { Text(stringResource(R.string.acc_delete_title, name)) },
            text = { Text(stringResource(R.string.acc_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    // A second tap finds the dialog closed: the account is deleted once.
                    if (deleteStore != null) {
                        deleteStore = null
                        scope.launch { repository.deleteAccount(store) }
                    }
                }) { Text(stringResource(R.string.edit_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteStore = null }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }
}

/** What is wrong with a typed account name. */
internal enum class AccountNameProblem { BLANK, DUPLICATE }

/**
 * Checks a typed name for the Accounts dialog. [shown] maps each account to the names it shows (full and short).
 * [exceptStore] is the account being renamed: it may keep a name it already shows. Capitals are ignored.
 */
internal fun accountNameProblem(typed: String, exceptStore: Store?, shown: Map<Store, List<String>>): AccountNameProblem? {
    val clean = typed.trim()
    return when {
        clean.isEmpty() -> AccountNameProblem.BLANK
        shown.any { (store, names) -> store != exceptStore && names.any { it.equals(clean, ignoreCase = true) } } ->
            AccountNameProblem.DUPLICATE
        else -> null
    }
}

/** A typed name stops at [MAX_ACCOUNT_NAME] characters; the rest is dropped as it is typed. */
internal fun clampAccountName(typed: String): String = typed.take(MAX_ACCOUNT_NAME)

/** Bank and cash: always there, no row in the accounts table, nothing to change. */
private fun isBuiltIn(account: AccountEntity) = account.store == Store.BANK || account.store == Store.CASH

/** One account: a label with the codes of its currencies under it when [supporting] is set, and at its end an optional action (a text button). */
@Composable
private fun AccountRow(label: String, supporting: String?, onClick: (() -> Unit)?, action: (@Composable () -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 24.dp, end = if (action != null) 12.dp else 24.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = appColors().textPrimary)
            if (supporting != null) {
                Text(text = supporting, style = MaterialTheme.typography.bodySmall, color = appColors().textSecondary)
            }
        }
        action?.invoke()
    }
}

/**
 * The dialog of an account, new or open: the name when [initialName] is set (bank and cash have none), and the row of
 * its currencies, which opens the picker. [locked] currencies cannot be removed. [onConfirm] gets the typed name (null
 * without a name field) and the chosen codes, first one first.
 */
@Composable
private fun AccountDialog(
    title: String,
    initialName: String?,
    initialCurrencies: List<String>,
    locked: Set<String>,
    error: String?,
    onConfirm: (name: String?, currencies: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName.orEmpty()) }
    var currencies by rememberSaveable(stateSaver = CurrencyListSaver) { mutableStateOf(initialCurrencies) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (initialName != null) {
                    FormField(
                        value = name,
                        // The name stops at the limit: the rest of a longer typed or pasted text is dropped.
                        onValueChange = { name = clampAccountName(it) },
                        label = stringResource(R.string.cat_name),
                        error = error,
                    )
                } else if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
                ValueRow(
                    label = stringResource(R.string.cur_currencies),
                    value = currencies.joinToString(", "),
                    onClick = { pickerOpen = true },
                    chevron = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(if (initialName != null) name else null, currencies) }) { Text(stringResource(R.string.edit_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
    if (pickerOpen) {
        CurrencyPickerDialog(
            chosen = currencies,
            locked = locked,
            single = false,
            onDone = {
                currencies = it
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false },
        )
    }
}
