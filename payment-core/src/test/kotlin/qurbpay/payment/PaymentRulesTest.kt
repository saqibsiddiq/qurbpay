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

    @Test
    fun ussdIsOfferedOnlyWhenTheMenuCanCarryThePayment() {
        assertNull(UssdBanking.blocker(draft("&pn=Shop&mc=5411"), 5_000_00))
        assertEquals(UssdBlocker.OVER_LIMIT, UssdBanking.blocker(draft(), 5_000_01))
        assertEquals(UssdBlocker.HAS_REFERENCE, UssdBanking.blocker(draft("&tr=ORDER1"), 100))
    }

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
