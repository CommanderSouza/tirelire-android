// The budget arithmetic: a port of the desktop's budget.rs, plus the changes the app makes
// (the same ones the terminal app makes, so both write the same files).
package local.tirelire.core

data class PayLine(val label: String, val amount: Money, val due: Int?, val received: Boolean)

data class CardBill(val card: String, val fixed: Money, val spending: Money, val total: Money, val due: Int?, val paid: Boolean)

data class Repayment(val person: String, val amount: Money, val received: Boolean, val items: List<Pair<String, Money>>)

data class Totals(
    val carry: Money = Money.ZERO,
    val pay: Money = Money.ZERO,
    val income: Money = Money.ZERO,
    val repayments: Money = Money.ZERO,
    val totalIn: Money = Money.ZERO,
    val bills: Money = Money.ZERO,
    val oneoffs: Money = Money.ZERO,
    val cards: Money = Money.ZERO,
    val totalOut: Money = Money.ZERO,
    val free: Money = Money.ZERO,
    val maybe: Money = Money.ZERO,
    val unpaid: Money = Money.ZERO,
    /** Closed months: what went to savings. */
    val saved: Money? = null,
) {
    /** What the next month's automatic carry takes: FREE less what was saved. */
    val left: Money get() = free - (saved ?: Money.ZERO)
}

data class OverviewRow(val ym: Ym, val planned: Boolean, val totals: Totals, val cardFixed: Money, val ending: List<String>)

object Budget {
    /** The month to show first: today's, or the next created one when it was skipped (tracking starts later). */
    fun home(data: Data, today: Ym): Ym = if (today in data.months) today else data.months.keys.firstOrNull { it > today } ?: today

    /** The payslip rows a month uses: its own copy, or the current payslip. */
    fun payRows(data: Data, ym: Ym): List<PayRow> = data.pays[ym] ?: data.payslip

    fun monthPay(data: Data, ym: Ym): MonthPay {
        val bonuses = (data.months[ym] ?: emptyList()).filter { it.kind == EntryKind.Bonus }.map { it.name to (it.amount ?: Money.ZERO) }
        return Payroll.monthPay(payRows(data, ym), data.settings.dependants, ym, data.vacations, bonuses)
    }

    /** What a closed month saved: non-null (maybe zero) when its close line exists. */
    fun saved(entries: List<Entry>): Money? = entries.firstOrNull { it.kind == EntryKind.Close }?.let { it.amount ?: Money.ZERO }

    fun isClosed(data: Data, ym: Ym) = data.months[ym]?.let { saved(it) } != null

    /** The frozen lines of one sort (`payroll`, `bonus`, `cardbill`, `repay`, `carry`). */
    private fun frozen(entries: List<Entry>, of: String) = entries.filter { it.kind == EntryKind.Frozen && it.of == of }

    fun payLines(data: Data, ym: Ym, pay: MonthPay): List<PayLine> {
        val entries = data.months[ym] ?: emptyList()
        if (saved(entries) != null) return frozen(entries, "payroll").map { PayLine(it.name, it.amount ?: Money.ZERO, it.due, it.paid) }
        fun received(label: String) = entries.any { it.kind == EntryKind.Received && it.name == label && it.paid }
        val out = mutableListOf<PayLine>()
        fun push(label: String, amount: Money, due: Int?) {
            if (amount != Money.ZERO) out += PayLine(label, amount, due, received(label))
        }
        for (r in pay.receipts) {
            val day = r.start.plusDays(-2).day
            push("Vacation pay (${r.days} days from ${r.start.short()})", r.net, day)
            push("13º 1st part", r.advance13, day)
        }
        push("Advance", pay.advance, 15)
        pay.thirteenthFirst?.let { push("13º 1st part", it, 30) }
        pay.thirteenthSecond?.let { push("13º 2nd part", it.second, 20) }
        push("Salary", pay.end, 30)
        return out
    }

    /** The net of each bonus line of month [ym], in the order of its bonus lines. */
    fun bonusNets(data: Data, ym: Ym): List<Money> {
        val entries = data.months[ym] ?: emptyList()
        if (saved(entries) != null) return frozen(entries, "bonus").map { it.amount ?: Money.ZERO }
        return monthPay(data, ym).bonuses.map { it.net }
    }

