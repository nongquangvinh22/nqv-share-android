package vn.nongquangvinh.nqvshare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import vn.nongquangvinh.nqvshare.data.SharedFile
import vn.nongquangvinh.nqvshare.server.ShareHttpServer
import vn.nongquangvinh.nqvshare.server.ShareQrPayload
import vn.nongquangvinh.nqvshare.util.createQrBitmap
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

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
            assertTrue("Trang nhận phải có vùng xem trước", page.contains("preview-button"))
            assertTrue("Trang nhận phải có player video", page.contains("preview-video"))
            assertTrue("Trang nhận phải giữ bản quyền", page.contains("© Nông Quang Vinh"))
            assertTrue("Trang nhận phải có nút kính dễ nhận biết", page.contains("glass-action"))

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
            server.stopAndClear()
        }

        assertFalse("Máy chủ phải dừng sau khi đóng phiên", server.isAlive)
    }

    @Test
    fun imageThumbnailAndOriginalVideoRangeAreServedSeparately() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = "abcdef0123456789abcdef0123456789"
        val imageFile = File.createTempFile("nqv-preview-", ".png", context.cacheDir)
        val videoFile = File.createTempFile("nqv-preview-", ".mp4", context.cacheDir)
        val originalVideoBytes = ByteArray(96 * 1024) { index -> ((index * 31) % 251).toByte() }

        try {
            Bitmap.createBitmap(960, 480, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.CYAN)
                FileOutputStream(imageFile).use { compress(Bitmap.CompressFormat.PNG, 100, it) }
                recycle()
            }
            videoFile.writeBytes(originalVideoBytes)

            val files = listOf(
                SharedFile(Uri.fromFile(imageFile), "anh-thu.png", imageFile.length(), "image/png"),
                SharedFile(Uri.fromFile(videoFile), "video-thu.mp4", videoFile.length(), "video/mp4")
            )
            val server = ShareHttpServer(
                appContext = context,
                files = files,
                accessToken = token,
                bindAddress = "0.0.0.0",
                port = 8766
            )

            try {
                server.start(5_000, false)
                val base = "http://127.0.0.1:${server.listeningPort}"
                assertEquals(8766, server.listeningPort)

                val metadata = getText("$base/api/files?t=$token")
                assertTrue("Danh sách ảnh/video phải bật cờ preview", metadata.contains("\"preview\":true"))

                val previewDenied = openConnection("$base/preview/0/thumbnail?t=invalid")
                try {
                    assertEquals("Thumbnail vẫn phải bảo vệ bằng token", 403, previewDenied.responseCode)
                } finally {
                    previewDenied.disconnect()
                }

                val thumbnailConnection = openConnection(
                    "$base/preview/0/thumbnail?t=$token"
                )
                val thumbnailBitmap = try {
                    assertEquals(200, thumbnailConnection.responseCode)
                    assertTrue(thumbnailConnection.getHeaderField("Content-Type").startsWith("image/jpeg"))
                    thumbnailConnection.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    thumbnailConnection.disconnect()
                }
                assertNotNull("Ảnh thumbnail phải đọc được", thumbnailBitmap)
                assertTrue("Thumbnail phải được thu nhỏ, không gửi ảnh kích thước gốc", thumbnailBitmap!!.width <= 512)
                assertTrue("Thumbnail phải được thu nhỏ, không gửi ảnh kích thước gốc", thumbnailBitmap.height <= 512)
                thumbnailBitmap.recycle()

                val rangeStart = 13
                val rangeEnd = 92
                val rangeConnection = openConnection("$base/preview/1/media?t=$token")
                rangeConnection.setRequestProperty("Range", "bytes=$rangeStart-$rangeEnd")
                val rangeBody = try {
                    assertEquals("Video preview phải hỗ trợ HTTP 206", 206, rangeConnection.responseCode)
                    assertEquals("bytes $rangeStart-$rangeEnd/${originalVideoBytes.size}", rangeConnection.getHeaderField("Content-Range"))
                    assertEquals("bytes", rangeConnection.getHeaderField("Accept-Ranges"))
                    rangeConnection.inputStream.use { it.readBytes() }
                } finally {
                    rangeConnection.disconnect()
                }
                assertArrayEquals(
                    "Video preview phải trả đúng lát byte của file gốc",
                    originalVideoBytes.copyOfRange(rangeStart, rangeEnd + 1),
                    rangeBody
                )

                val fullPreview = openConnection("$base/preview/1/media?t=$token")
                val fullPreviewBytes = try {
                    assertEquals("GET video không có Range phải trả 200", 200, fullPreview.responseCode)
                    assertEquals("Content-Length phải đúng kích thước gốc", originalVideoBytes.size.toString(), fullPreview.getHeaderField("Content-Length"))
                    fullPreview.inputStream.use { it.readBytes() }
                } finally {
                    fullPreview.disconnect()
                }
                assertArrayEquals("Phát từ đầu phải đọc đủ nguyên file gốc", originalVideoBytes, fullPreviewBytes)

                val invalidRange = openConnection("$base/preview/1/media?t=$token")
                invalidRange.setRequestProperty("Range", "bytes=${originalVideoBytes.size + 10}-")
                try {
                    assertEquals("Range vượt dung lượng phải trả 416", 416, invalidRange.responseCode)
                    assertEquals("bytes */${originalVideoBytes.size}", invalidRange.getHeaderField("Content-Range"))
                } finally {
                    invalidRange.disconnect()
                }

                val downloadRange = openConnection("$base/download/1?t=$token")
                downloadRange.setRequestProperty("Range", "bytes=7-106")
                val downloadRangeBody = try {
                    assertEquals("Download gốc phải hỗ trợ HTTP 206", 206, downloadRange.responseCode)
                    assertEquals("bytes 7-106/${originalVideoBytes.size}", downloadRange.getHeaderField("Content-Range"))
                    assertTrue(
                        "Download theo Range vẫn phải là tệp đính kèm",
                        downloadRange.getHeaderField("Content-Disposition").startsWith("attachment;")
                    )
                    downloadRange.inputStream.use { it.readBytes() }
                } finally {
                    downloadRange.disconnect()
                }
                assertArrayEquals(
                    "Download theo Range phải trả đúng byte gốc",
                    originalVideoBytes.copyOfRange(7, 107),
                    downloadRangeBody
                )

                val originalDownload = openConnection("$base/download/1?t=$token")
                val downloadedBytes = try {
                    assertEquals(200, originalDownload.responseCode)
                    assertTrue(
                        "Tải về từng tệp phải giữ Content-Disposition attachment",
                        originalDownload.getHeaderField("Content-Disposition").startsWith("attachment;")
                    )
                    originalDownload.inputStream.use { it.readBytes() }
                } finally {
                    originalDownload.disconnect()
                }
                assertArrayEquals(
                    "Tải về phải giữ nguyên từng byte của video gốc",
                    originalVideoBytes,
                    downloadedBytes
                )

                val zipConnection = openConnection("$base/download-all.zip?t=$token")
                val zipVideoBytes = try {
                    assertEquals("Tải tất cả phải streaming theo HTTP chunked", "chunked", zipConnection.getHeaderField("Transfer-Encoding"))
                    ZipInputStream(zipConnection.inputStream).use { zip ->
                        var foundVideo: ByteArray? = null
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.name == "video-thu.mp4") {
                                foundVideo = zip.readBytes()
                            } else {
                                zip.readBytes()
                            }
                            zip.closeEntry()
                        }
                        foundVideo
                    }
                } finally {
                    zipConnection.disconnect()
                }
                assertNotNull("ZIP streaming phải chứa video gốc", zipVideoBytes)
                assertArrayEquals("ZIP streaming phải giữ nguyên byte video gốc", originalVideoBytes, zipVideoBytes)
            } finally {
                server.stopAndClear()
            }
        } finally {
            imageFile.delete()
            videoFile.delete()
        }
    }

    /**
     * A 1 GiB file is served as four parallel 256 MiB Range requests. This is
     * an Android-emulator loopback stress benchmark, not a physical Wi-Fi speed claim.
     */
    @Test
    fun oneGiBFileTransfersThroughFourParallelRangeConnections() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = "1a2b3c4d5e6f77889900aabbccddeeff"
        val file = File.createTempFile("nqv-1gib-throughput-", ".bin", context.cacheDir)
        val oneMiB = 1024 * 1024
        val totalBytes = 1024L * oneMiB.toLong()
        val rangeCount = 4
        val rangeBytes = totalBytes / rangeCount
        val pattern = ByteArray(oneMiB) { index -> ((index * 31) % 251).toByte() }

        val expectedRangeDigest = MessageDigest.getInstance("SHA-256").apply {
            repeat((rangeBytes / oneMiB).toInt()) { update(pattern) }
        }.digest()

        try {
            FileOutputStream(file).use { fileOutput ->
                BufferedOutputStream(fileOutput, 256 * 1024).use { output ->
                    repeat(1024) { output.write(pattern) }
                }
            }
            assertEquals("Benchmark file phải đúng 1 GiB", totalBytes, file.length())

            val server = ShareHttpServer(
                appContext = context,
                files = listOf(
                    SharedFile(
                        uri = Uri.fromFile(file),
                        name = "NQV-1GiB-throughput-test.bin",
                        size = totalBytes,
                        mimeType = "application/octet-stream"
                    )
                ),
                accessToken = token,
                bindAddress = "0.0.0.0",
                port = 8767
            )

            try {
                server.start(5_000, false)
                val base = "http://127.0.0.1:${server.listeningPort}"
                assertEquals(8767, server.listeningPort)

                val executor = Executors.newFixedThreadPool(rangeCount)
                val startedAt = System.nanoTime()
                try {
                    val futures = (0 until rangeCount).map { part ->
                        executor.submit<Long> {
                            val start = part.toLong() * rangeBytes
                            val end = start + rangeBytes - 1L
                            val connection = openConnection(
                                "$base/download/0?t=$token",
                                readTimeoutMs = 120_000
                            )
                            connection.setRequestProperty("Range", "bytes=$start-$end")

                            try {
                                assertEquals("Mỗi phần tải song song phải trả HTTP 206", 206, connection.responseCode)
                                assertEquals(
                                    "Content-Range phải khớp phần được yêu cầu",
                                    "bytes $start-$end/$totalBytes",
                                    connection.getHeaderField("Content-Range")
                                )
                                val digest = MessageDigest.getInstance("SHA-256")
                                var received = 0L
                                connection.inputStream.use { input ->
                                    val buffer = ByteArray(256 * 1024)
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        if (count == 0) continue
                                        digest.update(buffer, 0, count)
                                        received += count.toLong()
                                    }
                                }
                                assertEquals("Mỗi phần phải nhận đúng 256 MiB", rangeBytes, received)
                                assertArrayEquals(
                                    "Hash mỗi phần tải phải trùng dữ liệu gốc",
                                    expectedRangeDigest,
                                    digest.digest()
                                )
                                received
                            } finally {
                                connection.disconnect()
                            }
                        }
                    }

                    var totalReceived = 0L
                    futures.forEach { totalReceived += it.get(180, TimeUnit.SECONDS) }
                    val elapsedNanos = (System.nanoTime() - startedAt).coerceAtLeast(1L)
                    assertEquals("Tổng bốn phần phải khớp 1 GiB", totalBytes, totalReceived)

                    val elapsedSeconds = elapsedNanos.toDouble() / 1_000_000_000.0
                    val megabytesPerSecond = totalReceived.toDouble() / 1_000_000.0 / elapsedSeconds
                    val mebibytesPerSecond = totalReceived.toDouble() / (1024.0 * 1024.0) / elapsedSeconds
                    val benchmarkLine =
                        "NQV_1GIB_LOOPBACK_BENCHMARK: ${"%.2f".format(megabytesPerSecond)} MB/s " +
                            "(${"%.2f".format(mebibytesPerSecond)} MiB/s; " +
                            "$rangeCount parallel HTTP Range requests; 1 GiB; Android Emulator loopback)"
                    // Persist the measured line inside the target app's cache so CI
                    // can retrieve it with adb run-as after instrumentation finishes.
                    File(context.cacheDir, "nqv-share-benchmark.txt").writeText(benchmarkLine)
                    System.out.println(benchmarkLine)
                    android.util.Log.i("NQV-Performance", benchmarkLine)
                } finally {
                    executor.shutdownNow()
                }

                val recent = server.progressSnapshot()
                assertEquals("Server phải ghi nhận bốn lượt Range vừa hoàn tất", rangeCount, recent.size)
                assertTrue("Cả bốn lượt phải có tốc độ đo được", recent.all { it.speedBytesPerSecond > 0L })
                assertTrue("Cả bốn lượt phải hoàn thành", recent.all { it.complete })
            } finally {
                server.stopAndClear()
            }
        } finally {
            file.delete()
        }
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

    private fun openConnection(
        address: String,
        readTimeoutMs: Int = 5_000
    ): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 3_000
            readTimeout = readTimeoutMs
        }

    private fun getText(address: String): String {
        val connection = openConnection(address)
        try {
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
