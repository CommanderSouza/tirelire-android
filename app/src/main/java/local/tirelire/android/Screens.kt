// The three tabs: Month, Cards and Plan, and the settings page.
package local.tirelire.android

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import local.tirelire.core.Amount
import local.tirelire.core.Budget
import local.tirelire.core.CardBill
import local.tirelire.core.Data
import local.tirelire.core.EntryKind
import local.tirelire.core.Fixed
import local.tirelire.core.Money
import local.tirelire.core.PayKind
import local.tirelire.core.Payroll
import local.tirelire.core.Ym
import java.io.File

/** Applies a change; the text says what was done, beside its Undo. */
typealias Act = (String, (Data) -> Data) -> Unit

/** The cards of a screen, 12 dp from its edges and from each other, with room for the + at the end. */
@Composable
private fun Cards(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
)

@Composable
private fun dueText(day: Int?): String? = day?.let { stringResource(R.string.due_day, it) }

// ---------------------------------------------------------------------------------- month

@Composable
fun MonthScreen(data: Data, ym: Ym, open: (Sheet) -> Unit, act: Act) {
    val res = LocalResources.current
    val created = ym in data.months
    val closed = Budget.isClosed(data, ym)
    val editable = created && !closed
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val totals = Budget.totalsOf(data, ym)
    val pay = Budget.monthPay(data, ym)
    val nets = Budget.bonusNets(data, ym)
    val short = ym.short(res)
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmReopen by remember { mutableStateOf(false) }
    val indexed = entries.withIndex().toList()
    fun of(kind: EntryKind) = indexed.filter { it.value.kind == kind }

    /** An action only while the month can change. */
    fun ifEditable(f: () -> Unit): (() -> Unit)? = if (editable) f else null
    fun toggle(i: Int) = ifEditable { act(res.getString(R.string.done_marked)) { Budget.toggleEntry(it, ym, i) } }
    fun mark(kind: EntryKind, name: String) = ifEditable { act(res.getString(R.string.done_marked)) { Budget.toggleMarker(it, ym, kind, name) } }
    fun edit(i: Int) = ifEditable { open(Sheet.Entry(ym, i)) }
    val received = stringResource(R.string.received)

    Cards {
        item {
            Group {
                BigFigure(
                    stringResource(R.string.free), totals.free,
                    if (closed) stringResource(R.string.closed) else if (!created) stringResource(R.string.planned) else null,
                    if (closed) R.drawable.sym_lock else R.drawable.sym_event_upcoming,
                )
                Parts(
                    Part(stringResource(R.string.money_in), totals.totalIn, Flow.In),
                    Part(stringResource(R.string.money_out), totals.totalOut, Flow.Out),
                    Part(stringResource(R.string.to_pay), totals.unpaid),
                )
            }
        }
        if (!created) {
            item { StatusCard(R.drawable.sym_event_upcoming, stringResource(R.string.plan_text, ym.full(res))) }
            item {
                MainButton(stringResource(R.string.create_month, short), Modifier.fillMaxWidth()) {
                    act(res.getString(R.string.done_created, short)) { Budget.createMonth(it, ym) }
                }
            }
        }
        item {
            Group(stringResource(R.string.income)) {
                of(EntryKind.Carry).forEach { (i, e) ->
                    Item(
                        lineText(res, e.name).first, if (e.amount == null) stringResource(R.string.from_previous) else null, R.drawable.sym_history,
                        e.amount ?: totals.carry, Flow.In, onClick = ifEditable { open(Sheet.Carry(ym, i)) },
                    )
                }
                for (l in Budget.payLines(data, ym, pay)) {
                    val (title, more) = lineText(res, l.label)
                    Item(
                        title, listOfNotNull(more, dueText(l.due)).joinToString("\n"), R.drawable.sym_work, l.amount, Flow.In,
                        if (created) l.received else null, mark(EntryKind.Received, l.label), received,
                    ) { open(Sheet.Pay(ym)) }
                }
                of(EntryKind.Bonus).forEachIndexed { n, (i, e) ->
                    Item(
                        e.name, stringResource(R.string.bonus_gross, (e.amount ?: Money.ZERO).text()), null, nets.getOrNull(n) ?: Money.ZERO, Flow.In,
                        e.paid, toggle(i), received, onClick = edit(i),
                    )
                }
                of(EntryKind.Income).forEach { (i, e) ->
                    Item(e.name, dueText(e.due), null, e.amount ?: Money.ZERO, Flow.In, e.paid, toggle(i), received, onClick = edit(i))
                }
                for (r in Budget.repayments(data, ym, entries)) {
                    Item(
                        stringResource(R.string.pays_back, r.person), r.items.joinToString(", ") { it.first }, R.drawable.sym_person, r.amount, Flow.In,
                        if (created) r.received else null, mark(EntryKind.Repay, r.person), received,
                    ) { open(Sheet.Repay(ym, r.person)) }
                }
            }
        }
        val bills = of(EntryKind.Bill)
        val cardBills = Budget.cardBills(data, ym, entries).filter { it.total != Money.ZERO }
        if (bills.isNotEmpty() || cardBills.isNotEmpty()) item {
            Group(stringResource(R.string.bills)) {
                bills.forEach { (i, e) ->
                    Item(e.name, dueText(e.due), R.drawable.sym_receipt_long, e.amount ?: Money.ZERO, Flow.Out, if (created) e.paid else null, toggle(i), onClick = edit(i))
                }
                for (c in cardBills) Item(
                    stringResource(R.string.card_named, c.card), dueText(c.due), R.drawable.sym_credit_card, c.total, Flow.Out,
                    if (created) c.paid else null, mark(EntryKind.CardBill, c.card),
                ) { open(Sheet.CardBill(ym, c.card)) }
            }
        }
        val oneoffs = of(EntryKind.OneOff)
        if (oneoffs.isNotEmpty()) item {
            Group(stringResource(R.string.oneoffs)) {
                oneoffs.forEach { (i, e) -> Item(e.name, dueText(e.due), null, e.amount ?: Money.ZERO, Flow.Out, e.paid, toggle(i), onClick = edit(i)) }
            }
        }
        val maybe = of(EntryKind.Maybe)
        if (maybe.isNotEmpty()) item {
            Group(stringResource(R.string.maybe_group)) {
                maybe.forEach { (i, e) -> Item(e.name, null, R.drawable.sym_shopping_bag, e.amount ?: Money.ZERO, Flow.Out, faded = true, onClick = edit(i)) }
            }
        }
        if (closed) item {
            Group(stringResource(R.string.closed)) {
                Item(stringResource(R.string.to_savings), null, R.drawable.sym_savings, totals.saved ?: Money.ZERO)
                Item(stringResource(R.string.carried_to, ym.next().short(res)), null, R.drawable.sym_event_upcoming, totals.left)
                Item(stringResource(R.string.reopen_month, short), null, R.drawable.sym_undo) { confirmReopen = true }
            }
        }
        if (editable) item {
            Group(stringResource(R.string.this_month)) {
                Item(stringResource(R.string.close_month, short), stringResource(R.string.close_month_text), R.drawable.sym_savings) { open(Sheet.Close(ym)) }
                Item(stringResource(R.string.copy_payslip), stringResource(R.string.copy_payslip_text), R.drawable.sym_payments) {
                    act(res.getString(R.string.done_payslip, short)) { it.withPays(ym, it.payslip) }
                }
                Item(stringResource(R.string.delete_month, short), null, R.drawable.sym_delete, danger = true) { confirmDelete = true }
            }
        }
    }
    if (confirmReopen) ConfirmDialog(
        stringResource(R.string.reopen_question, ym.full(res)), stringResource(R.string.reopen_text, (totals.saved ?: Money.ZERO).text()),
        stringResource(R.string.reopen), { confirmReopen = false },
    ) { act(res.getString(R.string.done_reopened, short)) { Budget.reopen(it, ym) } }
    if (confirmDelete) ConfirmDialog(
        stringResource(R.string.delete_question, ym.full(res)), stringResource(R.string.delete_text),
        stringResource(R.string.delete), { confirmDelete = false },
    ) { act(res.getString(R.string.done_deleted_name, short)) { it.withoutMonth(ym) } }
}

