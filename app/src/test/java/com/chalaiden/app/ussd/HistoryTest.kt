package com.chalaiden.app.ussd

import com.chalaiden.app.ui.dayLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class HistoryTest {
    private val pay = Flows.payment("01302277488", "250", "lunch").copy(groups = listOf(5, 3, 3))

    @Test fun confirmedPaymentIsKept() {
        val t = Transaction.of(pay, Outcome.Success("Payment successful. TrxID BKH9X7Q2ZL", "BKH9X7Q2ZL"), 1_000L)!!
        assertEquals(FlowKind.Payment, t.kind)
        assertEquals("01302277488", t.number)
        assertEquals("250", t.amount)
        assertEquals("BKH9X7Q2ZL", t.trxId)
        assertEquals("lunch", t.reference)
    }

    @Test fun failuresAndUnconfirmedAreNotKept() {
        assertNull(Transaction.of(pay, Outcome.Failed("Insufficient balance", pinSent = true), 0))
        assertNull(Transaction.of(pay, Outcome.Unknown("bKash didn't reply after the PIN."), 0))
        assertNull(Transaction.of(pay, Outcome.Cancelled, 0))
    }

    @Test fun balanceIsNotKept() =
        assertNull(Transaction.of(Flows.balance(), Outcome.Success("Current balance Tk 1,200.00", null), 0))

    @Test fun roundTrips() {
        val recharge = Transaction.of(
            Flows.recharge("01712345678", "50", Operator.Grameenphone, postpaid = true),
            Outcome.Success("Recharge successful. TrxID ABC123", "ABC123"), 2_000L,
        )!!
        val payment = Transaction.of(pay, Outcome.Success("TrxID BKH9X7Q2ZL", "BKH9X7Q2ZL"), 1_000L)!!
        val noTrx = payment.copy(trxId = null, reference = null, groups = null)
        val list = listOf(recharge, payment, noTrx)
        assertEquals(list, History.decode(History.encode(list)))
    }

    @Test fun unreadableEntriesAreSkipped() {
        val good = Transaction.of(pay, Outcome.Success("TrxID X1", "X1"), 1L)!!
        val json = History.encode(listOf(good)).replaceFirst("[", """[{"kind":"Gone","number":"1","amount":"1","at":0},""")
        assertEquals(listOf(good), History.decode(json))
    }

    @Test fun nagadRoundTripsAndLegacyDefaultsToBkash() {
        val nagad = Transaction.of(
            Flows.payment("01302277488", "250", "lunch", Provider.Nagad),
            Outcome.Success("Payment successful. TxnID NAG12345", "NAG12345"), 3_000L,
        )!!
        assertEquals(Provider.Nagad, History.decode(History.encode(listOf(nagad))).single().provider)
        val legacy = """[{"kind":"Payment","number":"01302277488","amount":"250","trxId":"BKH1","at":1000}]"""
        assertEquals(Provider.Bkash, History.decode(legacy).single().provider)
    }

    @Test fun dayLabels() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 3, 10, 0) }.timeInMillis
        fun at(y: Int, m: Int, d: Int, h: Int) = Calendar.getInstance().apply { set(y, m, d, h, 0) }.timeInMillis
        assertEquals("Today", dayLabel(at(2026, Calendar.DECEMBER, 3, 0), now))
        assertEquals("Yesterday", dayLabel(at(2026, Calendar.DECEMBER, 2, 23), now))
        assertEquals("1 Dec", dayLabel(at(2026, Calendar.DECEMBER, 1, 12), now))
        assertEquals("30 Dec 2025", dayLabel(at(2025, Calendar.DECEMBER, 30, 12), now))
    }
}
