package qurbpay.payment

/** What the user says happened. It is a personal note and never changes the [PaymentState]. */
enum class UserReport { SAYS_PAID, SAYS_NOT_PAID }

/** How the user left QurbPay to pay. Stored by name, so existing names must not change. */
enum class Channel {
    USSD,

    /** Used by test builds of version 0.3.0 only. UPI rules bar this route for most payees. */
    UPI_APP,
}

data class PaymentAttempt(
    val id: String,
    val channel: Channel,
    val payeeVpa: String,
    val payeeName: String?,
    val amountPaise: Long,
    val state: PaymentState,
    val createdAtMillis: Long,
    val userReport: UserReport?,
) {
    /** Money may have moved and nobody has said otherwise, so repeating this payment risks paying twice. */
    val isUnresolved: Boolean
        get() = userReport == null && state in unresolvedStates

    private companion object {
        val unresolvedStates = setOf(
            PaymentState.AWAITING_AUTHORIZATION,
            PaymentState.SUBMITTED,
            PaymentState.PENDING,
            PaymentState.UNKNOWN,
        )
    }
}
