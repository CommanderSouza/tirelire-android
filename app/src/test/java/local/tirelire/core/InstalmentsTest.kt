// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A purchase in instalments from the Add sheet becomes a fixed charge on its card. */
class InstalmentsTest {
    private fun m(s: String) = Money.parse(s)!!

    @Test
    fun eachInstalmentIsKeptAsTyped() {
        val f = Budget.instalments("Violet", "Phone", m("150"), total = false, count = 10, start = Ym(2027, 1), owedBy = "Gabi", share = 50.0)
        assertEquals(Fixed("Violet", "Phone", m("150"), Ym(2027, 1), 10, "Gabi", 50.0), f)
        assertEquals(10, f.instalment(Ym(2027, 10)))
        assertEquals(null, f.instalment(Ym(2027, 11)))
    }

    @Test
    fun aTotalIsSplitAndRoundedToTheCent() {
        assertEquals(m("33.33"), Budget.instalments("Gold", "Chair", m("100"), true, 3, Ym(2027, 1)).amount)
        assertEquals(m("166.67"), Budget.instalments("Gold", "Desk", m("500"), true, 3, Ym(2027, 1)).amount)
        assertEquals(m("120"), Budget.instalments("Gold", "Bike", m("1440"), true, 12, Ym(2027, 1)).amount)
    }

    @Test
    fun oneInstalmentIsNotAFixedCharge() {
        assertFailsWith<IllegalArgumentException> { Budget.instalments("Gold", "Book", m("40"), false, 1, Ym(2027, 1)) }
    }
}
