package local.tirelire.android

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import local.tirelire.core.Settings
import local.tirelire.core.Vacation
import local.tirelire.core.Ym
import java.io.File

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
    data object Settings : Sheet
    data object Folder : Sheet
    data class Close(val ym: Ym) : Sheet
    data class Saving(val index: Int?) : Sheet
}

private val KindNames = mapOf(
    EntryKind.Bill to "Bill", EntryKind.OneOff to "One-off", EntryKind.Income to "Income", EntryKind.Maybe to "Maybe",
)

@Composable
fun SheetHost(data: Data, sheet: Sheet, close: () -> Unit, open: (Sheet) -> Unit, act: Act) {
    when (sheet) {
        is Sheet.Add -> AddSheet(data, sheet.ym, sheet.card, close, act)
        is Sheet.Entry -> EntrySheet(data, sheet.ym, sheet.index, close, act)
        is Sheet.Carry -> {
            val e = data.months[sheet.ym]?.getOrNull(sheet.index) ?: return close()
            FormSheet(
                "Carried over", listOf(Field("amount", "Amount (empty: the previous month's FREE)", Kind.OptionalMoney, e.amount.field())), close,
            ) { v -> act("Saved") { Budget.putEntry(it, sheet.ym, sheet.index, e.copy(amount = v["amount"]!!.money())) }; null }
        }
        is Sheet.Pay -> PaySheet(data, sheet.ym, close)
        is Sheet.CardBill -> CardBillSheet(data, sheet.ym, sheet.card, close)
        is Sheet.Repay -> {
            val r = Budget.repayments(data, sheet.ym, data.months[sheet.ym] ?: Budget.newMonth(data)).firstOrNull { it.person == sheet.person } ?: return close()
            InfoSheet("${r.person} pays back", close) {
                for ((label, amount) in r.items) Figure(label, amount.toString())
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Figure("Total", r.amount.toString(), strong = true)
            }
        }
        is Sheet.Fixed -> FixedSheet(data, sheet.card, sheet.index, close, act)
        is Sheet.Card -> {
            val c = sheet.name?.let { n -> data.cards.firstOrNull { it.name == n } }
            FormSheet(
                if (c == null) "New card" else "Card",
                listOf(Field("name", "Name", Kind.Text, c?.name ?: "", required = true), Field("due", "Bill due day", Kind.Day, c?.due?.toString() ?: "")),
                close,
                onDelete = c?.let { { act("Deleted ${it.name}") { d -> d.copy(cards = d.cards.filter { x -> x.name != it.name }) }; close() } },
            ) { v ->
                val name = v["name"]!!.trim()
                if (name != c?.name && data.cards.any { it.name == name }) return@FormSheet "A card with this name exists"
                if (c == null) act("Added $name") { it.copy(cards = it.cards + Card(name, v["due"]!!.day())) }
                else act("Saved") { Budget.renameCard(it, c.name, name, v["due"]!!.day()) }
                null
            }
        }
        is Sheet.PayRow -> {
            val p = sheet.index?.let { data.payslip.getOrNull(it) }
            val kinds = PayKind.entries.map { it.label }
            FormSheet(
                if (p == null) "New payslip line" else "Payslip line",
                listOf(
                    Field("name", "Name", Kind.Text, p?.name ?: "", required = true),
                    Field("kind", "Kind", Kind.Choice(kinds), (p?.kind ?: PayKind.Deduction).label),
                    Field("amount", "Amount or % of the salary (empty for INSS and IRRF)", Kind.Text, p?.amount?.let { if (it is Amount.Fixed) it.money.plain() else it.toFile() } ?: ""),
                ),
                close,
                onDelete = sheet.index?.let { i -> { act("Deleted") { it.copy(payslip = it.payslip.without(i)) }; close() } },
            ) { v ->
                val kind = PayKind.entries.first { it.label == v["kind"] }
                val amount = Amount.parse(v["amount"]!!)
                if (!kind.computed && amount == null) return@FormSheet "This kind needs an amount or a percentage"
                val row = PayRow(v["name"]!!.trim(), kind, if (kind.computed) null else amount)
                act("Saved") { it.copy(payslip = it.payslip.put(sheet.index, row)) }
                null
            }
        }
        is Sheet.TemplateBill -> {
            val b = sheet.index?.let { data.bills.getOrNull(it) }
            FormSheet(
                if (b == null) "New bill" else "Bill",
                listOf(
                    Field("name", "Name", Kind.Text, b?.name ?: "", required = true),
                    Field("amount", "Amount", Kind.Money, b?.amount.field()),
                    Field("due", "Due day", Kind.Day, b?.due?.toString() ?: ""),
                ),
                close,
                onDelete = sheet.index?.let { i -> { act("Deleted") { it.copy(bills = it.bills.without(i)) }; close() } },
            ) { v ->
                val bill = Bill(v["name"]!!.trim(), v["amount"]!!.money()!!, v["due"]!!.day())
                act("Saved") { it.copy(bills = it.bills.put(sheet.index, bill)) }
                null
            }
        }
        is Sheet.Vacation -> {
            val x = sheet.index?.let { data.vacations.getOrNull(it) }
            FormSheet(
                if (x == null) "New vacation" else "Vacation",
                listOf(
                    Field("start", "First day off", Kind.Date, x?.start?.toString() ?: "", required = true, hint = "YYYY-MM-DD"),
                    Field("days", "Days off (at least 5)", Kind.Count, x?.days?.toString() ?: "", required = true),
                    Field("sold", "Days sold (up to 10)", Kind.Count, x?.sold?.toString() ?: "0"),
                    Field("advance13", "13º 1st part with it (amount or 50%)", Kind.Text, x?.advance13?.let { if (it is Amount.Fixed) it.money.plain() else it.toFile() } ?: ""),
                ),
                close,
                onDelete = sheet.index?.let { i -> { act("Deleted") { it.copy(vacations = it.vacations.without(i)) }; close() } },
            ) { v ->
                val days = v["days"]!!.trim().toInt()
                val sold = v["sold"]!!.trim().ifEmpty { "0" }.toInt()
                if (days < 5) return@FormSheet "A vacation part has at least 5 days"
                if (sold > 10) return@FormSheet "At most 10 days can be sold"
                val a = v["advance13"]!!.trim()
                val adv = if (a.isEmpty()) null else Amount.parse(a) ?: return@FormSheet "13º: an amount or a percentage"
                val vac = Vacation(Day.parse(v["start"]!!)!!, days, sold, adv)
                act("Saved") { it.copy(vacations = it.vacations.put(sheet.index, vac)) }
                null
            }
        }
        is Sheet.Close -> {
            val free = Budget.totalsOf(data, sheet.ym).free
            val most = if (free > Money.ZERO) free else Money.ZERO
            FormSheet(
                "Close ${sheet.ym.long()}",
                listOf(Field("saved", "To savings (FREE is $free; the rest carries over)", Kind.OptionalMoney, "")),
                close,
                extra = {
                    Text(
                        "A closed month keeps its figures when the payslip, taxes or cards change later, and can't be edited until you reopen it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) { v ->
                val saved = v["saved"]!!.money() ?: Money.ZERO
                if (saved < Money.ZERO) return@FormSheet "To savings: not below zero"
                if (saved > most) return@FormSheet "To savings: at most $most"
                act("Closed ${sheet.ym.long()}: $saved to savings") { Budget.close(it, sheet.ym, saved) }
                null
            }
        }
        is Sheet.Saving -> {
            val x = sheet.index?.let { data.savings.getOrNull(it) }
            FormSheet(
                if (x == null) "Savings" else "Savings movement",
                listOf(
                    Field("way", "Put in or take out", Kind.Choice(listOf("Put in", "Take out")), if (x != null && x.amount < Money.ZERO) "Take out" else "Put in"),
                    Field("amount", "Amount", Kind.Money, (if (x != null && x.amount < Money.ZERO) -x.amount else x?.amount).field()),
                    Field("month", "Month", Kind.Month, (x?.month ?: Ym.today()).toString(), required = true, hint = "YYYY-MM"),
                    Field("note", "Note", Kind.Text, x?.note ?: ""),
                ),
                close,
                onDelete = sheet.index?.let { i -> { act("Deleted") { it.copy(savings = it.savings.without(i)) }; close() } },
            ) { v ->
                val amount = v["amount"]!!.money()!!.let { if (v["way"] == "Take out") -it else it }
                val s = local.tirelire.core.Saving(Ym.parse(v["month"]!!)!!, amount, v["note"]!!.trim())
                act("Saved") { it.copy(savings = it.savings.put(sheet.index, s)) }
                null
            }
        }
        Sheet.Settings -> FormSheet(
            "Settings", listOf(Field("deps", "IRRF dependants", Kind.Count, data.settings.dependants.toString(), required = true)), close,
        ) { v -> act("Saved") { it.copy(settings = Settings(v["deps"]!!.trim().toInt())) }; null }
        Sheet.Folder -> FormSheet(
            "Folder", listOf(Field("path", "Tirelire's folder", Kind.Text, Hub.state.value.folder.path, required = true)), close,
        ) { v ->
            val f = File(v["path"]!!.trim())
            if (!f.isDirectory) return@FormSheet "No such folder"
            Hub.setFolder(f)
            null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            content()
        }
    }
}

@Composable
private fun PaySheet(data: Data, ym: Ym, close: () -> Unit) {
    val p = Budget.monthPay(data, ym)
    InfoSheet("Pay · ${ym.long()}", close) {
        Figure("Salary", p.salary.toString())
        if (p.vacationDays > 0) Figure("Worked (${30 - p.vacationDays} days)", p.salaryWorked.toString())
        if (p.earnings != Money.ZERO) Figure("Other pay", p.earnings.toString())
        if (p.taxfree != Money.ZERO) Figure("Tax-free pay", p.taxfree.toString())
        Figure("INSS", "−" + p.inssSalary)
        if (p.inssVacation != Money.ZERO) Figure("INSS on the vacation days", "−" + p.inssVacation)
        Figure("IRRF", "−" + p.irrf)
        for ((n, a) in p.deductions) Figure(n, "−$a")
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Figure("Advance (15th)", p.advance.toString())
        Figure("End of month", p.end.toString(), strong = true)
        for (b in p.bonuses) Figure("${b.name} (gross ${b.gross.short()})", b.net.toString())
        for (r in p.receipts) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Figure("Vacation: ${r.days} days from ${r.start.short()}", r.gross.toString())
            Figure("INSS", "−" + r.inss)
            Figure("IRRF", "−" + r.irrf)
            if (r.abono != Money.ZERO) Figure("Sold days (${r.sold})", r.abono.toString())
            Figure("Vacation pay", r.net.toString(), strong = true)
            if (r.advance13 != Money.ZERO) Figure("13º 1st part", r.advance13.toString())
        }
        p.thirteenthFirst?.let { Figure("13º 1st part", it.toString(), strong = true) }
        p.thirteenthSecond?.let { t ->
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Figure("13º", t.gross.toString())
            Figure("INSS", "−" + t.inss)
            Figure("IRRF", "−" + t.irrf)
            Figure("1st part already paid", "−" + t.first)
            Figure("13º 2nd part", t.second.toString(), strong = true)
        }
    }
}

@Composable
private fun CardBillSheet(data: Data, ym: Ym, card: String, close: () -> Unit) {
    val entries = data.months[ym] ?: Budget.newMonth(data)
    val bill = Budget.cardBills(data, ym, entries).firstOrNull { it.card == card } ?: return close()
    InfoSheet("$card · ${ym.long()}", close) {
        for (f in data.fixed.filter { it.card == card && !it.prepaid && it.active(ym) }) {
            Figure(f.name + (f.months?.let { " ${f.instalment(ym)}/$it" } ?: ""), f.amount.toString())
        }
        for (e in entries.filter { it.kind == EntryKind.Spend && it.card == card }) Figure(e.name, (e.amount ?: Money.ZERO).toString())
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Figure("Bill", bill.total.toString(), strong = true)
    }
}

@Composable
private fun EntrySheet(data: Data, ym: Ym, index: Int, close: () -> Unit, act: Act) {
    val e = data.months[ym]?.getOrNull(index) ?: return close()
    val delete = { act("Deleted ${e.name}") { Budget.deleteEntry(it, ym, index) }; close() }
    when (e.kind) {
        EntryKind.Spend -> FormSheet(
            "Purchase",
            listOf(
                Field("name", "Name", Kind.Text, e.name, required = true),
                Field("amount", "Amount", Kind.Money, e.amount.field()),
                Field("card", "Card", Kind.Choice(data.cards.map { it.name }), e.card),
                Field("owed", "Owed by (empty: yours)", Kind.Text, e.owedBy),
                Field("share", "Their share %", Kind.Percent, e.share.pctField(), hint = "100"),
            ),
            close, delete,
        ) { v ->
            act("Saved") {
                Budget.putEntry(it, ym, index, e.copy(name = v["name"]!!.trim(), amount = v["amount"]!!.money(), card = v["card"]!!, owedBy = v["owed"]!!.trim(), share = v["share"]!!.pct()))
            }
            null
        }
        EntryKind.Bonus -> FormSheet(
            "Bonus",
            listOf(Field("name", "Name", Kind.Text, e.name, required = true), Field("amount", "Gross amount", Kind.Money, e.amount.field())),
            close, delete,
        ) { v -> act("Saved") { Budget.putEntry(it, ym, index, e.copy(name = v["name"]!!.trim(), amount = v["amount"]!!.money())) }; null }
        else -> FormSheet(
            KindNames[e.kind] ?: "Line",
            listOf(
                Field("kind", "Kind", Kind.Choice(KindNames.values.toList()), KindNames[e.kind] ?: "Bill"),
                Field("name", "Name", Kind.Text, e.name, required = true),
                Field("amount", "Amount", Kind.Money, e.amount.field()),
                Field("due", "Due day", Kind.Day, e.due?.toString() ?: ""),
                Field("paid", if (e.kind == EntryKind.Income) "Received" else "Paid", Kind.Toggle, if (e.paid) "yes" else ""),
            ),
            close, delete,
        ) { v ->
            val kind = KindNames.entries.first { it.value == v["kind"] }.key
            act("Saved") {
                Budget.putEntry(it, ym, index, e.copy(kind = kind, name = v["name"]!!.trim(), amount = v["amount"]!!.money(), due = v["due"]!!.day(), paid = v["paid"] == "yes"))
            }
            null
        }
    }
}

@Composable
private fun FixedSheet(data: Data, card: String, index: Int?, close: () -> Unit, act: Act) {
    val f = index?.let { data.fixed.getOrNull(it) }
    FormSheet(
        if (f == null) "New fixed charge · $card" else "Fixed charge · $card",
        listOf(
            Field("name", "Name", Kind.Text, f?.name ?: "", required = true),
            Field("amount", "Monthly amount", Kind.Money, f?.amount.field()),
            Field("start", "First month on the bill", Kind.Month, (f?.start ?: Ym.today()).toString(), required = true, hint = "YYYY-MM"),
            Field("months", "Instalments (empty: a subscription)", Kind.Count, f?.months?.toString() ?: ""),
            Field("owed", "Owed by (empty: yours)", Kind.Text, f?.owedBy ?: ""),
            Field("share", "Their share %", Kind.Percent, f?.share.pctField(), hint = "100"),
            Field("prepaid", "Paid off early (not on the bill)", Kind.Toggle, if (f?.prepaid == true) "yes" else ""),
        ),
        close,
        onDelete = index?.let { i -> { act("Deleted") { it.copy(fixed = it.fixed.without(i)) }; close() } },
    ) { v ->
        val item = Fixed(
            card, v["name"]!!.trim(), v["amount"]!!.money()!!, Ym.parse(v["start"]!!)!!,
            v["months"]!!.trim().toIntOrNull()?.takeIf { it > 0 }, v["owed"]!!.trim(), v["share"]!!.pct(), v["prepaid"] == "yes",
        )
        act("Saved") { it.copy(fixed = it.fixed.put(index, item)) }
        null
    }
}

// --------------------------------------------------------------------------------- add

private enum class AddKind(val label: String) { Purchase("Purchase"), Bill("Bill"), OneOff("One-off"), Income("Income"), Maybe("Maybe"), Bonus("Bonus") }

/**
 * The quick add, purchase first: it remembers the last card and the people who owe money,
 * and suggests past purchases while the name is typed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(data: Data, startYm: Ym, presetCard: String?, close: () -> Unit, act: Act) {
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

    fun save() {
        val money = Money.parse(amount)
        problem = when {
            money == null -> "Amount: needed"
            name.isBlank() -> "Name: needed"
            kind == AddKind.Purchase && card.isEmpty() -> "Card: add one on the Cards tab"
            Budget.isClosed(data, ym) -> "${ym.long()} is closed: reopen it on the Month tab first"
            else -> null
        }
        val parts = count.trim().toIntOrNull()
        if (problem == null && kind == AddKind.Purchase && count.isNotBlank() && (parts == null || parts < 1)) problem = "Instalments: a whole number"
        if (problem != null) return
        if (kind == AddKind.Purchase && parts != null && parts >= 2) {
            // In instalments it is a fixed charge on the card, from this month on.
            val fixed = Budget.instalments(card, name.trim(), money!!, total, parts, ym, owed.trim(), share.pct().takeIf { owed.isNotBlank() })
            act("Added ${fixed.name} in ${parts}x") { it.copy(fixed = it.fixed + fixed) }
            close()
            return
        }
        val entry = when (kind) {
            AddKind.Purchase -> Entry(EntryKind.Spend, name.trim(), money, card = card, owedBy = owed.trim(), share = share.pct().takeIf { owed.isNotBlank() })
            AddKind.Bill -> Entry(EntryKind.Bill, name.trim(), money, due.day())
            AddKind.OneOff -> Entry(EntryKind.OneOff, name.trim(), money, due.day())
            AddKind.Income -> Entry(EntryKind.Income, name.trim(), money, due.day())
            AddKind.Maybe -> Entry(EntryKind.Maybe, name.trim(), money)
            AddKind.Bonus -> Entry(EntryKind.Bonus, name.trim(), money)
        }
        act("Added ${entry.name}") { Budget.putEntry(it, ym, null, entry) }
        close()
    }

    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).imePadding().navigationBarsPadding()) {
            Row(Modifier.horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in AddKind.entries) FilterChip(kind == k, { kind = k }, { Text(k.label) })
            }
            MonthSwitcher(ym, { ym = it })
            if (kind == AddKind.Purchase) {
                Row(Modifier.horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in data.cards) FilterChip(card == c.name, { card = c.name }, { Text(c.name) }, leadingIcon = { Sym(R.drawable.sym_credit_card, null) })
                }
            }
            OutlinedTextField(
                amount, { amount = it }, Modifier.fillMaxWidth().focusRequester(focus).padding(top = 8.dp),
                label = { Text(if (kind == AddKind.Bonus) "Gross amount" else "Amount") }, prefix = { Text("R$ ") },
                singleLine = true, textStyle = MaterialTheme.typography.headlineSmall,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (kind == AddKind.Purchase) {
                val parts = count.trim().toIntOrNull() ?: 1
                OutlinedTextField(
                    count, { count = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Instalments") }, placeholder = { Text("1") },
                    supportingText = {
                        Text(
                            if (parts < 2) "Empty or 1: paid at once. 2 or more: a fixed charge on the card from this month."
                            else if (total) "Amount is the total: each instalment is the total ÷ $parts, rounded to the cent."
                            else "Amount is each instalment, billed $parts months from this one.",
                        )
                    },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (parts >= 2) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Amount is the total", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(total, { total = it })
                }
                val hints = Budget.suggestions(data, name)
                if (hints.isNotEmpty()) Row(Modifier.horizontalScrollRow().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in hints) AssistChip({
                        name = s.name
                        if (data.cards.any { it.name == s.card }) card = s.card
                        if (amount.isBlank()) amount = s.amount.field()
                        owed = s.owedBy
                        someoneElse = false
                        share = s.share.pctField()
                    }, { Text(s.name + (s.amount?.let { " · ${it.short()}" } ?: "")) })
                }
                Text("Owed by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                Row(Modifier.horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(owed.isBlank() && !someoneElse, { owed = ""; share = ""; someoneElse = false }, { Text("Me") })
                    for (p in people) FilterChip(owed == p && !someoneElse, { owed = p; someoneElse = false }, { Text(p) }, leadingIcon = { Sym(R.drawable.sym_person, null) })
                    if (people.isNotEmpty()) FilterChip(
                        someoneElse, { someoneElse = true; owed = ""; share = "" }, { Text("Someone else") },
                        leadingIcon = { Sym(R.drawable.sym_add, null) },
                    )
                }
                if (owed.isNotBlank() || someoneElse || people.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(owed, { owed = it }, Modifier.weight(2f), label = { Text("Person") }, singleLine = true)
                    OutlinedTextField(
                        share, { share = it }, Modifier.weight(1f), label = { Text("Share %") }, placeholder = { Text("100") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            } else if (kind == AddKind.Bill || kind == AddKind.OneOff || kind == AddKind.Income) {
                OutlinedTextField(
                    due, { due = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Due day") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            } else if (kind == AddKind.Bonus) {
                Text(
                    "Enter the full value: the month's IRRF takes its cut, and the net shows in the month.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(close) { Text("Cancel") }
                Spacer(Modifier.height(0.dp).padding(4.dp))
                Button(::save) { Text("Add") }
            }
        }
    }
}
