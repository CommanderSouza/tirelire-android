// Money, months and days: a port of the desktop's money.rs, ym.rs and date.rs. The arithmetic
// must match it to the cent (see testdata/), so rounding follows Rust: f64 `round` is half away
// from zero, and truncation adds 1e-6 before `floor`.
package local.tirelire.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor

/** Rust's `f64::round`: to the nearest integer, halves away from zero. */
internal fun roundHalfAway(x: Double): Long = BigDecimal(x).setScale(0, RoundingMode.HALF_UP).toLong()

/** Money as whole cents, so sums never drift. Files store `1234.56`; screens show `R$ 1.234,56`. */
@JvmInline
value class Money(val cents: Long) : Comparable<Money> {
    operator fun plus(o: Money) = Money(cents + o.cents)
    operator fun minus(o: Money) = Money(cents - o.cents)
    operator fun unaryMinus() = Money(-cents)
    override fun compareTo(other: Money) = cents.compareTo(other.cents)

    /** `rate` is a fraction (0.275); truncated to the cent, as payroll does. */
    fun timesTrunc(rate: Double) = Money(floor(cents.toDouble() * rate + 1e-6).toLong())

    /** Rounded to the nearest cent. */
    fun timesRound(rate: Double) = Money(roundHalfAway(cents.toDouble() * rate))

    /** The file form: `1234.56`. */
    fun toFile(): String {
        val a = Math.abs(cents)
        return (if (cents < 0) "-" else "") + "${a / 100}." + (a % 100).toString().padStart(2, '0')
    }

    /** The screen form without the currency: `1.234,56`. */
    fun plain(): String {
        val a = Math.abs(cents)
        val whole = (a / 100).toString()
        val grouped = StringBuilder()
        whole.forEachIndexed { i, c ->
            if (i > 0 && (whole.length - i) % 3 == 0) grouped.append('.')
            grouped.append(c)
        }
        return (if (cents < 0) "-" else "") + grouped + "," + (a % 100).toString().padStart(2, '0')
    }

    /** Whole reais only, for tight spaces: `R$ 3.885`. */
    fun short(): String = "R$ " + plain().substringBefore(',')

    override fun toString() = "R$ " + plain()

    companion object {
        val ZERO = Money(0)

        /** `1234.56`, `1234,56`, `1.234,56`, `R$ 1.234,56`, `-12`. */
        fun parse(text: String): Money? {
            var t = text.trim().removePrefix("R$").filterNot { it.isWhitespace() }
            if (t.isEmpty()) return null
            val neg = t.startsWith('-')
            if (neg) t = t.substring(1)
            // The last separator is the decimal mark if two or fewer digits follow it.
            val last = t.lastIndexOfAny(charArrayOf(',', '.'))
            val (intPart, fracPart) =
                if (last >= 0 && t.length - last - 1 <= 2) t.substring(0, last) to t.substring(last + 1) else t to ""
            val intDigits = intPart.filter { it != '.' && it != ',' }
            if (!intDigits.all { it in '0'..'9' } || !fracPart.all { it in '0'..'9' } ||
                (intDigits.isEmpty() && fracPart.isEmpty())
            ) return null
            val whole = if (intDigits.isEmpty()) 0L else intDigits.toLongOrNull() ?: return null
            val frac = when (fracPart.length) {
                0 -> 0L
                1 -> fracPart.toLong() * 10
                else -> fracPart.toLong()
            }
            val c = Math.addExact(Math.multiplyExact(whole, 100L), frac)
            return Money(if (neg) -c else c)
        }
    }
}

fun Iterable<Money>.sum(): Money = Money(sumOf { it.cents })
fun <T> Iterable<T>.sumMoney(f: (T) -> Money): Money = Money(sumOf { f(it).cents })

private val MONTH_NAMES = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MONTH_FULL = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

/** A calendar month, the unit every budget figure belongs to. Stored as `YYYY-MM`. */
data class Ym(val year: Int, val month: Int) : Comparable<Ym> {
    private val index: Long get() = year.toLong() * 12 + (month - 1)

    fun plus(months: Long): Ym = fromIndex(index + months)
    fun next() = plus(1)
    fun prev() = plus(-1)

    /** Months from this to `later` (negative when `later` is earlier). */
    fun until(later: Ym): Long = later.index - index

    override fun compareTo(other: Ym) = index.compareTo(other.index)
    override fun toString() = "%04d-%02d".format(year, month)

    /** `Dec 26`. */
    fun short() = "${MONTH_NAMES[month - 1]} " + "%02d".format(Math.floorMod(year, 100))

    /** `Dec 2026`. */
    fun long() = "${MONTH_NAMES[month - 1]} $year"

    /** `December 2026`. */
    fun full() = "${MONTH_FULL[month - 1]} $year"

    companion object {
        fun parse(text: String): Ym? {
            val parts = text.trim().split('-', limit = 2)
            if (parts.size != 2) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            return if (m in 1..12) Ym(y, m) else null
        }

        private fun fromIndex(i: Long) = Ym(Math.floorDiv(i, 12L).toInt(), (Math.floorMod(i, 12L) + 1).toInt())

        fun today(): Ym = Day.today().ym
    }
}

fun daysInMonth(year: Int, month: Int): Int = when (month) {
    2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

/** A calendar day, for vacation start dates. Stored as `YYYY-MM-DD`. */
data class Day(val year: Int, val month: Int, val day: Int) : Comparable<Day> {
    val ym: Ym get() = Ym(year, month)

    /** Days since 1970-01-01. */
    val number: Long
        get() {
            val y = if (month <= 2) year.toLong() - 1 else year.toLong()
            val m = if (month <= 2) month.toLong() + 9 else month.toLong() - 3
            val era = Math.floorDiv(y, 400L)
            val yoe = y - era * 400
            val doy = (153 * m + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146_097 + doe - 719_468
        }

    fun plusDays(days: Long) = fromNumber(number + days)

    /** How many of the `count` days starting on this day fall in month `ym`. */
    fun overlap(count: Int, ym: Ym): Int {
        if (count == 0) return 0
        val first = number
        val last = first + count - 1
        val mFirst = Day(ym.year, ym.month, 1).number
        val mLast = Day(ym.year, ym.month, daysInMonth(ym.year, ym.month)).number
        return maxOf(minOf(last, mLast) - maxOf(first, mFirst) + 1, 0L).toInt()
    }

    override fun compareTo(other: Day) = number.compareTo(other.number)

    /** `25/08/2026`. */
    fun short() = "%02d/%02d/%d".format(day, month, year)
    override fun toString() = "%04d-%02d-%02d".format(year, month, day)

    companion object {
        fun parse(text: String): Day? {
            val p = text.trim().split('-')
            if (p.size != 3) return null
            val y = p[0].toIntOrNull() ?: return null
            val m = p[1].toIntOrNull() ?: return null
            val d = p[2].toIntOrNull() ?: return null
            if (m !in 1..12 || d < 1 || d > daysInMonth(y, m)) return null
            return Day(y, m, d)
        }

        fun fromNumber(n: Long): Day {
            val z = n + 719_468
            val era = Math.floorDiv(z, 146_097L)
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
            val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
            return Day(year, month, day)
        }

        /** Today on the device's clock and time zone. */
        fun today(): Day {
            val d = java.time.LocalDate.now()
            return Day(d.year, d.monthValue, d.dayOfMonth)
        }
    }
}
