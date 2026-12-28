// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.tirelire.core.Amount
import local.tirelire.core.Day
import local.tirelire.core.Money
import local.tirelire.core.Ym

/** What a field holds; it decides the keyboard and the check on save. */
sealed interface Kind {
    data object Text : Kind
    data object Path : Kind
    data object Money : Kind
    data object OptionalMoney : Kind
    data object Day : Kind
    data object Count : Kind
    data object Percent : Kind
    data object AmountOrPercent : Kind
    data object Month : Kind
    data object Date : Kind
    data object Toggle : Kind

    /** The value kept and the text shown for each choice. */
    data class Choice(val options: List<Pair<String, String>>) : Kind
}

/** One field of a form. An [icon] starts a new card; the fields after it without one join that card. */
data class Field(
    val key: String,
    val label: String,
    val kind: Kind,
    val initial: String = "",
    @DrawableRes val icon: Int? = null,
    val required: Boolean = false,
    val hint: String? = null,
    val note: String? = null,
)

/** The problem with a value, or null when it is fine. */
fun check(f: Field, v: String): Int? {
    val t = v.trim()
    if (t.isEmpty()) return if (f.required || f.kind == Kind.Money) R.string.bad_needed else null
    return when (f.kind) {
        Kind.Money, Kind.OptionalMoney -> if (Money.parse(t) == null) R.string.bad_amount else null
        Kind.Day -> if (t.toIntOrNull() !in 1..31) R.string.bad_day else null
        Kind.Count -> if ((t.toIntOrNull() ?: -1) < 0) R.string.bad_count else null
        Kind.Percent -> if (t.pct() == null) R.string.bad_percent else null
        Kind.AmountOrPercent -> if (Amount.parse(t) == null) R.string.bad_amount_percent else null
        Kind.Month -> if (Ym.parse(t) == null) R.string.bad_month else null
        Kind.Date -> if (Day.parse(t) == null) R.string.bad_date else null
        else -> null
    }
}

// ---------------------------------------------------------------------------------- pages

/** A page over the tabs. A [form] has a cross and its title beside it, as Contacts' editor; settings an arrow and a centred title. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    form: Boolean,
    actions: @Composable RowScope.() -> Unit = {},
    problem: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    val back: @Composable () -> Unit = {
        IconButton(onBack) { if (form) Sym(R.drawable.sym_close, stringResource(R.string.cancel)) else Sym(R.drawable.sym_arrow_back, stringResource(R.string.back)) }
    }
    val name: @Composable () -> Unit = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Scaffold(
        Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            if (form) TopAppBar(name, navigationIcon = back, actions = actions, colors = colors, scrollBehavior = scroll)
            else CenterAlignedTopAppBar(name, navigationIcon = back, actions = actions, colors = colors, scrollBehavior = scroll)
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            // Above the scrolling part, so it shows wherever the form was left.
            if (problem != null) Box(Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp)) { StatusCard(R.drawable.sym_error, problem, error = true) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

/** A form on its own page. `onSave` gets the values by key and returns an error to show, or null to close. */
@Composable
fun FormPage(title: String, fields: List<Field>, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (Map<String, String>) -> String?) {
    val values = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.key, it.initial) } } }
    var problem by remember { mutableStateOf<String?>(null) }
    var tried by remember { mutableStateOf(false) }
    val res = LocalResources.current
    fun save() {
        tried = true
        problem = fields.firstNotNullOfOrNull { f -> check(f, values[f.key] ?: "")?.let { res.getString(R.string.bad_field, f.label, res.getString(it)) } }
            ?: onSave(values.toMap())
        if (problem == null) onDismiss()
    }
    Page(title, onDismiss, form = true, problem = problem, actions = {
        if (onDelete != null) IconButton(onDelete) { Sym(R.drawable.sym_delete, stringResource(R.string.delete)) }
        IconButton(::save) { Sym(R.drawable.sym_check, stringResource(R.string.save)) }
    }) {
        val cards = mutableListOf<MutableList<Field>>()
        for (f in fields) if (f.icon != null || cards.isEmpty()) cards += mutableListOf(f) else cards.last() += f
        for (card in cards) FieldCard(card.first().icon ?: R.drawable.sym_edit, iconTop = if (card.first().kind.isText) 36.dp else 24.dp) {
            for (f in card) FieldInput(f, values[f.key] ?: "", if (tried) check(f, values[f.key] ?: "") else null) { values[f.key] = it }
        }
    }
}

