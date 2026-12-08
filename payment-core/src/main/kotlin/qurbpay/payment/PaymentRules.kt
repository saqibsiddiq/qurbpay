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

enum class Blocker {
    /** The shop matches payments by a reference that cannot be typed into the bank menu. */
    REFERENCE_NOT_SUPPORTED,
    OVER_USSD_LIMIT,

    /** Other apps accept a scanned code. A typed UPI ID can be typed there directly. */
    NOT_SCANNED,
    NO_UPI_APP,
}

data class ChannelOption(val channel: Channel, val blocker: Blocker?)

object ChannelRules {
    /** The bank menu reached by dialling this is operated by the user. */
    const val USSD_CODE = "*99#"

    /** Limit per payment stated in bank and NPCI FAQs. */
    const val USSD_LIMIT_PAISE = 5_000_00L

    /**
     * Lists channels with the most suitable first. This only orders choices for a payment that has not started.
     * Nothing may move a started payment to another channel.
     *
     * @param upiAppAvailable null if this build does not offer the channel
     */
    fun options(
        draft: UpiDraft,
        amountPaise: Long,
        upiAppAvailable: Boolean?,
        hasInternet: Boolean,
    ): List<ChannelOption> {
        val ussd = ChannelOption(
            Channel.USSD,
            when {
                draft.reference != null -> Blocker.REFERENCE_NOT_SUPPORTED
                amountPaise > USSD_LIMIT_PAISE -> Blocker.OVER_USSD_LIMIT
                else -> null
            },
        )
        if (upiAppAvailable == null) return listOf(ussd)
        val upiApp = ChannelOption(
            Channel.UPI_APP,
            when {
                draft.scannedCode == null -> Blocker.NOT_SCANNED
                !upiAppAvailable -> Blocker.NO_UPI_APP
                else -> null
            },
        )
        val preferred = if (hasInternet) listOf(upiApp, ussd) else listOf(ussd, upiApp)
        return preferred.sortedBy { it.blocker != null }
    }
}

private val mobileNumberStart = Regex("(?<![0-9A-Za-z])(?:\\+?91|0)?[6-9][0-9]{5}(?=[0-9]{4}(?![0-9]))")

/** Hides all but the last four digits of Indian mobile numbers, including those used as UPI IDs. */
fun maskMobileNumbers(text: String): String = mobileNumberStart.replace(text, "••••••")
