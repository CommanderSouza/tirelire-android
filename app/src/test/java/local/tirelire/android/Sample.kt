// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import local.tirelire.core.Amount
import local.tirelire.core.Bill
import local.tirelire.core.Budget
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

/** A made-up budget with everything a screen can show: a closed month, the present one and people who owe. */
object Sample {
    val month = Ym(2026, 12)
    private fun reais(n: Double) = Money(Math.round(n * 100))

    val data: Data = run {
        val start = Data(
            settings = Settings(1),
            payslip = listOf(
                PayRow("Salary", PayKind.Salary, Amount.Fixed(reais(8000.0))),
                PayRow("Remote work aid", PayKind.TaxFree, Amount.Fixed(reais(150.0))),
                PayRow("INSS", PayKind.Inss, null),
                PayRow("IRRF", PayKind.Irrf, null),
                PayRow("Pension", PayKind.Deduction, Amount.Percent(5.0)),
                PayRow("Health plan", PayKind.Deduction, Amount.Fixed(reais(85.4))),
                PayRow("Advance", PayKind.Advance, Amount.Percent(40.0)),
            ),
            bills = listOf(Bill("Rent", reais(1850.0), 5), Bill("Electricity", reais(212.37), 12), Bill("Internet", reais(99.9), 15), Bill("Water", reais(74.05), null)),
            cards = listOf(Card("Blue", 8), Card("Travel", 20), Card("Market", null)),
            fixed = listOf(
                Fixed("Blue", "Music", reais(21.9), Ym(2025, 1), null),
                Fixed("Blue", "Washing machine", reais(249.9), Ym(2026, 9), 10),
                Fixed("Blue", "Bicycle", reais(180.0), Ym(2026, 5), 12, "Bruno", 50.0),
                Fixed("Blue", "Phone", reais(150.0), Ym(2026, 3), 12, prepaid = true),
                Fixed("Blue", "Headphones", reais(89.9), Ym(2026, 2), 6),
                Fixed("Travel", "Plane tickets", reais(412.5), Ym(2026, 11), 4, "Ana"),
            ),
            vacations = listOf(Vacation(Day(2026, 7, 6), 20, 10, Amount.Percent(50.0)), Vacation(Day(2027, 2, 8), 10, 0, null)),
            savings = listOf(Saving(Ym(2026, 10), reais(300.0), "Birthday money"), Saving(Ym(2026, 12), -reais(450.0), "New tyres")),
        )
        val november = Ym(2026, 11)
        var d = Budget.createMonth(start, november)
        d = Budget.putEntry(d, november, null, Entry(EntryKind.Spend, "Groceries", reais(612.4), card = "Blue"))
        d = Budget.close(d, november, reais(500.0))
        for (e in listOf(
            Entry(EntryKind.Income, "Old desk sold", reais(250.0), 10, true),
            Entry(EntryKind.Bonus, "Year bonus", reais(2000.0)),
            Entry(EntryKind.Spend, "Groceries", reais(538.72), card = "Blue"),
            Entry(EntryKind.Spend, "Dinner", reais(164.0), card = "Blue", owedBy = "Ana", share = 50.0),
            Entry(EntryKind.Spend, "Shoes returned", -reais(199.9), card = "Blue"),
            Entry(EntryKind.Spend, "Hotel", reais(890.0), card = "Travel"),
            Entry(EntryKind.OneOff, "Dentist", reais(320.0), 18),
            Entry(EntryKind.Maybe, "New lamp", reais(145.0)),
        )) d = Budget.putEntry(d, month, null, e)
        d = Budget.toggleMarker(d, month, EntryKind.Received, "Advance")
        d = Budget.toggleEntry(d, month, d.months.getValue(month).indexOfFirst { it.name == "Rent" })
        Budget.toggleMarker(d, month, EntryKind.CardBill, "Blue")
    }

    /** Long names, amounts in the millions and a month that ends below zero. */
    val extreme: Data = run {
        var d = Budget.renameCard(data, "Blue", "Neighbourhood supermarket card", 28)
        for (e in listOf(
            Entry(EntryKind.Income, "Sale of the grandparents' house in the countryside, second part", reais(1234567.89), 10),
            Entry(EntryKind.OneOff, "Down payment of the apartment and its registration fees", reais(1987654.32), 18),
        )) d = Budget.putEntry(d, month, null, e)
        d
    }
}
