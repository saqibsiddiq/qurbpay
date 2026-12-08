package qurbpay.payment

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Parsed details are unverified and suitable only for local review. */
@ConsistentCopyVisibility
data class UpiDraft internal constructor(
    val payeeVpa: String,
    val payeeName: String?,
    val amountPaise: Long?,
    val reference: String?,
    val note: String?,
    val merchantCategory: String?,
)

enum class DraftError {
    MALFORMED_URI,
    UNSUPPORTED_URI,
    MALFORMED_PARAMETER,
    DUPLICATE_PARAMETER,
    UNSUPPORTED_PARAMETER,
    INVALID_PAYEE,
    INVALID_AMOUNT,
    UNSUPPORTED_CURRENCY,
}

sealed interface DraftResult {
    data class Accepted(val draft: UpiDraft) : DraftResult
    data class Rejected(val error: DraftError) : DraftResult
}

object UpiDraftParser {
    private const val MAX_URI_LENGTH = 4096
    private val keyPattern = Regex("[a-z][a-z0-9]{0,15}")
    private val vpaPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}@[A-Za-z0-9][A-Za-z0-9.-]{0,62}")
    private val amountPattern = Regex("[0-9]{1,17}(?:\\.[0-9]{1,2})?")
    private val categoryPattern = Regex("[0-9]{4}")
    private val supportedFields = setOf("pa", "pn", "am", "cu", "tr", "tn", "mc")

    fun parse(raw: String): DraftResult {
        if (raw.isEmpty() || raw.length > MAX_URI_LENGTH || raw.hasUnsafeText()) {
            return rejected(DraftError.MALFORMED_URI)
        }
        val uri = try {
            URI(raw)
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
        val fields = mutableMapOf<String, String>()
        for (field in rawQuery.split('&')) {
            val separator = field.indexOf('=')
            if (separator <= 0) return rejected(DraftError.MALFORMED_PARAMETER)
            val key = decode(field.substring(0, separator))
            val value = decode(field.substring(separator + 1))
            if (!keyPattern.matches(key) || value.hasUnsafeText()) {
                return rejected(DraftError.MALFORMED_PARAMETER)
            }
            if (fields.put(key, value) != null) return rejected(DraftError.DUPLICATE_PARAMETER)
        }
        if (!supportedFields.containsAll(fields.keys)) return rejected(DraftError.UNSUPPORTED_PARAMETER)
        if (fields["cu"]?.let { it != "INR" } == true) return rejected(DraftError.UNSUPPORTED_CURRENCY)
        if (fields["mc"]?.let { !categoryPattern.matches(it) } == true) {
            return rejected(DraftError.MALFORMED_PARAMETER)
        }

        val payee = fields["pa"]?.takeIf(::isValidVpa) ?: return rejected(DraftError.INVALID_PAYEE)
        val amount = fields["am"]?.let { parseAmountPaise(it) ?: return rejected(DraftError.INVALID_AMOUNT) }
        return DraftResult.Accepted(
            UpiDraft(payee, fields["pn"], amount, fields["tr"], fields["tn"], fields["mc"]),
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

    private fun String.hasUnsafeText(): Boolean = codePoints().anyMatch { point ->
        val type = Character.getType(point)
        Character.isISOControl(point) || point == 0xFFFD ||
            type == Character.FORMAT.toInt() || type == Character.SURROGATE.toInt() ||
            type == Character.LINE_SEPARATOR.toInt() || type == Character.PARAGRAPH_SEPARATOR.toInt()
    }

    private fun rejected(error: DraftError): DraftResult = DraftResult.Rejected(error)
}
