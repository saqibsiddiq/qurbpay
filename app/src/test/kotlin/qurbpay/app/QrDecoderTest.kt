package qurbpay.app

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrDecoderTest {
    private val decoder = QrDecoder()
    private val width = 640
    private val height = 480
    private val signedUri = "upi://pay?pa=fixture@sandbox&pn=दुकान&am=10.00&cu=INR&mode=02&orgid=000000&sign=" + "Ab3+".repeat(64)

    /** Draws a QR in a camera-shaped frame whose last row has no padding, as Android may deliver it. */
    private fun frame(
        text: String,
        rowStride: Int = width,
        inverted: Boolean = false,
        noise: Int = 0,
        transposed: Boolean = false,
    ): ByteBuffer {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, width, height, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val offset = (width - height) / 2
        val random = Random(1)
        val bytes = ByteArray(rowStride * (height - 1) + width)
        for (y in 0 until height) for (x in 0 until width) {
            val dark = if (transposed) {
                x - offset in 0 until height && matrix[y + offset, x - offset]
            } else {
                matrix[x, y]
            }
            val level = (if (dark != inverted) 40 else 210) + if (noise > 0) random.nextInt(2 * noise) - noise else 0
            bytes[y * rowStride + x] = level.toByte()
        }
        return ByteBuffer.wrap(bytes)
    }

    @Test
    fun readsSignedUtf8Code() = assertEquals(signedUri, decoder.decode(frame(signedUri), width, height, width))

    @Test
    fun readsPaddedRows() = assertEquals(signedUri, decoder.decode(frame(signedUri, rowStride = 704), width, height, 704))

    @Test
    fun readsLightOnDarkCode() = assertEquals(signedUri, decoder.decode(frame(signedUri, inverted = true), width, height, width))

    @Test
    fun readsMirroredRotatedCode() =
        assertEquals(signedUri, decoder.decode(frame(signedUri, transposed = true), width, height, width))

    @Test
    fun readsNoisyCode() = assertEquals(signedUri, decoder.decode(frame(signedUri, noise = 35), width, height, width))

    @Test
    fun framesWithoutACodeGiveNothingAndDoNotThrow() {
        val random = Random(3)
        repeat(50) {
            val bytes = ByteArray(width * height).also(random::nextBytes)
            assertNull(decoder.decode(ByteBuffer.wrap(bytes), width, height, width))
        }
        assertNull(decoder.decode(ByteBuffer.allocate(width * height), width, height, width))
    }

    @Test
    fun decodingLeavesTheCameraBufferUntouched() {
        val buffer = frame(signedUri)
        decoder.decode(buffer, width, height, width)
        assertEquals(0, buffer.position())
    }
}
