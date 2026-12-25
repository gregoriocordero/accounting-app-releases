package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.displayName
import app.accounting.model.CategoryKind
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.ui.components.FormField
import app.accounting.ui.components.Hint
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.TrashIcon
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.launch

/** Sorted by localized label, with the Other categories last. */
internal fun List<CategoryEntity>.sortedForDisplay(context: Context): List<CategoryEntity> =
    sortedWith(
        compareBy<CategoryEntity> { isOther(it) }.thenBy { it.displayName(context).lowercase() },
    )

/** The Other category of either kind: it cannot be deleted. */
private fun isOther(c: CategoryEntity) = c.key == OTHER_CATEGORY_KEY || c.key == OTHER_INCOME_CATEGORY_KEY

@Composable
fun CategoriesScreen(repository: AccountingRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = appColors()
    var kindIndex by rememberSaveable { mutableStateOf(0) }
    val kind = if (kindIndex == 0) CategoryKind.EXPENSE else CategoryKind.INCOME
    val categories by remember(kind) { repository.observeCategories(kind) }.collectAsState(initial = emptyList())
    val sorted = remember(categories) { categories.sortedForDisplay(context) }

    var addOpen by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    val blankMsg = stringResource(R.string.cat_name_blank)
    val duplicateMsg = stringResource(R.string.cat_name_duplicate)

    fun closeNameDialog() {
        addOpen = false
        renameId = null
        dialogError = null
    }

    /** Checks the name locally for localized messages; the repository re-checks and its messages are shown. */
    fun submitName(typed: String, exceptId: Long?, apply: suspend (String) -> Unit) {
        val clean = typed.trim()
        val localError = when {
            clean.isEmpty() -> blankMsg
            categories.any { it.id != exceptId && it.customName?.equals(clean, ignoreCase = true) == true } -> duplicateMsg
            else -> null
        }
        if (localError != null) {
            dialogError = localError
            return
        }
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
        TopBarBack(title = stringResource(R.string.cat_title), onBack = onBack)
        Box(Modifier.screenPadding().padding(top = 8.dp)) {
            Segmented(
                options = listOf(
                    stringResource(R.string.cat_seg_expenses),
                    stringResource(R.string.cat_seg_earnings),
                ),
                selected = kindIndex,
                onSelect = { kindIndex = it },
            )
        }

        LazyColumn(Modifier.weight(1f)) {
            items(sorted, key = { it.id }) { category ->
                val label = categoryLabel(category)
                val deletable = !isOther(category)
                // The whole row renames; only the bin button deletes.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) {
                            dialogError = null
                            renameId = category.id
                        }
                        .padding(start = 24.dp, end = if (deletable) 12.dp else 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = t.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (deletable) {
                        val delete = stringResource(R.string.cat_delete_named, label)
                        Hint(delete) {
                            IconButton(onClick = { deleteId = category.id }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    TrashIcon,
                                    contentDescription = delete,
                                    tint = t.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.screenPadding().padding(vertical = 24.dp).fillMaxWidth()) {
            PillButton(
                text = stringResource(R.string.cat_add),
                onClick = {
                    dialogError = null
                    addOpen = true
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (addOpen) {
        CategoryNameDialog(
            title = stringResource(R.string.cat_add),
            initial = "",
            error = dialogError,
            onConfirm = { typed -> submitName(typed, null) { repository.addCategory(it, kind) } },
            onDismiss = ::closeNameDialog,
        )
    }

    val renameTarget = categories.firstOrNull { it.id == renameId }
    if (renameTarget != null) {
        CategoryNameDialog(
            title = stringResource(R.string.cat_rename_title),
            initial = categoryLabel(renameTarget),
            error = dialogError,
            onConfirm = { typed -> submitName(typed, renameTarget.id) { repository.renameCategory(renameTarget.id, it) } },
            onDismiss = ::closeNameDialog,
        )
    }

    val toDelete = deleteId
    if (toDelete != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.cat_delete_title)) },
            text = { Text(stringResource(R.string.cat_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    // A second tap finds the dialog closed: the category is deleted once.
                    if (deleteId != null) {
                        deleteId = null
                        scope.launch { repository.deleteCategory(toDelete) }
                    }
                }) { Text(stringResource(R.string.edit_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }
}

@Composable
private fun CategoryNameDialog(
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
                onValueChange = { name = it },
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