// ---------------------------------------------------------------------------------- cards

/** Who pays an amount back, and which part of it. */
@Composable
private fun owedText(person: String, share: Double?): String? = when {
    person.isEmpty() -> null
    share == null -> stringResource(R.string.owed_by, person)
    else -> stringResource(R.string.owed_share, share.pctField(), person)
}

@Composable
fun CardsScreen(data: Data, ym: Ym, selected: Int, select: (Int) -> Unit, open: (Sheet) -> Unit, act: Act) {
    if (data.cards.isEmpty()) {
        Cards { item { EmptyState(R.drawable.sym_credit_card, stringResource(R.string.no_cards), stringResource(R.string.add_card)) { open(Sheet.Card(null)) } } }
        return
    }
    val res = LocalResources.current
    val index = selected.coerceIn(0, data.cards.size - 1)
    val card = data.cards[index]
    Choices(data.cards.map { it.name }, index, fill = false, onAdd = { open(Sheet.Card(null)) }, addLabel = stringResource(R.string.add_card), onSelect = select)
    val closed = Budget.isClosed(data, ym)
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val bill = Budget.cardBills(data, ym, entries).firstOrNull { it.card == card.name } ?: CardBill(card.name, Money.ZERO, Money.ZERO, Money.ZERO, card.due, false)
    val spends = entries.withIndex().filter { it.value.kind == EntryKind.Spend && it.value.card == card.name }
    val (ended, charges) = data.fixed.withIndex().filter { it.value.card == card.name }.partition { it.value.instalment(ym) == null && ym >= it.value.start }

    @Composable
    fun Charge(i: Int, f: Fixed) {
        val n = f.instalment(ym)
        val state = when {
            n == null && ym < f.start -> stringResource(R.string.charge_from, f.start.short(res))
            n == null -> stringResource(R.string.charge_ended, (f.last() ?: ym).short(res))
            f.months != null -> stringResource(R.string.charge_part, n, f.months)
            else -> stringResource(R.string.charge_monthly)
        }
        Item(
            f.name, listOfNotNull(state, if (f.prepaid && n != null) stringResource(R.string.charge_prepaid) else null, owedText(f.owedBy, f.share)).joinToString(" · "),
            if (f.months == null) R.drawable.sym_autorenew else R.drawable.sym_receipt_long, f.amount, Flow.Out, faded = n == null || f.prepaid,
        ) { open(Sheet.Fixed(card.name, i)) }
    }

    Cards {
        item {
            Group {
                BigFigure(
                    listOfNotNull(stringResource(R.string.bill_of, ym.short(res)), dueText(card.due)).joinToString(" · "), bill.total,
                    if (closed) stringResource(R.string.closed) else null, R.drawable.sym_lock,
                ) { IconButton({ open(Sheet.Card(card.name)) }) { Sym(R.drawable.sym_edit, stringResource(R.string.edit_card)) } }
                Parts(Part(stringResource(R.string.fixed), bill.fixed, Flow.Out), Part(stringResource(R.string.spending), bill.spending, Flow.Out))
                if (ym in data.months && bill.total != Money.ZERO) {
                    val mark: (() -> Unit)? = if (closed) null else { { act(res.getString(R.string.done_marked)) { Budget.toggleMarker(it, ym, EntryKind.CardBill, card.name) } } }
                    Item(stringResource(R.string.bill_paid), paid = bill.paid, onPaid = mark, onClick = mark)
                }
            }
        }
        item {
            Group(stringResource(R.string.fixed_charges)) {
                for ((i, f) in charges) Charge(i, f)
                AddItem(stringResource(R.string.add_fixed)) { open(Sheet.Fixed(card.name, null)) }
            }
        }
        item {
            Group(stringResource(R.string.spending_in, ym.short(res))) {
                if (spends.isEmpty()) Item(stringResource(R.string.no_spending), icon = R.drawable.sym_shopping_bag, faded = true)
                for ((i, e) in spends) Item(
                    e.name, owedText(e.owedBy, e.share), R.drawable.sym_shopping_bag, e.amount ?: Money.ZERO, Flow.Out,
                    onClick = if (closed) null else { { open(Sheet.Entry(ym, i)) } },
                )
            }
        }
        if (ended.isNotEmpty()) item { Group(stringResource(R.string.fixed_ended)) { for ((i, f) in ended) Charge(i, f) } }
    }
}

