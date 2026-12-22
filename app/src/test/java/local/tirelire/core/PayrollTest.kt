package local.tirelire.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** The desktop's tests/tax.rs and tests/payroll.rs, ported: made-up salaries only. */
class PayrollTest {
    private fun m(s: String) = Money.parse(s)!!

    @Test
    fun inssBandsTruncateEachBand() {
        assertEquals(m("988.07"), Tax.inss(m("12345.67"), Ym(2026, 3)))
        assertEquals(m("951.62"), Tax.inss(m("9999.99"), Ym(2025, 6)))
        assertEquals(m("253.40"), Tax.inss(m("3000"), Ym(2025, 1)))
        assertEquals(m("518.81"), Tax.inss(m("5000"), Ym(2024, 8)))
    }

    @Test
    fun irrfPicksTheCheaperModelWithDependants() {
        var ym = Ym(2026, 3)
        assertEquals(m("2110.33"), Tax.irrf(m("12345.67"), Tax.inss(m("12345.67"), ym), 2, ym))
        ym = Ym(2025, 6)
        assertEquals(Money.ZERO, Tax.irrf(m("3000"), Tax.inss(m("3000"), ym), 0, ym))
        assertEquals(m("1527.43"), Tax.irrf(m("9999.99"), m("951.62"), 1, ym))
        assertEquals(m("302.84"), Tax.irrf(m("5000"), m("518.81"), 1, Ym(2024, 8)))
    }

    @Test
    fun irrf2026Reduction() {
        val ym = Ym(2026, 2)
        val inss = Tax.inss(m("6000"), ym)
        assertEquals(m("641.50"), inss)
        assertEquals(m("385.10"), Tax.irrf(m("6000"), inss, 0, ym))
        assertEquals(Money.ZERO, Tax.irrf(m("4800"), Tax.inss(m("4800"), ym), 0, ym))
    }

    @Test
    fun bonusAndThirteenth() {
        val ym = Ym(2026, 7)
        assertEquals(m("7250.00"), Tax.bonusNet(m("10000"), m("12345.67"), Tax.inss(m("12345.67"), ym), 2, ym))
        val t = Tax.thirteenth(m("9999.99"), m("4500"), 1, Ym(2025, 12))
        assertEquals(listOf(m("951.62"), m("1527.43"), m("3020.94")), listOf(t.inss, t.irrf, t.second))
        assertEquals(m("50.01"), Tax.thirteenth(m("100.01"), null, 0, Ym(2025, 12)).first)
    }

    @Test
    fun moneyParsesBothDecimalMarks() {
        assertEquals(Money(123_456), Money.parse("1.234,56"))
        assertEquals(Money(123_456), Money.parse("1234.56"))
        assertEquals(Money(1250), Money.parse("R$ 12,5"))
        assertEquals(Money(-300), Money.parse("-3"))
        assertEquals(Money(123_400), Money.parse("1.234"))
        assertEquals(null, Money.parse("abc"))
        assertEquals("1.234,56", Money(123_456).plain())
        assertEquals("-0.05", Money(-5).toFile())
    }

    private fun rows() = listOf(
        PayRow("Salary", PayKind.Salary, Amount.Fixed(m("9000"))),
        PayRow("Aid", PayKind.TaxFree, Amount.Fixed(m("500"))),
        PayRow("Health", PayKind.Deduction, Amount.Fixed(m("100"))),
        PayRow("Pension", PayKind.Deduction, Amount.Percent(5.0)),
        PayRow("Advance", PayKind.Advance, Amount.Percent(40.0)),
    )

    @Test
    fun vacationReceiptAndTheShorterMonth() {
        val p = Payroll.monthPay(rows(), 1, Ym(2026, 3), listOf(Vacation(Day(2026, 3, 10), 10, 5, null)), emptyList())
        val r = p.receipts[0]
        assertEquals(listOf(m("4000"), m("368.58"), m("0"), m("2000"), m("5631.42")), listOf(r.gross, r.inss, r.irrf, r.abono, r.net))
        assertEquals(listOf(m("6000"), m("2400")), listOf(p.salaryWorked, p.advance))
        assertEquals(listOf(m("988.07"), m("592.85"), m("395.22")), listOf(p.inssTotal, p.inssSalary, p.inssVacation))
        assertEquals(listOf(m("346.34"), m("2584.17")), listOf(p.irrf, p.end))
    }

    @Test
    fun bonusIsTaxedWithTheSalary() {
        val p = Payroll.monthPay(rows(), 1, Ym(2026, 4), emptyList(), listOf("Prize" to m("5000")))
        assertEquals(m("3119.52"), p.end)
        assertEquals(m("3625.00"), p.bonuses[0].net)
    }

    @Test
    fun csvQuotesOnlyWhereNeeded() {
        assertEquals("a,\"b, c\",\"say \"\"hi\"\"\"\n", writeCsv(listOf("a", "b, c", "say \"hi\""), emptyList()))
        assertEquals(listOf(listOf("a", "b, c", ""), listOf("x", "y", "z")), parseCsv("a,\"b, c\",\r\n\nx,y,z"))
    }

    @Test
    fun homeIsTheNextMonthWithABudget() {
        val data = Data.load(java.io.File("../testdata/data"))
        assertEquals(Ym(2026, 8), Budget.home(data, Ym(2026, 8)))
        assertEquals(Ym(2026, 12), Budget.home(data, Ym(2026, 9)))
        assertEquals(Ym(2027, 1), Budget.home(data, Ym(2027, 1)))
    }
}
