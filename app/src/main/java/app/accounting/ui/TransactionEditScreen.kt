package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.ExpenseEntity
import app.accounting.model.CategoryKind
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.CheckIcon
import app.accounting.ui.components.FormField
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/**
 * Add or edit one row. New rows use [kind] (EXPENSE or INCOME); an existing row keeps its own kind
 * and [kind] is only the fallback while it loads.
 */
@Composable
fun TransactionEditScreen(
    repository: AccountingRepository,
    id: Long?,
    kind: TxKind,
    onDone: () -> Unit,
    /** New rows saved while the first-run tour runs are practice rows (Source.TUTORIAL). */
    practice: Boolean = false,
    /** Called after a successful save of a new row, before [onDone]. */
    onSaved: () -> Unit = {},
    /** Shown at the top of the form (the tour's hint). */
    banner: (@Composable () -> Unit)? = null,
    /** New row (id null) that starts from this stored row (Duplicate); nothing is stored until Save. */
    copyOf: Long? = null,
    /** Duplicate button of a stored EXPENSE or INCOME row: the id and kind of the row to copy. */
    onDuplicate: ((Long, TxKind) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val t = appColors()
    val accounts = rememberAccounts(repository)

    // The loaded row; null until loaded (edit mode) so that Save cannot insert over an unloaded row.
    var original by remember(id) { mutableStateOf<ExpenseEntity?>(null) }
    val editKind = original?.kind ?: kind
    val catKind = categoryKindOf(editKind)
    val categories by remember(catKind) {
        catKind?.let { repository.observeCategories(it) } ?: flowOf(emptyList<CategoryEntity>())
    }.collectAsState(initial = emptyList())
    val sortedCategories = remember(categories) { categories.sortedForDisplay(context) }

    var prefilled by rememberSaveable { mutableStateOf(false) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var refund by rememberSaveable { mutableStateOf(false) }
    var description by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var store by rememberSaveable { mutableStateOf(Store.BANK) }
    var method by rememberSaveable { mutableStateOf(PaymentMethod.DIRECT) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    // The form fields of a row; the edit branch and a copy (Duplicate) share it. The date is not part of it.
    fun fillFrom(e: ExpenseEntity) {
        amountText = centsToInputText(if (e.kind == TxKind.EXPENSE) abs(e.amountCents) else e.amountCents)
        refund = e.kind == TxKind.EXPENSE && e.amountCents < 0
        description = e.description
        categoryId = e.categoryId
        store = e.store
        method = e.method
    }

    LaunchedEffect(id, copyOf) {
        // A copy is loaded but not kept as original, so Save inserts a new row.
        val loadId = id ?: copyOf ?: return@LaunchedEffect
        val e = repository.getExpense(loadId)
        if (e == null) {
            onDone()
            return@LaunchedEffect
        }
        if (id != null) original = e
        if (!prefilled) {
            // A new entry offers open accounts only: a copy of a closed account starts on Bank.
            // Decided before any field is set, so no suspension point sits between the fills.
            val start = if (id == null && repository.observeAccounts().first().any { it.store == e.store && it.closed }) {
                e.copy(store = Store.BANK)
            } else {
                e
            }
            fillFrom(start)
            if (id != null) dateEpochDay = e.date.toEpochDay()
            prefilled = true
        }
    }

    // Default category until the user picks one: the Other of the row's kind.
    val otherKey = if (catKind == CategoryKind.INCOME) OTHER_INCOME_CATEGORY_KEY else OTHER_CATEGORY_KEY
    val selectedCategory = sortedCategories.firstOrNull {
        it.id == (categoryId ?: sortedCategories.firstOrNull { c -> c.key == otherKey }?.id)
    }
    val date = LocalDate.ofEpochDay(dateEpochDay)
    val amountCents = amountCentsFor(editKind, amountText, refund)
    val amountError = amountText.isNotBlank() && amountCents == null
    val ready = (id == null || original != null) && amountCents != null &&
        (catKind == null || selectedCategory != null)

    fun save() {
        val built = buildExpense(
            original, editKind, amountText, refund, description, selectedCategory?.id, store, method, date,
        ) ?: return
        val row = if (practice && original == null) built.copy(source = Source.TUTORIAL) else built
        scope.launch {
            if (original == null) {
                repository.addExpense(row)
                onSaved()
            } else {
                repository.updateExpense(row)
            }
            onDone()
        }
    }

    val title = stringResource(
        when {
            id == null && editKind == TxKind.INCOME -> R.string.edit_title_add_income
            id == null -> R.string.edit_title_add
            editKind == TxKind.EXPENSE -> R.string.edit_title_edit
            editKind == TxKind.INCOME -> R.string.edit_title_edit_income
            else -> R.string.edit_title_edit_move
        },
    )
    // Open accounts, plus the account of the loaded row even when it is closed.
    val offered = accounts.filter { !it.closed || it.store == original?.store }
    val methodNames = listOf(
        stringResource(R.string.edit_seg_direct),
        stringResource(R.string.edit_seg_credit),
        stringResource(R.string.edit_seg_corporate),
    )
    val signed = editKind == TxKind.TRANSFER || editKind == TxKind.OPENING
    val typeNames = listOf(
        stringResource(R.string.edit_type_expense),
        stringResource(R.string.edit_type_refund),
    )

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = title, onBack = onDone)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            banner?.invoke()
            val importNote = when (original?.source) {
                app.accounting.model.Source.IMPORT -> R.string.edit_import_note
                app.accounting.model.Source.CASHEW -> R.string.edit_cashew_note
                else -> null
            }
            importNote?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.screenPadding().padding(top = 8.dp),
                )
            }

            if (editKind == TxKind.EXPENSE) {
                Box(Modifier.screenPadding().fillMaxWidth().padding(top = 16.dp)) {
                    Segmented(
                        options = typeNames,
                        selected = if (refund) 1 else 0,
                        onSelect = { refund = it == 1 },
                    )
                }
            }

            // Amount: large and light, numeric keyboard unless the sign must be typed.
            Text(
                stringResource(
                    if (refund) R.string.edit_refund_label else R.string.edit_amount_label,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = t.textSecondary,
                modifier = Modifier.screenPadding().padding(top = 24.dp),
            )
            Box(Modifier.screenPadding().fillMaxWidth()) {
                if (amountText.isEmpty()) {
                    Text("0.00", style = MaterialTheme.typography.displayLarge, color = t.textSecondary)
                }
                BasicTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    textStyle = MaterialTheme.typography.displayLarge.copy(
                        color = t.textPrimary,
                        fontFeatureSettings = "tnum",
                    ),
                    cursorBrush = SolidColor(t.textPrimary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (amountError) {
                Text(
                    stringResource(R.string.edit_amount_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.screenPadding().padding(top = 4.dp),
                )
            }
            Column(Modifier.screenPadding().fillMaxWidth().padding(top = 24.dp)) {
                FormField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.edit_description),
                )
            }

            if (catKind != null) {
                ValueRow(
                    label = stringResource(R.string.edit_category),
                    value = selectedCategory?.let { categoryLabel(it) }.orEmpty(),
                    onClick = { showCategories = true },
                    chevron = true,
                )
            }

            SectionHeader(stringResource(R.string.edit_account))
            Box(Modifier.screenPadding().fillMaxWidth()) {
                Segmented(
                    options = offered.map { storeLabel(it.store, accounts, short = true) },
                    selected = offered.indexOfFirst { it.store == store },
                    onSelect = { store = offered[it].store },
                )
            }

            if (editKind == TxKind.EXPENSE && store == Store.BANK) {
                SectionHeader(stringResource(R.string.edit_method))
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    Segmented(
                        options = methodNames,
                        selected = PaymentMethod.entries.indexOf(method),
                        onSelect = { method = PaymentMethod.entries[it] },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            ValueRow(
                label = stringResource(R.string.edit_date),
                value = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date),
                onClick = { showDatePicker = true },
                chevron = true,
            )

            Column(
                Modifier.screenPadding().padding(top = 32.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = stringResource(R.string.edit_save),
                    onClick = { save() },
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                )
                original?.let { row ->
                    if (catKind != null && onDuplicate != null) {
                        PillButton(
                            text = stringResource(R.string.edit_duplicate),
                            onClick = { onDuplicate(row.id, editKind) },
                            primary = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (original != null) {
                    PillButton(
                        text = stringResource(R.string.edit_delete),
                        onClick = { showDeleteConfirm = true },
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showCategories) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showCategories = false },
            title = { Text(stringResource(R.string.edit_category)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(sortedCategories, key = { it.id }) { c ->
                        CategoryOption(
                            label = categoryLabel(c),
                            selected = c.id == selectedCategory?.id,
                            onClick = {
                                categoryId = c.id
                                showCategories = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategories = false }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }

    if (showDatePicker) {
        PickDateDialog(
            initial = date,
            onPicked = { dateEpochDay = it.toEpochDay() },
            onDismiss = { showDatePicker = false },
        )
    }

    val toDelete = original
    if (showDeleteConfirm && toDelete != null) {
        AlertDialog(
            modifier = Modifier.tapHaptics(),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.edit_delete_title)) },
            text = { Text(stringResource(R.string.edit_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteExpense(toDelete)
                            onDone()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.edit_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.edit_cancel)) }
            },
        )
    }
}

/** One category in the picker: the selected one has a check at the end and is announced as selected. */
@Composable
internal fun CategoryOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = appColors().textPrimary, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(CheckIcon, contentDescription = null, tint = appColors().textPrimary, modifier = Modifier.padding(start = 12.dp).size(20.dp))
        }
    }
}