// ----------------------------------------------------------------------------------- plan

enum class PlanView(@StringRes val label: Int) {
    Overview(R.string.plan_overview), Payslip(R.string.plan_payslip), Bills(R.string.plan_bills), Vacations(R.string.plan_vacations)
}

@Composable
fun PlanScreen(data: Data, goMonth: (Ym) -> Unit, open: (Sheet) -> Unit) {
    var view by rememberSaveable { mutableStateOf(PlanView.Overview) }
    Choices(PlanView.entries.map { stringResource(it.label) }, view.ordinal, fill = true) { view = PlanView.entries[it] }
    when (view) {
        PlanView.Overview -> Overview(data, goMonth, open)
        PlanView.Payslip -> Payslip(data, open)
        PlanView.Bills -> Cards {
            item {
                if (data.bills.isEmpty()) EmptyState(R.drawable.sym_receipt_long, stringResource(R.string.no_bills), stringResource(R.string.new_bill)) { open(Sheet.TemplateBill(null)) }
                else Group(stringResource(R.string.bill_template), stringResource(R.string.bill_template_note)) {
                    data.bills.forEachIndexed { i, b -> Item(b.name, dueText(b.due), R.drawable.sym_receipt_long, b.amount, Flow.Out) { open(Sheet.TemplateBill(i)) } }
                    AddItem(stringResource(R.string.add_bill)) { open(Sheet.TemplateBill(null)) }
                }
            }
        }
        PlanView.Vacations -> Cards {
            item {
                if (data.vacations.isEmpty()) EmptyState(R.drawable.sym_beach_access, stringResource(R.string.no_vacations), stringResource(R.string.new_vacation)) { open(Sheet.Vacation(null)) }
                else Group(stringResource(R.string.plan_vacations)) {
                    data.vacations.withIndex().sortedBy { it.value.start }.forEach { (i, v) ->
                        val r = Payroll.receipt(v, Budget.monthPay(data, v.payDate().ym).salary, data.settings.dependants)
                        val more = listOfNotNull(
                            listOfNotNull(
                                pluralStringResource(R.plurals.days, v.days, v.days), if (v.sold > 0) stringResource(R.string.vacation_sold, v.sold) else null,
                            ).joinToString(" · "),
                            stringResource(R.string.vacation_paid, v.payDate().short()),
                            if (r.advance13 != Money.ZERO) stringResource(R.string.vacation_13, r.advance13.text()) else null,
                        ).joinToString("\n")
                        Item(stringResource(R.string.vacation_from, v.start.short()), more, R.drawable.sym_beach_access, r.net, Flow.In) { open(Sheet.Vacation(i)) }
                    }
                    AddItem(stringResource(R.string.add_vacation)) { open(Sheet.Vacation(null)) }
                }
            }
        }
    }
}

