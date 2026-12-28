// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import android.content.res.Resources
import local.tirelire.core.PayKind
import local.tirelire.core.Ym
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// The words the core and its files use stay English, as the desktop reads them too: they are only shown translated.

/** A text; only one with [args] goes through the formatter, which would trip over a bare %. */
fun Resources.text(id: Int, vararg args: Any): String = if (args.isEmpty()) getString(id) else getString(id, *args)

private fun Ym.format(res: Resources, pattern: String): String =
    DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(res.getString(R.string.language_tag)))
        .format(YearMonth.of(year, month)).replace(".", "").replaceFirstChar { it.uppercase() }

/** `December 2026`. */
fun Ym.full(res: Resources) = format(res, res.getString(R.string.month_full))

/** `Dec 2026`. */
fun Ym.short(res: Resources) = format(res, res.getString(R.string.month_short))

/** `December`. */
fun Ym.name(res: Resources) = format(res, "LLLL")

private val vacationPay = Regex("""Vacation pay \((\d+) days from (.+)\)""")

/** The title and the summary of a line that the core names: its pay lines and the carry. */
fun lineText(res: Resources, name: String): Pair<String, String?> = when (name) {
    "Carried over" -> res.getString(R.string.carried_over) to null
    "Advance" -> res.getString(R.string.advance) to null
    "Salary" -> res.getString(R.string.salary) to null
    "13º 1st part" -> res.getString(R.string.thirteenth_first) to null
    "13º 2nd part" -> res.getString(R.string.thirteenth_second) to null
    else -> vacationPay.matchEntire(name)?.destructured?.let { (days, start) ->
        res.getString(R.string.vacation_pay) to res.getQuantityString(R.plurals.vacation_days, days.toInt(), days.toInt(), start)
    } ?: (name to null)
}

val PayKind.text: Int
    get() = when (this) {
        PayKind.Salary -> R.string.pay_salary
        PayKind.Earning -> R.string.pay_earning
        PayKind.TaxFree -> R.string.pay_taxfree
        PayKind.Deduction -> R.string.pay_deduction
        PayKind.Inss -> R.string.pay_inss
        PayKind.Irrf -> R.string.pay_irrf
        PayKind.Advance -> R.string.pay_advance
    }
