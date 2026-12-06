package vn.nongquangvinh.nqvshare

import android.content.Context
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import vn.nongquangvinh.nqvshare.server.ShareHttpServer
import vn.nongquangvinh.nqvshare.server.ShareQrPayload
import vn.nongquangvinh.nqvshare.util.createQrBitmap
import java.net.HttpURLConnection
import java.net.URL

@RunWith(AndroidJUnit4::class)
class CriticalFlowInstrumentedTest {

    @Test
    fun httpServerBindsAndServesAuthenticatedReceiverPage() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = "0123456789abcdef0123456789abcdef"
        val server = ShareHttpServer(
            appContext = context,
            files = emptyList(),
            accessToken = token,
            bindAddress = "0.0.0.0",
            port = 8765
        )

        try {
            server.start(5_000, false)

            assertTrue("NanoHTTPD phải khởi chạy thành công", server.isAlive)
            assertEquals("Máy chủ phải dùng đúng cổng chia sẻ 8765", 8765, server.listeningPort)

            val page = getText(
                "http://127.0.0.1:${server.listeningPort}/?t=$token"
            )
            assertTrue("Trang nhận tệp phải trả HTML NQV Share", page.contains("NQV Share"))
            assertTrue("Trang nhận tệp phải có nội dung hướng dẫn", page.contains("Tệp đã sẵn sàng"))

            val filesJson = getText(
                "http://127.0.0.1:${server.listeningPort}/api/files?t=$token"
            )
            assertEquals("[]", filesJson.trim())

            val rejected = URL(
                "http://127.0.0.1:${server.listeningPort}/?t=wrong-token"
            ).openConnection() as HttpURLConnection
            try {
                rejected.connectTimeout = 3_000
                rejected.readTimeout = 3_000
                assertEquals("Token sai phải bị từ chối", 403, rejected.responseCode)
            } finally {
                rejected.disconnect()
            }
        } finally {
            server.stop()
        }

        assertFalse("Máy chủ phải dừng sau khi đóng phiên", server.isAlive)
    }

    @Test
    fun renderedWifiAndDownloadQrCodesCanBeDecodedBackExactly() {
        val wifiPayload = ShareQrPayload.wifi("NQV; Share, Test", "Vinh:Pass\\123")
        val linkPayload = ShareQrPayload.link(
            "192.168.49.1",
            "0123456789abcdef0123456789abcdef"
        )

        assertEquals(wifiPayload, decodeQr(createQrBitmap(wifiPayload, 420)))
        assertEquals(linkPayload, decodeQr(createQrBitmap(linkPayload, 420)))
    }

    private fun getText(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 3_000
            connection.readTimeout = 3_000
            assertEquals(200, connection.responseCode)
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun decodeQr(bitmap: Bitmap): String {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        return MultiFormatReader().decode(binary).text
    }
}
