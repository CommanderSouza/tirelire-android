// What opens over the tabs: a form on its own page, one value in a dialog, a breakdown in a sheet.
package local.tirelire.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import local.tirelire.core.Amount
import local.tirelire.core.Bill
import local.tirelire.core.Budget
import local.tirelire.core.Budget.put
import local.tirelire.core.Budget.without
import local.tirelire.core.Card
import local.tirelire.core.Data
import local.tirelire.core.Day
import local.tirelire.core.Entry
import local.tirelire.core.EntryKind
import local.tirelire.core.Fixed
import local.tirelire.core.Money
import local.tirelire.core.PayKind
import local.tirelire.core.PayRow
import local.tirelire.core.Saving
import local.tirelire.core.Settings
import local.tirelire.core.Vacation
import local.tirelire.core.Ym
import java.io.File

/** What is open over the tabs. */
sealed interface Sheet {
    data class Add(val ym: Ym, val card: String? = null) : Sheet
    data class Entry(val ym: Ym, val index: Int) : Sheet
    data class Carry(val ym: Ym, val index: Int) : Sheet
    data class Pay(val ym: Ym) : Sheet
    data class CardBill(val ym: Ym, val card: String) : Sheet
    data class Repay(val ym: Ym, val person: String) : Sheet
    data class Fixed(val card: String, val index: Int?) : Sheet
    data class Card(val name: String?) : Sheet
    data class PayRow(val index: Int?) : Sheet
    data class TemplateBill(val index: Int?) : Sheet
    data class Vacation(val index: Int?) : Sheet
    data class Close(val ym: Ym) : Sheet
    data class Saving(val index: Int?) : Sheet
    data object Dependants : Sheet
    data object Folder : Sheet

    /** A form page covers the screen; the others are a dialog or a bottom sheet over it. */
    val isPage get() = when (this) {
        is Carry, is Pay, is CardBill, is Repay, is Close, Dependants, Folder -> false
        else -> true
    }
}

private val KindNames = listOf(
    EntryKind.Bill to R.string.kind_bill, EntryKind.OneOff to R.string.kind_oneoff, EntryKind.Income to R.string.kind_income, EntryKind.Maybe to R.string.kind_maybe,
)