private val Kind.isText get() = this != Kind.Toggle && this !is Kind.Choice

/** One card of a form: the symbol of what it holds, and its fields beside it. */
@Composable
fun FieldCard(@DrawableRes icon: Int, iconTop: Dp = 36.dp, content: @Composable ColumnScope.() -> Unit) = Group {
    Row(Modifier.fillMaxWidth().card().padding(start = 8.dp, end = 16.dp)) {
        Box(Modifier.width(56.dp).padding(top = iconTop, end = 8.dp), Alignment.TopCenter) { Sym(icon, tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/** One value in a dialog, with a line that explains it. */
@Composable
fun FieldDialog(title: String, field: Field, onDismiss: () -> Unit, text: String? = null, save: String = stringResource(R.string.save), onSave: (String) -> String?) {
    var value by remember { mutableStateOf(field.initial) }
    var problem by remember { mutableStateOf<String?>(null) }
    val res = LocalResources.current
    AlertDialog(
        onDismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (text != null) Text(text)
                FieldInput(field, value, null, problem) { value = it; problem = null }
            }
        },
        confirmButton = {
            DialogButton(save) {
                problem = check(field, value)?.let { res.getString(it).replaceFirstChar { c -> c.uppercase() } } ?: onSave(value)
                if (problem == null) onDismiss()
            }
        },
        dismissButton = { DialogButton(stringResource(R.string.cancel), onDismiss) },
    )
}

/** Asks before something large happens. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { DialogButton(confirm) { onDismiss(); onConfirm() } },
    dismissButton = { DialogButton(stringResource(R.string.cancel), onDismiss) },
)

@Composable
private fun DialogButton(text: String, onClick: () -> Unit) = TextButton(onClick, shape = MaterialTheme.shapes.small) { Text(text) }

// --------------------------------------------------------------------------------- fields

@Composable
fun FieldInput(f: Field, value: String, error: Int?, problem: String? = error?.let { stringResource(it) }, onChange: (String) -> Unit) {
    when (val k = f.kind) {
        Kind.Toggle -> ToggleField(f.label, value == "yes") { onChange(if (it) "yes" else "") }
        is Kind.Choice -> Chips(k.options, value, f.label, onSelect = onChange)
        else -> TextInput(
            value, onChange, f.label, hint = f.hint, note = problem ?: f.note, isError = problem != null,
            prefix = if (k == Kind.Money || k == Kind.OptionalMoney) "R$ " else null,
            keyboard = when (k) {
                Kind.Money, Kind.OptionalMoney, Kind.Percent -> KeyboardType.Decimal
                Kind.Day, Kind.Count -> KeyboardType.Number
                else -> KeyboardType.Text
            },
            words = k == Kind.Text,
        )
    }
}

@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    note: String? = null,
    isError: Boolean = false,
    prefix: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    words: Boolean = false,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, placeholder = hint?.let { { Text(it) } },
    supportingText = note?.let { { Text(it) } }, isError = isError, prefix = prefix?.let { { Text(it, style = style) } }, singleLine = true, textStyle = style,
    keyboardOptions = KeyboardOptions(if (words) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, keyboardType = keyboard),
)

/** A switch with its words, the whole line a target. */
@Composable
fun ToggleField(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.bodyLarge)
    Switch(on, null)
}

/** One of a few, all in sight: the chosen chip has a tick besides its colour. */
@Composable
fun Chips(options: List<Pair<String, String>>, selected: String?, label: String, @DrawableRes icon: Int? = null, onSelect: (String) -> Unit) =
    FlowRow(Modifier.selectableGroup().semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((key, text) in options) FilterChip(
            key == selected, { onSelect(key) }, { Text(text) },
            leadingIcon = if (key == selected) { { Sym(R.drawable.sym_check, null, Modifier.size(18.dp)) } } else icon?.let { { Sym(it, null, Modifier.size(18.dp)) } },
        )
    }

fun Money?.field(): String = this?.plain() ?: ""
fun Double?.pctField(): String = this?.let { local.tirelire.core.trimFloat(it) } ?: ""
fun String.pct(): Double? = trim().trimEnd('%').replace(',', '.').toDoubleOrNull()
fun String.money(): Money? = Money.parse(this)
fun String.day(): Int? = trim().toIntOrNull()?.takeIf { it in 1..31 }
