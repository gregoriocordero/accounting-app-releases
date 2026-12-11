package app.accounting.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.model.Store
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.SectionHeader
import app.accounting.ui.components.TopBarBack
import app.accounting.ui.components.ValueRow
import app.accounting.ui.components.screenPadding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Opening balance per open account (bank, cash and the user's open accounts): a signed amount (0 clears it) and
 * its date. Saved together. Closed accounts are not shown and keep their opening.
 */
@Composable
fun OpeningBalancesScreen(repository: AccountingRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val t = appColors()
    val amounts = remember { mutableStateMapOf<Store, String>() }
    val dates = remember { mutableStateMapOf<Store, LocalDate>() }
    var prefilled by remember { mutableStateOf(false) }
    var pickingFor by remember { mutableStateOf<Store?>(null) }
    // The accounts shown, loaded once with the stored openings.
    var shown by remember { mutableStateOf<List<AccountEntity>>(emptyList()) }

    LaunchedEffect(Unit) {
        shown = repository.observeAccounts().first().filter { !it.closed }
        repository.observeManualOpenings().first().forEach { (store, stored) ->
            amounts[store] = centsToInputText(stored.first)
            dates[store] = stored.second
        }
        prefilled = true
    }

    val parsed = shown.associate { it.store to parseSignedCents(amounts[it.store].orEmpty()) }
    val valid = prefilled && parsed.values.all { it != null }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxSize().background(t.background)) {
        TopBarBack(title = stringResource(R.string.opening_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.opening_help),
                style = MaterialTheme.typography.bodyMedium,
                color = t.textSecondary,
                modifier = Modifier.screenPadding().padding(top = 8.dp),
            )

            shown.forEach { account ->
                val store = account.store
                val date = dates[store] ?: LocalDate.now()
                SectionHeader(storeLabel(store, shown))
                Box(Modifier.screenPadding().fillMaxWidth()) {
                    val text = amounts[store].orEmpty()
                    if (text.isEmpty()) {
                        Text("0.00", style = MaterialTheme.typography.displaySmall, color = t.textSecondary)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { amounts[store] = it },
                        textStyle = MaterialTheme.typography.displaySmall.copy(
                            color = t.textPrimary,
                            fontFeatureSettings = "tnum",
                        ),
                        cursorBrush = SolidColor(t.textPrimary),
                        // Text keyboard so the minus sign can be typed.
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (prefilled && parsed[store] == null) {
                    Text(
                        stringResource(R.string.edit_amount_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.screenPadding().padding(top = 4.dp),
                    )
                }
                ValueRow(
                    label = stringResource(R.string.edit_date),
                    value = dateFormat.format(date),
                    onClick = { pickingFor = store },
                    chevron = true,
                )
            }

            Box(Modifier.screenPadding().padding(top = 32.dp, bottom = 24.dp).fillMaxWidth()) {
                PillButton(
                    text = stringResource(R.string.edit_save),
                    onClick = {
                        scope.launch {
                            parsed.forEach { (store, cents) ->
                                if (cents != null) repository.setOpeningBalance(store, cents, dates[store] ?: LocalDate.now())
                            }
                            onBack()
                        }
                    },
                    enabled = valid,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    pickingFor?.let { store ->
        PickDateDialog(
            initial = dates[store] ?: LocalDate.now(),
            onPicked = { dates[store] = it },
            onDismiss = { pickingFor = null },
        )
    }
}
