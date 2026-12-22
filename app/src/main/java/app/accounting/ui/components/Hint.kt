package app.accounting.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import app.accounting.ui.appColors

/**
 * Long press on an icon-only [content] shows [label] in a small message that disappears by itself (a non-persistent
 * tooltip). Pass the same [label] as the content description of the icon. Wraps [content] in a Box of its own size.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Hint(label: String, content: @Composable () -> Unit) {
    val t = appColors()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip(containerColor = t.textPrimary, contentColor = t.background) {
                Text(label)
            }
        },
        state = rememberTooltipState(),
        content = content,
    )
}
