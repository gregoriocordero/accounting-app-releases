package app.accounting.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse
import app.accounting.R
import app.accounting.ui.appColors

/** Horizontal screen margin shared by every minimal component. */
fun Modifier.screenPadding(): Modifier = this.padding(horizontal = 24.dp)

/**
 * Large left-aligned page title with an optional trailing slot; the slot moves to a second line when it does not fit.
 * [onHelp] (the tab tour) adds a help button in its own row above the title, at the spot of Home's gear, so the title
 * row keeps its width; nothing extra when null.
 */
@Composable
fun ScreenTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    onHelp: (() -> Unit)? = null,
    helpModifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (onHelp != null) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp), contentAlignment = Alignment.CenterEnd) {
                val help = stringResource(R.string.tour_tab_open)
                Hint(help) {
                    IconButton(onClick = onHelp, modifier = helpModifier.size(48.dp)) {
                        Icon(HelpIcon, contentDescription = help, tint = appColors().textPrimary)
                    }
                }
            }
        }
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, top = if (onHelp != null) 0.dp else 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.headlineMedium,
                    color = appColors().textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (trailing != null) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { trailing() }
            }
        }
    }
}

/** Flat top bar for full-screen pages: back arrow, title, optional subtitle and trailing slot. */
@Composable
fun TopBarBack(title: String, onBack: () -> Unit, subtitle: String? = null, trailing: @Composable (() -> Unit)? = null) {
    val t = appColors()
    // Full-screen pages have no Scaffold: the bar starts below the status bar, so its arrow can be tapped.
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val back = stringResource(R.string.edit_back)
            Hint(back) {
                IconButton(onClick = onBack) {
                    Icon(
                        BackIcon,
                        contentDescription = back,
                        tint = t.textPrimary,
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = t.textPrimary,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary,
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

/** Small secondary caption that introduces a group of rows. */
@Composable
fun SectionHeader(text: String, top: Dp = 28.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = appColors().textSecondary,
        modifier = Modifier
            .padding(start = 24.dp, top = top, bottom = 4.dp)
            .semantics { heading() },
    )
}

/**
 * Flat list row, no line between rows: optional colour swatch, label with optional supporting line,
 * tabular value and optional note on the right, optional chevron. Minimum height 56 dp (48 with a swatch).
 */
@Composable
fun ValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    // Styled supporting line (e.g. coloured figures); used instead of [supporting] when set.
    supportingAnnotated: AnnotatedString? = null,
    leadingSwatch: Color? = null,
    onClick: (() -> Unit)? = null,
    valueNote: String? = null,
    valueColor: Color = Color.Unspecified,
    supportingMaxLines: Int = Int.MAX_VALUE,
    chevron: Boolean = false,
    // Degrees the chevron turns (90 points down, 270 up); 0 is the plain right-pointing chevron.
    chevronRotation: Float = 0f,
) {
    val t = appColors()
    val typography = MaterialTheme.typography
    // Half the screen at most: a long value wraps (end-aligned) and the label keeps the other half. Reads the
    // configuration only, so the row stays a plain Row.
    val maxValueWidth = LocalConfiguration.current.screenWidthDp.dp / 2
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = if (leadingSwatch != null) 48.dp else 56.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingSwatch != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(leadingSwatch))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = typography.bodyLarge, color = t.textPrimary)
            val supportingText = supportingAnnotated ?: supporting?.let { AnnotatedString(it) }
            if (supportingText != null) {
                Text(
                    text = supportingText,
                    style = typography.bodySmall,
                    color = t.textSecondary,
                    maxLines = supportingMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = value,
            style = typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            color = if (valueColor == Color.Unspecified) t.textPrimary else valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = maxValueWidth).padding(start = 12.dp),
        )
        if (valueNote != null) {
            Text(
                text = valueNote,
                style = typography.bodyMedium,
                color = t.textSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 44.dp).padding(start = 8.dp),
            )
        }
        if (chevron) {
            Icon(
                ChevronRightIcon,
                contentDescription = null,
                tint = t.textSecondary,
                modifier = Modifier.padding(start = 4.dp).size(20.dp).rotate(chevronRotation),
            )
        }
    }
}

/**
 * Caption above a large light amount, aligned with [ScreenTitle]. The amount shrinks to the width,
 * and its decimals are dimmed ([dimCents]). [small] uses displaySmall.
 */
