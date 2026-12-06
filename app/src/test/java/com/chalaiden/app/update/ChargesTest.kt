package com.chalaiden.app.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargesTest {
    @Test fun halfTakaRoundsUp() = assertEquals(1_019L, Charges.withCashOutCharge(1_000, 185))
    @Test fun anyFractionRoundsUp() = assertEquals(510L, Charges.withCashOutCharge(500, 185)) // 9.25
    @Test fun wholeChargeStaysAsIs() = assertEquals(2_037L, Charges.withCashOutCharge(2_000, 185)) // 37.00
    @Test fun smallAmountStillPaysTheTaka() = assertEquals(11L, Charges.withCashOutCharge(10, 185)) // 0.185
    @Test fun followsTheRate() = assertEquals(1_015L, Charges.withCashOutCharge(1_000, 149)) // 14.90
    @Test fun nagadDefaultRate() = assertEquals(1_015L, Charges.withCashOutCharge(1_000, Charges.DEFAULT_NAGAD_BP))
    @Test fun parsesDualRatesAndLegacyJson() {
        val dual = Charges.parseRates("""{"cash_out_percent": 1.85, "nagad_cash_out_percent": 1.5}""")!!
        assertEquals(185, dual.bkash)
        assertEquals(150, dual.nagad)
        val legacy = Charges.parseRates("""{"cash_out_percent": 1.85}""")!!
        assertEquals(185, legacy.bkash)
        assertEquals(null, legacy.nagad)
        // A typo in one rate keeps the other.
        val typo = Charges.parseRates("""{"cash_out_percent": 185, "nagad_cash_out_percent": 1.5}""")!!
        assertEquals(null, typo.bkash)
        assertEquals(150, typo.nagad)
        assertEquals(null, Charges.parseRates("""{"cash_out_percent": "x"}"""))
    }
}
