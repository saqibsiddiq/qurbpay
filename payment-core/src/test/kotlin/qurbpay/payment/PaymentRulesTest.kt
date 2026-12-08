package qurbpay.payment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentRulesTest {
    private fun draft(query: String = "") =
        (UpiDraftParser.parse("upi://pay?pa=fixture@sandbox$query") as DraftResult.Accepted).draft

    @Test
    fun fixedAmountCannotBeOverridden() =
        assertEquals(AmountCheck.Valid(1000), draft("&am=10").checkAmount("1"))

    @Test
    fun enteredAmountIsValidated() {
        assertEquals(AmountCheck.Valid(1250), draft().checkAmount(" 12.5 "))
        for (bad in listOf("", "0", "abc", "1,000", "1.234", "-5")) {
            assertEquals(bad, AmountCheck.Invalid(AmountError.INVALID), draft().checkAmount(bad))
        }
        assertEquals(AmountCheck.Invalid(AmountError.BELOW_MINIMUM), draft("&mam=20").checkAmount("19.99"))
        assertEquals(AmountCheck.Valid(2000), draft("&mam=20").checkAmount("20"))
    }

    private fun options(
        draft: UpiDraft,
        paise: Long = 100,
        upiApp: Boolean? = true,
        internet: Boolean = true,
    ) = ChannelRules.options(draft, paise, upiApp, internet).map { it.channel to it.blocker }

    @Test
    fun internetDecidesWhichChannelComesFirst() {
        assertEquals(listOf(Channel.UPI_APP to null, Channel.USSD to null), options(draft()))
        assertEquals(listOf(Channel.USSD to null, Channel.UPI_APP to null), options(draft(), internet = false))
    }

    @Test
    fun blockedChannelsComeLastWithAReason() {
        val reference = Channel.USSD to Blocker.REFERENCE_NOT_SUPPORTED
        assertEquals(listOf(Channel.UPI_APP to null, reference), options(draft("&tr=ORDER1"), internet = false))
        assertEquals(Channel.USSD to Blocker.OVER_USSD_LIMIT, options(draft(), paise = 5_000_01).last())
        assertEquals(Channel.USSD to null, options(draft(), paise = 5_000_00).last())
        assertEquals(
            listOf(Channel.USSD to null, Channel.UPI_APP to Blocker.NO_UPI_APP),
            options(draft(), upiApp = false),
        )
        val typed = checkNotNull(UpiDraftParser.fromVpa("fixture@sandbox"))
        assertEquals(listOf(Channel.USSD to null, Channel.UPI_APP to Blocker.NOT_SCANNED), options(typed))
    }

    @Test
    fun buildWithoutUpiAppHandoffNeverOffersIt() =
        assertEquals(listOf(Channel.USSD to null), options(draft(), upiApp = null))

    @Test
    fun typedUpiIdIsTrimmedAndChecked() {
        assertEquals("fixture@sandbox", UpiDraftParser.fromVpa(" fixture@sandbox ")?.payeeVpa)
        assertNull(UpiDraftParser.fromVpa("fixture"))
        assertNull(UpiDraftParser.fromVpa("fixture@sand box"))
        assertNull(UpiDraftParser.fromVpa(""))
    }

    @Test
    fun onlyMobileNumbersAreMasked() {
        val cases = mapOf(
            "9000000001@sandbox" to "••••••0001@sandbox",
            "919000000001@sandbox" to "••••••0001@sandbox",
            "+919000000001" to "••••••0001",
            "9000000001-2@sandbox" to "••••••0001-2@sandbox",
            "shop.9000000001@sandbox" to "shop.••••••0001@sandbox",
            "fixture@sandbox" to "fixture@sandbox",
            "shopqr281005050101@sandbox" to "shopqr281005050101@sandbox",
            "1234567890@sandbox" to "1234567890@sandbox",
        )
        for ((input, expected) in cases) assertEquals(expected, maskMobileNumbers(input))
    }

    @Test
    fun attemptStaysUnresolvedUntilSomeoneSaysWhatHappened() {
        val attempt = PaymentAttempt("1", Channel.USSD, "fixture@sandbox", null, 100, PaymentState.UNKNOWN, 0, null)
        assertTrue(attempt.isUnresolved)
        assertTrue(attempt.copy(state = PaymentState.AWAITING_AUTHORIZATION).isUnresolved)
        assertFalse(attempt.copy(userReport = UserReport.SAYS_NOT_PAID).isUnresolved)
        assertFalse(attempt.copy(state = PaymentState.FAILED).isUnresolved)
    }
}