@Composable
fun SheetHost(data: Data, sheet: Sheet, close: () -> Unit, act: Act) {
    val res = LocalResources.current
    fun text(id: Int, vararg args: Any) = res.text(id, *args)
    fun saved(f: (Data) -> Data) = act(text(R.string.done_saved), f)
    /** Deletes a line of a list, if the form edits one. */
    fun delete(index: Int?, f: (Data, Int) -> Data): (() -> Unit)? = index?.let { i -> { act(text(R.string.done_deleted)) { f(it, i) }; close() } }
    val name = text(R.string.field_name)
    val amount = text(R.string.field_amount)
    when (sheet) {
        is Sheet.Add -> AddPage(data, sheet.ym, sheet.card, close, act)
        is Sheet.Entry -> EntryPage(data, sheet.ym, sheet.index, close, act)
        is Sheet.Carry -> {
            val e = data.months[sheet.ym]?.getOrNull(sheet.index) ?: return close()
            FieldDialog(
                text(R.string.carried_over), Field("amount", text(R.string.field_carry), Kind.OptionalMoney, e.amount.field()), close, text(R.string.field_carry_note),
            ) { v -> saved { Budget.putEntry(it, sheet.ym, sheet.index, e.copy(amount = v.money())) }; null }
        }
        is Sheet.Pay -> PaySheet(data, sheet.ym, close)
        is Sheet.CardBill -> CardBillSheet(data, sheet.ym, sheet.card, close)
        is Sheet.Repay -> {
            val r = Budget.repayments(data, sheet.ym, data.months[sheet.ym] ?: Budget.newMonth(data)).firstOrNull { it.person == sheet.person } ?: return close()
            Breakdown(text(R.string.pays_back, r.person), close) {
                Group { for ((label, owed) in r.items) Item(label, amount = owed, flow = Flow.In) }
                Group { Item(text(R.string.total), amount = r.amount) }
            }
        }
        is Sheet.Fixed -> FixedPage(data, sheet.card, sheet.index, close, act)
        is Sheet.Card -> {
            val c = sheet.name?.let { n -> data.cards.firstOrNull { it.name == n } }
            FormPage(
                text(if (c == null) R.string.new_card else R.string.card),
                listOf(
                    Field("name", name, Kind.Text, c?.name ?: "", R.drawable.sym_credit_card, required = true),
                    Field("due", text(R.string.field_card_due), Kind.Day, c?.due?.toString() ?: "", R.drawable.sym_calendar_month),
                ),
                close,
                onDelete = c?.let { { act(text(R.string.done_deleted_name, it.name)) { d -> d.copy(cards = d.cards.filter { x -> x.name != it.name }) }; close() } },
            ) { v ->
                val new = v["name"]!!.trim()
                if (new != c?.name && data.cards.any { it.name == new }) return@FormPage text(R.string.bad_card_name)
                if (c == null) act(text(R.string.done_added, new)) { it.copy(cards = it.cards + Card(new, v["due"]!!.day())) }
                else saved { Budget.renameCard(it, c.name, new, v["due"]!!.day()) }
                null
            }
        }
        is Sheet.PayRow -> {
            val p = sheet.index?.let { data.payslip.getOrNull(it) }
            FormPage(
                text(if (p == null) R.string.new_payslip else R.string.add_payslip),
                listOf(
                    Field("kind", text(R.string.field_kind), Kind.Choice(PayKind.entries.map { it.key to text(it.text) }), (p?.kind ?: PayKind.Deduction).key, R.drawable.sym_sell),
                    Field("name", name, Kind.Text, p?.name ?: "", R.drawable.sym_payments, required = true),
                    Field("amount", text(R.string.field_pay_amount), Kind.AmountOrPercent, p?.amount.field(), note = text(R.string.field_pay_note)),
                ),
                close, delete(sheet.index) { d, i -> d.copy(payslip = d.payslip.without(i)) },
            ) { v ->
                val kind = PayKind.parse(v["kind"]!!)!!
                val value = Amount.parse(v["amount"]!!)
                if (!kind.computed && value == null) return@FormPage text(R.string.bad_pay)
                val row = PayRow(v["name"]!!.trim(), kind, if (kind.computed) null else value)
                saved { it.copy(payslip = it.payslip.put(sheet.index, row)) }
                null
            }
        }
        is Sheet.TemplateBill -> {
            val b = sheet.index?.let { data.bills.getOrNull(it) }
            FormPage(
                text(if (b == null) R.string.new_bill else R.string.kind_bill),
                listOf(
                    Field("name", name, Kind.Text, b?.name ?: "", R.drawable.sym_receipt_long, required = true),
                    Field("amount", amount, Kind.Money, b?.amount.field()),
                    Field("due", text(R.string.field_due), Kind.Day, b?.due?.toString() ?: "", R.drawable.sym_calendar_month),
                ),
                close, delete(sheet.index) { d, i -> d.copy(bills = d.bills.without(i)) },
            ) { v ->
                val bill = Bill(v["name"]!!.trim(), v["amount"]!!.money()!!, v["due"]!!.day())
                saved { it.copy(bills = it.bills.put(sheet.index, bill)) }
                null
            }
        }
        is Sheet.Vacation -> {
            val x = sheet.index?.let { data.vacations.getOrNull(it) }
            FormPage(
                text(if (x == null) R.string.new_vacation else R.string.vacation),
                listOf(
                    Field("start", text(R.string.field_first_day), Kind.Date, x?.start?.toString() ?: "", R.drawable.sym_beach_access, required = true, hint = text(R.string.bad_date)),
                    Field("days", text(R.string.field_days), Kind.Count, x?.days?.toString() ?: "", required = true),
                    Field("sold", text(R.string.field_sold), Kind.Count, x?.sold?.toString() ?: "0", R.drawable.sym_payments),
                    Field("advance13", text(R.string.field_13), Kind.AmountOrPercent, x?.advance13.field(), hint = text(R.string.field_13_hint)),
                ),
                close, delete(sheet.index) { d, i -> d.copy(vacations = d.vacations.without(i)) },
            ) { v ->
                val days = v["days"]!!.trim().toInt()
                val sold = v["sold"]!!.trim().ifEmpty { "0" }.toInt()
                if (days < 5) return@FormPage text(R.string.bad_days)
                if (sold > 10) return@FormPage text(R.string.bad_sold)
                val vacation = Vacation(Day.parse(v["start"]!!)!!, days, sold, Amount.parse(v["advance13"]!!))
                saved { it.copy(vacations = it.vacations.put(sheet.index, vacation)) }
                null
            }
        }
        is Sheet.Close -> {
            val free = Budget.totalsOf(data, sheet.ym).free
            val most = if (free > Money.ZERO) free else Money.ZERO
            val month = sheet.ym.short(res)
            FieldDialog(
                text(R.string.close_month, month), Field("saved", text(R.string.field_saved), Kind.OptionalMoney), close,
                text(R.string.field_saved_note, free.text()), text(R.string.close),
            ) { v ->
                val kept = v.money() ?: Money.ZERO
                if (kept < Money.ZERO) return@FieldDialog text(R.string.bad_saved_below)
                if (kept > most) return@FieldDialog text(R.string.bad_saved_most, most.text())
                act(text(R.string.done_closed, month, kept.text())) { Budget.close(it, sheet.ym, kept) }
                null
            }
        }
        is Sheet.Saving -> {
            val x = sheet.index?.let { data.savings.getOrNull(it) }
            val out = x != null && x.amount < Money.ZERO
            FormPage(
                text(if (x == null) R.string.saving_new else R.string.saving_edit),
                listOf(
                    Field("way", text(R.string.add_saving), Kind.Choice(listOf("in" to text(R.string.put_in), "out" to text(R.string.take_out))), if (out) "out" else "in", R.drawable.sym_savings),
                    Field("amount", amount, Kind.Money, (if (out) -x!!.amount else x?.amount).field()),
                    Field("month", text(R.string.field_month), Kind.Month, (x?.month ?: Ym.today()).toString(), R.drawable.sym_calendar_month, required = true, hint = text(R.string.bad_month)),
                    Field("note", text(R.string.field_note), Kind.Text, x?.note ?: "", R.drawable.sym_edit),
                ),
                close, delete(sheet.index) { d, i -> d.copy(savings = d.savings.without(i)) },
            ) { v ->
                val value = v["amount"]!!.money()!!.let { if (v["way"] == "out") -it else it }
                val movement = Saving(Ym.parse(v["month"]!!)!!, value, v["note"]!!.trim())
                saved { it.copy(savings = it.savings.put(sheet.index, movement)) }
                null
            }
        }
        Sheet.Dependants -> FieldDialog(
            text(R.string.dependants), Field("deps", text(R.string.dependants), Kind.Count, data.settings.dependants.toString(), required = true), close,
        ) { v -> saved { it.copy(settings = Settings(v.trim().toInt())) }; null }
        Sheet.Folder -> FolderDialog(Hub.state.value.folder, close)
    }
}

