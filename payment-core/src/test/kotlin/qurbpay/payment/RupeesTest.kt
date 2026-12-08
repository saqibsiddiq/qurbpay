package qurbpay.payment

import org.junit.Assert.assertEquals
import org.junit.Test

class RupeesTest {
    @Test
    fun usesIndianGroupingAndExactPaise() {
        assertEquals("₹0.01", formatRupees(1))
        assertEquals("₹999.00", formatRupees(99_900))
        assertEquals("₹1,000.50", formatRupees(100_050))
        assertEquals("₹1,23,456.70", formatRupees(12_345_670))
        assertEquals("₹92,23,37,20,36,85,47,758.07", formatRupees(Long.MAX_VALUE))
    }
}
