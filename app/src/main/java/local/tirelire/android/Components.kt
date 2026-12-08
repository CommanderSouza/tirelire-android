package local.tirelire.android

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import local.tirelire.core.Amount
import local.tirelire.core.Day
import local.tirelire.core.Money
import local.tirelire.core.Ym

/** Material 3 Expressive in the device's own colours, light or dark with the system. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TirelireTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
}

@Composable
fun Sym(@DrawableRes id: Int, description: String? = null, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    Icon(
        painterResource(id), description, modifier.size(24.dp),
        tint = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint,
    )
}

/**
 * ‹ January 2027 ›. Away from the current month a today button shows beside the title, and a
 * tap of the title goes back too.
 */
@Composable
fun MonthSwitcher(ym: Ym, onChange: (Ym) -> Unit, modifier: Modifier = Modifier) {
    val today = Ym.today()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(ym.prev()) }) { Sym(R.drawable.sym_chevron_left, "Previous month") }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(ym.full(), Modifier.clickable { onChange(today) }, style = MaterialTheme.typography.titleLarge)
            if (ym != today) {
                IconButton({ onChange(today) }) { Sym(R.drawable.sym_today, "Current month", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        IconButton({ onChange(ym.next()) }) { Sym(R.drawable.sym_chevron_right, "Next month") }
    }
}

/** A titled group of rows on a rounded surface. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            action?.invoke()
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

/**
 * One line of a list: an optional paid checkbox, the name with a detail under it, the amount.
 * `paid` null means the line cannot be marked.
 */
@Composable
fun Line(
    name: String,
    amount: String,
    detail: String? = null,
    paid: Boolean? = null,
    @DrawableRes icon: Int? = null,
    muted: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val faded = paid == true || muted
    val color = if (faded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(enabled = onClick != null || onToggle != null) { (onClick ?: onToggle)?.invoke() }
            .padding(horizontal = 8.dp, vertical = 2.dp).height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (paid != null) {
            IconButton({ onToggle?.invoke() }) {
                if (paid) Sym(R.drawable.sym_check_circle_fill1, "Paid", tint = MaterialTheme.colorScheme.primary)
                else Sym(R.drawable.sym_radio_button_unchecked, "Not paid", tint = MaterialTheme.colorScheme.outline)
            }
        } else if (icon != null) {
            Box48 { Sym(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                name, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (paid == true) TextDecoration.LineThrough else null,
            )
            if (!detail.isNullOrEmpty()) {
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(amount, color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.padding(end = 12.dp))
    }
}

@Composable
private fun Box48(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { content() }
}

/** A label and an amount on one line, for breakdowns. */
@Composable
fun Figure(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
        Text(label, Modifier.weight(1f), style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
        Text(value, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, fontWeight = if (strong) FontWeight.SemiBold else null)
    }
}

fun dueText(day: Int?): String? = day?.let { "Due $it" }

// --------------------------------------------------------------------------------- forms

/** What a field holds; it decides the keyboard and the check on save. */
sealed interface Kind {
    data object Text : Kind
    data object Money : Kind
    data object OptionalMoney : Kind
    data object Day : Kind
    data object Count : Kind
    data object Percent : Kind
    data object AmountOrPercent : Kind
    data object Month : Kind
    data object Date : Kind
    data object Toggle : Kind
    data class Choice(val options: List<String>) : Kind
}

data class Field(val key: String, val label: String, val kind: Kind, val initial: String = "", val required: Boolean = false, val hint: String? = null)

/** The problem with a value, or null when it is fine. */
fun check(f: Field, v: String): String? {
    val t = v.trim()
    if (t.isEmpty()) return if (f.required || f.kind == Kind.Money) "Needed" else null
    return when (f.kind) {
        Kind.Money, Kind.OptionalMoney -> if (Money.parse(t) == null) "Not an amount" else null
        Kind.Day -> if (t.toIntOrNull() !in 1..31) "A day from 1 to 31" else null
        Kind.Count -> if ((t.toIntOrNull() ?: -1) < 0) "A whole number" else null
        Kind.Percent -> if (t.trimEnd('%').replace(',', '.').toDoubleOrNull() == null) "A percentage" else null
        Kind.AmountOrPercent -> if (Amount.parse(t) == null) "An amount or a percentage (40%)" else null
        Kind.Month -> if (Ym.parse(t) == null) "YYYY-MM" else null
        Kind.Date -> if (Day.parse(t) == null) "YYYY-MM-DD" else null
        else -> null
    }
}

/**
 * A bottom sheet with a form. `onSave` gets the values by key and returns an error to show,
 * or null to close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String,
    fields: List<Field>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    onSave: (Map<String, String>) -> String?,
) {
    val values = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.key, it.initial) } } }
    var problem by remember { mutableStateOf<String?>(null) }
    var tried by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).imePadding().navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp))
            extra?.invoke(this)
            for (f in fields) FieldInput(f, values[f.key] ?: "", if (tried) check(f, values[f.key] ?: "") else null) { values[f.key] = it }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onDelete) {
                        Sym(R.drawable.sym_delete, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete")
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onDismiss) { Text("Cancel") }
                Button({
                    tried = true
                    if (fields.none { check(it, values[it.key] ?: "") != null }) {
                        problem = onSave(values.toMap())
                        if (problem == null) onDismiss()
                    }
                }) { Text("Save") }
            }
        }
    }
}

@Composable
fun FieldInput(f: Field, value: String, error: String?, onChange: (String) -> Unit) {
    when (val k = f.kind) {
        Kind.Toggle -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(f.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(value == "yes", { onChange(if (it) "yes" else "") })
        }
        is Kind.Choice -> Column(Modifier.padding(vertical = 4.dp)) {
            Text(f.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (o in k.options) FilterChip(value == o, { onChange(o) }, { Text(o) })
            }
        }
        else -> OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth().padding(vertical = 4.dp),
            label = { Text(f.label) },
            placeholder = f.hint?.let { { Text(it) } },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = when (k) {
                    Kind.Money, Kind.OptionalMoney, Kind.Percent, Kind.AmountOrPercent -> KeyboardType.Decimal
                    Kind.Day, Kind.Count -> KeyboardType.Number
                    else -> KeyboardType.Text
                },
            ),
        )
    }
}

@Composable
fun Modifier.horizontalScrollRow(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))

fun Money?.field(): String = this?.plain() ?: ""
fun Double?.pctField(): String = this?.let { local.tirelire.core.trimFloat(it) } ?: ""
fun String.pct(): Double? = trim().trimEnd('%').replace(',', '.').toDoubleOrNull()
fun String.money(): Money? = Money.parse(this)
fun String.day(): Int? = trim().toIntOrNull()?.takeIf { it in 1..31 }