@Composable
fun HeroAmount(caption: String, amount: String, modifier: Modifier = Modifier, small: Boolean = false) {
    val t = appColors()
    val typography = MaterialTheme.typography
    val style = (if (small) typography.displaySmall else typography.displayLarge).copy(fontFeatureSettings = "tnum")
    Column(modifier.padding(horizontal = 24.dp)) {
        Text(caption, style = typography.bodyLarge, color = t.textSecondary)
        BoxWithConstraints {
            val size = commonLabelSize(listOf(amount), style, maxWidth)
            Text(
                text = dimCents(amount, t.textSecondary),
                style = style.copy(fontSize = size),
                color = t.textPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * The amount with its decimals in [dim]: the decimal separator is the last '.' or ',' that is followed by exactly
 * two digits and no digit after them. Text without decimals is returned unchanged.
 */
fun dimCents(text: String, dim: Color): AnnotatedString {
    val at = text.indices.reversed().firstOrNull { i ->
        (text[i] == '.' || text[i] == ',') &&
            i + 2 < text.length && text[i + 1].isDigit() && text[i + 2].isDigit() &&
            (i + 3 == text.length || !text[i + 3].isDigit())
    }
    return buildAnnotatedString {
        append(text)
        if (at != null) addStyle(SpanStyle(color = dim), at, text.length)
    }
}

/**
 * Pill button, 52 dp or more. [primary]: ink fill with background-coloured text. Not primary: no fill and
 * ink text; [tonal] adds the [AppColors.fill] background. [fontSize] replaces the label size when set.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    tonal: Boolean = false,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val t = appColors()
    val shape = RoundedCornerShape(50)
    val fill = when {
        primary -> t.textPrimary
        tonal -> t.fill
        else -> Color.Transparent
    }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = if (primary) 56.dp else 52.dp)
            // The quiet button has little room: two of them share a row on a phone.
            .padding(horizontal = if (primary || tonal) 24.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.let { if (fontSize != TextUnit.Unspecified) it.copy(fontSize = fontSize) else it },
            color = if (primary) t.background else t.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * One font size for all labels of a control: the style's own size, or the largest size below it (0.5 sp steps, 9 dp minimum, in sp at the current font scale)
 * at which every label fits [cellWidth] on one line. Keeps a row of labels the same size.
 */
@Composable
fun commonLabelSize(labels: List<String>, style: TextStyle, cellWidth: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxPx = with(density) { cellWidth.roundToPx() }
    return remember(labels, style, maxPx, density.density, density.fontScale) {
        var size = style.fontSize.takeOrElse { 13.sp }
        val min = with(density) { 9.dp.toSp() }
        while (size.value > min.value && labels.any { !fitsOneLine(measurer, it, style, size, maxPx) }) {
            size = (size.value - 0.5f).sp
        }
        size
    }
}

private fun fitsOneLine(measurer: TextMeasurer, text: String, style: TextStyle, size: TextUnit, maxPx: Int): Boolean {
    val result = measurer.measure(
        text = text,
        style = style.copy(fontSize = size),
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = maxPx),
    )
    return !result.didOverflowWidth && !result.hasVisualOverflow
}

/** One chip of a segmented control: 48 dp touch area around a 32 dp pill; the selected pill has the fill. */
@Composable
private fun SegmentChip(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = 32.dp)
                .clip(CircleShape)
                .background(if (selected) appColors().fill else Color.Transparent)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/** Chips in a row that wraps: the selected one has the fill and ink text, the others secondary text. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val t = appColors()
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selected
            SegmentChip(selected = isSelected, onClick = { onSelect(index) }) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (isSelected) t.textPrimary else t.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** [Segmented] with a 20 dp icon per chip; [labels] are the content descriptions. */
@Composable
fun IconSegmented(
    icons: List<ImageVector>,
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = appColors()
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icons.forEachIndexed { index, icon ->
            val isSelected = index == selected
            Hint(labels[index]) {
                SegmentChip(selected = isSelected, onClick = { onSelect(index) }) {
                    Icon(
                        icon,
                        contentDescription = labels[index],
                        tint = if (isSelected) t.textPrimary else t.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** Text field with a [AppColors.fill] background and no underline; the error text shows under it. */
@Composable
fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    readOnly: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val t = appColors()
    val supporting: (@Composable () -> Unit)? = if (error == null) null else ({ Text(error) })
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        readOnly = readOnly,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingIcon,
        isError = error != null,
        supportingText = supporting,
        shape = RoundedCornerShape(14.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = t.fill,
            unfocusedContainerColor = t.fill,
            disabledContainerColor = t.fill,
            errorContainerColor = t.fill,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
        ),
    )
}

/** Centered secondary message with generous padding, for empty lists. */
@Composable
fun EmptyState(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = appColors().textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
