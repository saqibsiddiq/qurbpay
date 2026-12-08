package qurbpay.app

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer

/** Decodes QR codes from greyscale camera frames on the device. Not thread-safe. */
class QrDecoder {
    private val reader = QRCodeReader()
    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    /** [luma] holds [height] rows spaced [rowStride] bytes apart. The last row may omit its padding. */
    fun decode(luma: ByteBuffer, width: Int, height: Int, rowStride: Int): String? {
        val pixels = ByteArray(width * height)
        val source = luma.duplicate()
        val start = source.position()
        for (row in 0 until height) {
            source.position(start + row * rowStride)
            source.get(pixels, row * width, width)
        }
        val image = PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false)
        return read(image) ?: read(image.invert())
    }

    private fun read(image: LuminanceSource): String? = try {
        reader.decode(BinaryBitmap(HybridBinarizer(image)), hints).text
    } catch (_: ReaderException) {
        // Expected for most frames: no complete code is in view yet.
        null
    } finally {
        reader.reset()
    }
}
