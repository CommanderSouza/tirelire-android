// The data folder: plain CSV files, a port of the desktop's data.rs. The format is the desktop
// repo's docs/FORMAT.md. Data is immutable: every change makes a new copy, which keeps undo
// simple.
package local.tirelire.core

import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.SortedMap
import java.util.TreeMap

enum class PayKind(val key: String, val label: String) {
    Salary("salary", "Salary"),
    Earning("earning", "Other pay"),
    TaxFree("taxfree", "Tax-free pay"),
    Deduction("deduction", "Deduction"),
    Inss("inss", "INSS"),
    Irrf("irrf", "IRRF"),
    Advance("advance", "Advance");

    /** INSS and IRRF are computed, so they need no amount. */
    val computed get() = this == Inss || this == Irrf

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.key == s.trim() }
    }
}

/** A fixed amount or a percentage of the salary. */
sealed interface Amount {
    data class Fixed(val money: Money) : Amount
    data class Percent(val pct: Double) : Amount

    fun of(salary: Money): Money = when (this) {
        is Fixed -> money
        is Percent -> salary.timesRound(pct / 100.0)
    }

    fun toFile(): String = when (this) {
        is Fixed -> money.toFile()
        is Percent -> trimFloat(pct) + "%"
    }

    companion object {
        fun parse(s: String): Amount? {
            val t = s.trim()
            if (t.endsWith('%')) return parseFloat(t.dropLast(1).trim().replace(',', '.'))?.let { Percent(it) }
            return Money.parse(t)?.let { Fixed(it) }
        }
    }
}

private val FLOAT = Regex("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")

/** Rust's `f64` parse for ordinary numbers (no Java suffixes such as `1d`). */
internal fun parseFloat(s: String): Double? = if (FLOAT.matches(s)) s.toDoubleOrNull() else null

/** `format!("{p:.4}")` with trailing zeros and the dot removed. */
fun trimFloat(p: Double): String {
    val s = BigDecimal(p).setScale(4, RoundingMode.HALF_EVEN).toPlainString()
    return s.trimEnd('0').trimEnd('.')
}

data class PayRow(val name: String, val kind: PayKind, val amount: Amount?)

data class Bill(val name: String, val amount: Money, val due: Int?)

data class Card(val name: String, val due: Int?)

/** A card charge that repeats: an instalment plan (`months` set) or a subscription. */
data class Fixed(
    val card: String,
    val name: String,
    val amount: Money,
    val start: Ym,
    val months: Int?,
    val owedBy: String = "",
    val share: Double? = null,
    val prepaid: Boolean = false,
) {
    /** The instalment number in `ym` (1-based), if the charge covers that month. */
    fun instalment(ym: Ym): Int? {
        val n = start.until(ym)
        if (n < 0) return null
        if (months != null && n >= months) return null
        return n.toInt() + 1
    }

    fun active(ym: Ym) = instalment(ym) != null
    fun last(): Ym? = months?.let { start.plus(it.toLong() - 1) }
}

data class Vacation(val start: Day, val days: Int, val sold: Int, val advance13: Amount?) {
    /** Vacation pay comes two days before the vacation starts. */
    fun payDate() = start.plusDays(-2)
    fun daysIn(ym: Ym) = start.overlap(days, ym)
    fun end() = start.plusDays(days.toLong() - 1)
}

enum class EntryKind(val key: String) {
    Carry("carry"), Income("income"), Bill("bill"), OneOff("oneoff"), Maybe("maybe"), Spend("spend"),
    CardBill("cardbill"), Repay("repay"), Bonus("bonus"), Received("received"),
    /** The month is closed; the amount is what went to savings. */
    Close("close"),
    /** A computed line written down when the month was closed; [Entry.of] says which. */
    Frozen("frozen");

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.key == s.trim() }
    }
}

data class Entry(
    val kind: EntryKind,
    val name: String,
    val amount: Money? = null,
    val due: Int? = null,
    val paid: Boolean = false,
    val card: String = "",
    val owedBy: String = "",
    val share: Double? = null,
    /** For a frozen line, what it froze (`payroll`, `bonus`, `cardbill`, `repay`, `carry`); the `pay` column. */
    val of: String = "",
)

