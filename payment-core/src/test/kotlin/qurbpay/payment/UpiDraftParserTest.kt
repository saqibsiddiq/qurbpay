package qurbpay.payment

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiDraftParserTest {
    private val base = "upi://pay?pa=fixture%40sandbox"

    private fun accepted(uri: String): UpiDraft {
        val result = UpiDraftParser.parse(uri)
        assertTrue("expected acceptance of $uri but got $result", result is DraftResult.Accepted)
        return (result as DraftResult.Accepted).draft
    }

    private fun UpiDraft.details() = copy(scannedCode = null)

    private fun assertRejected(expected: DraftError, uri: String) =
        assertEquals(uri, DraftResult.Rejected(expected), UpiDraftParser.parse(uri))

    @Test
    fun staticQrLeavesAmountOpen() {
        val draft = accepted(base)
        assertEquals("fixture@sandbox", draft.payeeVpa)
        assertNull(draft.amountPaise)
        assertFalse(draft.hasUncheckedSignature)
    }

    @Test
    fun dynamicQrIsDecodedExactlyOnce() {
        val draft = accepted(
            "$base&pn=%E0%A4%A6%E0%A5%81%E0%A4%95%E0%A4%BE%E0%A4%A8+Fixture&am=12.30&cu=INR&tr=ord%26er%3D1&tn=x%2520&mc=1234",
        )
        assertEquals(1230L, draft.amountPaise)
        assertEquals("दुकान+Fixture", draft.payeeName)
        assertEquals("ord&er=1", draft.reference)
        assertEquals("x%20", draft.note)
        assertEquals("1234", draft.merchantCategory)
    }

    @Test
    fun signedMerchantQrIsReadWithoutTrustingTheSignature() {
        val draft = accepted(
            "$base&pn=Test Shop&mc=5411&tid=T1&tr=R1&am=10&mam=null&cu=INR&url=https://example.invalid/a" +
                "&mode=02&&orgid=000000&purpose=00&mid=1&msid=2&mtid=3&qrMedium=04&sign=ab+c/d==",
        )
        assertEquals("Test Shop", draft.payeeName)
        assertEquals(1000L, draft.amountPaise)
        assertNull(draft.minimumPaise)
        assertTrue(draft.hasUncheckedSignature)
        assertFalse("link must not reach logs", draft.toString().contains("example.invalid"))
    }

    @Test
    fun scannedTextIsKeptExactly() {
        val raw = "UPI://pay?pa=fixture%40sandbox&pn=Test Shop+दुकान&&mode=02&sign=ab+c/d=="
        assertEquals(raw, accepted(raw).scannedCode?.text)
        assertNull(UpiDraftParser.fromVpa("fixture@sandbox")?.scannedCode)
    }

    @Test
    fun emptyAndNullOptionalFieldsAreAbsent() {
        for (value in listOf("", "null", "Null", "%20")) {
            val draft = accepted("$base&pn=$value&am=$value&mam=$value&cu=$value&tr=$value&tn=$value&mc=$value&sign=$value")
            assertEquals(accepted(base).details(), draft.details())
        }
        assertEquals(accepted(base).details(), accepted("$base&").details())
        assertEquals(accepted(base).details(), accepted("$base&mam=0.00").details())
    }

    @Test
    fun minimumAmountIsKeptAndChecked() {
        assertEquals(500L, accepted("$base&mam=5").minimumPaise)
        assertEquals(500L, accepted("$base&am=5&mam=5").minimumPaise)
        assertRejected(DraftError.INVALID_AMOUNT, "$base&am=4.99&mam=5")
        assertRejected(DraftError.INVALID_AMOUNT, "$base&mam=abc")
    }

    @Test
    fun joinersAreAllowedOnlyWhereAScriptNeedsThem() {
        assertEquals("क्‍ष", accepted("$base&pn=%E0%A4%95%E0%A5%8D%E2%80%8D%E0%A4%B7").payeeName)
        assertEquals("क्‍ष", accepted("$base&pn=क्‍ष").payeeName)
        assertRejected(DraftError.MALFORMED_PARAMETER, "$base&pn=ab%E2%80%8Dcd")
        assertRejected(DraftError.MALFORMED_PARAMETER, "$base&pn=%E2%80%8D")
        assertRejected(DraftError.MALFORMED_PARAMETER, "$base&pn=%E0%A4%95%E2%80%8D%E2%80%8D")
        assertRejected(DraftError.MALFORMED_PARAMETER, "$base&tr=%E0%A4%95%E2%80%8D")
    }

    @Test
    fun hostileOrUnsupportedLinksAreRejected() {
        val cases = listOf(
            "" to DraftError.MALFORMED_URI,
            "$base&tn=%GG" to DraftError.MALFORMED_URI,
            "$base&tn=" + "x".repeat(4096) to DraftError.MALFORMED_URI,
            "$base\n" to DraftError.MALFORMED_URI,
            "$base&pn=‮abc" to DraftError.MALFORMED_URI,
            "https://pay?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
            "upi://mandate?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
            "upi://pay@other?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
            "upi://pay:44?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
            "upi://pay/path?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
            "$base#section" to DraftError.UNSUPPORTED_URI,
            "upi://pay" to DraftError.INVALID_PAYEE,
            "upi://pay?pa=" to DraftError.INVALID_PAYEE,
            "upi://pay?pa=null" to DraftError.INVALID_PAYEE,
            "upi://pay?pa=fixture@sandbox " to DraftError.INVALID_PAYEE,
            "upi://pay?pa=x%2540sandbox" to DraftError.INVALID_PAYEE,
            "$base&pa=other@sandbox" to DraftError.DUPLICATE_PARAMETER,
            "$base&p%61=other@sandbox" to DraftError.DUPLICATE_PARAMETER,
            "$base&PA=other@sandbox" to DraftError.DUPLICATE_PARAMETER,
            "$base&am=&am=2" to DraftError.DUPLICATE_PARAMETER,
            "$base&AM=2" to DraftError.MALFORMED_PARAMETER,
            "$base&pn" to DraftError.MALFORMED_PARAMETER,
            "$base&=x" to DraftError.MALFORMED_PARAMETER,
            "$base&pn=%C0%AF" to DraftError.MALFORMED_PARAMETER,
            "$base&pn=%00" to DraftError.MALFORMED_PARAMETER,
            "$base&pn=%E2%80%AE" to DraftError.MALFORMED_PARAMETER,
            "$base&pn=%E2%80%A8" to DraftError.MALFORMED_PARAMETER,
            "$base&other=%00" to DraftError.MALFORMED_PARAMETER,
            "$base&mc=12" to DraftError.MALFORMED_PARAMETER,
            "$base&cu=USD" to DraftError.UNSUPPORTED_CURRENCY,
            "$base&am=1.001" to DraftError.INVALID_AMOUNT,
            "$base&am=0" to DraftError.INVALID_AMOUNT,
        )
        for ((uri, error) in cases) assertRejected(error, uri)
    }

    @Test
    fun amountsAreExactPaise() {
        val cases = listOf(
            "0.01" to 1L,
            "1.2" to 120L,
            "00012" to 1200L,
            "92233720368547758.07" to Long.MAX_VALUE,
            "92233720368547758.08" to null,
            "92233720368547759" to null,
            "0" to null,
            "1e2" to null,
            "1." to null,
            ".1" to null,
            "-1" to null,
            "+1" to null,
            "1,000" to null,
            "१" to null,
        )
        for ((input, paise) in cases) assertEquals(input, paise, UpiDraftParser.parseAmountPaise(input))
    }

    @Test
    fun manualVpaIsStrict() {
        assertTrue(UpiDraftParser.isValidVpa("fixture@sandbox"))
        assertFalse(UpiDraftParser.isValidVpa("fixture@sandbox "))
        assertFalse(UpiDraftParser.isValidVpa("fixture"))
    }

    @Test
    fun randomInputNeverThrowsOrYieldsAnInvalidDraft() {
        val random = Random(7)
        val pieces = listOf(
            "&", "=", "%", "%20", "%2", "+", "#", "pa", "pn=", "am=", "mam=", "cu=INR", "sign=", "null", "x@y",
            "1", "0", ".", " ", "é", "क", "‍", "‮", "\uD800", "😀", "upi://pay?", "[", "\"",
        )
        var acceptedCount = 0
        repeat(200_000) {
            val uri = (if (it % 4 == 0) "" else "$base&pn=a") +
                (0 until random.nextInt(8)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            val result = UpiDraftParser.parse(uri)
            if (result is DraftResult.Accepted) {
                acceptedCount++
                assertTrue(UpiDraftParser.isValidVpa(result.draft.payeeVpa))
                assertTrue((result.draft.amountPaise ?: 1) > 0)
            }
        }
        assertTrue("fuzzing should also reach accepted inputs, reached $acceptedCount", acceptedCount > 10_000)
    }
}
