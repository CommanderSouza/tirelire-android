// Brazilian payroll taxes (CLT): INSS and IRRF, a port of the desktop's tax.rs. The rules are
// in the desktop repo's docs/FORMAT.md. Update the tables each January, in both apps.
package local.tirelire.core

object Tax {
    val DEPENDANT = Money(18_959)

    private fun inssBands(ym: Ym): List<Pair<Money, Double>> = when {
        ym.year <= 2024 -> listOf(Money(141_200) to 0.075, Money(266_668) to 0.09, Money(400_003) to 0.12, Money(778_602) to 0.14)
        ym.year == 2025 -> listOf(Money(151_800) to 0.075, Money(279_388) to 0.09, Money(419_083) to 0.12, Money(815_741) to 0.14)
        else -> listOf(Money(162_100) to 0.075, Money(290_284) to 0.09, Money(435_427) to 0.12, Money(847_555) to 0.14)
    }

    /** Progressive by band; each band truncated to the cent, then summed. */
    fun inss(base: Money, ym: Ym): Money {
        var total = Money.ZERO
        var low = Money.ZERO
        for ((high, rate) in inssBands(ym)) {
            if (base > low) total += (minOf(base, high) - low).timesTrunc(rate)
            low = high
        }
        return total
    }

    private class IrTable(val brackets: List<Triple<Money, Double, Money>>, val simplified: Money)

    private fun irTable(ym: Ym): IrTable = if (ym < Ym(2025, 5)) {
        IrTable(
            listOf(
                Triple(Money(225_920), 0.0, Money(0)),
                Triple(Money(282_665), 0.075, Money(16_944)),
                Triple(Money(375_105), 0.15, Money(38_144)),
                Triple(Money(466_468), 0.225, Money(66_277)),
                Triple(Money(Long.MAX_VALUE), 0.275, Money(89_600)),
            ),
            Money(56_480),
        )
    } else {
        IrTable(
            listOf(
                Triple(Money(242_880), 0.0, Money(0)),
                Triple(Money(282_665), 0.075, Money(18_216)),
                Triple(Money(375_105), 0.15, Money(39_416)),
                Triple(Money(466_468), 0.225, Money(67_549)),
                Triple(Money(Long.MAX_VALUE), 0.275, Money(90_873)),
            ),
            Money(60_720),
        )
    }

    private fun irOn(base: Money, t: IrTable): Money {
        for ((limit, rate, deduction) in t.brackets) {
            if (base <= limit) return maxOf(base.timesTrunc(rate) - deduction, Money.ZERO)
        }
        return Money.ZERO
    }

    /** The lower of the complete and simplified models, before the 2026 reduction. */
    private fun irBest(taxable: Money, inss: Money, dependants: Int, ym: Ym): Money {
        val t = irTable(ym)
        val complete = irOn(taxable - inss - Money(DEPENDANT.cents * dependants), t)
        val simplified = irOn(taxable - t.simplified, t)
        return minOf(complete, simplified)
    }

    /** Law 15.270/2025: up to R$5,000 no tax; up to R$7,350 a falling reduction. */
    private fun reduction2026(taxable: Money, tax: Money, ym: Ym): Money {
        if (ym.year < 2026) return Money.ZERO
        val r = when {
            taxable <= Money(500_000) -> tax
            taxable <= Money(735_000) -> Money(97_862) - taxable.timesRound(0.133_145)
            else -> Money.ZERO
        }
        return r.coerceIn(Money.ZERO, tax)
    }

    /** Monthly IRRF withheld on `taxable` pay with `inss` already computed. */
    fun irrf(taxable: Money, inss: Money, dependants: Int, ym: Ym): Money {
        val tax = irBest(taxable, inss, dependants, ym)
        return tax - reduction2026(taxable, tax, ym)
    }

    fun bonusNet(bonus: Money, monthTaxable: Money, monthInss: Money, dependants: Int, ym: Ym): Money {
        val before = irrf(monthTaxable, monthInss, dependants, ym)
        val after = irrf(monthTaxable + bonus, monthInss, dependants, ym)
        return bonus - (after - before)
    }

    data class Thirteenth(val gross: Money, val first: Money, val inss: Money, val irrf: Money, val second: Money)

    /** The 13º for a full year; `firstPaid` is the 1st part actually received (else half). */
    fun thirteenth(gross: Money, firstPaid: Money?, dependants: Int, ym: Ym): Thirteenth {
        val first = firstPaid ?: gross.timesRound(0.5)
        val inss = inss(gross, ym)
        val irrf = irBest(gross, inss, dependants, ym)
        return Thirteenth(gross, first, inss, irrf, gross - inss - irrf - first)
    }
}
