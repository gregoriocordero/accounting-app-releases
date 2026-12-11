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
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.launch

/**
 * Bank and cash, the user's open accounts and the closed ones. Close and Delete show only after the balances and
 * the used stores have loaded, so the wrong one never flashes.
 */
@Composable
fun AccountsScreen(repository: AccountingRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val accounts = rememberAccounts(repository)
    val balances by remember { repository.observeBalances() }.collectAsState(initial = null)
    val used by remember { repository.observeUsedStores() }.collectAsState(initial = null)
    val ready = balances != null && used != null
    val open = accounts.filter { !it.closed }
    val closed = accounts.filter { it.closed }

    var addOpen by rememberSaveable { mutableStateOf(false) }
    var renameStore by rememberSaveable { mutableStateOf<Store?>(null) }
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

    fun closeNameDialog() {
        addOpen = false
        renameStore = null
        dialogError = null
    }

    /** Checks the name locally for localized messages; the repository re-checks and its messages are shown. */
    fun submitName(typed: String, exceptStore: Store?, apply: suspend (String) -> Unit) {
        val problem = accountNameProblem(typed, exceptStore, shownNames)
        if (problem != null) {
            dialogError = if (problem == AccountNameProblem.BLANK) blankMsg else duplicateMsg
            return
        }
        val clean = typed.trim()
        scope.launch {
            try {
                apply(clean)
                closeNameDialog()
            } catch (e: IllegalArgumentException) {
                dialogError = e.message
            }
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
                if (isBuiltIn(account)) {
                    AccountRow(label = label, onClick = null, action = null)
                } else {
                    val isUsed = used?.contains(account.store) == true
                    val closeDesc = stringResource(R.string.acc_close_named, label)
                    val deleteDesc = stringResource(R.string.cat_delete_named, label)
                    AccountRow(
                        label = label,
                        onClick = {
                            dialogError = null
                            renameStore = account.store
                        },
                        action = if (!ready) {
                            null
                        } else if (isUsed) {
                            {
                                TextButton(
                                    onClick = {
                                        if ((balances?.get(account.store) ?: 0L) == 0L) {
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
        AccountNameDialog(
            title = stringResource(R.string.acc_add),
            initial = "",
            error = dialogError,
            onConfirm = { typed -> submitName(typed, null) { repository.addAccount(it) } },
            onDismiss = ::closeNameDialog,
        )
    }

    val renaming = renameStore
    if (renaming != null) {
        val shownName = storeLabel(renaming, accounts)
        AccountNameDialog(
            title = stringResource(R.string.acc_rename_title),
            initial = shownName,
            error = dialogError,
            // Unchanged name: close without saving, or the postal account would store its shown (localized) text.
            onConfirm = { typed ->
                if (typed.trim() == shownName) closeNameDialog()
                else submitName(typed, renaming) { repository.renameAccount(renaming, it) }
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
            text = { Text(stringResource(R.string.acc_close_message)) },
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
        val balance = formatCents(balances?.get(store) ?: 0L)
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
                    deleteStore = null
                    scope.launch { repository.deleteAccount(store) }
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

/** One account: a label, and at its end an optional action (a text button). */
@Composable
private fun AccountRow(label: String, onClick: (() -> Unit)?, action: (@Composable () -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 24.dp, end = if (action != null) 12.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = appColors().textPrimary,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
private fun AccountNameDialog(
    title: String,
    initial: String,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FormField(
                value = name,
                // The name stops at the limit: the rest of a longer typed or pasted text is dropped.
                onValueChange = { name = clampAccountName(it) },
                label = stringResource(R.string.cat_name),
                error = error,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }) { Text(stringResource(R.string.edit_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
}
