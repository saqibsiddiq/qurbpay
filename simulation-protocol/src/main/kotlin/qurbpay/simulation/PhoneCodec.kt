package qurbpay.simulation

import java.nio.ByteBuffer
import java.security.Key
import java.util.Base64
import java.util.UUID
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.spec.GCMParameterSpec

/** Asks the simulated bank to move synthetic money once. Times are Unix seconds. */
data class PayRequest(
    val txn: UUID,
    val issuedAt: Long,
    val ttlSeconds: Int,
    val amountPaise: Long,
    val payee: String,
) {
    val expiresAt: Long get() = issuedAt + ttlSeconds

    init {
        require(amountPaise in 1..MAX_UINT32) { "amount out of range" }
        require(isSandboxPayee(payee)) { "payee must be a sandbox address" }
        requireTimes(issuedAt, ttlSeconds)
    }
}

/** Asks what happened to an earlier payment. It never moves money. */
data class StatusRequest(val txn: UUID, val issuedAt: Long, val ttlSeconds: Int) {
    init {
        requireTimes(issuedAt, ttlSeconds)
    }
}

enum class BankOutcome(internal val code: Int) { SUCCESS(1), FAILED(2), REVERSED(3), NOT_FOUND(4), CONFLICT(5) }

enum class BankReason(internal val code: Int) {
    NONE(0),
    EXPIRED(1),
    CLOCK_AHEAD(2),
    INVALID_PAYEE(3),
    INSUFFICIENT_BALANCE(4),
    LIMIT_EXCEEDED(5),
}

data class BankResult(
    val txn: UUID,
    /** Nonce of the message being answered, in hexadecimal. */
    val inReplyTo: String,
    val outcome: BankOutcome,
    val reason: BankReason,
    val amountPaise: Long,
    val version: Long,
    val issuedAt: Long,
)

data class SealedMessage(val text: String, val nonce: String)

/**
 * The phone's side of the protocol in docs/SIMULATOR.md, for synthetic money only.
 *
 * Works with Android Keystore keys, which never reveal their bytes and choose each nonce themselves.
 */
class PhoneCodec(private val deviceId: Long, private val toBankKey: Key, private val toPhoneKey: Key) {
    init {
        require(deviceId in 0..MAX_UINT32) { "device ID out of range" }
    }

    fun seal(request: PayRequest): SealedMessage = seal(encode(request), nonce = null)

    fun seal(request: StatusRequest): SealedMessage = seal(encode(request), nonce = null)

    internal fun encode(request: PayRequest): ByteArray {
        val payee = request.payee.toByteArray(Charsets.US_ASCII)
        return ByteBuffer.allocate(27 + payee.size)
            .put(1).put(request.txn)
            .putInt(request.issuedAt.toInt()).putShort(request.ttlSeconds.toShort())
            .putInt(request.amountPaise.toInt()).put(payee)
            .array()
    }

    internal fun encode(request: StatusRequest): ByteArray = ByteBuffer.allocate(23)
        .put(2).put(request.txn)
        .putInt(request.issuedAt.toInt()).putShort(request.ttlSeconds.toShort())
        .array()

