// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.tirelire.core.Money

// Escale's look (docs/look.md in its repository): a surfaceContainer screen, rows on surfaceBright cards,
// one corner scale from the launcher's roundness. Every screen is built from these parts only.

@Composable
fun Sym(@DrawableRes id: Int, description: String? = null, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(id), description, modifier.size(24.dp), tint)

/** With large text, amounts and figures go under their names instead of beside them. */
@Composable
fun largeText() = LocalDensity.current.fontScale > 1.3f

/** Large text or a narrow window: no room for three things side by side. */
@Composable
fun tight() = largeText() || LocalWindowInfo.current.containerDpSize.width < 360.dp

// --------------------------------------------------------------------------------- amounts

/** Which way an amount goes. It decides the sign and the colour, so neither is needed to read the other. */
enum class Flow { In, Out, Plain }

/** [money] as the screens show it: `R$ 1.234,56`, with a true minus before the currency. */
fun Money.text(): String = (if (this < Money.ZERO) "−" else "") + "R$\u00A0" + (if (this < Money.ZERO) -this else this).plain()

/** `+R$ 10,00` for money coming in, `−R$ 10,00` for money going out (a refund among the charges gets its plus). */
fun Money.text(flow: Flow): String {
    val signed = if (flow == Flow.Out) -this else this
    return (if (flow != Flow.Plain && signed > Money.ZERO) "+" else "") + signed.text()
}

/** Money in: the one colour that is not in the palette, as Phone's answer button. */
fun inColor(dark: Boolean) = if (dark) Color(0xFF9CD49F) else Color(0xFF2A6A35)

/** An amount, always with figures of one width, so the ones above each other line up at the cents. */
@Composable
fun AmountText(
    amount: Money,
    flow: Flow = Flow.Plain,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    faded: Boolean = false,
    smallest: Int = 11,
) {
    val signed = if (flow == Flow.Out) -amount else amount
    val color = when {
        faded -> MaterialTheme.colorScheme.onSurfaceVariant
        signed < Money.ZERO -> MaterialTheme.colorScheme.error
        flow != Flow.Plain && signed > Money.ZERO -> inColor(isSystemInDarkTheme())
        else -> MaterialTheme.colorScheme.onSurface
    }
    Text(
        amount.text(flow), modifier, color = color, maxLines = 1, softWrap = false, textAlign = TextAlign.End,
        style = style.copy(fontFeatureSettings = "tnum"), autoSize = TextAutoSize.StepBased(smallest.sp, style.fontSize, 0.5.sp),
    )
}

// ----------------------------------------------------------------------------------- cards

/** Escale's preference group: a `secondary` title, then rows 2 dp apart in one card, and a note under it. */
@Composable
fun Group(title: String? = null, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) Text(
            title, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary,
        )
        Column(Modifier.clip(MaterialTheme.shapes.medium), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        if (note != null) Note(note)
    }
}

/** A line of explanation under a card. */
@Composable
fun Note(text: String) = Text(
    text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** The background of anything that is a row of a [Group]. */
@Composable
fun Modifier.card(): Modifier = clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceBright)

/**
 * One row of a [Group]: a symbol or a check box in the 56 dp slot, the title with a summary under it, the amount
 * at the end. [paid] is null when the row cannot be marked; [onPaid] null shows the mark without letting it change.
 */
