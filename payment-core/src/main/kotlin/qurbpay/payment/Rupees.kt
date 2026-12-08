package qurbpay.payment

/** Formats paise with Indian digit grouping, for example ₹1,23,456.70. */
fun formatRupees(paise: Long): String {
    require(paise >= 0) { "amount must not be negative" }
    val rupees = (paise / 100).toString()
    val head = rupees.dropLast(3)
    val grouped = if (head.isEmpty()) {
        rupees
    } else {
        head.reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
    }
    return "₹$grouped.${(paise % 100).toString().padStart(2, '0')}"
}