/** Another folder; it also has to open while the present one cannot be read. */
@Composable
fun FolderDialog(current: File, close: () -> Unit) {
    val missing = stringResource(R.string.folder_missing)
    FieldDialog(stringResource(R.string.folder), Field("path", stringResource(R.string.folder), Kind.Path, current.path, required = true), close) { v ->
        val folder = File(v.trim())
        if (!folder.isDirectory) return@FieldDialog missing
        Hub.setFolder(folder)
        null
    }
}

private fun Amount?.field(): String = when (this) {
    null -> ""
    is Amount.Fixed -> money.plain()
    is Amount.Percent -> toFile()
}

// ----------------------------------------------------------------------------- breakdowns

/** What an amount is made of: cards on a sheet, the parts first and the result in a card of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Breakdown(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Text(title, Modifier.padding(start = 28.dp, end = 28.dp, bottom = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
        )
    }

@Composable
private fun PaySheet(data: Data, ym: Ym, close: () -> Unit) {
    val p = Budget.monthPay(data, ym)
    val res = LocalResources.current
    Breakdown(stringResource(R.string.pay_of, ym.full(res)), close) {
        Group {
            Item(stringResource(R.string.salary), amount = p.salary, flow = if (p.vacationDays > 0) Flow.Plain else Flow.In)
            if (p.vacationDays > 0) Item(stringResource(R.string.worked, 30 - p.vacationDays), amount = p.salaryWorked, flow = Flow.In)
            if (p.earnings != Money.ZERO) Item(stringResource(R.string.pay_earning), amount = p.earnings, flow = Flow.In)
            if (p.taxfree != Money.ZERO) Item(stringResource(R.string.pay_taxfree), amount = p.taxfree, flow = Flow.In)
            Item(stringResource(R.string.pay_inss), amount = p.inssSalary, flow = Flow.Out)
            if (p.inssVacation != Money.ZERO) Item(stringResource(R.string.inss_vacation), amount = p.inssVacation, flow = Flow.Out)
            Item(stringResource(R.string.pay_irrf), amount = p.irrf, flow = Flow.Out)
            for ((name, amount) in p.deductions) Item(name, amount = amount, flow = Flow.Out)
        }
        Group {
            Item(stringResource(R.string.advance_15), amount = p.advance)
            Item(stringResource(R.string.end_of_month), amount = p.end)
            p.thirteenthFirst?.let { Item(stringResource(R.string.thirteenth_first), amount = it) }
        }
        if (p.bonuses.isNotEmpty()) Group(stringResource(R.string.bonuses)) {
            for (b in p.bonuses) Item(b.name, stringResource(R.string.gross, b.gross.text()), amount = b.net)
        }
        for (r in p.receipts) Group(stringResource(R.string.vacation)) {
            Item(pluralStringResource(R.plurals.vacation_days, r.days, r.days, r.start.short()), amount = r.gross, flow = Flow.In)
            Item(stringResource(R.string.pay_inss), amount = r.inss, flow = Flow.Out)
            Item(stringResource(R.string.pay_irrf), amount = r.irrf, flow = Flow.Out)
            if (r.abono != Money.ZERO) Item(stringResource(R.string.sold_days, r.sold), amount = r.abono, flow = Flow.In)
            Item(stringResource(R.string.vacation_pay), amount = r.net)
            if (r.advance13 != Money.ZERO) Item(stringResource(R.string.thirteenth_first), amount = r.advance13)
        }
        p.thirteenthSecond?.let { t ->
            Group(stringResource(R.string.thirteenth)) {
                Item(stringResource(R.string.field_gross), amount = t.gross, flow = Flow.In)
                Item(stringResource(R.string.pay_inss), amount = t.inss, flow = Flow.Out)
                Item(stringResource(R.string.pay_irrf), amount = t.irrf, flow = Flow.Out)
                Item(stringResource(R.string.thirteenth_paid), amount = t.first, flow = Flow.Out)
                Item(stringResource(R.string.thirteenth_second), amount = t.second)
            }
        }
    }
}

@Composable
private fun CardBillSheet(data: Data, ym: Ym, card: String, close: () -> Unit) {
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val bill = Budget.cardBills(data, ym, entries).firstOrNull { it.card == card } ?: return close()
    val res = LocalResources.current
    Breakdown(stringResource(R.string.card_bill, card, ym.full(res)), close) {
        Group {
            for (f in data.fixed.filter { it.card == card && !it.prepaid && it.active(ym) }) {
                val part = f.months?.let { stringResource(R.string.charge_part, f.instalment(ym) ?: 1, it) } ?: stringResource(R.string.charge_monthly)
                Item(f.name, part, amount = f.amount, flow = Flow.Out)
            }
            for (e in entries.filter { it.kind == EntryKind.Spend && it.card == card }) Item(e.name, amount = e.amount ?: Money.ZERO, flow = Flow.Out)
        }
        Group { Item(stringResource(R.string.bill_total), amount = bill.total) }
    }
}

// ---------------------------------------------------------------------------------- forms

@Composable
private fun EntryPage(data: Data, ym: Ym, index: Int, close: () -> Unit, act: Act) {
    val e = data.months[ym]?.getOrNull(index) ?: return close()
    val res = LocalResources.current
    fun text(id: Int, vararg args: Any) = res.text(id, *args)
    fun saved(entry: Entry): String? { act(text(R.string.done_saved)) { Budget.putEntry(it, ym, index, entry) }; return null }
    val delete = { act(text(R.string.done_deleted_name, e.name)) { Budget.deleteEntry(it, ym, index) }; close() }
    val name = Field("name", text(R.string.field_name), Kind.Text, e.name, required = true)
    val amount = Field("amount", text(R.string.field_amount), Kind.Money, e.amount.field())
    when (e.kind) {
        EntryKind.Spend -> FormPage(
            text(R.string.kind_purchase),
            listOf(
                name.copy(icon = R.drawable.sym_shopping_bag), amount,
                Field("card", text(R.string.card), Kind.Choice(data.cards.map { it.name to it.name }), e.card, R.drawable.sym_credit_card),
                Field("owed", text(R.string.field_owed), Kind.Text, e.owedBy, R.drawable.sym_person, note = text(R.string.field_owed_note)),
                Field("share", text(R.string.field_share), Kind.Percent, e.share.pctField(), hint = "100"),
            ),
            close, delete,
        ) { v ->
            saved(e.copy(name = v["name"]!!.trim(), amount = v["amount"]!!.money(), card = v["card"]!!, owedBy = v["owed"]!!.trim(), share = v["share"]!!.pct()))
        }
        EntryKind.Bonus -> FormPage(
            text(R.string.kind_bonus),
            listOf(name.copy(icon = R.drawable.sym_redeem), amount.copy(label = text(R.string.field_gross), note = text(R.string.bonus_note))),
            close, delete,
        ) { v -> saved(e.copy(name = v["name"]!!.trim(), amount = v["amount"]!!.money())) }
        else -> FormPage(
            text(KindNames.firstOrNull { it.first == e.kind }?.second ?: R.string.kind_bill),
            listOf(
                Field("kind", text(R.string.field_kind), Kind.Choice(KindNames.map { it.first.key to text(it.second) }), e.kind.key, R.drawable.sym_sell),
                name.copy(icon = R.drawable.sym_payments), amount,
                Field("due", text(R.string.field_due), Kind.Day, e.due?.toString() ?: "", R.drawable.sym_calendar_month),
                Field("paid", text(if (e.kind == EntryKind.Income) R.string.received else R.string.paid), Kind.Toggle, if (e.paid) "yes" else ""),
            ),
            close, delete,
        ) { v ->
            saved(e.copy(kind = EntryKind.parse(v["kind"]!!)!!, name = v["name"]!!.trim(), amount = v["amount"]!!.money(), due = v["due"]!!.day(), paid = v["paid"] == "yes"))
        }
    }
}

@Composable
private fun FixedPage(data: Data, card: String, index: Int?, close: () -> Unit, act: Act) {
    val f = index?.let { data.fixed.getOrNull(it) }
    val res = LocalResources.current
    fun text(id: Int, vararg args: Any) = res.text(id, *args)
    FormPage(
        text(if (f == null) R.string.new_fixed else R.string.edit_fixed, card),
        listOf(
            Field("name", text(R.string.field_name), Kind.Text, f?.name ?: "", R.drawable.sym_receipt_long, required = true),
            Field("amount", text(R.string.field_monthly), Kind.Money, f?.amount.field()),
            Field("start", text(R.string.field_start), Kind.Month, (f?.start ?: Ym.today()).toString(), R.drawable.sym_calendar_month, required = true, hint = text(R.string.bad_month)),
            Field("months", text(R.string.field_instalments), Kind.Count, f?.months?.toString() ?: "", note = text(R.string.field_instalments_note)),
            Field("prepaid", text(R.string.field_prepaid), Kind.Toggle, if (f?.prepaid == true) "yes" else ""),
            Field("owed", text(R.string.field_owed), Kind.Text, f?.owedBy ?: "", R.drawable.sym_person, note = text(R.string.field_owed_note)),
            Field("share", text(R.string.field_share), Kind.Percent, f?.share.pctField(), hint = "100"),
        ),
        close,
        onDelete = index?.let { i -> { act(text(R.string.done_deleted)) { it.copy(fixed = it.fixed.without(i)) }; close() } },
    ) { v ->
        val item = Fixed(
            card, v["name"]!!.trim(), v["amount"]!!.money()!!, Ym.parse(v["start"]!!)!!,
            v["months"]!!.trim().toIntOrNull()?.takeIf { it > 0 }, v["owed"]!!.trim(), v["share"]!!.pct(), v["prepaid"] == "yes",
        )
        act(text(R.string.done_saved)) { it.copy(fixed = it.fixed.put(index, item)) }
        null
    }
}

// ------------------------------------------------------------------------------------ add

private enum class AddKind(val label: Int, val entry: EntryKind, val icon: Int) {
    Purchase(R.string.kind_purchase, EntryKind.Spend, R.drawable.sym_shopping_bag),
    Bill(R.string.kind_bill, EntryKind.Bill, R.drawable.sym_receipt_long),
    OneOff(R.string.kind_oneoff, EntryKind.OneOff, R.drawable.sym_payments),
    Income(R.string.kind_income, EntryKind.Income, R.drawable.sym_arrow_downward),
    Maybe(R.string.kind_maybe, EntryKind.Maybe, R.drawable.sym_shopping_bag),
    Bonus(R.string.kind_bonus, EntryKind.Bonus, R.drawable.sym_redeem),
}

/**
 * The quick add, purchase first: it remembers the last card and the people who owe money,
 * and suggests past purchases while the name is typed.
 */
