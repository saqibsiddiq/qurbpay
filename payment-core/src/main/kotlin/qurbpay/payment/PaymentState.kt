package qurbpay.payment

enum class PaymentState {
    CREATED,
    AWAITING_AUTHORIZATION,
    SUBMITTED,
    PENDING,
    SUCCESS,
    FAILED,
    UNKNOWN,
    REVERSED,
    CANCELLED,
}

/** Who vouches for a state change. */
enum class EvidenceSource {
    /** This app's own knowledge. It can never establish that money moved. */
    APP,

    /** An authenticated status from the bank or payment provider, matched to this attempt. */
    PAYMENT_AUTHORITY,
}

/** The only permitted state changes. See docs/TRANSACTION_LIFECYCLE.md. */
object PaymentStateMachine {
    private val outcomes =
        setOf(PaymentState.SUCCESS, PaymentState.FAILED, PaymentState.REVERSED)

    private val appMoves = mapOf(
        PaymentState.CREATED to setOf(PaymentState.AWAITING_AUTHORIZATION, PaymentState.CANCELLED),
        // FAILED here means the payment screen provably never opened.
        PaymentState.AWAITING_AUTHORIZATION to setOf(PaymentState.UNKNOWN, PaymentState.FAILED),
        PaymentState.SUBMITTED to setOf(PaymentState.UNKNOWN),
        PaymentState.PENDING to setOf(PaymentState.UNKNOWN),
    )

    private val authorityMoves = mapOf(
        PaymentState.AWAITING_AUTHORIZATION to
            setOf(PaymentState.SUBMITTED, PaymentState.UNKNOWN, PaymentState.CANCELLED, PaymentState.FAILED),
        PaymentState.SUBMITTED to outcomes + PaymentState.PENDING + PaymentState.UNKNOWN,
        PaymentState.PENDING to outcomes + PaymentState.UNKNOWN,
        PaymentState.UNKNOWN to outcomes + PaymentState.SUBMITTED + PaymentState.PENDING,
        PaymentState.SUCCESS to setOf(PaymentState.REVERSED),
    )

    fun canMove(from: PaymentState, to: PaymentState, source: EvidenceSource): Boolean {
        val moves = when (source) {
            EvidenceSource.APP -> appMoves
            EvidenceSource.PAYMENT_AUTHORITY -> authorityMoves
        }
        return to in moves[from].orEmpty()
    }
}