/** Money put into savings by hand, or taken out (negative). Closing a month saves through its close line. */
data class Saving(val month: Ym, val amount: Money, val note: String)

data class Settings(val dependants: Int = 0)

class DataError(message: String) : Exception(message)

data class Data(
    val settings: Settings = Settings(),
    val payslip: List<PayRow> = listOf(
        PayRow("Salary", PayKind.Salary, Amount.Fixed(Money.ZERO)),
        PayRow("INSS", PayKind.Inss, null),
        PayRow("IRRF", PayKind.Irrf, null),
        PayRow("Advance", PayKind.Advance, Amount.Percent(40.0)),
    ),
    val bills: List<Bill> = emptyList(),
    val cards: List<Card> = emptyList(),
    val fixed: List<Fixed> = emptyList(),
    val vacations: List<Vacation> = emptyList(),
    val months: SortedMap<Ym, List<Entry>> = TreeMap(),
    /** Each month's own copy of the payslip, taken when the month is created. */
    val pays: SortedMap<Ym, List<PayRow>> = TreeMap(),
    val savings: List<Saving> = emptyList(),
) {
    fun withMonth(ym: Ym, entries: List<Entry>) = copy(months = TreeMap(months).apply { put(ym, entries) })
    fun withoutMonth(ym: Ym) = copy(
        months = TreeMap(months).apply { remove(ym) },
        pays = TreeMap(pays).apply { remove(ym) },
    )
    fun withPays(ym: Ym, rows: List<PayRow>) = copy(pays = TreeMap(pays).apply { put(ym, rows) })

    /** Every file of the folder with its full contents, relative to the folder. */
    fun files(): List<Pair<String, String>> {
        val out = mutableListOf(
            "settings.csv" to writeCsv(listOf("key", "value"), listOf(listOf("dependants", settings.dependants.toString()))),
            "payslip.csv" to writeCsv(
                listOf("name", "kind", "amount"),
                payslip.map { listOf(it.name, it.kind.key, it.amount?.toFile() ?: "") },
            ),
            "bills.csv" to writeCsv(listOf("name", "amount", "due"), bills.map { listOf(it.name, it.amount.toFile(), dayStr(it.due)) }),
            "cards.csv" to writeCsv(listOf("name", "due"), cards.map { listOf(it.name, dayStr(it.due)) }),
            "fixed.csv" to writeCsv(
                listOf("card", "name", "amount", "start", "months", "owed_by", "share", "prepaid"),
                fixed.map {
                    listOf(
                        it.card, it.name, it.amount.toFile(), it.start.toString(), it.months?.toString() ?: "",
                        it.owedBy, pctStr(it.share), if (it.prepaid) "yes" else "",
                    )
                },
            ),
            "vacations.csv" to writeCsv(
                listOf("start", "days", "sold", "advance13"),
                vacations.map { listOf(it.start.toString(), it.days.toString(), it.sold.toString(), it.advance13?.toFile() ?: "") },
            ),
            "savings.csv" to writeCsv(listOf("month", "amount", "note"), savings.map { listOf(it.month.toString(), it.amount.toFile(), it.note) }),
        )
        for ((ym, entries) in months) {
            val payRows = (pays[ym] ?: emptyList()).map {
                listOf("pay", it.name, it.amount?.toFile() ?: "", "", "", "", "", "", it.kind.key)
            }
            val rows = entries.map {
                listOf(
                    it.kind.key, it.name, it.amount?.toFile() ?: "", dayStr(it.due), if (it.paid) "yes" else "",
                    it.card, it.owedBy, pctStr(it.share), it.of,
                )
            }
            out += "$MONTHS_DIR/$ym.csv" to writeCsv(
                listOf("kind", "name", "amount", "due", "paid", "card", "owed_by", "share", "pay"),
                payRows + rows,
            )
        }
        return out
    }

    /**
     * Write the files whose contents changed, each atomically (temp file, then rename), so a
     * sync never picks up half a file. Month files no longer in the data are removed. With
     * [before], what the data was before the edit, only what the edit changed is touched: a file
     * another device changed meanwhile is not put back. Returns the relative paths written or removed.
     */
    fun save(dir: File, before: Data? = null): List<String> {
        val old = before?.files()?.toMap().orEmpty()
        File(dir, MONTHS_DIR).mkdirs()
        val touched = mutableListOf<String>()
        for ((rel, text) in files()) {
            if (old[rel] == text) continue
            val f = File(dir, rel)
            if (f.exists() && f.readText() == text) continue
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) throw DataError("cannot write $rel")
            touched += rel
        }
        File(dir, MONTHS_DIR).listFiles()?.forEach { f ->
            val ym = if (f.name.endsWith(".csv")) Ym.parse(f.name.removeSuffix(".csv")) else null
            if (ym != null && ym !in months && (before == null || ym in before.months)) {
                f.delete()
                touched += "$MONTHS_DIR/${f.name}"
            }
        }
        return touched
    }

    companion object {
        const val MONTHS_DIR = "months"

        /** Load the folder; a missing file is empty. Throws [DataError] naming the file. */
        fun load(dir: File): Data {
            var data = Data()
            readTable(File(dir, "settings.csv"))?.let { t ->
                for (r in t.rows) if (t.get(r, "key") == "dependants") {
                    data = data.copy(settings = Settings(t.get(r, "value").toIntOrNull()?.takeIf { it >= 0 } ?: 0))
                }
            }
            readTable(File(dir, "payslip.csv"))?.let { t ->
                data = data.copy(payslip = t.rows.map { r ->
                    val kind = PayKind.parse(t.get(r, "kind"))
                        ?: throw DataError("payslip.csv: unknown kind \"${t.get(r, "kind")}\"")
                    val a = t.get(r, "amount")
                    PayRow(
                        t.get(r, "name"), kind,
                        if (a.isEmpty()) null else Amount.parse(a) ?: throw DataError("payslip.csv: bad amount \"$a\""),
                    )
                })
            }
            readTable(File(dir, "bills.csv"))?.let { t ->
                data = data.copy(bills = t.rows.map { r ->
                    Bill(t.get(r, "name"), optMoney(t.get(r, "amount"), "bills.csv") ?: Money.ZERO, optDay(t.get(r, "due")))
                })
            }
            readTable(File(dir, "cards.csv"))?.let { t ->
                data = data.copy(cards = t.rows.map { r -> Card(t.get(r, "name"), optDay(t.get(r, "due"))) })
            }
            readTable(File(dir, "fixed.csv"))?.let { t ->
                data = data.copy(fixed = t.rows.map { r ->
                    Fixed(
                        card = t.get(r, "card"),
                        name = t.get(r, "name"),
                        amount = optMoney(t.get(r, "amount"), "fixed.csv") ?: Money.ZERO,
                        start = Ym.parse(t.get(r, "start"))
                            ?: throw DataError("fixed.csv: bad start month \"${t.get(r, "start")}\""),
                        months = uint(t.get(r, "months"))?.takeIf { it > 0 },
                        owedBy = t.get(r, "owed_by"),
                        share = optPct(t.get(r, "share")),
                        prepaid = yes(t.get(r, "prepaid")),
                    )
                })
            }
            readTable(File(dir, "vacations.csv"))?.let { t ->
                data = data.copy(vacations = t.rows.map { r ->
                    val a = t.get(r, "advance13")
                    Vacation(
                        start = Day.parse(t.get(r, "start"))
                            ?: throw DataError("vacations.csv: bad start date \"${t.get(r, "start")}\""),
                        days = uint(t.get(r, "days")) ?: 0,
                        sold = uint(t.get(r, "sold")) ?: 0,
                        advance13 = if (a.isEmpty()) null else Amount.parse(a) ?: throw DataError("vacations.csv: bad advance13"),
                    )
                })
            }
            readTable(File(dir, "savings.csv"))?.let { t ->
                data = data.copy(savings = t.rows.map { r ->
                    Saving(
                        Ym.parse(t.get(r, "month")) ?: throw DataError("savings.csv: bad month \"${t.get(r, "month")}\""),
                        optMoney(t.get(r, "amount"), "savings.csv") ?: Money.ZERO,
                        t.get(r, "note"),
                    )
                })
            }
            val months = TreeMap<Ym, List<Entry>>()
            val pays = TreeMap<Ym, List<PayRow>>()
            File(dir, MONTHS_DIR).listFiles()?.forEach { f ->
                if (!f.name.endsWith(".csv")) return@forEach
                val ym = Ym.parse(f.name.removeSuffix(".csv")) ?: return@forEach
                val t = readTable(f) ?: return@forEach
                val what = "months/${f.name}"
                val pay = t.rows.filter { t.get(it, "kind") == "pay" }.map { r ->
                    val kind = PayKind.parse(t.get(r, "pay")) ?: throw DataError("$what: unknown pay kind \"${t.get(r, "pay")}\"")
                    val a = t.get(r, "amount")
                    PayRow(t.get(r, "name"), kind, if (a.isEmpty()) null else Amount.parse(a) ?: throw DataError("$what: bad amount \"$a\""))
                }
                if (pay.isNotEmpty()) pays[ym] = pay
                months[ym] = t.rows.filter { t.get(it, "kind") != "pay" }.map { r ->
                    val kind = EntryKind.parse(t.get(r, "kind")) ?: throw DataError("$what: unknown kind \"${t.get(r, "kind")}\"")
                    Entry(
                        kind = kind,
                        name = t.get(r, "name"),
                        amount = optMoney(t.get(r, "amount"), what),
                        due = optDay(t.get(r, "due")),
                        paid = yes(t.get(r, "paid")),
                        card = t.get(r, "card"),
                        owedBy = t.get(r, "owed_by"),
                        share = optPct(t.get(r, "share")),
                        of = if (kind == EntryKind.Frozen) t.get(r, "pay") else "",
                    )
                }
            }
            return data.copy(months = months, pays = pays)
        }

        private fun optMoney(s: String, what: String): Money? =
            if (s.isEmpty()) null else Money.parse(s) ?: throw DataError("$what: bad amount \"$s\"")

        private fun optDay(s: String): Int? = uint(s)?.takeIf { it in 1..31 }
        private fun uint(s: String): Int? = s.removePrefix("+").takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toIntOrNull()
        private fun optPct(s: String): Double? = parseFloat(s.trimEnd('%').replace(',', '.'))
        private fun yes(s: String) = s.lowercase() in setOf("yes", "y", "true", "1")
        private fun dayStr(d: Int?) = d?.toString() ?: ""
        private fun pctStr(p: Double?) = p?.let(::trimFloat) ?: ""
    }
}