@Composable
private fun AddPage(data: Data, startYm: Ym, presetCard: String?, close: () -> Unit, act: Act) {
    var kind by remember { mutableStateOf(if (data.cards.isEmpty()) AddKind.OneOff else AddKind.Purchase) }
    var ym by remember { mutableStateOf(startYm) }
    var card by remember { mutableStateOf(presetCard ?: Budget.lastCard(data) ?: data.cards.firstOrNull()?.name ?: "") }
    var amount by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var owed by remember { mutableStateOf("") }
    // Someone not in the chips yet: an empty Person field to type the name into.
    var someoneElse by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("") }
    var total by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val people = remember(data) { Budget.people(data) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val res = LocalResources.current
    fun text(id: Int, vararg args: Any) = res.text(id, *args)

    fun save() {
        val money = Money.parse(amount)
        problem = when {
            money == null -> text(R.string.bad_field, text(R.string.field_amount), text(R.string.bad_needed))
            name.isBlank() -> text(R.string.bad_field, text(R.string.field_name), text(R.string.bad_needed))
            kind == AddKind.Purchase && card.isEmpty() -> text(R.string.bad_card)
            Budget.isClosed(data, ym) -> text(R.string.bad_closed, ym.full(res))
            else -> null
        }
        val parts = count.trim().toIntOrNull()
        if (problem == null && kind == AddKind.Purchase && count.isNotBlank() && (parts == null || parts < 1)) {
            problem = text(R.string.bad_field, text(R.string.field_instalments), text(R.string.bad_count))
        }
        if (problem != null) return
        if (kind == AddKind.Purchase && parts != null && parts >= 2) {
            // In instalments it is a fixed charge on the card, from this month on.
            val fixed = Budget.instalments(card, name.trim(), money!!, total, parts, ym, owed.trim(), share.pct().takeIf { owed.isNotBlank() })
            act(text(R.string.done_added_parts, fixed.name, parts)) { it.copy(fixed = it.fixed + fixed) }
            close()
            return
        }
        val entry = when (kind) {
            AddKind.Purchase -> Entry(EntryKind.Spend, name.trim(), money, card = card, owedBy = owed.trim(), share = share.pct().takeIf { owed.isNotBlank() })
            AddKind.Bill, AddKind.OneOff, AddKind.Income -> Entry(kind.entry, name.trim(), money, due.day())
            AddKind.Maybe, AddKind.Bonus -> Entry(kind.entry, name.trim(), money)
        }
        act(text(R.string.done_added, entry.name)) { Budget.putEntry(it, ym, null, entry) }
        close()
    }

    Page(text(R.string.add), close, form = true, problem = problem, actions = { IconButton(::save) { Sym(R.drawable.sym_check, text(R.string.add)) } }) {
        val purchase = kind == AddKind.Purchase
        FieldCard(kind.icon, iconTop = 24.dp) {
            Chips(AddKind.entries.map { it.name to text(it.label) }, kind.name, text(R.string.field_kind)) { kind = AddKind.valueOf(it) }
        }
        FieldCard(R.drawable.sym_payments, iconTop = 40.dp) {
            TextInput(
                amount, { amount = it }, text(if (kind == AddKind.Bonus) R.string.field_gross else R.string.field_amount), Modifier.focusRequester(focus),
                note = if (kind == AddKind.Bonus) text(R.string.bonus_note) else null, prefix = "R$ ", keyboard = KeyboardType.Decimal, style = MaterialTheme.typography.headlineSmall,
            )
            TextInput(name, { name = it }, text(R.string.field_name), words = true)
            val hints = if (purchase) Budget.suggestions(data, name) else emptyList()
            if (hints.isNotEmpty()) Chips(hints.mapIndexed { i, s -> "$i" to s.name + (s.amount?.let { " · ${it.text()}" } ?: "") }, null, text(R.string.field_name), R.drawable.sym_history) { i ->
                val s = hints[i.toInt()]
                name = s.name
                if (data.cards.any { it.name == s.card }) card = s.card
                if (amount.isBlank()) amount = s.amount.field()
                owed = s.owedBy
                someoneElse = false
                share = s.share.pctField()
            }
        }
        if (purchase && data.cards.isNotEmpty()) FieldCard(R.drawable.sym_credit_card, iconTop = 24.dp) {
            Chips(data.cards.map { it.name to it.name }, card, text(R.string.card)) { card = it }
        }
        FieldCard(R.drawable.sym_calendar_month, iconTop = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ym.full(res), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton({ ym = ym.prev() }) { Sym(R.drawable.sym_chevron_left, text(R.string.previous_month)) }
                IconButton({ ym = ym.next() }) { Sym(R.drawable.sym_chevron_right, text(R.string.next_month)) }
            }
            if (kind == AddKind.Bill || kind == AddKind.OneOff || kind == AddKind.Income) TextInput(due, { due = it }, text(R.string.field_due), keyboard = KeyboardType.Number)
            if (purchase) {
                val parts = count.trim().toIntOrNull() ?: 1
                TextInput(
                    count, { count = it }, text(R.string.field_instalments), hint = "1", keyboard = KeyboardType.Number,
                    note = if (parts < 2) text(R.string.parts_once) else text(if (total) R.string.parts_total else R.string.parts_each, parts),
                )
                if (parts >= 2) ToggleField(text(R.string.field_total), total) { total = it }
            }
        }
        if (purchase) FieldCard(R.drawable.sym_person, iconTop = if (people.isEmpty()) 36.dp else 24.dp) {
            // The chips' keys are the people's names; the two others start with a character no name has.
            if (people.isNotEmpty()) Chips(
                listOf("\nme" to text(R.string.me)) + people.map { it to it } + ("\nother" to text(R.string.someone_else)),
                if (someoneElse) "\nother" else owed.ifBlank { "\nme" }, text(R.string.field_owed),
            ) {
                someoneElse = it == "\nother"
                if (it.startsWith("\n")) share = ""
                owed = if (it.startsWith("\n")) "" else it
            }
            if (owed.isNotBlank() || someoneElse || people.isEmpty()) {
                TextInput(owed, { owed = it }, text(if (people.isEmpty()) R.string.field_owed else R.string.field_person), words = true, note = if (people.isEmpty()) text(R.string.field_owed_note) else null)
                TextInput(share, { share = it }, text(R.string.field_share), hint = "100", keyboard = KeyboardType.Decimal)
            }
        }
    }
}
