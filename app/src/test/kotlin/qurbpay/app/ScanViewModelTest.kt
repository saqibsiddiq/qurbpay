package qurbpay.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import qurbpay.payment.DraftError

class ScanViewModelTest {
    private val viewModel = ScanViewModel()

    @Test
    fun laterFramesCannotReplaceDetailsUnderReview() {
        viewModel.onQrText("upi://pay?pa=first@sandbox")
        viewModel.onQrText("upi://pay?pa=second@sandbox")
        assertEquals("first@sandbox", (viewModel.state as ScanState.Review).draft.payeeVpa)
    }

    @Test
    fun rejectedCodeIsExplainedAndCanBeRescanned() {
        viewModel.onQrText("https://example.invalid")
        assertEquals(ScanState.Rejected(DraftError.UNSUPPORTED_URI), viewModel.state)
        viewModel.scanAgain()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        assertTrue(viewModel.state is ScanState.Review)
    }
}
