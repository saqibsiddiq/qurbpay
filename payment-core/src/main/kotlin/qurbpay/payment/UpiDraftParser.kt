package qurbpay.payment

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** The exact text of a scanned code. Hidden from logs because it may hold a link or order details. */
class ScannedCode internal constructor(val text: String) {
    override fun equals(other: Any?) = other is ScannedCode && other.text == text
    override fun hashCode() = text.hashCode()
    override fun toString() = "ScannedCode"
}

/** Parsed details are unverified and suitable only for local review. */
@ConsistentCopyVisibility
data class UpiDraft internal constructor(
    val payeeVpa: String,
    val payeeName: String?,
    /** Fixed by the QR when present. */
    val amountPaise: Long?,
    val minimumPaise: Long?,
    val reference: String?,
    val note: String?,
    val merchantCategory: String?,
    /** The QR carries a signature. It has not been checked and says nothing about authenticity. */
    val hasUncheckedSignature: Boolean,
    /** Null if the UPI ID was typed. */
    val scannedCode: ScannedCode?,
)

enum class DraftError {
    MALFORMED_URI,
    UNSUPPORTED_URI,
    MALFORMED_PARAMETER,
    DUPLICATE_PARAMETER,
    INVALID_PAYEE,
    INVALID_AMOUNT,
    UNSUPPORTED_CURRENCY,
}

sealed interface DraftResult {
    data class Accepted(val draft: UpiDraft) : DraftResult
    data class Rejected(val error: DraftError) : DraftResult
}

/**
 * Reads `upi://pay` links as described by the NPCI linking specification 1.6 (draft).
 *
 * Fields this app does not use are checked for form and then dropped, because issuers add their own.
 * A link in the `url` field is never opened. It is kept only inside [ScannedCode], for another UPI app to read.
 */
