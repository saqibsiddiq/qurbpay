package qurbpay.simulation

import java.io.File
import java.util.UUID
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCodecTest {
    private data class Vector(val key: ByteArray, val nonce: ByteArray, val plaintext: ByteArray, val text: String)

    private val vectors: Map<String, Vector> = Regex(
        """"Name": "(\w+)",\s*"Key": "(\w+)",\s*"Nonce": "(\w+)",\s*"Plaintext": "(\w+)",\s*"Text": "([\w:-]+)"""",
    ).findAll(File(System.getProperty("vectors")).readText()).associate {
        val (name, key, nonce, plaintext, text) = it.destructured
        name to Vector(key.bytes(), nonce.bytes(), plaintext.bytes(), text)
    }

    private val pay = vectors.getValue("pay")
    private val status = vectors.getValue("status")
    private val result = vectors.getValue("result")
    private val codec = codec()

    private fun String.bytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun codec(deviceId: Long = 7, toPhone: ByteArray = result.key) =
        PhoneCodec(deviceId, SecretKeySpec(pay.key, "AES"), SecretKeySpec(toPhone, "AES"))

    private val txn = UUID.fromString("01020300-0000-0000-0000-000000000000")
    private val payRequest = PayRequest(txn, 1_800_000_000, 600, 1050, "shop@sandbox")

    @Test
    fun requestsMatchTheBanksSamples() {
        assertArrayEquals(pay.plaintext, codec.encode(payRequest))
        assertEquals(pay.text, codec.seal(pay.plaintext, pay.nonce).text)
        val statusRequest = StatusRequest(txn, 1_800_000_000, 60)
        assertArrayEquals(status.plaintext, codec.encode(statusRequest))
        assertEquals(status.text, codec.seal(status.plaintext, status.nonce).text)
    }

    @Test
    fun bankSampleIsReadCorrectly() {
        assertEquals(
            BankResult(
                txn, "000102030405060708090a0b", BankOutcome.SUCCESS, BankReason.NONE, 1050, 1, 1_800_000_005,
            ),
            codec.open(result.text),
        )
    }

    @Test
    fun everyAlteredCharacterIsRejected() {
        val alphabet = ('A'..'Z') + ('a'..'z') + ('0'..'9') + listOf('-', '_', ':', '=', '+', '/', ' ', '\n', 'é')
        for (i in result.text.indices) {
            for (c in alphabet) {
                if (c == result.text[i]) continue
                assertNull("position $i to $c", codec.open(result.text.replaceRange(i, i + 1, c.toString())))
            }
            assertNull("cut at $i", codec.open(result.text.take(i)))
        }
        for (extra in listOf("=", "==", "A", "\n", " ")) assertNull(codec.open(result.text + extra))
    }

    @Test
    fun messagesForOthersAreRejected() {
        assertNull("other device", codec(deviceId = 8).open(result.text))
        assertNull("other key", codec(toPhone = pay.key).open(result.text))
        assertNull("own request sent back", codec(toPhone = pay.key).open(pay.text))
    }

    @Test
    fun eachMessageUsesANewNonce() {
        assertNotEquals(codec.seal(payRequest).nonce, codec.seal(payRequest).nonce)
    }

    @Test
    fun longestPaymentFitsInOneSms() {
        val longest = payRequest.copy(payee = "a".repeat(47) + "@sandbox", amountPaise = 0xFFFF_FFFF)
        assertEquals(159, codec(deviceId = 0xFFFF_FFFF).seal(longest).text.length)
    }

    @Test
    fun unsafeRequestsCannotBeBuilt() {
        val changes = listOf<(PayRequest) -> PayRequest>(
            { it.copy(payee = "someone@realbank") },
            { it.copy(payee = "Shop@sandbox") },
            { it.copy(payee = "a".repeat(48) + "@sandbox") },
            { it.copy(amountPaise = 0) },
            { it.copy(amountPaise = 0x1_0000_0000) },
            { it.copy(ttlSeconds = 0) },
            { it.copy(ttlSeconds = 3601) },
        )
        for (change in changes) assertThrows(IllegalArgumentException::class.java) { change(payRequest) }
        assertTrue(isSandboxPayee("shop@sandbox"))
    }
}
