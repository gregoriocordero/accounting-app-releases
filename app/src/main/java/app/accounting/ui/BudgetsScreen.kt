package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.model.CategoryKind
import app.accounting.ui.components.FormField
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import app.accounting.ui.components.tapHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The euro amount typed for a budget, in cents: the expense form's rule (positive, up to 2 decimals); null if invalid. */
internal fun budgetInputCents(text: String): Long? = parseAmountToCents(text)

/** Monthly budgets: one row per expense category, in the Categories order. A tap sets, changes or removes its budget. */
@Composable
fun BudgetsScreen(repository: AccountingRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by remember { repository.observeCategories(CategoryKind.EXPENSE) }.collectAsState(initial = emptyList())
    val sorted = remember(categories) { categories.sortedForDisplay(context) }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }

    Column(Modifier.fillMaxSize().background(appColors().background)) {
        TopBarBack(title = stringResource(R.string.budgets_title), onBack = onBack)
        Text(
            stringResource(R.string.budgets_help),
            style = MaterialTheme.typography.bodySmall,
            color = appColors().textSecondary,
            modifier = Modifier.screenPadding().padding(top = 8.dp, bottom = 8.dp),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(sorted, key = { it.id }) { category ->
                ValueRow(
                    label = categoryLabel(category),
                    value = category.budgetCents?.let { formatCents(it) }.orEmpty(),
                    supporting = if (category.budgetCents == null) stringResource(R.string.budgets_no_budget) else null,
                    chevron = true,
                    onClick = { editId = category.id },
                )
            }
        }
    }

    val target = categories.firstOrNull { it.id == editId }
    if (target != null) BudgetEditor(repository, target, scope, onDismiss = { editId = null })
}

/**
 * The budget dialog of [category]: Save, Remove and Cancel write through [repository]; each one ends with [onDismiss].
 * [scope] must outlive the dialog: onDismiss removes the dialog, and a scope of the dialog would cancel the write.
 */
@Composable
internal fun BudgetEditor(repository: AccountingRepository, category: CategoryEntity, scope: CoroutineScope, onDismiss: () -> Unit) {
    BudgetDialog(
        name = categoryLabel(category),
        budgetCents = category.budgetCents,
        onSave = { cents ->
            scope.launch { repository.setCategoryBudget(category.id, cents) }
            onDismiss()
        },
        onRemove = {
            scope.launch { repository.setCategoryBudget(category.id, null) }
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** One amount field. Save needs a valid amount; Remove only when the category has a budget. */
@Composable
private fun BudgetDialog(
    name: String,
    budgetCents: Long?,
    onSave: (Long) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(budgetCents?.let { centsToInputText(it) }.orEmpty()) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.budgets_dialog_title, name)) },
        text = {
            FormField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                label = stringResource(R.string.budgets_amount_label, currencySymbol(mainCurrencyCode)),
                error = if (invalid) stringResource(R.string.edit_amount_invalid) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = budgetInputCents(text)
                if (cents == null) invalid = true else onSave(cents)
            }) { Text(stringResource(R.string.edit_save)) }
        },
        dismissButton = {
            Row {
                if (budgetCents != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.budgets_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
            }
        },
    )
}