    /** Card bills; a closed month keeps the totals it had when it was closed. */
    fun cardBills(data: Data, ym: Ym, entries: List<Entry>): List<CardBill> {
        fun spendingOf(card: String) = entries.filter { it.kind == EntryKind.Spend && it.card == card }.sumMoney { it.amount ?: Money.ZERO }
        if (saved(entries) != null) return frozen(entries, "cardbill").map {
            val total = it.amount ?: Money.ZERO
            val spending = spendingOf(it.name)
            CardBill(it.name, total - spending, spending, total, it.due, it.paid)
        }
        return data.cards.map { c ->
            val fixed = data.fixed.filter { it.card == c.name && !it.prepaid && it.active(ym) }.sumMoney { it.amount }
            val spending = spendingOf(c.name)
            val paid = entries.any { it.kind == EntryKind.CardBill && it.name == c.name && it.paid }
            CardBill(c.name, fixed, spending, fixed + spending, c.due, paid)
        }
    }

    private fun shareOf(amount: Money, share: Double?) = amount.timesRound((share ?: 100.0) / 100.0)

    /** What people owe back; a closed month keeps the amounts it had when it was closed. */
    fun repayments(data: Data, ym: Ym, entries: List<Entry>): List<Repayment> {
        val live = liveRepayments(data, ym, entries)
        if (saved(entries) == null) return live
        return frozen(entries, "repay").map { e ->
            Repayment(e.name, e.amount ?: Money.ZERO, e.paid, live.firstOrNull { it.person == e.name }?.items ?: emptyList())
        }
    }

    private fun liveRepayments(data: Data, ym: Ym, entries: List<Entry>): List<Repayment> {
        val by = sortedMapOf<String, MutableList<Pair<String, Money>>>()
        for (f in data.fixed.filter { it.owedBy.isNotEmpty() }) {
            val n = f.instalment(ym) ?: continue
            val label = if (f.months != null) "${f.name} $n/${f.months}" else f.name
            by.getOrPut(f.owedBy) { mutableListOf() } += label to shareOf(f.amount, f.share)
        }
        for (e in entries.filter { it.kind == EntryKind.Spend && it.owedBy.isNotEmpty() }) {
            by.getOrPut(e.owedBy) { mutableListOf() } += e.name to shareOf(e.amount ?: Money.ZERO, e.share)
        }
        return by.map { (person, items) ->
            Repayment(person, items.sumMoney { it.second }, entries.any { it.kind == EntryKind.Repay && it.name == person && it.paid }, items)
        }
    }

    /** Totals of every created month. A carry without an amount takes the previous month's FREE, less what it saved. */
    fun allTotals(data: Data): Map<Ym, Totals> {
        val out = linkedMapOf<Ym, Totals>()
        var prev: Pair<Ym, Money>? = null
        for ((ym, entries) in data.months) {
            val carried = prev?.takeIf { it.first.next() == ym }?.second ?: Money.ZERO
            val t = totals(data, ym, entries, carried)
            prev = ym to t.left
            out[ym] = t
        }
        return out
    }

    /** Totals of one month: created, or planned as the overview plans it. */
    fun totalsOf(data: Data, ym: Ym): Totals = overview(data, ym, 1)[0].totals

    fun totals(data: Data, ym: Ym, entries: List<Entry>, carried: Money): Totals {
        val saved = saved(entries)
        fun frozenSum(of: String) = frozen(entries, of).sumMoney { it.amount ?: Money.ZERO }
        val pay = if (saved != null) frozenSum("payroll") + frozenSum("bonus") else {
            val bonuses = entries.filter { it.kind == EntryKind.Bonus }.map { it.name to (it.amount ?: Money.ZERO) }
            Payroll.monthPay(payRows(data, ym), data.settings.dependants, ym, data.vacations, bonuses).total()
        }
        fun sum(k: EntryKind) = entries.filter { it.kind == k }.sumMoney { it.amount ?: Money.ZERO }
        fun unpaidOf(k: EntryKind) = entries.filter { it.kind == k && !it.paid }.sumMoney { it.amount ?: Money.ZERO }
        val carry = if (saved != null) frozenSum("carry")
        else entries.firstOrNull { it.kind == EntryKind.Carry }?.let { it.amount ?: carried } ?: Money.ZERO
        val cards = cardBills(data, ym, entries)
        val cardTotal = cards.sumMoney { it.total }
        val cardUnpaid = cards.filter { !it.paid }.sumMoney { it.total }
        val repay = repayments(data, ym, entries).sumMoney { it.amount }
        val income = sum(EntryKind.Income)
        val bills = sum(EntryKind.Bill)
        val oneoffs = sum(EntryKind.OneOff)
        val totalIn = carry + pay + income + repay
        val totalOut = bills + oneoffs + cardTotal
        return Totals(
            carry, pay, income, repay, totalIn, bills, oneoffs, cardTotal, totalOut, totalIn - totalOut, sum(EntryKind.Maybe),
            unpaidOf(EntryKind.Bill) + unpaidOf(EntryKind.OneOff) + cardUnpaid, saved,
        )
    }

