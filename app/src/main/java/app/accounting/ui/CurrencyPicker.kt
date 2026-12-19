package app.accounting.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.market.CURRENCY_CODES
import app.accounting.ui.components.CheckIcon
import app.accounting.ui.components.FormField
import app.accounting.ui.components.tapHaptics
import java.util.Locale

/** Saves a list of codes in a dialog's state (see [rememberSaveable]). */
internal val CurrencyListSaver = listSaver<List<String>, String>(save = { it }, restore = { it })

/**
 * Chooses currencies, for an account or the main currency. The chosen codes come first, in the order they were chosen,
 * then the others by name. A [locked] code has entries: its row is disabled and cannot be unchosen. [single] chooses
 * the tapped code and closes; otherwise Save returns the chosen codes (Save needs at least one).
 */
@Composable
fun CurrencyPickerDialog(
    chosen: List<String>,
    locked: Set<String>,
    single: Boolean,
    onDone: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.cur_title),
) {
    val locale = Locale.getDefault()
    var picked by rememberSaveable(stateSaver = CurrencyListSaver) { mutableStateOf(chosen) }
    var query by rememberSaveable { mutableStateOf("") }
    val ordered = remember(picked, locale) {
        picked + CURRENCY_CODES.filter { it !in picked }.sortedBy { foldForSearch(currencyName(it, locale)) }
    }
    val needle = foldForSearch(query.trim())
    val shown = ordered.filter { code ->
        needle.isEmpty() || foldForSearch(code).contains(needle) || foldForSearch(currencyName(code, locale)).contains(needle)
    }

    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                FormField(value = query, onValueChange = { query = it }, label = stringResource(R.string.cur_search))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it }) { code ->
                        CurrencyOption(
                            name = currencyName(code, locale),
                            code = code,
                            selected = code in picked,
                            locked = code in locked,
                            single = single,
                            onClick = {
                                if (single) {
                                    onDone(listOf(code))
                                } else {
                                    picked = if (code in picked) picked - code else picked + code
                                }
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.cur_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors().textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            if (single) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
            } else {
                TextButton(enabled = picked.isNotEmpty(), onClick = { onDone(picked) }) { Text(stringResource(R.string.edit_save)) }
            }
        },
        dismissButton = {
            if (!single) TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
}

/** One currency: its name, its code (or "Has entries" when locked), and a check when chosen. A locked row is disabled. */
@Composable
private fun CurrencyOption(name: String, code: String, selected: Boolean, locked: Boolean, single: Boolean, onClick: () -> Unit) {
    val t = appColors()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, enabled = !locked, role = if (single) Role.RadioButton else Role.Checkbox, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, color = t.textPrimary)
            Text(
                if (locked) "$code · ${stringResource(R.string.cur_has_entries)}" else code,
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary,
            )
        }
        if (selected) {
            Icon(CheckIcon, contentDescription = null, tint = t.textPrimary, modifier = Modifier.padding(start = 12.dp).size(20.dp))
        }
    }
}