@Composable
private fun Overview(data: Data, goMonth: (Ym) -> Unit, open: (Sheet) -> Unit) {
    val res = LocalResources.current
    val rows = Budget.overview(data, Ym.today(), 13)
    Cards {
        item {
            Group {
                BigFigure(stringResource(R.string.savings), Budget.savingsBalance(data))
                // Closes and hand-made movements, newest first.
                val closes = data.months.mapNotNull { (ym, es) -> Budget.saved(es)?.let { Triple(ym, it, -1) } }
                val moves = data.savings.mapIndexed { i, s -> Triple(s.month, s.amount, i) }
                for ((ym, amount, i) in (closes + moves).sortedByDescending { it.first }.take(12)) {
                    if (i < 0) Item(stringResource(R.string.closed_month, ym.short(res)), null, R.drawable.sym_savings, amount, Flow.In) { goMonth(ym) }
                    else {
                        val out = amount < Money.ZERO
                        Item(
                            data.savings[i].note.ifEmpty { stringResource(if (out) R.string.taken_out else R.string.put_in) }, ym.short(res),
                            if (out) R.drawable.sym_arrow_upward else R.drawable.sym_arrow_downward, amount, Flow.In,
                        ) { open(Sheet.Saving(i)) }
                    }
                }
                AddItem(stringResource(R.string.add_saving)) { open(Sheet.Saving(null)) }
            }
        }
        item {
            Group(stringResource(R.string.year_ahead), stringResource(R.string.year_ahead_note)) {
                for (r in rows) {
                    val t = r.totals
                    val state = if (r.planned) stringResource(R.string.planned) else if (t.saved != null) stringResource(R.string.closed) else null
                    val figures = stringResource(R.string.in_out, t.totalIn.short(), t.totalOut.short())
                    val ends = if (r.ending.isEmpty()) null else stringResource(R.string.ends, r.ending.joinToString(", ") { it.substringBefore(" (") })
                    Item(r.ym.short(res) + (state?.let { " · $it" } ?: ""), listOfNotNull(figures, ends).joinToString("\n"), amount = t.free) { goMonth(r.ym) }
                }
            }
        }
    }
}

