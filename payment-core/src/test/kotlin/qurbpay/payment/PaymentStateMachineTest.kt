package qurbpay.payment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import qurbpay.payment.EvidenceSource.APP
import qurbpay.payment.EvidenceSource.PAYMENT_AUTHORITY
import qurbpay.payment.PaymentState.AWAITING_AUTHORIZATION
import qurbpay.payment.PaymentState.CANCELLED
import qurbpay.payment.PaymentState.CREATED
import qurbpay.payment.PaymentState.FAILED
import qurbpay.payment.PaymentState.PENDING
import qurbpay.payment.PaymentState.REVERSED
import qurbpay.payment.PaymentState.SUBMITTED
import qurbpay.payment.PaymentState.SUCCESS
import qurbpay.payment.PaymentState.UNKNOWN

class PaymentStateMachineTest {
    /** Copied by hand from docs/TRANSACTION_LIFECYCLE.md so that code and document cannot drift apart silently. */
    private val documented = mapOf(
        CREATED to setOf(AWAITING_AUTHORIZATION, CANCELLED),
        AWAITING_AUTHORIZATION to setOf(SUBMITTED, UNKNOWN, CANCELLED, FAILED),
        SUBMITTED to setOf(PENDING, UNKNOWN, SUCCESS, FAILED, REVERSED),
        PENDING to setOf(UNKNOWN, SUCCESS, FAILED, REVERSED),
        UNKNOWN to setOf(SUBMITTED, PENDING, SUCCESS, FAILED, REVERSED),
        SUCCESS to setOf(REVERSED),
        FAILED to emptySet(),
        REVERSED to emptySet(),
        CANCELLED to emptySet(),
    )

    @Test
    fun everyPairMatchesTheDocumentedTable() {
        for (from in PaymentState.entries) for (to in PaymentState.entries) {
            val allowed = EvidenceSource.entries.any { PaymentStateMachine.canMove(from, to, it) }
            assertEquals("$from to $to", to in documented.getValue(from), allowed)
        }
    }

    @Test
    fun theAppAloneCanNeverClaimThatMoneyMoved() {
        for (from in PaymentState.entries) for (to in listOf(SUBMITTED, PENDING, SUCCESS, REVERSED)) {
            assertFalse("$from to $to", PaymentStateMachine.canMove(from, to, APP))
        }
    }

    @Test
    fun theAppCannotResolveAnUnknownOutcome() {
        for (to in PaymentState.entries) assertFalse("$to", PaymentStateMachine.canMove(UNKNOWN, to, APP))
        assertTrue(PaymentStateMachine.canMove(UNKNOWN, SUCCESS, PAYMENT_AUTHORITY))
    }
}