object UpiDraftParser {
    private const val MAX_URI_LENGTH = 4096
    private val keyPattern = Regex("[A-Za-z][A-Za-z0-9_-]{0,31}")
    private val vpaPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}@[A-Za-z0-9][A-Za-z0-9.-]{0,62}")
    private val amountPattern = Regex("[0-9]{1,17}(?:\\.[0-9]{1,2})?")
    private val zeroPattern = Regex("0{1,17}(?:\\.0{1,2})?")
    private val categoryPattern = Regex("[0-9]{4}")
    private val usedFields = setOf("pa", "pn", "am", "mam", "cu", "tr", "tn", "mc", "sign")
    private val displayTextFields = setOf("pn", "tn")

    // Scripts whose correct spelling can need a zero-width joiner or non-joiner.
    private val joiningScripts = setOf(
        Character.UnicodeScript.ARABIC,
        Character.UnicodeScript.BENGALI,
        Character.UnicodeScript.DEVANAGARI,
        Character.UnicodeScript.GUJARATI,
        Character.UnicodeScript.GURMUKHI,
        Character.UnicodeScript.KANNADA,
        Character.UnicodeScript.MALAYALAM,
        Character.UnicodeScript.ORIYA,
        Character.UnicodeScript.TAMIL,
        Character.UnicodeScript.TELUGU,
    )

    fun parse(raw: String): DraftResult {
        if (raw.isEmpty() || raw.length > MAX_URI_LENGTH || raw.hasUnsafeText(allowJoiners = true)) {
            return rejected(DraftError.MALFORMED_URI)
        }
        val uri = try {
            // Printed QRs often leave spaces in names unencoded.
            URI(raw.replace(" ", "%20"))
        } catch (_: URISyntaxException) {
            return rejected(DraftError.MALFORMED_URI)
        }
        if (uri.scheme?.equals("upi", ignoreCase = true) != true ||
            uri.rawAuthority?.equals("pay", ignoreCase = true) != true ||
            !uri.rawPath.isNullOrEmpty() || uri.rawFragment != null
        ) {
            return rejected(DraftError.UNSUPPORTED_URI)
        }

        val rawQuery = uri.rawQuery ?: return rejected(DraftError.INVALID_PAYEE)
        val seen = mutableSetOf<String>()
        val fields = mutableMapOf<String, String>()
        for (field in rawQuery.split('&')) {
            // The specification's own examples contain "&&".
            if (field.isEmpty()) continue
            val separator = field.indexOf('=')
            if (separator <= 0) return rejected(DraftError.MALFORMED_PARAMETER)
            val key = decode(field.substring(0, separator))
            val value = decode(field.substring(separator + 1))
            if (!keyPattern.matches(key) || value.hasUnsafeText(allowJoiners = key in displayTextFields)) {
                return rejected(DraftError.MALFORMED_PARAMETER)
            }
            // Another app might read "PA" as "pa", so differently cased copies are ambiguous too.
            val canonicalKey = key.lowercase()
            if (!seen.add(canonicalKey)) return rejected(DraftError.DUPLICATE_PARAMETER)
            if (canonicalKey in usedFields) {
                if (key != canonicalKey) return rejected(DraftError.MALFORMED_PARAMETER)
                if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) fields[key] = value
            }
        }
        if (fields["cu"]?.let { it != "INR" } == true) return rejected(DraftError.UNSUPPORTED_CURRENCY)
        if (fields["mc"]?.let { !categoryPattern.matches(it) } == true) {
            return rejected(DraftError.MALFORMED_PARAMETER)
        }

        val payee = fields["pa"]?.takeIf(::isValidVpa) ?: return rejected(DraftError.INVALID_PAYEE)
        val amount = fields["am"]?.let { parseAmountPaise(it) ?: return rejected(DraftError.INVALID_AMOUNT) }
        val minimum = fields["mam"]?.takeUnless(zeroPattern::matches)
            ?.let { parseAmountPaise(it) ?: return rejected(DraftError.INVALID_AMOUNT) }
        if (amount != null && minimum != null && minimum > amount) return rejected(DraftError.INVALID_AMOUNT)
        return DraftResult.Accepted(
            UpiDraft(
                payeeVpa = payee,
                payeeName = fields["pn"],
                amountPaise = amount,
                minimumPaise = minimum,
                reference = fields["tr"],
                note = fields["tn"],
                merchantCategory = fields["mc"],
                hasUncheckedSignature = "sign" in fields,
                scannedCode = ScannedCode(raw),
            ),
        )
    }

    /** Starts a draft from a typed UPI ID. Keyboards often add a space at the end. */
    fun fromVpa(typed: String): UpiDraft? = typed.trim().takeIf(::isValidVpa)?.let {
        UpiDraft(
            payeeVpa = it,
            payeeName = null,
            amountPaise = null,
            minimumPaise = null,
            reference = null,
            note = null,
            merchantCategory = null,
            hasUncheckedSignature = false,
            scannedCode = null,
        )
    }

    fun isValidVpa(value: String): Boolean = value.length <= 192 && vpaPattern.matches(value)

    fun parseAmountPaise(value: String): Long? {
        if (value.length > 20 || !amountPattern.matches(value)) return null
        val rupees = value.substringBefore('.').toLong()
        val paise = value.substringAfter('.', "").padEnd(2, '0').toLong()
        if (rupees > (Long.MAX_VALUE - paise) / 100) return null
        return (rupees * 100 + paise).takeIf { it > 0 }
    }

    // A URI query is not HTML form data. Preserve literal plus signs and decode only once.
    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())

    private fun String.hasUnsafeText(allowJoiners: Boolean): Boolean {
        var previous = -1
        var index = 0
        while (index < length) {
            val point = codePointAt(index)
            val isJoiner = point == 0x200C || point == 0x200D
            val isExpectedJoiner = allowJoiners && isJoiner && previous >= 0 &&
                Character.UnicodeScript.of(previous) in joiningScripts
            if (!isExpectedJoiner && isUnsafe(point)) return true
            previous = point
            index += Character.charCount(point)
        }
        return false
    }

    private fun isUnsafe(point: Int): Boolean {
        val type = Character.getType(point)
        return Character.isISOControl(point) || point == 0xFFFD ||
            type == Character.FORMAT.toInt() || type == Character.SURROGATE.toInt() ||
            type == Character.LINE_SEPARATOR.toInt() || type == Character.PARAGRAPH_SEPARATOR.toInt()
    }

    private fun rejected(error: DraftError): DraftResult = DraftResult.Rejected(error)
}
