package vn.nongquangvinh.nqvshare.util

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.charset.StandardCharsets

fun createQrBitmap(value: String, size: Int = 420): Bitmap {
    require(value.isNotBlank()) { "Không thể tạo mã QR từ nội dung trống." }
    require(size >= 256) { "Kích thước mã QR phải từ 256 px trở lên." }

    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to StandardCharsets.UTF_8.name(),
        // Four modules of quiet zone improve camera detection after UI scaling.
        EncodeHintType.MARGIN to 4
    )
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size, hints)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (x in 0 until size) for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
}
