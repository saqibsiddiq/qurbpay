package qurbpay.simulation

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import qurbpay.payment.PaymentState

class ResultRulesTest {
    private val waiting = PaymentKnowledge(amountPaise = 100, expiresAt = 1000, PaymentState.UNKNOWN, version = 0)

    private fun result(outcome: BankOutcome, version: Long = 1, issuedAt: Long = 500, amount: Long = 100) =
        BankResult(UUID(0, 0), "", outcome, BankReason.NONE, amount, version, issuedAt)

    private fun settled(state: PaymentState, version: Long = 1) = waiting.copy(state = state, version = version)

    @Test
    fun bankAnswersSettleAWaitingPayment() {
        assertEquals(Verdict.Settle(PaymentState.SUCCESS, 1), judge(waiting, result(BankOutcome.SUCCESS)))
        assertEquals(Verdict.Settle(PaymentState.FAILED, 1), judge(waiting, result(BankOutcome.FAILED)))
        assertEquals(Verdict.Settle(PaymentState.REVERSED, 2), judge(waiting, result(BankOutcome.REVERSED, version = 2)))
    }

    @Test
    fun notFoundIsFinalOnlyAfterThePaymentExpired() {
        assertEquals(Verdict.Ignore, judge(waiting, result(BankOutcome.NOT_FOUND, 0, issuedAt = 999)))
        assertEquals(Verdict.Ignore, judge(waiting, result(BankOutcome.NOT_FOUND, 0, issuedAt = 1000)))
        assertEquals(
            Verdict.Settle(PaymentState.FAILED, 0),
            judge(waiting, result(BankOutcome.NOT_FOUND, 0, issuedAt = 1001)),
        )
    }

    @Test
    fun lateOlderAnswerCannotUndoAReversal() {
        val paid = settled(PaymentState.SUCCESS)
        assertEquals(Verdict.Settle(PaymentState.REVERSED, 2), judge(paid, result(BankOutcome.REVERSED, version = 2)))
        assertEquals(Verdict.Ignore, judge(settled(PaymentState.REVERSED, 2), result(BankOutcome.SUCCESS)))
        assertEquals(Verdict.Ignore, judge(paid, result(BankOutcome.SUCCESS)))
    }

    @Test
    fun answersAboutAnotherAmountOrRequestSettleNothing() {
        assertEquals(Verdict.Ignore, judge(waiting, result(BankOutcome.SUCCESS, amount = 101)))
        assertEquals(Verdict.Ignore, judge(waiting, result(BankOutcome.CONFLICT, version = 9)))
    }

    @Test
    fun contradictionsAreReportedAndNeverApplied() {
        val failed = settled(PaymentState.FAILED, version = 0)
        assertEquals(Verdict.Contradiction, judge(failed, result(BankOutcome.SUCCESS)))
        assertEquals(Verdict.Ignore, judge(failed, result(BankOutcome.FAILED)))
        val paid = settled(PaymentState.SUCCESS)
        assertEquals(Verdict.Contradiction, judge(paid, result(BankOutcome.NOT_FOUND, 0, issuedAt = 2000)))
    }
}