@Composable
fun Item(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    amount: Money? = null,
    flow: Flow = Flow.Plain,
    paid: Boolean? = null,
    onPaid: (() -> Unit)? = null,
    paidLabel: String = stringResource(R.string.paid),
    faded: Boolean = false,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val grey = faded || paid == true
    val large = largeText()
    Row(
        Modifier.fillMaxWidth().card().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(start = if (paid != null || icon != null) 8.dp else 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (paid != null) Box(Modifier.width(56.dp).padding(end = 8.dp), Alignment.Center) {
            Checkbox(paid, onPaid?.let { { _ -> it() } }, Modifier.semantics { contentDescription = "$title: $paidLabel" }, enabled = onPaid != null)
        } else if (icon != null) Box(Modifier.width(56.dp).padding(end = 8.dp), Alignment.Center) {
            Sym(icon, tint = if (danger) MaterialTheme.colorScheme.error else if (grey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (grey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (!summary.isNullOrEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (large && amount != null) AmountText(amount, flow, Modifier.fillMaxWidth(), faded = grey)
        }
        if (!large && amount != null) AmountText(amount, flow, Modifier.padding(start = 16.dp), faded = grey)
    }
}

/** The last row of a card that adds one more to it. */
@Composable
fun AddItem(text: String, onClick: () -> Unit) = Item(text, icon = R.drawable.sym_add, onClick = onClick)

/** A short thing to know, with its symbol, on a card. */
@Composable
fun StatusCard(@DrawableRes icon: Int, text: String, error: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceBright).padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
        Box(Modifier.width(56.dp).padding(end = 8.dp), Alignment.Center) { Sym(icon, tint = if (error) color else MaterialTheme.colorScheme.primary) }
        Text(text, Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** The figure a screen is about, as the first row of a card; a [badge] says what is special about it. */
@Composable
fun BigFigure(label: String, amount: Money, badge: String? = null, @DrawableRes badgeIcon: Int? = null, action: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().card().padding(start = 16.dp, end = if (action != null) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
            if (badge != null) Row(
                Modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (badgeIcon != null) Sym(badgeIcon, null, Modifier.padding(end = 4.dp).size(16.dp), MaterialTheme.colorScheme.onSecondaryContainer)
                Text(badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        AmountText(amount, style = MaterialTheme.typography.headlineLarge, smallest = 20)
    }
    action?.invoke()
}

class Part(val label: String, val amount: Money, val flow: Flow = Flow.Plain)

/** The figures a [BigFigure] is made of, in equal cells under it, or in rows where the cells would be too narrow. */
@Composable
fun Parts(vararg parts: Part) {
    if (tight()) for (p in parts) Row(
        Modifier.fillMaxWidth().card().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AmountText(p.amount, p.flow)
    } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (p in parts) Column(Modifier.weight(1f).fillMaxHeight().card().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Text(p.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AmountText(p.amount, p.flow, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Escale's LargeMessage, with the obvious next step under it. */
@Composable
fun EmptyState(@DrawableRes icon: Int, text: String, button: String, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    BigSymbol(icon)
    Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(24.dp))
    MainButton(button, onClick = onClick)
}

@Composable
fun BigSymbol(@DrawableRes icon: Int) =
    Icon(painterResource(icon), null, Modifier.padding(bottom = 24.dp).size(64.dp), MaterialTheme.colorScheme.onSurfaceVariant)

// -------------------------------------------------------------------------------- controls

/** A button in a screen's content: 48 dp with `medium` corners; filled for the main action, else tonal. */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, tonal: Boolean = false, onClick: () -> Unit) {
    val sized = modifier.heightIn(min = 48.dp)
    val label: @Composable RowScope.() -> Unit = { Text(text, textAlign = TextAlign.Center) }
    if (tonal) FilledTonalButton(onClick, sized, shape = MaterialTheme.shapes.medium, content = label)
    else Button(onClick, sized, shape = MaterialTheme.shapes.medium, content = label)
}

/**
 * Escale's connected button group for choosing a view: `large` outer corners and `small` inner ones. The buttons
 * share the width with [fill], unless the text is large; else they scroll. [onAdd] is a last button with a plus.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Choices(labels: List<String>, selected: Int, fill: Boolean, onAdd: (() -> Unit)? = null, addLabel: String? = null, onSelect: (Int) -> Unit) {
    val share = fill && !largeText()
    val outer = MaterialTheme.shapes.large
    val inner = MaterialTheme.shapes.small
    fun shape(first: Boolean, last: Boolean) = RoundedCornerShape(
        topStart = (if (first) outer else inner).topStart, bottomStart = (if (first) outer else inner).bottomStart,
        topEnd = (if (last) outer else inner).topEnd, bottomEnd = (if (last) outer else inner).bottomEnd,
    )
    Row(
        Modifier.fillMaxWidth().then(if (share) Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(horizontal = 12.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween), verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { i, label ->
            val inView = remember { BringIntoViewRequester() }
            if (i == selected && !share) LaunchedEffect(Unit) { inView.bringIntoView() }
            val corners: CornerBasedShape = shape(i == 0, i == labels.lastIndex && onAdd == null)
            ToggleButton(
                i == selected, { onSelect(i) }, (if (share) Modifier.weight(1f) else Modifier.bringIntoViewRequester(inView)).semantics { role = Role.RadioButton },
                shapes = ToggleButtonShapes(corners, corners, corners), contentPadding = PaddingValues(horizontal = if (share) 4.dp else 20.dp),
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (onAdd != null) FilledTonalIconButton(onAdd, Modifier.size(width = 48.dp, height = 40.dp), shape = shape(false, true)) { Sym(R.drawable.sym_add, addLabel) }
    }
}

/** The top of a main screen: a 56 dp bar as Escale's search bar, with the title, its actions and the ⋮ menu. */
@Composable
fun TopBar(title: String, leading: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp), Alignment.Center) { leading() }
                Text(
                    title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, maxLines = 1, softWrap = false,
                    style = MaterialTheme.typography.titleLarge, autoSize = TextAutoSize.StepBased(14.sp, MaterialTheme.typography.titleLarge.fontSize, 0.5.sp),
                )
                actions()
            }
        }
    }
}

class MenuAction(val text: String, @DrawableRes val icon: Int, val onClick: () -> Unit)

/** The ⋮ menu, each action with its symbol. */
@Composable
fun MoreMenu(actions: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Sym(R.drawable.sym_more_vert, stringResource(R.string.more)) }
        DropdownMenu(open, { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            for (a in actions) DropdownMenuItem({ Text(a.text) }, { open = false; a.onClick() }, leadingIcon = { Sym(a.icon) })
        }
    }
}

/** The bottom bar: Material's, but its indicator has the launcher's corners instead of a pill. */
@Composable
fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding().selectableGroup(),
) {
    for (t in Tab.entries) Column(
        Modifier.weight(1f).selectable(t == selected, role = Role.Tab) { onSelect(t) }.heightIn(min = 72.dp).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val on = t == selected
        Box(
            Modifier.size(64.dp, 32.dp).clip(MaterialTheme.shapes.large).background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
            Alignment.Center,
        ) { Sym(t.icon, tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            stringResource(t.label), Modifier.padding(top = 4.dp), maxLines = 1, style = MaterialTheme.typography.labelMedium,
            color = if (on) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
