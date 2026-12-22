package app.accounting.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.accounting.R
import app.accounting.ui.components.ChevronLeftIcon
import app.accounting.ui.components.ChevronRightIcon
import app.accounting.ui.components.Hint
import app.accounting.ui.components.slideTransform
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "November 2026": the month name in the phone language, capitalised. */
internal fun monthLabel(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())).replaceFirstChar { it.uppercaseChar() }

/** "Nov 2026": the short month name in the phone language, capitalised. */
internal fun monthShortLabel(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(DateTimeFormatter.ofPattern("LLL yyyy", locale)).replaceFirstChar { it.uppercaseChar() }

/** Compact period chevron pair: 48 dp touch targets, a disabled chevron at 35% alpha. */
@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val previous = stringResource(R.string.month_previous)
        Hint(previous) {
            IconButton(onClick = { onChange(month.minusMonths(1)) }, modifier = Modifier.size(48.dp)) {
                Icon(ChevronLeftIcon, contentDescription = previous)
            }
        }
        // Only the label slides; the chevrons stay put. Clipped, so the label stays between the arrows.
        AnimatedContent(
            targetState = month,
            transitionSpec = { slideTransform(targetState > initialState) using SizeTransform(clip = true) },
        ) { shown ->
            Text(
                monthShortLabel(shown),
                Modifier.widthIn(min = 84.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        val next = stringResource(R.string.month_next)
        Hint(next) {
            IconButton(onClick = { onChange(month.plusMonths(1)) }, modifier = Modifier.size(48.dp)) {
                Icon(ChevronRightIcon, contentDescription = next)
            }
        }
    }
}

@Composable
fun YearSelector(year: Int, onChange: (Int) -> Unit, canPrev: Boolean = true, canNext: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val previous = stringResource(R.string.year_previous)
        Hint(previous) {
            IconButton(onClick = { onChange(year - 1) }, enabled = canPrev, modifier = Modifier.size(48.dp)) {
                Icon(ChevronLeftIcon, contentDescription = previous, tint = chevronTint(canPrev))
            }
        }
        AnimatedContent(
            targetState = year,
            transitionSpec = { slideTransform(targetState > initialState) using SizeTransform(clip = true) },
        ) { shown ->
            Text(
                shown.toString(),
                Modifier.widthIn(min = 48.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        val next = stringResource(R.string.year_next)
        Hint(next) {
            IconButton(onClick = { onChange(year + 1) }, enabled = canNext, modifier = Modifier.size(48.dp)) {
                Icon(ChevronRightIcon, contentDescription = next, tint = chevronTint(canNext))
            }
        }
    }
}

@Composable
private fun chevronTint(enabled: Boolean) =
    if (enabled) appColors().textPrimary else appColors().textPrimary.copy(alpha = 0.35f)
