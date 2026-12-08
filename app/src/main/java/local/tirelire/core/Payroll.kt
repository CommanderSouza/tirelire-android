// A month's pay with vacations, bonuses and the 13º: a port of the desktop's payroll.rs. The
// rules are in the desktop repo's docs/FORMAT.md ("A month's payroll").
package local.tirelire.core

data class Receipt(
    val start: Day,
    val days: Int,
    val sold: Int,
    /** Vacation days pay plus ⅓. */
    val gross: Money,
    val inss: Money,
    val irrf: Money,
    /** Sold days plus ⅓, tax-free. */
    val abono: Money,
    val net: Money,
    /** The 13º 1st part paid with it. */
    val advance13: Money,
)

data class BonusPay(val name: String, val gross: Money, val net: Money)

data class MonthPay(
    val salary: Money,
    val vacationDays: Int,
    val salaryWorked: Money,
    val earnings: Money,
    val taxfree: Money,
    val vacationMonth: Money,
    val inssTotal: Money,
    val inssSalary: Money,
    val inssVacation: Money,
    val irrf: Money,
    val deductions: List<Pair<String, Money>>,
    val advance: Money,
    /** The end-of-month payment without bonuses. */
    val end: Money,
    val bonuses: List<BonusPay>,
    val receipts: List<Receipt>,
    val thirteenthFirst: Money?,
    val thirteenthSecond: Tax.Thirteenth?,
) {
    val deductionsTotal get() = deductions.sumMoney { it.second }

    /** Everything received in the month from payroll. */
    fun total(): Money = advance + end + bonuses.sumMoney { it.net } + receipts.sumMoney { it.net + it.advance13 } +
        (thirteenthFirst ?: Money.ZERO) + (thirteenthSecond?.second ?: Money.ZERO)
}

object Payroll {
    private fun part(salary: Money, days: Int) = salary.timesRound(days.toDouble() / 30.0)
    private fun withThird(pay: Money) = pay + pay.timesRound(1.0 / 3.0)
    private fun advance13(v: Vacation, salary: Money) = v.advance13?.of(salary) ?: Money.ZERO

    fun receipt(v: Vacation, salary: Money, dependants: Int): Receipt {
        val gross = withThird(part(salary, v.days))
        val ym = v.payDate().ym
        val inss = Tax.inss(gross, ym)
        val irrf = Tax.irrf(gross, inss, dependants, ym)
        val abono = withThird(part(salary, v.sold))
        return Receipt(v.start, v.days, v.sold, gross, inss, irrf, abono, gross - inss - irrf + abono, advance13(v, salary))
    }

    fun monthPay(rows: List<PayRow>, dependants: Int, ym: Ym, vacations: List<Vacation>, bonuses: List<Pair<String, Money>>): MonthPay {
        val salary = rows.filter { it.kind == PayKind.Salary }.sumMoney { it.amount?.of(Money.ZERO) ?: Money.ZERO }
        fun of(kind: PayKind) = rows.filter { it.kind == kind }.sumMoney { it.amount?.of(salary) ?: Money.ZERO }
        val earnings = of(PayKind.Earning)
        val taxfree = of(PayKind.TaxFree)

        val vacationDays = minOf(vacations.sumOf { it.daysIn(ym) }, 30)
        val salaryWorked = part(salary, 30 - vacationDays)
        val vacationMonth = vacations.map { it.daysIn(ym) }.filter { it > 0 }.sumMoney { withThird(part(salary, it)) }

        val receipts = vacations.filter { it.payDate().ym == ym }.map { receipt(it, salary, dependants) }
        val receiptInss = receipts.sumMoney { it.inss }

        val base = salaryWorked + earnings + vacationMonth
        val inssTotal = Tax.inss(base, ym)
        val inssVacation = if (vacationMonth > Money.ZERO && base > Money.ZERO) {
            Money(inssTotal.cents * vacationMonth.cents / base.cents)
        } else Money.ZERO
        val inssSalary = inssTotal - inssVacation
        val irInss = inssTotal - if (receipts.isEmpty()) inssVacation else maxOf(receiptInss, inssVacation)

        val deductions = rows.filter { it.kind == PayKind.Deduction }.map { it.name to (it.amount?.of(salary) ?: Money.ZERO) }
        val deductionsTotal = deductions.sumMoney { it.second }
        val advance = rows.filter { it.kind == PayKind.Advance }.sumMoney { it.amount?.of(salaryWorked) ?: Money.ZERO }

        val taxable = salaryWorked + earnings
        fun endWith(bonus: Money): Pair<Money, Money> {
            val irrf = Tax.irrf(taxable + bonus, irInss, dependants, ym)
            val end = taxable + taxfree + bonus - inssSalary - inssVacation - irrf - deductionsTotal - advance +
                (if (receipts.isEmpty()) Money.ZERO else receiptInss)
            return end to irrf
        }
        val end = endWith(Money.ZERO).first
        val bonusTotal = bonuses.sumMoney { it.second }
        val (endAll, irrf) = endWith(bonusTotal)

        // Split what the bonuses add between them by their gross; the last takes the rounding.
        val added = endAll - end
        var left = added
        val bonusPays = bonuses.mapIndexed { i, (name, gross) ->
            val net = if (i + 1 == bonuses.size || bonusTotal == Money.ZERO) left
            else Money(added.cents * gross.cents / bonusTotal.cents)
            left -= net
            BonusPay(name, gross, net)
        }

        fun year13(year: Int) = vacations.filter { it.advance13 != null && it.payDate().ym.year == year }
        val thirteenthFirst = if (ym.month == 11 && year13(ym.year).isEmpty()) salary.timesRound(0.5) else null
        val thirteenthSecond = if (ym.month == 12) {
            val with = year13(ym.year)
            Tax.thirteenth(salary, if (with.isNotEmpty()) with.sumMoney { advance13(it, salary) } else null, dependants, ym)
        } else null

        return MonthPay(
            salary, vacationDays, salaryWorked, earnings, taxfree, vacationMonth, inssTotal, inssSalary, inssVacation,
            irrf, deductions, advance, end, bonusPays, receipts, thirteenthFirst, thirteenthSecond,
        )
    }
}
