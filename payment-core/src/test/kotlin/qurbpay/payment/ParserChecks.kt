package qurbpay.payment

fun main() {
    var count = 0
    fun verify(condition: Boolean, label: String) {
        check(condition) { label }
        count++
    }

    val base = "upi://pay?pa=fixture%40sandbox"
    val static = UpiDraftParser.parse(base) as DraftResult.Accepted
    verify(static.draft.payeeVpa == "fixture@sandbox" && static.draft.amountPaise == null, "static QR")

    val dynamic = UpiDraftParser.parse(
        "$base&pn=%E0%A4%A6%E0%A5%81%E0%A4%95%E0%A4%BE%E0%A4%A8+Fixture&am=12.30&cu=INR&tr=ord%26er%3D1&tn=x%2520&mc=1234",
    ) as DraftResult.Accepted
    verify(dynamic.draft.amountPaise == 1230L, "exact dynamic amount")
    verify(dynamic.draft.payeeName == "दुकान+Fixture", "UTF-8 and literal plus")
    verify(dynamic.draft.reference == "ord&er=1", "encoded separators")
    verify(dynamic.draft.note == "x%20", "single decode")
    verify(dynamic.draft.merchantCategory == "1234", "merchant category")

    val failures = listOf(
        "" to DraftError.MALFORMED_URI,
        base + "&tn=%GG" to DraftError.MALFORMED_URI,
        base + "&tn=" + "x".repeat(4096) to DraftError.MALFORMED_URI,
        "https://pay?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
        "upi://pay@other?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
        "upi://pay:44?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
        "upi://pay/path?pa=fixture@sandbox" to DraftError.UNSUPPORTED_URI,
        "$base#section" to DraftError.UNSUPPORTED_URI,
        "upi://pay" to DraftError.INVALID_PAYEE,
        "upi://pay?pa=x%2540sandbox" to DraftError.INVALID_PAYEE,
        "$base&pa=other@sandbox" to DraftError.DUPLICATE_PARAMETER,
        "$base&p%61=other@sandbox" to DraftError.DUPLICATE_PARAMETER,
        "$base&am=1&am=2" to DraftError.DUPLICATE_PARAMETER,
        "$base&pn" to DraftError.MALFORMED_PARAMETER,
        "$base&" to DraftError.MALFORMED_PARAMETER,
        "$base&pn=%C0%AF" to DraftError.MALFORMED_PARAMETER,
        "$base&pn=%00" to DraftError.MALFORMED_PARAMETER,
        "$base&pn=%E2%80%AE" to DraftError.MALFORMED_PARAMETER,
        "$base&pn=%E2%80%A8" to DraftError.MALFORMED_PARAMETER,
        "$base&mc=12" to DraftError.MALFORMED_PARAMETER,
        "$base&sign=test" to DraftError.UNSUPPORTED_PARAMETER,
        "$base&url=https%3A%2F%2Fexample.invalid" to DraftError.UNSUPPORTED_PARAMETER,
        "$base&cu=USD" to DraftError.UNSUPPORTED_CURRENCY,
        "$base&am=1.001" to DraftError.INVALID_AMOUNT,
    )
    for ((payload, expected) in failures) {
        verify(UpiDraftParser.parse(payload) == DraftResult.Rejected(expected), "expected $expected for fixture")
    }

    val amounts = listOf(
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
    for ((input, expected) in amounts) {
        verify(UpiDraftParser.parseAmountPaise(input) == expected, "manual amount fixture $input")
    }
    verify(UpiDraftParser.isValidVpa("fixture@sandbox"), "manual VPA")
    verify(!UpiDraftParser.isValidVpa("fixture@sandbox "), "manual VPA whitespace")
    println("$count parser checks passed")
}
