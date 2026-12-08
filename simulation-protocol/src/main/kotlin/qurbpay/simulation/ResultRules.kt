package qurbpay.simulation

import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState
import qurbpay.payment.PaymentStateMachine

/** What the phone knows about one simulated payment. */
data class PaymentKnowledge(
    val amountPaise: Long,
    val expiresAt: Long,
    val state: PaymentState,
    /** Version of the last accepted result, or zero. */
    val version: Long,
)

sealed interface Verdict {
    data object Ignore : Verdict

    data class Settle(val state: PaymentState, val version: Long) : Verdict

    /** The bank contradicts an outcome already shown as final. This needs a person to look at it. */
    data object Contradiction : Verdict
}

/**
 * Decides what an authentic [result] for this payment means.
 *
 * The simulated bank counts as the payment authority here, for synthetic money only.
 */
fun judge(payment: PaymentKnowledge, result: BankResult): Verdict {
    val next = when (result.outcome) {
        BankOutcome.SUCCESS -> PaymentState.SUCCESS
        BankOutcome.FAILED -> PaymentState.FAILED
        BankOutcome.REVERSED -> PaymentState.REVERSED
        // Says only that the ID belongs to some other request.
        BankOutcome.CONFLICT -> return Verdict.Ignore
        BankOutcome.NOT_FOUND -> {
            // Until the payment expires, its SMS may still arrive and succeed.
            val isFinal = result.issuedAt > payment.expiresAt
            if (!isFinal || payment.state == PaymentState.FAILED) return Verdict.Ignore
            return if (payment.state == PaymentState.UNKNOWN) {
                Verdict.Settle(PaymentState.FAILED, payment.version)
            } else {
                Verdict.Contradiction
            }
        }
    }
    if (result.amountPaise != payment.amountPaise || result.version <= payment.version) return Verdict.Ignore
    return when {
        PaymentStateMachine.canMove(payment.state, next, EvidenceSource.PAYMENT_AUTHORITY) ->
            Verdict.Settle(next, result.version)
        // A recorded refusal agrees with having been told that the bank never saw the payment.
        payment.state == next -> Verdict.Ignore
        else -> Verdict.Contradiction
    }
}
