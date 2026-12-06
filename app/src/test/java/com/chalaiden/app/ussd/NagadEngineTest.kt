package com.chalaiden.app.ussd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nagad `*167#` flow and parsing tests. */
class NagadEngineTest {
    private val menu = "Nagad\n1. Cash Out\n2. Send Money\n3. Mobile Recharge\n4. Payment\n" +
        "5. Bill Pay\n6. EMI Payment\n7. My Nagad\n8. PIN Reset"

    private fun prompt(t: String) = Dialog.Prompt(t)

    @Test fun paymentWalksWithCounterAndReference() {
        val e = UssdEngine(Flows.payment("01783007004", "250", "table 4", Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("4"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Merchant A/C Number:")))
        assertEquals(Action.Reply("250"), e.onDialog(prompt("Enter Amount:")))
        assertEquals(Action.Reply("1"), e.onDialog(prompt("Enter Counter Number:")))
        assertEquals(Action.Reply("table 4"), e.onDialog(prompt("Enter Reference:")))
        val confirm = "Payment\nMerchant: 01783007004\nAmount: Tk 250\nFee: Tk 0.00\nEnter PIN:"
        assertEquals("1234", (e.onDialog(prompt(confirm)) as Action.Reply).text)
        assertEquals(RunState.Confirming, e.state)
    }

    @Test fun paymentSkipsCounterWhenNotAsked() {
        val e = UssdEngine(Flows.payment("01783007004", "250", null, Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("4"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Merchant A/C Number:")))
        assertEquals(Action.Reply("250"), e.onDialog(prompt("Enter Amount:")))
        assertEquals(Action.Reply(Flows.DEFAULT_REFERENCE), e.onDialog(prompt("Enter Reference:")))
        val confirm = "Payment\nTo: 01783007004\nAmount: Tk 250\nEnter PIN:"
        assertEquals("1234", (e.onDialog(prompt(confirm)) as Action.Reply).text)
    }

    @Test fun sendMoneyWalksToPin() {
        val e = UssdEngine(Flows.sendMoney("01783007004", "500", "rent", Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("2"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Receiver Account Number:")))
        assertEquals(Action.Reply("500"), e.onDialog(prompt("Enter Amount:")))
        assertEquals(Action.Reply("rent"), e.onDialog(prompt("Enter Reference:")))
        val confirm = "Send Money\nReceiver: 01783007004\nAmount: Tk 500\nCharge: Tk 5.00\nEnter PIN:"
        assertEquals(Action.None, e.onDialog(prompt(confirm)))
        assertEquals("Tk 5.00", (e.state as RunState.AwaitingPin).feeToConfirm)
        assertEquals("1234", (e.confirmFee() as Action.Reply).text)
    }

    @Test fun cashOutWorksWithoutSubmenu() {
        val e = UssdEngine(Flows.cashOut("01783007004", "1000", Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("1"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Uddokta A/C Number:")))
        assertEquals(Action.Reply("1000"), e.onDialog(prompt("Enter Amount:")))
        val confirm = "Cash Out\nUddokta: 01783007004\nAmount: Tk 1000\nEnter PIN:"
        assertEquals("1234", (e.onDialog(prompt(confirm)) as Action.Reply).text)
    }

    @Test fun rechargeMatchesGpLabel() {
        val e = UssdEngine(Flows.recharge("01712345678", "50", Operator.Grameenphone, postpaid = false, Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("3"), e.onDialog(prompt(menu)))
        val ops = "Select Operator\n1. Teletalk\n2. Airtel\n3. GP\n4. Robi\n5. Banglalink"
        assertEquals(Action.Reply("3"), e.onDialog(prompt(ops)))
        assertEquals(Action.Reply("1"), e.onDialog(prompt("1. Prepaid\n2. Postpaid")))
        assertEquals(Action.Reply("01712345678"), e.onDialog(prompt("Enter Mobile Number:")))
        assertEquals(Action.Reply("50"), e.onDialog(prompt("Enter Amount:")))
        val confirm = "Mobile Recharge\nMobile: 01712345678\nAmount: Tk 50\nEnter PIN:"
        assertEquals("1234", (e.onDialog(prompt(confirm)) as Action.Reply).text)
    }

    @Test fun balanceAndTxnIdParsing() {
        val e = UssdEngine(Flows.balance(Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("7"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("1"), e.onDialog(prompt("My Nagad\n1. Balance Enquiry\n2. Mini Statement")))
        assertEquals("1234", (e.onDialog(prompt("Enter PIN:")) as Action.Reply).text)
        e.onDialog(Dialog.Notice("Your Nagad Balance is Tk 2,450.75"))
        val ok = (e.state as RunState.Finished).outcome as Outcome.Success
        assertEquals("2,450.75", Prompt.balances(ok.message)["current"])
        // Captured on Redmi 10C (MIUI 14, Android 13): two spaces after "Balance:" plus "0. Main Menu".
        assertEquals("1188.09", Prompt.balances("Balance:  Tk 1188.09\n0. Main Menu")["current"])
        assertEquals("71A9BC23", Prompt.trxId("Cash Out successful. TxnID: 71A9BC23"))
    }

    @Test fun aTxnIdBesideAFailureIsNotASuccess() {
        val o = Outcomes.classify(FlowKind.Payment, "Transaction failed. Insufficient balance. TxnID: 7AB12CD3", Provider.Nagad)
        assertTrue(o is Outcome.Unknown)
        val ok = Outcomes.classify(FlowKind.Payment, "Payment successful. Daily limit left Tk 20,000. TxnID: 7AB12CD3", Provider.Nagad)
        assertEquals("7AB12CD3", (ok as Outcome.Success).trxId)
    }

    private fun toPin(e: UssdEngine) {
        assertEquals(Action.Reply("4"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Merchant A/C Number:")))
        assertEquals(Action.Reply("250"), e.onDialog(prompt("Enter Amount:")))
    }

    @Test fun anotherRecipientOnTheSummaryCancels() {
        val e = UssdEngine(Flows.payment("01783007004", "250", null, Provider.Nagad))
        e.presetPin("1234")
        toPin(e)
        assertEquals(Action.Cancel, e.onDialog(prompt("Payment\nMerchant A/C: 01999999999\nAmount: Tk 250\nEnter PIN:")))
    }

    @Test fun anotherAmountOnTheSummaryCancels() {
        val e = UssdEngine(Flows.payment("01783007004", "250", null, Provider.Nagad))
        e.presetPin("1234")
        toPin(e)
        assertEquals(Action.Cancel, e.onDialog(prompt("Payment\nMerchant A/C: 01783007004\nAmount: Tk 2500\nEnter PIN:")))
    }

    @Test fun aShopNameBesideItsNumberStillMatches() {
        val e = UssdEngine(Flows.payment("01783007004", "250", null, Provider.Nagad))
        e.presetPin("1234")
        toPin(e)
        val confirm = "Payment\nMerchant: Cafe 24\nMerchant A/C: 01783007004\nAmount: Tk 250\nEnter PIN:"
        assertEquals("1234", (e.onDialog(prompt(confirm)) as Action.Reply).text)
    }

    @Test fun aMultiWordChargeHoldsThePin() {
        val e = UssdEngine(Flows.cashOut("01783007004", "1000", Provider.Nagad))
        e.presetPin("1234")
        assertEquals(Action.Reply("1"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Uddokta A/C Number:")))
        assertEquals(Action.Reply("1000"), e.onDialog(prompt("Enter Amount:")))
        val confirm = "Cash Out\nUddokta: 01783007004\nAmount: Tk 1000\nFee: Tk 0.00\nService Charge: Tk 15.00\nEnter PIN:"
        assertEquals(Action.None, e.onDialog(prompt(confirm)))
        assertEquals("Tk 15.00", (e.state as RunState.AwaitingPin).feeToConfirm)
    }

    @Test fun anInvalidAmountPromptIsNotAnswered() {
        val e = UssdEngine(Flows.payment("01783007004", "250", null, Provider.Nagad))
        assertEquals(Action.Reply("4"), e.onDialog(prompt(menu)))
        assertEquals(Action.Reply("01783007004"), e.onDialog(prompt("Enter Merchant A/C Number:")))
        assertEquals(Action.Cancel, e.onDialog(prompt("Invalid amount. Minimum amount is Tk 10")))
    }
}