@Composable
private fun Payslip(data: Data, open: (Sheet) -> Unit) {
    val pay = Payroll.monthPay(data.payslip, data.settings.dependants, Ym.today(), emptyList(), emptyList())
    Cards {
        item {
            Group(stringResource(R.string.payslip_model), stringResource(R.string.payslip_note)) {
                data.payslip.forEachIndexed { i, p ->
                    val amount = when (p.kind) {
                        PayKind.Inss -> pay.inssTotal
                        PayKind.Irrf -> pay.irrf
                        PayKind.Advance -> p.amount?.of(pay.salaryWorked)
                        else -> p.amount?.of(pay.salary)
                    }
                    val flow = when (p.kind) {
                        PayKind.Salary, PayKind.Earning, PayKind.TaxFree -> Flow.In
                        PayKind.Deduction, PayKind.Inss, PayKind.Irrf -> Flow.Out
                        PayKind.Advance -> Flow.Plain
                    }
                    val kind = stringResource(p.kind.text)
                    val icon = when {
                        p.kind == PayKind.Salary -> R.drawable.sym_work
                        flow == Flow.In -> R.drawable.sym_arrow_downward
                        flow == Flow.Out -> R.drawable.sym_arrow_upward
                        else -> R.drawable.sym_event_upcoming
                    }
                    // The kind only when the name does not say it already.
                    val more = listOfNotNull(
                        kind.takeIf { it != p.name }, (p.amount as? Amount.Percent)?.let { stringResource(R.string.percent_of_salary, it.toFile()) },
                    ).joinToString(" · ")
                    Item(p.name, more, icon, amount, flow) { open(Sheet.PayRow(i)) }
                }
                AddItem(stringResource(R.string.add_payslip)) { open(Sheet.PayRow(null)) }
            }
        }
        item {
            Group(stringResource(R.string.plain_month)) {
                Item(stringResource(R.string.advance_15), amount = pay.advance)
                Item(stringResource(R.string.end_of_month), amount = pay.end)
                Item(stringResource(R.string.net), amount = pay.advance + pay.end)
            }
        }
    }
}

// ------------------------------------------------------------------------------- settings

/** The settings, as Escale's own. [data] is null while the folder cannot be read: only the folder can change then. */
@Composable
fun SettingsPage(data: Data?, folder: File, onBack: () -> Unit, open: (Sheet) -> Unit) = Page(stringResource(R.string.settings), onBack, form = false) {
    Group(stringResource(R.string.files)) {
        Item(stringResource(R.string.folder), folder.path, R.drawable.sym_folder_open) { open(Sheet.Folder) }
    }
    if (data != null) Group(stringResource(R.string.taxes)) {
        Item(stringResource(R.string.dependants), data.settings.dependants.toString(), R.drawable.sym_person) { open(Sheet.Dependants) }
    }
}
