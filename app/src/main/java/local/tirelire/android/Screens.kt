package local.tirelire.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.escale.theme.rounded
import local.tirelire.core.Budget
import local.tirelire.core.Data
import local.tirelire.core.EntryKind
import local.tirelire.core.Money
import local.tirelire.core.Payroll
import local.tirelire.core.Ym

typealias Act = (String, (Data) -> Data) -> Unit

private val ListPadding = PaddingValues(bottom = 96.dp)

// ---------------------------------------------------------------------------------- month

@Composable
fun MonthScreen(data: Data, ym: Ym, setYm: (Ym) -> Unit, open: (Sheet) -> Unit, act: Act) {
    val created = ym in data.months
    val closed = Budget.isClosed(data, ym)
    val editable = created && !closed
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val totals = Budget.totalsOf(data, ym)
    val pay = Budget.monthPay(data, ym)
    val nets = Budget.bonusNets(data, ym)
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmReopen by remember { mutableStateOf(false) }
    val indexed = entries.withIndex().toList()
    fun of(vararg k: EntryKind) = indexed.filter { it.value.kind in k }
    fun toggle(i: Int) = act("Marked") { Budget.toggleEntry(it, ym, i) }
    /** An action only while the month can change. */
    fun ifEditable(f: () -> Unit): (() -> Unit)? = if (editable) f else null

    LazyColumn(contentPadding = ListPadding) {
        item { MonthSwitcher(ym, setYm, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
        item {
            Hero(
                "FREE", totals.free, if (closed) "closed" else if (created) null else "planned",
                listOf("In" to totals.totalIn, "Out" to totals.totalOut, "Still to pay" to totals.unpaid),
            )
        }
        if (!created) item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${ym.full()} is a plan: the payslip, the bill template and the cards' fixed charges.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button({ act("Created ${ym.long()}") { Budget.createMonth(it, ym) } }, Modifier.height(48.dp), shape = MaterialTheme.shapes.medium) { Text("Create ${ym.long()}") }
            }
        }
        item {
            Section("Income") {
                of(EntryKind.Carry).forEach { (i, e) ->
                    Line(e.name, (e.amount ?: totals.carry).toString(), if (e.amount == null) "From the previous month" else null,
                        icon = R.drawable.sym_arrow_downward, onClick = ifEditable { open(Sheet.Carry(ym, i)) })
                }
                for (l in Budget.payLines(data, ym, pay)) {
                    Line(l.label, l.amount.toString(), dueText(l.due), if (created) l.received else null,
                        icon = R.drawable.sym_work,
                        onToggle = ifEditable { act("Marked") { Budget.toggleMarker(it, ym, EntryKind.Received, l.label) } },
                        onClick = { open(Sheet.Pay(ym)) })
                }
                of(EntryKind.Bonus).forEachIndexed { n, (i, e) ->
                    Line(e.name, (nets.getOrNull(n) ?: Money.ZERO).toString(), "Bonus, gross ${e.amount}", e.paid,
                        onToggle = ifEditable { toggle(i) }, onClick = ifEditable { open(Sheet.Entry(ym, i)) })
                }
                of(EntryKind.Income).forEach { (i, e) ->
                    Line(e.name, (e.amount ?: Money.ZERO).toString(), dueText(e.due), if (created) e.paid else null,
                        onToggle = ifEditable { toggle(i) }, onClick = ifEditable { open(Sheet.Entry(ym, i)) })
                }
                for (r in Budget.repayments(data, ym, entries)) {
                    Line("${r.person} pays back", r.amount.toString(), r.items.joinToString(", ") { it.first }, if (created) r.received else null,
                        icon = R.drawable.sym_person,
                        onToggle = ifEditable { act("Marked") { Budget.toggleMarker(it, ym, EntryKind.Repay, r.person) } },
                        onClick = { open(Sheet.Repay(ym, r.person)) })
                }
            }
        }
        item {
            Section("Bills") {
                of(EntryKind.Bill).forEach { (i, e) ->
                    Line(e.name, (e.amount ?: Money.ZERO).toString(), dueText(e.due), if (created) e.paid else null,
                        onToggle = ifEditable { toggle(i) }, onClick = ifEditable { open(Sheet.Entry(ym, i)) })
                }
                for (c in Budget.cardBills(data, ym, entries)) {
                    if (c.total == Money.ZERO) continue
                    Line("${c.card} card", c.total.toString(), dueText(c.due), if (created) c.paid else null,
                        onToggle = ifEditable { act("Marked") { Budget.toggleMarker(it, ym, EntryKind.CardBill, c.card) } },
                        onClick = { open(Sheet.CardBill(ym, c.card)) })
                }
            }
        }
        val oneoffs = of(EntryKind.OneOff)
        if (oneoffs.isNotEmpty()) item {
            Section("One-off payments") {
                oneoffs.forEach { (i, e) ->
                    Line(e.name, (e.amount ?: Money.ZERO).toString(), dueText(e.due), e.paid, onToggle = ifEditable { toggle(i) }, onClick = ifEditable { open(Sheet.Entry(ym, i)) })
                }
            }
        }
        val maybe = of(EntryKind.Maybe)
        if (maybe.isNotEmpty()) item {
            Section("Maybe · not counted") {
                maybe.forEach { (i, e) ->
                    Line(e.name, (e.amount ?: Money.ZERO).toString(), null, muted = true, icon = R.drawable.sym_shopping_bag, onClick = ifEditable { open(Sheet.Entry(ym, i)) })
                }
            }
        }
        if (closed) item {
            Section("Closed", action = { TextButton({ confirmReopen = true }) { Text("Reopen") } }) {
                Figure("To savings", (totals.saved ?: Money.ZERO).toString())
                Figure("Carried over to ${ym.next().long()}", totals.left.toString(), strong = true)
            }
        }
        if (editable) item {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FilledTonalButton({ open(Sheet.Close(ym)) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) {
                    Sym(R.drawable.sym_savings, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Close ${ym.long()}")
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ act("Copied the payslip into ${ym.long()}") { it.withPays(ym, it.payslip) } }) { Text("Copy the payslip here") }
                    Spacer(Modifier.weight(1f))
                    TextButton({ confirmDelete = true }) { Text("Delete month", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
    if (confirmReopen) {
        AlertDialog(
            { confirmReopen = false },
            confirmButton = { TextButton({ confirmReopen = false; act("Reopened ${ym.long()}") { Budget.reopen(it, ym) } }) { Text("Reopen") } },
            dismissButton = { TextButton({ confirmReopen = false }) { Text("Cancel") } },
            title = { Text("Reopen ${ym.full()}?") },
            text = { Text("Its figures follow the payslip, taxes and cards again, and its ${(totals.saved ?: Money.ZERO)} leaves savings.") },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            { confirmDelete = false },
            confirmButton = { TextButton({ confirmDelete = false; act("Deleted ${ym.long()}") { it.withoutMonth(ym) } }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
            title = { Text("Delete ${ym.full()}?") },
            text = { Text("Its bills, spending and paid marks go. Undo brings them back.") },
        )
    }
}

/** The big figure at the top of a screen, with small figures under it. */
@Composable
fun Hero(label: String, amount: Money, badge: String?, figures: List<Pair<String, Money>>, action: (@Composable () -> Unit)? = null) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                }
                Spacer(Modifier.weight(1f))
                action?.invoke()
            }
            Text(
                amount.toString(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold,
                color = if (amount < Money.ZERO) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for ((l, v) in figures) Column(Modifier.weight(1f)) {
                    Text(l, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
                    Text(v.short(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- cards

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(data: Data, ym: Ym, setYm: (Ym) -> Unit, selected: Int, select: (Int) -> Unit, open: (Sheet) -> Unit, act: Act) {
    if (data.cards.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No cards yet", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Button({ open(Sheet.Card(null)) }, Modifier.height(48.dp), shape = MaterialTheme.shapes.medium) { Text("Add a card") }
        }
        return
    }
    val index = selected.coerceIn(0, data.cards.size - 1)
    val card = data.cards[index]
    Row(verticalAlignment = Alignment.CenterVertically) {
        PrimaryScrollableTabRow(index, Modifier.weight(1f), containerColor = MaterialTheme.colorScheme.surfaceContainer, edgePadding = 8.dp) {
            data.cards.forEachIndexed { i, c -> Tab(i == index, { select(i) }, text = { Text(c.name) }) }
        }
        IconButton({ open(Sheet.Card(null)) }) { Sym(R.drawable.sym_add_card, "Add card") }
    }
    val created = ym in data.months
    val closed = Budget.isClosed(data, ym)
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val bill = Budget.cardBills(data, ym, entries).firstOrNull { it.card == card.name }
        ?: local.tirelire.core.CardBill(card.name, Money.ZERO, Money.ZERO, Money.ZERO, card.due, false)
    val spends = entries.withIndex().filter { it.value.kind == EntryKind.Spend && it.value.card == card.name }
    LazyColumn(contentPadding = ListPadding) {
        item { MonthSwitcher(ym, setYm, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
        item {
            Hero(
                "Bill" + (card.due?.let { " · due $it" } ?: ""), bill.total,
                listOfNotNull(if (bill.paid) "paid" else null, if (closed) "closed" else null).joinToString(" · ").ifEmpty { null },
                listOf("Fixed" to bill.fixed, "Spending" to bill.spending),
            ) { IconButton({ open(Sheet.Card(card.name)) }) { Sym(R.drawable.sym_edit, "Edit card") } }
        }
        if (created && !closed && bill.total != Money.ZERO) item {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilledTonalButton({ act("Marked") { Budget.toggleMarker(it, ym, EntryKind.CardBill, card.name) } }, Modifier.height(48.dp), shape = MaterialTheme.shapes.medium) {
                    Text(if (bill.paid) "Mark not paid" else "Mark paid")
                }
            }
        }
        item {
            Section("Fixed charges", action = { TextButton({ open(Sheet.Fixed(card.name, null)) }) { Text("Add") } }) {
                val fixed = data.fixed.withIndex().filter { it.value.card == card.name }
                if (fixed.isEmpty()) Line("No instalments or subscriptions", "", muted = true)
                for ((i, f) in fixed) {
                    val n = f.instalment(ym)
                    val state = when {
                        n == null && ym < f.start -> "from ${f.start.short()}"
                        n == null -> "ended ${f.last()?.short()}"
                        f.months != null -> "$n/${f.months}"
                        else -> "monthly"
                    } + (if (f.prepaid && n != null) " · paid off" else "") +
                        (if (f.owedBy.isNotEmpty()) " · ↩ ${f.owedBy}" + (f.share?.let { " ${it.pctField()}%" } ?: "") else "")
                    Line(f.name, f.amount.toString(), state, muted = n == null || f.prepaid,
                        icon = if (f.months == null) R.drawable.sym_autorenew else R.drawable.sym_receipt_long,
                        onClick = { open(Sheet.Fixed(card.name, i)) })
                }
            }
        }
        item {
            Section("Spending · ${ym.long()}") {
                if (spends.isEmpty()) Line("Nothing yet", "", muted = true)
                for ((i, e) in spends) {
                    val owed = if (e.owedBy.isNotEmpty()) "↩ ${e.owedBy}" + (e.share?.let { " ${it.pctField()}%" } ?: "") else null
                    Line(e.name, (e.amount ?: Money.ZERO).toString(), owed, icon = R.drawable.sym_shopping_bag,
                        onClick = if (closed) null else { { open(Sheet.Entry(ym, i)) } })
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------- plan

@Composable
fun PlanScreen(data: Data, goMonth: (Ym) -> Unit, open: (Sheet) -> Unit, act: Act) {
    var sub by rememberSaveable { mutableStateOf(0) }
    val titles = listOf("Overview", "Payslip", "Bills", "Vacations")
    SecondaryTabRow(sub, containerColor = MaterialTheme.colorScheme.surfaceContainer) { titles.forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) } }
    LazyColumn(contentPadding = ListPadding) {
        when (sub) {
            0 -> overview(data, goMonth, open)
            1 -> payslip(data, open)
            2 -> item {
                Section("Bill template · copied into each new month", action = { TextButton({ open(Sheet.TemplateBill(null)) }) { Text("Add") } }) {
                    if (data.bills.isEmpty()) Line("No bills", "", muted = true)
                    data.bills.forEachIndexed { i, b -> Line(b.name, b.amount.toString(), dueText(b.due), icon = R.drawable.sym_receipt_long, onClick = { open(Sheet.TemplateBill(i)) }) }
                }
            }
            else -> item {
                Section("Vacations", action = { TextButton({ open(Sheet.Vacation(null)) }) { Text("Add") } }) {
                    if (data.vacations.isEmpty()) Line("No vacations", "", muted = true)
                    data.vacations.withIndex().sortedBy { it.value.start }.forEach { (i, v) ->
                        val payYm = v.payDate().ym
                        val salary = Budget.monthPay(data, payYm).salary
                        val r = Payroll.receipt(v, salary, data.settings.dependants)
                        val extra = listOfNotNull(
                            "paid ${v.payDate().short()}",
                            if (v.sold > 0) "${v.sold} sold" else null,
                            if (r.advance13 != Money.ZERO) "13º ${r.advance13.short()}" else null,
                        ).joinToString(" · ")
                        Line("${v.days} days from ${v.start.short()}", r.net.toString(), extra, icon = R.drawable.sym_beach_access, onClick = { open(Sheet.Vacation(i)) })
                    }
                }
            }
        }
    }
}

private fun LazyListScope.overview(data: Data, goMonth: (Ym) -> Unit, open: (Sheet) -> Unit) {
    val rows = Budget.overview(data, Ym.today(), 13)
    item {
        Section("Savings", action = { TextButton({ open(Sheet.Saving(null)) }) { Text("Add") } }) {
            Figure("Balance", Budget.savingsBalance(data).toString(), strong = true)
            // Closes and hand-made movements, newest first.
            val closes = data.months.mapNotNull { (ym, es) -> Budget.saved(es)?.let { Triple(ym, it, -1) } }
            val moves = data.savings.mapIndexed { i, s -> Triple(s.month, s.amount, i) }
            for ((ym, amount, i) in (closes + moves).sortedByDescending { it.first }.take(12)) {
                if (i < 0) Line("Closed ${ym.long()}", amount.toString(), null, icon = R.drawable.sym_savings, onClick = { goMonth(ym) })
                else Line(data.savings[i].note.ifEmpty { if (amount < Money.ZERO) "Taken out" else "Put in" }, amount.toString(), ym.long(),
                    icon = if (amount < Money.ZERO) R.drawable.sym_arrow_upward else R.drawable.sym_arrow_downward, onClick = { open(Sheet.Saving(i)) })
            }
        }
    }
    item {
        Section("A year ahead") {
            for (r in rows) {
                val t = r.totals
                val detail = "In ${t.totalIn.short()} · Out ${t.totalOut.short()}" +
                    (if (r.ending.isNotEmpty()) " · ends: " + r.ending.joinToString(", ") { it.substringBefore(" (") } else "")
                Line(r.ym.long() + if (r.planned) " · plan" else if (t.saved != null) " · closed" else "", t.free.toString(), detail, muted = r.planned,
                    icon = R.drawable.sym_calendar_month, onClick = { goMonth(r.ym) })
            }
        }
    }
    item {
        Text(
            "FREE carries into the next month when its carry is automatic. Plans hold the payslip, the bill template " +
                "and the cards' fixed charges, not daily spending.",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun LazyListScope.payslip(data: Data, open: (Sheet) -> Unit) {
    val ym = Ym.today()
    val pay = Payroll.monthPay(data.payslip, data.settings.dependants, ym, emptyList(), emptyList())
    item {
        Section("Payslip model · new months copy it", action = { TextButton({ open(Sheet.PayRow(null)) }) { Text("Add") } }) {
            data.payslip.forEachIndexed { i, p ->
                val value = when (p.kind) {
                    local.tirelire.core.PayKind.Inss -> pay.inssTotal.toString()
                    local.tirelire.core.PayKind.Irrf -> pay.irrf.toString()
                    else -> p.amount?.let { a -> if (a is local.tirelire.core.Amount.Percent) "${a.toFile()} · ${a.of(if (p.kind == local.tirelire.core.PayKind.Advance) pay.salaryWorked else pay.salary)}" else a.of(pay.salary).toString() } ?: ""
                }
                Line(p.name, value, p.kind.label, icon = R.drawable.sym_payments, onClick = { open(Sheet.PayRow(i)) })
            }
        }
    }
    item {
        Section("A month without vacation or bonus") {
            Figure("Advance (15th)", pay.advance.toString())
            Figure("End of month", pay.end.toString())
            Figure("Net", (pay.advance + pay.end).toString(), strong = true)
        }
    }
    item {
        Section("Settings") {
            Line("IRRF dependants", data.settings.dependants.toString(), null, icon = R.drawable.sym_person, onClick = { open(Sheet.Settings) })
            Line("Folder", "", Hub.state.value.folder.path, icon = R.drawable.sym_folder_open, onClick = { open(Sheet.Folder) })
        }
    }
}

@Composable
fun Chip(text: String, onClick: () -> Unit) = AssistChip(onClick, { Text(text) })