    /** The entries a new month starts with: an automatic carry and the bill template. */
    fun newMonth(data: Data): List<Entry> =
        listOf(Entry(EntryKind.Carry, "Carried over")) + data.bills.map { Entry(EntryKind.Bill, it.name, it.amount, it.due) }

    fun overview(data: Data, from: Ym, count: Int): List<OverviewRow> {
        val created = allTotals(data)
        var prevFree = created[from.prev()]?.left
        return (0 until count).map { i ->
            val ym = from.plus(i.toLong())
            val made = created[ym]
            val planned = made == null || ym !in data.months
            val totals = if (!planned) made!! else totals(data, ym, newMonth(data), prevFree ?: Money.ZERO)
            prevFree = totals.left
            OverviewRow(
                ym, planned, totals,
                data.fixed.filter { !it.prepaid && it.active(ym) }.sumMoney { it.amount },
                data.fixed.filter { it.last() == ym }.map { "${it.name} (${it.card})" },
            )
        }
    }

    // ----------------------------------------------------------------------------- changes

    /** Create month `ym` from the payslip and the bill template, if it does not exist. */
    fun createMonth(data: Data, ym: Ym): Data =
        if (ym in data.months) data else data.withMonth(ym, newMonth(data)).withPays(ym, data.payslip)

    /**
     * Close month [ym]: write down its computed lines (payroll, bonus nets, card bills,
     * repayments, the carry) so later rule changes leave it alone, and put [saved] into savings.
     */
    fun close(data: Data, ym: Ym, saved: Money): Data {
        val entries = data.months[ym] ?: return data
        if (saved(entries) != null) return data
        val t = allTotals(data)[ym] ?: Totals()
        val pay = monthPay(data, ym)
        fun line(of: String, name: String, amount: Money, due: Int?, paid: Boolean) =
            Entry(EntryKind.Frozen, name, amount, due, paid, of = of)
        val add = mutableListOf(line("carry", "Carried over", t.carry, null, false))
        for (l in payLines(data, ym, pay)) add += line("payroll", l.label, l.amount, l.due, l.received)
        val bonusPaid = entries.filter { it.kind == EntryKind.Bonus }.map { it.paid }
        pay.bonuses.forEachIndexed { i, b -> add += line("bonus", b.name, b.net, 30, bonusPaid.getOrElse(i) { false }) }
        for (c in cardBills(data, ym, entries)) if (c.total != Money.ZERO) add += line("cardbill", c.card, c.total, c.due, c.paid)
        for (r in repayments(data, ym, entries)) add += line("repay", r.person, r.amount, null, r.received)
        add += Entry(EntryKind.Close, "Closed", saved)
        return data.withMonth(ym, entries + add)
    }

    /** Reopen a closed month: its figures follow the rules again and its savings go back. */
    fun reopen(data: Data, ym: Ym): Data {
        val es = data.months[ym] ?: return data
        return data.withMonth(ym, es.filter { it.kind != EntryKind.Close && it.kind != EntryKind.Frozen })
    }

    /** Savings: what closed months saved plus the movements made by hand. */
    fun savingsBalance(data: Data): Money =
        data.months.values.mapNotNull { saved(it) }.sumMoney { it } + data.savings.sumMoney { it.amount }