// ---------------------------------------------------------------------------------------
// CSV, as the Rust csv crate reads and writes it: quotes only where needed, `\n` line ends.

internal class Table(val header: List<String>, val rows: List<List<String>>) {
    fun get(row: List<String>, col: String): String {
        val i = header.indexOf(col)
        return if (i >= 0 && i < row.size) row[i].trim() else ""
    }
}

internal fun readTable(file: File): Table? {
    if (!file.exists()) return null
    val records = parseCsv(file.readText())
    if (records.isEmpty()) return Table(emptyList(), emptyList())
    return Table(records[0].map { it.trim().lowercase() }, records.drop(1))
}

/** Records of a CSV text; blank lines are skipped, as the csv crate does. */
internal fun parseCsv(text: String): List<List<String>> {
    val out = mutableListOf<List<String>>()
    var record = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var any = false
    var i = 0
    fun endField() { record.add(field.toString()); field.setLength(0) }
    fun endRecord() {
        endField()
        if (any) out.add(record)
        record = mutableListOf()
        any = false
    }
    val s = text.removePrefix("﻿")
    while (i < s.length) {
        val c = s[i]
        if (quoted) {
            if (c == '"') {
                if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else quoted = false
            } else field.append(c)
        } else when (c) {
            '"' -> { quoted = true; any = true }
            ',' -> { endField(); any = true }
            '\r' -> {}
            '\n' -> endRecord()
            else -> { field.append(c); any = true }
        }
        i++
    }
    if (any || field.isNotEmpty() || record.isNotEmpty()) endRecord()
    return out
}

private fun quote(f: String): String =
    if (f.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + f.replace("\"", "\"\"") + "\"" else f

internal fun writeCsv(header: List<String>, rows: List<List<String>>): String {
    val sb = StringBuilder()
    for (r in listOf(header) + rows) {
        // A record of one empty field is written as "" so it is not read as a blank line.
        if (r.size == 1 && r[0].isEmpty()) sb.append("\"\"") else sb.append(r.joinToString(",") { quote(it) })
        sb.append('\n')
    }
    return sb.toString()
}
