package local.tirelire.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The shared vectors (testdata/, copied from the desktop repo): this port must compute exactly
 * what the terminal app computes, and write the folder back unchanged. The row format mirrors
 * the desktop's tests/vectors.rs.
 */
class VectorsTest {
    private val root = File("../testdata").takeIf { it.isDirectory } ?: File("testdata")
    private val dir = File(root, "data")

    private fun csvLine(fields: List<String>) = writeCsv(fields, emptyList())

    private fun expected(data: Data): String {
        val sb = StringBuilder()
        sb.append(
            csvLine(
                listOf(
                    "month", "planned", "carry", "pay", "income", "repayments", "in", "bills", "oneoffs", "cards", "out", "free",
                    "maybe", "unpaid", "card_fixed", "ending", "salary_worked", "inss", "irrf", "advance", "end", "bonuses",
                    "receipts", "thirteenth", "lines", "card_bills", "repaid", "saved", "savings",
                ),
            ),
        )
        for (row in Budget.overview(data, Ym(2025, 3), 24)) {
            val t = row.totals
            val pay = Budget.monthPay(data, row.ym)
            val entries = data.months[row.ym] ?: Budget.newMonth(data)
            fun m(x: Money) = x.toFile()
            val lines = Budget.payLines(data, row.ym, pay).joinToString("; ") {
                "${it.label}=${m(it.amount)}@${it.due ?: 0}" + if (it.received) "+" else ""
            }
            val bills = Budget.cardBills(data, row.ym, entries).joinToString("; ") {
                "${it.card}=${m(it.fixed)}+${m(it.spending)}" + if (it.paid) "+" else ""
            }
            val repaid = Budget.repayments(data, row.ym, entries).joinToString("; ") {
                "${it.person}=${m(it.amount)}" + if (it.received) "+" else ""
            }
            val thirteenth = when {
                pay.thirteenthFirst != null -> "first=${m(pay.thirteenthFirst)}"
                pay.thirteenthSecond != null -> pay.thirteenthSecond.let {
                    "${m(it.gross)}/${m(it.first)}/${m(it.inss)}/${m(it.irrf)}/${m(it.second)}"
                }
                else -> ""
            }
            sb.append(
                writeCsv(
                    listOf(
                        row.ym.toString(), if (row.planned) "yes" else "", m(t.carry), m(t.pay), m(t.income), m(t.repayments),
                        m(t.totalIn), m(t.bills), m(t.oneoffs), m(t.cards), m(t.totalOut), m(t.free), m(t.maybe), m(t.unpaid),
                        m(row.cardFixed), row.ending.joinToString("; "), m(pay.salaryWorked),
                        "${m(pay.inssTotal)}/${m(pay.inssSalary)}/${m(pay.inssVacation)}", m(pay.irrf), m(pay.advance), m(pay.end),
                        Budget.bonusNets(data, row.ym).joinToString("; ") { m(it) },
                        pay.receipts.joinToString("; ") {
                            "${m(it.gross)}/${m(it.inss)}/${m(it.irrf)}/${m(it.abono)}/${m(it.net)}/${m(it.advance13)}"
                        },
                        thirteenth, lines, bills, repaid, t.saved?.let { m(it) } ?: "", m(Budget.savingsBalance(data)),
                    ),
                    emptyList(),
                ),
            )
        }
        return sb.toString()
    }

    @Test
    fun sameAnswersAsTheTerminalApp() {
        val data = Data.load(dir)
        val want = File(root, "expected.csv").readLines()
        val got = expected(data).trimEnd('\n').split('\n')
        assertEquals(want.size, got.size, "rows")
        for (i in want.indices) assertEquals(want[i], got[i], "row ${i + 1}")
    }

    @Test
    fun folderIsWrittenBackUnchanged() {
        val data = Data.load(dir)
        for ((rel, text) in data.files()) assertEquals(File(dir, rel).readText(), text, rel)
    }

    @Test
    fun saveWritesOnlyChangedFilesAndRemovesDeletedMonths() {
        val tmp = kotlin.io.path.createTempDirectory("tirelire").toFile()
        try {
            dir.copyRecursively(tmp)
            val data = Data.load(tmp)
            assertEquals(emptyList(), data.save(tmp))
            val ym = Ym(2026, 8)
            val changed = Budget.toggleEntry(data, ym, 1).withoutMonth(Ym(2025, 3))
            assertEquals(listOf("months/2026-08.csv", "months/2025-03.csv"), changed.save(tmp))
            assertEquals(changed, Data.load(tmp))
            // Another device's edit to a file this edit does not touch stays.
            val bills = File(tmp, "bills.csv").apply { appendText("From elsewhere,1.00,5\n") }.readText()
            val again = Budget.toggleEntry(changed, ym, 1)
            assertEquals(listOf("months/2026-08.csv"), again.save(tmp, changed))
            assertEquals(bills, File(tmp, "bills.csv").readText())
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun closingAgainWritesWhatTheTerminalAppWrote() {
        val data = Data.load(dir)
        val ym = Ym(2026, 7)
        val written = data.months.getValue(ym)
        val again = Budget.close(Budget.reopen(data, ym), ym, Money.parse("500.00")!!).months.getValue(ym)
        // The test data's frozen Salary was edited by hand, to show that the frozen figure wins.
        fun Entry.unedited() = if (kind == EntryKind.Frozen && name == "Salary") copy(amount = null) else this
        assertEquals(written.map { it.unedited() }, again.map { it.unedited() })
        assertEquals(Money.parse("500.00"), Budget.savingsBalance(data) - Money.parse("-120.50")!!)
    }
}