    /** Only tests pass a [nonce]. Reusing one would break the encryption. */
    internal fun seal(plaintext: ByteArray, nonce: ByteArray?): SealedMessage {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        if (nonce == null) {
            cipher.init(Cipher.ENCRYPT_MODE, toBankKey)
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, toBankKey, GCMParameterSpec(TAG_BITS, nonce))
        }
        val usedNonce = cipher.iv
        check(usedNonce.size == NONCE_SIZE) { "unexpected nonce size" }
        cipher.updateAAD(additionalData(TO_BANK))
        val ciphertext = cipher.doFinal(plaintext)
        val raw = ByteBuffer.allocate(HEADER_SIZE + ciphertext.size)
            .putInt(deviceId.toInt()).put(usedNonce).put(ciphertext)
            .array()
        val text = PREFIX + encoder.encodeToString(raw)
        check(text.length <= MAX_CHARS) { "message does not fit in one SMS" }
        return SealedMessage(text, usedNonce.toHex())
    }

    /** Returns null unless the simulated bank sent exactly this text to this device. */
    fun open(text: String): BankResult? {
        if (text.length > MAX_CHARS || !text.startsWith(PREFIX)) return null
        val body = text.removePrefix(PREFIX)
        val raw = try {
            Base64.getUrlDecoder().decode(body)
        } catch (_: IllegalArgumentException) {
            return null
        }
        // Java ignores stray bits and padding. Insist on the one correct spelling.
        if (encoder.encodeToString(raw) != body || raw.size <= HEADER_SIZE) return null
        val input = ByteBuffer.wrap(raw)
        if (input.getInt().toUInt32() != deviceId) return null
        val nonce = ByteArray(NONCE_SIZE).also(input::get)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, toPhoneKey, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(additionalData(TO_PHONE))
        val plaintext = try {
            cipher.doFinal(raw, HEADER_SIZE, raw.size - HEADER_SIZE)
        } catch (_: BadPaddingException) {
            return null // Includes a wrong authentication tag.
        } catch (_: IllegalBlockSizeException) {
            return null // Some Keystore versions report a wrong tag or length this way.
        }
        return decode(plaintext)
    }

    private fun decode(plaintext: ByteArray): BankResult? {
        if (plaintext.size != 43 || plaintext[0].toInt() != 3) return null
        val fields = ByteBuffer.wrap(plaintext, 1, 42)
        val txn = UUID(fields.getLong(), fields.getLong())
        val inReplyTo = ByteArray(NONCE_SIZE).also(fields::get).toHex()
        val outcomeCode = fields.get().toInt()
        val reasonCode = fields.get().toInt()
        return BankResult(
            txn = txn,
            inReplyTo = inReplyTo,
            outcome = BankOutcome.entries.find { it.code == outcomeCode } ?: return null,
            reason = BankReason.entries.find { it.code == reasonCode } ?: return null,
            amountPaise = fields.getInt().toUInt32(),
            version = fields.getInt().toUInt32(),
            issuedAt = fields.getInt().toUInt32(),
        )
    }

    private fun additionalData(direction: Byte): ByteArray {
        val prefix = PREFIX.toByteArray(Charsets.US_ASCII)
        return ByteBuffer.allocate(prefix.size + 5).put(prefix).put(direction).putInt(deviceId.toInt()).array()
    }

    companion object {
        const val MAX_CHARS = 160
        private const val PREFIX = "QPSIM1:"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val NONCE_SIZE = 12
        private const val HEADER_SIZE = 4 + NONCE_SIZE
        private const val TO_BANK: Byte = 1
        private const val TO_PHONE: Byte = 2
        private val encoder = Base64.getUrlEncoder().withoutPadding()
    }
}

private const val MAX_UINT32 = 0xFFFF_FFFFL
private const val MAX_TTL_SECONDS = 3600
private const val MAX_PAYEE_LENGTH = 55
private val payeePattern = Regex("[a-z0-9][a-z0-9._-]*@sandbox")

/** Only made-up addresses can be used in the simulation. */
fun isSandboxPayee(payee: String): Boolean = payee.length <= MAX_PAYEE_LENGTH && payeePattern.matches(payee)

private fun requireTimes(issuedAt: Long, ttlSeconds: Int) {
    require(issuedAt in 0..MAX_UINT32) { "time out of range" }
    require(ttlSeconds in 1..MAX_TTL_SECONDS) { "lifetime out of range" }
}

private fun ByteBuffer.put(id: UUID): ByteBuffer = putLong(id.mostSignificantBits).putLong(id.leastSignificantBits)

private fun Int.toUInt32(): Long = toLong() and MAX_UINT32

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
