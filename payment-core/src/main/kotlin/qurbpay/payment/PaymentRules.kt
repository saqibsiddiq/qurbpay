package qurbpay.payment

enum class AmountError { INVALID, BELOW_MINIMUM }

sealed interface AmountCheck {
    data class Valid(val paise: Long) : AmountCheck
    data class Invalid(val error: AmountError) : AmountCheck
}

/** An amount fixed by the QR always wins over [entered]. */
fun UpiDraft.checkAmount(entered: String): AmountCheck {
    amountPaise?.let { return AmountCheck.Valid(it) }
    val paise = UpiDraftParser.parseAmountPaise(entered.trim()) ?: return AmountCheck.Invalid(AmountError.INVALID)
    if (minimumPaise != null && paise < minimumPaise) return AmountCheck.Invalid(AmountError.BELOW_MINIMUM)
    return AmountCheck.Valid(paise)
}

enum class UssdBlocker {
    /** The shop matches payments by a reference that cannot be typed into the bank menu. */
    HAS_REFERENCE,
    OVER_LIMIT,
}

/** The user-operated bank menu reached by dialling [CODE]. */
object UssdBanking {
    const val CODE = "*99#"

    /** Goes straight to the question for a UPI ID. Seen working on Airtel only, and not documented by NPCI. */
    const val UPI_ID_CODE = "*99*1*3#"

    /** Limit per payment stated in bank and NPCI FAQs. */
    const val LIMIT_PAISE = 5_000_00L

    fun blocker(draft: UpiDraft, amountPaise: Long): UssdBlocker? = when {
        draft.reference != null -> UssdBlocker.HAS_REFERENCE
        amountPaise > LIMIT_PAISE -> UssdBlocker.OVER_LIMIT
        else -> null
    }
}

private val mobileNumberStart = Regex("(?<![0-9A-Za-z])(?:\\+?91|0)?[6-9][0-9]{5}(?=[0-9]{4}(?![0-9]))")

/** Hides all but the last four digits of Indian mobile numbers, including those used as UPI IDs. */
fun maskMobileNumbers(text: String): String = mobileNumberStart.replace(text, "••••••")