    /** Mark a computed line (card bill, repayment, payroll line) paid or not. */
    fun toggleMarker(data: Data, ym: Ym, kind: EntryKind, name: String): Data {
        val es = data.months[ym] ?: return data
        val i = es.indexOfFirst { it.kind == kind && it.name == name }
        val next = if (i >= 0) es.toMutableList().also { it[i] = it[i].copy(paid = !it[i].paid) }
        else es + Entry(kind, name, paid = true)
        return data.withMonth(ym, next)
    }

    fun toggleEntry(data: Data, ym: Ym, index: Int): Data {
        val es = data.months[ym] ?: return data
        val e = es.getOrNull(index) ?: return data
        if (e.kind == EntryKind.Carry) return data
        return data.withMonth(ym, es.toMutableList().also { it[index] = e.copy(paid = !e.paid) })
    }

    /** Add (index null) or replace an entry of month `ym`, creating the month if needed. */
    fun putEntry(data: Data, ym: Ym, index: Int?, entry: Entry): Data {
        val d = createMonth(data, ym)
        val es = d.months.getValue(ym).toMutableList()
        if (index == null) es += entry else es[index] = entry
        return d.withMonth(ym, es)
    }

    fun deleteEntry(data: Data, ym: Ym, index: Int): Data {
        val es = data.months[ym] ?: return data
        return data.withMonth(ym, es.toMutableList().also { it.removeAt(index) })
    }

    fun <T> List<T>.put(index: Int?, item: T): List<T> = toMutableList().also { if (index == null) it += item else it[index] = item }
    fun <T> List<T>.without(index: Int): List<T> = toMutableList().also { it.removeAt(index) }

    /** Rename a card everywhere it is used. */
    fun renameCard(data: Data, old: String, new: String, due: Int?): Data = data.copy(
        cards = data.cards.map { if (it.name == old) Card(new, due) else it },
        fixed = data.fixed.map { if (it.card == old) it.copy(card = new) else it },
        months = java.util.TreeMap(data.months.mapValues { (_, es) ->
            es.map {
                when {
                    it.kind == EntryKind.Spend && it.card == old -> it.copy(card = new)
                    it.kind == EntryKind.CardBill && it.name == old -> it.copy(name = new)
                    else -> it
                }
            }
        }),
    )

    // ------------------------------------------------------------------------ remembering

    /** The card of the newest spending, for the Add sheet. */
    /**
     * A card purchase in [count] instalments (2 or more): the fixed charge that bills it from
     * [start] on. [amount] is each instalment, or with [total] the whole price, split evenly and
     * rounded to the cent (a fixed charge has one amount, so a cent may differ from the bill's).
     */
    fun instalments(card: String, name: String, amount: Money, total: Boolean, count: Int, start: Ym, owedBy: String = "", share: Double? = null): Fixed {
        require(count >= 2)
        val each = if (total) Money(roundHalfAway(amount.cents.toDouble() / count)) else amount
        return Fixed(card, name, each, start, count, owedBy, share)
    }

    fun lastCard(data: Data): String? =
        data.months.values.reversed().firstNotNullOfOrNull { es -> es.lastOrNull { it.kind == EntryKind.Spend && it.card.isNotEmpty() }?.card }
            ?.takeIf { c -> data.cards.any { it.name == c } }

    /** People who owe money, most recent first. */
    fun people(data: Data): List<String> {
        val seen = LinkedHashSet<String>()
        for (es in data.months.values.reversed()) for (e in es.reversed()) if (e.owedBy.isNotEmpty()) seen += e.owedBy
        for (f in data.fixed.reversed()) if (f.owedBy.isNotEmpty()) seen += f.owedBy
        return seen.toList()
    }

    /** A past purchase, offered as a suggestion while typing a name. */
    data class Suggestion(val name: String, val card: String, val amount: Money?, val owedBy: String, val share: Double?)

    fun suggestions(data: Data, typed: String, limit: Int = 4): List<Suggestion> {
        val t = typed.trim()
        if (t.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = mutableListOf<Suggestion>()
        for (es in data.months.values.reversed()) for (e in es.reversed()) {
            if (e.kind != EntryKind.Spend || !e.name.contains(t, ignoreCase = true) || e.name.equals(t, ignoreCase = true)) continue
            if (seen.add(e.name.lowercase())) out += Suggestion(e.name, e.card, e.amount, e.owedBy, e.share)
            if (out.size == limit) return out
        }
        return out
    }
}
