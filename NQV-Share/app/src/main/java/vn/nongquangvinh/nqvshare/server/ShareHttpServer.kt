package vn.nongquangvinh.nqvshare.server

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import vn.nongquangvinh.nqvshare.data.SharedFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.IOException
import java.io.EOFException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.Deflater

/** HTTP server chỉ lắng nghe trong mạng cục bộ do LocalOnlyHotspot tạo. */
class ShareHttpServer(
    private val appContext: Context,
    private val files: List<SharedFile>,
    private val accessToken: String,
    bindAddress: String,
    port: Int = 8765
) : NanoHTTPD(bindAddress, port) {

    private data class ActiveTransfer(
        val id: String,
        val name: String,
        val total: Long,
        val startedAtNanos: Long = System.nanoTime(),
        val sent: AtomicLong = AtomicLong(0L)
    ) {
        fun snapshot(
            nowNanos: Long,
            complete: Boolean,
            finished: Boolean = complete
        ): vn.nongquangvinh.nqvshare.data.TransferProgress {
            val elapsedNanos = (nowNanos - startedAtNanos).coerceAtLeast(1L)
            val bytes = sent.get()
            val rate = (bytes.toDouble() * 1_000_000_000.0 / elapsedNanos.toDouble())
                .toLong().coerceAtLeast(0L)
            return vn.nongquangvinh.nqvshare.data.TransferProgress(
                id = id,
                name = name,
                sent = bytes,
                total = total,
                speedBytesPerSecond = rate,
                elapsedMillis = elapsedNanos / 1_000_000L,
                complete = complete,
                finished = finished
            )
        }
    }

    private data class ByteRange(val start: Long, val endInclusive: Long) {
        val length: Long get() = endInclusive - start + 1L
    }

    private sealed class RangeResult {
        data object Full : RangeResult()
        data class Valid(val range: ByteRange) : RangeResult()
        data object Invalid : RangeResult()
    }

    private val activeTransfers = ConcurrentHashMap<String, ActiveTransfer>()
    private val completedTransfers = ConcurrentLinkedDeque<vn.nongquangvinh.nqvshare.data.TransferProgress>()
    private val resolver: ContentResolver = appContext.contentResolver

    init {
        // Keep simultaneous range/file downloads, but bound request threads and memory.
        setAsyncRunner(BoundedTransferRunner())
    }
    private val thumbnailDirectory = File(
        appContext.cacheDir,
        "nqv-share-thumbnails-${UUID.randomUUID()}"
    )

    /** Stops the listener and removes the session-only thumbnail cache. */
    fun stopAndClear() {
        try {
            stop()
        } finally {
            thumbnailDirectory.deleteRecursively()
        }
    }

    fun progressSnapshot(): List<vn.nongquangvinh.nqvshare.data.TransferProgress> {
        val now = System.nanoTime()
        val active = activeTransfers.values.map { it.snapshot(now, complete = false) }
            .sortedBy { it.name.lowercase() }
        return active + completedTransfers.toList()
    }

    override fun serve(session: IHTTPSession): Response {
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return textResponse(Response.Status.METHOD_NOT_ALLOWED, "Phương thức này không được hỗ trợ.")
        }

        val token = session.parameters["t"]?.firstOrNull()
        if (token != accessToken) {
            return textResponse(Response.Status.FORBIDDEN, "Liên kết không hợp lệ hoặc đã hết hạn. Hãy quét mã QR mới trên máy gửi.")
        }

        return try {
            when {
                session.uri == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", receiverPage())
                session.uri == "/api/files" -> filesResponse()
                session.uri == "/api/progress" -> progressResponse()
                session.uri.startsWith("/preview/") -> previewResponse(session)
                session.uri.startsWith("/download/") -> downloadOne(session)
                session.uri == "/download-all.zip" -> downloadZip()
                else -> textResponse(Response.Status.NOT_FOUND, "Không tìm thấy đường dẫn này.")
            }
        } catch (e: Exception) {
            textResponse(
                Response.Status.INTERNAL_ERROR,
                "Không thể xử lý yêu cầu: ${e.localizedMessage ?: "lỗi không xác định"}"
            )
        }
    }

    private fun filesResponse(): Response {
        val array = JSONArray()
        files.forEachIndexed { index, item ->
            array.put(
                JSONObject()
                    .put("id", index)
                    .put("name", item.name)
                    .put("size", item.size.coerceAtLeast(0L))
                    .put("mime", item.mimeType)
                    .put("preview", item.mimeType.startsWith("image/") || item.mimeType.startsWith("video/"))
            )
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", array.toString())
    }

    private fun progressResponse(): Response {
        val array = JSONArray()
        progressSnapshot().forEach { p ->
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("sent", p.sent)
                    .put("total", p.total)
                    .put("percent", p.percent)
            )
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", array.toString())
    }

    private fun previewResponse(session: IHTTPSession): Response {
        // /preview/{id}/thumbnail  — small, generated preview only
        // /preview/{id}/media      — original media bytes, with HTTP Range support
        val parts = session.uri.removePrefix("/preview/").split('/')
        if (parts.size != 2) return textResponse(Response.Status.NOT_FOUND, "Không tìm thấy bản xem trước.")
        val index = parts[0].toIntOrNull()
            ?: return textResponse(Response.Status.NOT_FOUND, "Tệp xem trước không hợp lệ.")
        val item = files.getOrNull(index)
            ?: return textResponse(Response.Status.NOT_FOUND, "Không tìm thấy tệp.")
        return when (parts[1]) {
            "thumbnail" -> thumbnailResponse(index, item)
            "media" -> inlineMediaResponse(session, item)
            else -> textResponse(Response.Status.NOT_FOUND, "Không tìm thấy bản xem trước.")
        }
    }

    private fun thumbnailResponse(index: Int, item: SharedFile): Response {
        if (!item.mimeType.startsWith("image/") && !item.mimeType.startsWith("video/")) {
            return textResponse(Response.Status.NOT_FOUND, "Loại tệp này không có ảnh xem trước.")
        }

        val thumbnail = createOrGetThumbnail(index, item)
            ?: return textResponse(Response.Status.NOT_FOUND, "Thiết bị không tạo được ảnh xem trước cho tệp này.")
        val response = newFixedLengthResponse(
            Response.Status.OK,
            "image/jpeg",
            FileInputStream(thumbnail),
            thumbnail.length()
        )
        response.addHeader("Cache-Control", "private, max-age=300")
        response.addHeader("X-Content-Type-Options", "nosniff")
        return response
    }

    private fun createOrGetThumbnail(index: Int, item: SharedFile): File? {
        if (!thumbnailDirectory.exists() && !thumbnailDirectory.mkdirs()) return null
        val key = (item.uri.toString() + "|" + item.size + "|" + index).hashCode().toUInt().toString(16)
        val output = File(thumbnailDirectory, "$key.jpg")
        if (output.isFile && output.length() > 0L) return output

        val bitmap = try {
            if (item.mimeType.startsWith("image/")) {
                decodeImageThumbnail(item.uri)
            } else {
                decodeVideoThumbnail(item.uri)
            }
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            FileOutputStream(output).use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)) {
                    throw IOException("Không thể ghi thumbnail.")
                }
                stream.flush()
            }
            output.takeIf { it.isFile && it.length() > 0L }
        } catch (_: Exception) {
            output.delete()
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeImageThumbnail(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > MAX_THUMBNAIL_EDGE * 2 ||
            bounds.outHeight / sample > MAX_THUMBNAIL_EDGE * 2
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null
        return scaleThumbnail(decoded)
    }

    private fun decodeVideoThumbnail(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            val first = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            first?.let(::scaleThumbnail)
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun scaleThumbnail(source: Bitmap): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= MAX_THUMBNAIL_EDGE) return source
        val factor = MAX_THUMBNAIL_EDGE.toFloat() / longest.toFloat()
        val width = (source.width * factor).toInt().coerceAtLeast(1)
        val height = (source.height * factor).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    private fun inlineMediaResponse(session: IHTTPSession, item: SharedFile): Response =
        fileResponse(session, item, disposition = "inline")

    /**
     * Serves the original URI directly. Both preview and download endpoints share
     * the same range engine, so browsers and download managers can resume or fetch
     * separate byte ranges in parallel without creating a transformed copy.
     */
    private fun fileResponse(
        session: IHTTPSession,
        item: SharedFile,
        disposition: String
    ): Response {
        val total = knownFileSize(item)
        if (total < 0L) {
            if (!session.headers["range"].isNullOrBlank()) {
                return textResponse(
                    Response.Status.RANGE_NOT_SATISFIABLE,
                    "Tệp này không công bố dung lượng nên chưa thể chia đoạn tải tiếp."
                )
            }
            val rawSource = resolver.openInputStream(item.uri)
                ?: return textResponse(Response.Status.NOT_FOUND, "Không thể mở tệp gốc trên máy gửi.")
            val response = trackedResponse(
                name = item.name,
                mime = safeMimeType(item.mimeType),
                total = 0L,
                source = BufferedInputStream(rawSource, TRANSFER_BUFFER_BYTES),
                status = Response.Status.OK,
                contentLength = -1L
            )
            response.addHeader("Accept-Ranges", "none")
            response.addHeader("X-Content-Type-Options", "nosniff")
            response.addHeader("Cache-Control", "private, no-store")
            response.addHeader("Content-Disposition", "$disposition; filename*=UTF-8''${encodeHeader(item.name)}")
            return response
        }
        if (total == 0L && disposition == "inline") {
            return textResponse(Response.Status.SERVICE_UNAVAILABLE, "Tệp này không có nội dung để xem trước.")
        }

        val rangeResult = parseByteRange(session.headers["range"], total)
        if (rangeResult is RangeResult.Invalid) {
            val response = newFixedLengthResponse(
                Response.Status.RANGE_NOT_SATISFIABLE,
                "text/plain; charset=utf-8",
                "Khoảng dữ liệu yêu cầu không hợp lệ."
            )
            response.addHeader("Content-Range", "bytes */$total")
            response.addHeader("Accept-Ranges", "bytes")
            return response
        }

        val range = when (rangeResult) {
            is RangeResult.Valid -> rangeResult.range
            RangeResult.Full -> null
            RangeResult.Invalid -> return textResponse(
                Response.Status.RANGE_NOT_SATISFIABLE,
                "Khoảng dữ liệu yêu cầu không hợp lệ."
            )
        }
        val start = range?.start ?: 0L
        val length = range?.length ?: total
        val rawSource = resolver.openInputStream(item.uri)
            ?: return textResponse(Response.Status.NOT_FOUND, "Không thể mở tệp gốc trên máy gửi.")
        val bufferedSource = BufferedInputStream(rawSource, TRANSFER_BUFFER_BYTES)

        try {
            skipExactly(bufferedSource, start)
        } catch (e: Exception) {
            bufferedSource.close()
            throw e
        }

        val bounded = BoundedInputStream(bufferedSource, length)
        val status = if (range != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        val response = trackedResponse(
            name = item.name,
            mime = safeMimeType(item.mimeType),
            total = length,
            source = bounded,
            status = status,
            trackTransfer = session.method != Method.HEAD
        )
        response.addHeader("Accept-Ranges", "bytes")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("Cache-Control", "private, no-store")
        response.addHeader(
            "Content-Disposition",
            "$disposition; filename*=UTF-8''${encodeHeader(item.name)}"
        )
        if (range != null) {
            response.addHeader("Content-Range", "bytes ${range.start}-${range.endInclusive}/$total")
        }
        return response
    }

    private fun knownFileSize(item: SharedFile): Long {
        if (item.size >= 0L) return item.size
        return try {
            resolver.query(item.uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
                } else -1L
            } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun parseByteRange(header: String?, total: Long): RangeResult {
        if (header.isNullOrBlank()) return RangeResult.Full
        val match = RANGE_PATTERN.matchEntire(header.trim()) ?: return RangeResult.Invalid
        val startText = match.groupValues[1]
        val endText = match.groupValues[2]
        if (startText.isBlank() && endText.isBlank()) return RangeResult.Invalid

        return try {
            if (startText.isBlank()) {
                val suffixLength = endText.toLong()
                if (suffixLength <= 0L) return RangeResult.Invalid
                val start = (total - suffixLength).coerceAtLeast(0L)
                RangeResult.Valid(ByteRange(start, total - 1L))
            } else {
                val start = startText.toLong()
                val end = if (endText.isBlank()) total - 1L else endText.toLong()
                if (start >= total || end < start) RangeResult.Invalid
                else RangeResult.Valid(ByteRange(start, end.coerceAtMost(total - 1L)))
            }
        } catch (_: NumberFormatException) {
            RangeResult.Invalid
        }
    }

    private fun skipExactly(stream: InputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (stream.read() == -1) throw IOException("Tệp gốc kết thúc sớm hơn dung lượng đã khai báo.")
                remaining--
            }
        }
    }

    private class BoundedInputStream(
        source: InputStream,
        length: Long
    ) : FilterInputStream(source) {
        private var remaining = length.coerceAtLeast(0L)

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val value = super.read()
            if (value >= 0) remaining--
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0L) return -1
            val allowed = minOf(length.toLong(), remaining).toInt()
            val count = super.read(buffer, offset, allowed)
            if (count > 0) remaining -= count.toLong()
            return count
        }
    }

    private fun downloadOne(session: IHTTPSession): Response {
        val rawId = session.uri.substringAfterLast('/')
        val index = rawId.toIntOrNull() ?: return textResponse(Response.Status.NOT_FOUND, "Tệp không hợp lệ.")
        val item = files.getOrNull(index) ?: return textResponse(Response.Status.NOT_FOUND, "Không tìm thấy tệp.")
        return fileResponse(session, item, disposition = "attachment")
    }

    /**
     * Build the ZIP as a bounded pipe: do not first write a second 1 GB copy
     * to cache and then read it again for the receiver.
     */
    private fun downloadZip(): Response {
        val pipeInput = ErrorAwarePipedInputStream(ZIP_PIPE_BUFFER_BYTES)
        val pipeOutput = PipedOutputStream(pipeInput)
        val estimatedSize = files.sumOf { it.size.coerceAtLeast(0L) } +
            (files.size.toLong() * ZIP_ENTRY_OVERHEAD_BYTES) + ZIP_END_OVERHEAD_BYTES

        Thread({
            try {
                ZipOutputStream(BufferedOutputStream(pipeOutput, TRANSFER_BUFFER_BYTES)).use { zip ->
                    zip.setLevel(Deflater.NO_COMPRESSION)
                    val usedNames = HashSet<String>()
                    val buffer = ByteArray(TRANSFER_BUFFER_BYTES)
                    files.forEachIndexed { index, item ->
                        val safeName = uniqueEntryName(
                            item.name.ifBlank { "tep-${index + 1}" },
                            usedNames
                        )
                        val source = resolver.openInputStream(item.uri)
                            ?: throw IOException("Không thể đọc ${item.name}")
                        source.use { input ->
                            zip.putNextEntry(ZipEntry(safeName))
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                zip.write(buffer, 0, count)
                            }
                            zip.closeEntry()
                        }
                    }
                }
            } catch (error: Exception) {
                android.util.Log.e("NQV-Share", "Không thể tạo gói ZIP khi đang truyền", error)
                pipeInput.failure = IOException("Không thể tạo ZIP đầy đủ; hãy thử tải từng tệp.", error)
                try { pipeOutput.close() } catch (_: Exception) { }
            }
        }, "NQV-Share-ZIP-Producer").apply {
            isDaemon = true
            start()
        }

        return trackedResponse(
            name = "NQV-Share-tat-ca.zip",
            mime = "application/zip",
            total = estimatedSize.coerceAtLeast(1L),
            source = pipeInput,
            status = Response.Status.OK,
            contentLength = -1L
        ).apply {
            addHeader("Content-Disposition", "attachment; filename*=UTF-8''NQV-Share-tat-ca.zip")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Cache-Control", "no-store")
        }
    }

    private fun uniqueEntryName(original: String, used: MutableSet<String>): String {
        val cleaned = original.replace('\\', '_').replace('/', '_').ifBlank { "tep" }
        if (used.add(cleaned)) return cleaned
        val dot = cleaned.lastIndexOf('.')
        val base = if (dot > 0) cleaned.substring(0, dot) else cleaned
        val ext = if (dot > 0) cleaned.substring(dot) else ""
        var n = 2
        while (true) {
            val candidate = "$base ($n)$ext"
            if (used.add(candidate)) return candidate
            n++
        }
    }

    private fun trackedResponse(
        name: String,
        mime: String,
        total: Long,
        source: InputStream,
        status: Response.IStatus,
        contentLength: Long = total,
        trackTransfer: Boolean = true
    ): BufferedTransferResponse {
        if (!trackTransfer) {
            return BufferedTransferResponse(
                status = status,
                mimeType = mime,
                data = source,
                contentLength = contentLength,
                onBytesWritten = {},
                onFinished = {}
            )
        }
        val tracker = ActiveTransfer(
            id = UUID.randomUUID().toString(),
            name = name,
            total = total.coerceAtLeast(0L)
        )
        activeTransfers[tracker.id] = tracker

        return BufferedTransferResponse(
            status = status,
            mimeType = mime,
            data = source,
            contentLength = contentLength,
            onBytesWritten = { count -> tracker.sent.addAndGet(count.toLong()) },
            onFinished = { succeeded ->
                activeTransfers.remove(tracker.id)
                val completed = tracker.snapshot(
                    System.nanoTime(),
                    complete = succeeded,
                    finished = true
                )
                completedTransfers.addFirst(completed)
                while (completedTransfers.size > MAX_COMPLETED_TRANSFERS) {
                    completedTransfers.pollLast()
                }
            }
        )
    }

    /**
     * A producer error must not look like a successful EOF to the receiving
     * client; rethrow it when the pipe closes so the HTTP response is not
     * terminated with a successful final chunk.
     */
    private class ErrorAwarePipedInputStream(bufferSize: Int) : PipedInputStream(bufferSize) {
        @Volatile
        var failure: IOException? = null

        override fun read(): Int {
            val value = super.read()
            if (value < 0) failure?.let { throw it }
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = super.read(buffer, offset, length)
            if (count < 0) failure?.let { throw it }
            return count
        }
    }

    /**
     * NanoHTTPD 2.3.1 copies bodies in 16 KiB loops. This response keeps its
     * HTTP framing but uses 256 KiB reads/writes and a buffered socket stream.
     */
    private class BufferedTransferResponse(
        status: Response.IStatus,
        mimeType: String,
        data: InputStream,
        private val contentLength: Long,
        private val onBytesWritten: (Int) -> Unit,
        private val onFinished: (Boolean) -> Unit
    ) : Response(status, mimeType, data, contentLength) {
        private val headers = LinkedHashMap<String, Pair<String, String>>()
        private val finishOnce = AtomicBoolean(false)
        private var keepAliveConnection = true

        override fun setKeepAlive(useKeepAlive: Boolean) {
            super.setKeepAlive(useKeepAlive)
            keepAliveConnection = useKeepAlive
        }

        override fun closeConnection(close: Boolean) {
            super.closeConnection(close)
            if (close) headers["connection"] = "Connection" to "close"
            else headers.remove("connection")
        }

        override fun addHeader(name: String, value: String) {
            super.addHeader(name, value)
            headers[name.lowercase(Locale.ROOT)] = name to value
        }

        override fun send(outputStream: OutputStream) {
            val socketOutput = BufferedOutputStream(outputStream, SOCKET_BUFFER_BYTES)
            var succeeded = false
            try {
                val statusLine = getStatus()
                    ?: throw IOException("HTTP response không có status.")
                val writer = PrintWriter(OutputStreamWriter(socketOutput, StandardCharsets.UTF_8), false)
                writer.print("HTTP/1.1 ${statusLine.description}\r\n")
                getMimeType()?.let { writer.print("Content-Type: $it\r\n") }
                val date = SimpleDateFormat(
                    "E, dd MMM yyyy HH:mm:ss 'GMT'",
                    Locale.US
                ).apply { timeZone = TimeZone.getTimeZone("GMT") }.format(Date())
                if (!headers.containsKey("date")) writer.print("Date: $date\r\n")

                headers.values.forEach { (key, value) ->
                    if (!key.equals("content-length", ignoreCase = true) &&
                        !key.equals("transfer-encoding", ignoreCase = true)
                    ) {
                        writer.print("$key: $value\r\n")
                    }
                }

                if (contentLength >= 0L) {
                    writer.print("Content-Length: $contentLength\r\n")
                } else if (getRequestMethod() != Method.HEAD) {
                    writer.print("Transfer-Encoding: chunked\r\n")
                }
                if (!headers.containsKey("connection")) {
                    writer.print("Connection: ${if (keepAliveConnection) "keep-alive" else "close"}\r\n")
                }
                writer.print("\r\n")
                writer.flush()

                if (getRequestMethod() != Method.HEAD) {
                    val input = getData() ?: throw EOFException("Không có luồng dữ liệu.")
                    val buffer = ByteArray(TRANSFER_BUFFER_BYTES)
                    if (contentLength >= 0L) {
                        var remaining = contentLength
                        while (remaining > 0L) {
                            val wanted = minOf(buffer.size.toLong(), remaining).toInt()
                            val count = input.read(buffer, 0, wanted)
                            if (count < 0) throw EOFException("Luồng tệp kết thúc sớm hơn Content-Length.")
                            if (count == 0) continue
                            socketOutput.write(buffer, 0, count)
                            onBytesWritten(count)
                            remaining -= count.toLong()
                        }
                    } else {
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            socketOutput.write(Integer.toHexString(count).toByteArray(StandardCharsets.US_ASCII))
                            socketOutput.write(CRLF)
                            socketOutput.write(buffer, 0, count)
                            socketOutput.write(CRLF)
                            onBytesWritten(count)
                        }
                        socketOutput.write(CHUNKED_END)
                    }
                }
                socketOutput.flush()
                succeeded = true
            } catch (error: IOException) {
                android.util.Log.w("NQV-Share", "Kết nối tải tệp bị ngắt: ${error.message}")
                closeConnection(true)
            } finally {
                finish(succeeded)
            }
        }

        override fun close() {
            try {
                super.close()
            } finally {
                finish(false)
            }
        }

        private fun finish(success: Boolean) {
            if (finishOnce.compareAndSet(false, true)) onFinished(success)
        }
    }

    /**
     * Reuse a small worker pool for parallel file/range requests instead of
     * creating an unbounded new thread for every connection.
     */
    private class BoundedTransferRunner : NanoHTTPD.AsyncRunner {
        private val clients = ConcurrentHashMap.newKeySet<NanoHTTPD.ClientHandler>()
        private val executor = ThreadPoolExecutor(
            CORE_TRANSFER_THREADS,
            MAX_TRANSFER_THREADS,
            30L,
            TimeUnit.SECONDS,
            ArrayBlockingQueue(TRANSFER_QUEUE_CAPACITY),
            ThreadFactory { runnable ->
                Thread(runnable, "NQV-Share-Transfer").apply { isDaemon = true }
            },
            ThreadPoolExecutor.CallerRunsPolicy()
        )

        override fun exec(clientHandler: NanoHTTPD.ClientHandler) {
            clients.add(clientHandler)
            executor.execute(clientHandler)
        }

        override fun closed(clientHandler: NanoHTTPD.ClientHandler) {
            clients.remove(clientHandler)
        }

        override fun closeAll() {
            clients.toList().forEach { it.close() }
            executor.shutdownNow()
            clients.clear()
        }
    }

    private fun safeMimeType(value: String): String =
        value.takeIf { it.contains('/') && !it.contains('\n') && !it.contains('\r') }
            ?: "application/octet-stream"

    private fun encodeHeader(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun textResponse(status: Response.IStatus, message: String): Response =
        newFixedLengthResponse(status, "text/plain; charset=utf-8", message)

    private fun receiverPage(): String = """
<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#10152b">
<title>NQV Share · Nhận tệp</title>
<style>
:root{color-scheme:dark;--ink:#f7f8ff;--muted:#bac7e4;--line:rgba(220,232,255,.28);--glass:rgba(255,255,255,.10);--button:rgba(30,45,78,.94);--button-line:rgba(197,216,255,.70);--accent:#8fa8ff}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;color:var(--ink);font-family:system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:radial-gradient(ellipse at 10% 0%,#354e88 0,transparent 38%),radial-gradient(ellipse at 100% 25%,#543c78 0,transparent 36%),linear-gradient(145deg,#090f21,#111b37 62%,#17152e);padding:26px 16px 48px}
main{max-width:820px;margin:auto}
.top{display:flex;align-items:center;gap:13px;margin:8px 0 25px}
.logo{width:48px;height:48px;border-radius:17px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(255,255,255,.38),rgba(81,112,187,.30));border:1px solid rgba(235,242,255,.58);box-shadow:0 12px 32px #0007,inset 0 1px #ffffff80;font-weight:900;font-size:19px}
.eyebrow{font-size:12px;letter-spacing:.16em;color:#c7d4fb;text-transform:uppercase}
.top h1{font-size:21px;margin:2px 0 0}
.hero{padding:25px;border:1px solid var(--line);border-radius:30px;background:linear-gradient(135deg,rgba(255,255,255,.18),rgba(31,46,82,.73));box-shadow:0 24px 70px #0006,inset 0 1px rgba(255,255,255,.28);backdrop-filter:blur(24px);-webkit-backdrop-filter:blur(24px)}
.hero h2{font-size:clamp(25px,5vw,34px);line-height:1.13;margin:0 0 9px}
.hero p{margin:0;color:var(--muted);line-height:1.6}
.meta{display:flex;gap:8px;flex-wrap:wrap;margin-top:18px}
.pill{border:1px solid rgba(220,232,255,.30);border-radius:999px;padding:7px 12px;background:rgba(8,16,34,.48);color:#e7edff;font-size:12px}
.section{margin:25px 2px 12px;display:flex;align-items:center;justify-content:space-between;gap:12px}
.section h3{margin:0;font-size:17px}.count{font-size:12px;color:var(--muted)}
.list{display:grid;gap:13px}
.file{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;gap:14px;padding:14px;border:1px solid rgba(210,225,255,.34);border-radius:23px;background:linear-gradient(140deg,rgba(255,255,255,.12),rgba(22,35,64,.82));backdrop-filter:blur(19px);-webkit-backdrop-filter:blur(19px);box-shadow:0 13px 30px #0004,inset 0 1px #ffffff24}
.file-main{display:flex;align-items:center;gap:13px;min-width:0}
.preview-button{position:relative;width:112px;height:82px;flex:none;overflow:hidden;padding:0;border-radius:16px;background:rgba(7,14,29,.90);border:1px solid rgba(210,225,255,.52);box-shadow:0 8px 20px #0006,inset 0 1px #ffffff42;cursor:pointer}
.thumbnail{display:block;width:100%;height:100%;object-fit:cover}
.play-badge{position:absolute;inset:auto 8px 8px auto;display:grid;place-items:center;width:31px;height:31px;border-radius:50%;background:rgba(9,18,37,.94);border:1px solid rgba(255,255,255,.82);box-shadow:0 3px 12px #0008;color:#fff;font-size:13px}.preview-hint{position:absolute;inset:auto auto 8px 8px;padding:5px 8px;border-radius:9px;border:1px solid rgba(255,255,255,.62);background:rgba(8,15,31,.92);color:#fff;font-size:10px;font-weight:800;box-shadow:0 3px 10px #0008}
.preview-fallback{width:100%;height:100%;display:grid;place-items:center;color:#eef3ff;background:linear-gradient(145deg,#30436c,#18233f);font-size:25px}
.fileicon{width:48px;height:48px;border-radius:15px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(255,255,255,.22),rgba(47,70,112,.72));border:1px solid rgba(216,230,255,.28);font-size:20px;flex:none}
.fileinfo{min-width:0;flex:1}
.filename{font-weight:700;overflow-wrap:anywhere;line-height:1.38}
.filesize{font-size:12px;color:#c3cde5;margin-top:5px}
.file-actions{display:flex;align-items:center;gap:8px;justify-content:flex-end}
.glass-action{display:inline-flex;align-items:center;justify-content:center;gap:7px;min-height:44px;padding:10px 14px;border-radius:14px;border:1px solid var(--button-line);color:#fff;background:linear-gradient(145deg,rgba(76,99,151,.88),var(--button));box-shadow:0 8px 20px #0005,inset 0 1px rgba(255,255,255,.32);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);font:700 13px/1.1 system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;text-decoration:none;white-space:nowrap;cursor:pointer;transition:transform .16s ease,border-color .16s ease,filter .16s ease}
.glass-action:hover{filter:brightness(1.14);border-color:#e7eeff;transform:translateY(-1px)}
.glass-action:active{transform:translateY(0) scale(.98)}
.glass-action:focus-visible,.preview-button:focus-visible{outline:3px solid #dce7ff;outline-offset:3px}
.download-button{background:linear-gradient(135deg,rgba(90,119,205,.98),rgba(53,74,134,.98));border-color:rgba(220,232,255,.82)}
.all{display:flex;align-items:center;justify-content:center;width:100%;margin-top:16px;padding:16px;min-height:54px;border:1px solid rgba(222,232,255,.78);border-radius:19px;color:white;text-decoration:none;font-weight:800;background:linear-gradient(115deg,rgba(83,115,207,.98),rgba(125,80,180,.96));box-shadow:0 13px 30px #354a9c77,inset 0 1px #ffffff68;backdrop-filter:blur(18px);-webkit-backdrop-filter:blur(18px)}
.all:hover{filter:brightness(1.12)}
.foot{text-align:center;color:#b4c0dc;font-size:12px;margin-top:28px}
.empty{padding:30px;text-align:center;color:#d0d9ef;border:1px dashed rgba(207,224,255,.40);border-radius:20px;background:rgba(12,22,43,.56)}
.warn{font-size:12px;color:#cbd6ec;margin-top:14px;line-height:1.5}
.preview-backdrop{position:fixed;inset:0;z-index:20;display:none;place-items:center;padding:18px;background:rgba(3,7,17,.82);backdrop-filter:blur(18px);-webkit-backdrop-filter:blur(18px)}
.preview-backdrop.open{display:grid}
.preview-panel{width:min(100%,900px);max-height:94dvh;display:grid;grid-template-rows:auto minmax(0,1fr);gap:12px;padding:14px;border:1px solid rgba(221,233,255,.45);border-radius:24px;background:linear-gradient(145deg,rgba(44,61,99,.98),rgba(14,23,43,.98));box-shadow:0 26px 80px #000b,inset 0 1px #ffffff40}
.preview-bar{display:flex;align-items:center;gap:12px;min-width:0}
.preview-title{min-width:0;flex:1;font-weight:700;overflow-wrap:anywhere}
.preview-stage{min-height:0;display:grid;place-items:center;overflow:auto;border-radius:16px;background:rgba(1,4,12,.58);padding:8px}
.preview-large{display:block;max-width:100%;max-height:78dvh;object-fit:contain}
.preview-video{display:block;width:100%;max-height:78dvh;background:#000;border-radius:12px}
@media(max-width:560px){body{padding:18px 13px 34px}.hero{padding:21px;border-radius:25px}.file{grid-template-columns:minmax(0,1fr);gap:12px}.file-main{align-items:flex-start}.preview-button{width:104px;height:78px}.file-actions{justify-content:stretch}.file-actions .glass-action{flex:1}.preview-panel{padding:10px;border-radius:18px}}
@media(prefers-reduced-motion:reduce){.glass-action{transition:none}}
</style>
</head>
<body>
<main>
<div class="top"><div class="logo">NQ</div><div><div class="eyebrow">Chia sẻ trong mạng nội bộ</div><h1>NQV Share</h1></div></div>
<section class="hero"><h2>Tệp đã sẵn sàng<br>để tải xuống.</h2><p>Chạm vào ảnh hoặc video để xem trước, sau đó tải đúng tệp bạn cần. Tệp tải về luôn là bản gốc, không nén và không giảm chất lượng.</p><div class="meta"><span class="pill">Truyền nội bộ</span><span class="pill">Giữ nguyên tệp gốc</span><span class="pill" id="totalSize">Đang đọc danh sách…</span></div></section>
<div class="section"><h3>Danh sách tệp</h3><span class="count" id="count"></span></div>
<div class="list" id="files"><div class="empty">Đang tải danh sách tệp…</div></div>
<a class="all" id="downloadAll" href="#">↓&nbsp; Tải tất cả tệp (.ZIP)</a>
<div class="warn">Lưu ý: hãy chỉ tải tệp từ người gửi mà bạn tin tưởng. Khi người gửi dừng chia sẻ, liên kết này sẽ không còn hoạt động.</div>
<div class="foot">© Nông Quang Vinh · NQV Share</div>
</main>

<div class="preview-backdrop" id="previewBackdrop" role="dialog" aria-modal="true" aria-label="Xem trước tệp">
  <section class="preview-panel">
    <div class="preview-bar">
      <div class="preview-title" id="previewTitle">Xem trước</div>
      <button class="glass-action" id="closePreview" type="button" aria-label="Đóng cửa sổ xem trước">✕&nbsp; Đóng</button>
    </div>
    <div class="preview-stage" id="previewStage"></div>
  </section>
</div>

<script>
const params=new URLSearchParams(location.search),token=params.get('t')||'';
const withToken=path=>path+'?t='+encodeURIComponent(token);
const bytes=n=>{if(!n)return 'Không rõ dung lượng';const u=['B','KB','MB','GB','TB'];let i=0,v=n;while(v>=1024&&i<u.length-1){v/=1024;i++}return (i===0?Math.round(v):v.toFixed(1))+' '+u[i]};
const icon=m=>m.startsWith('image/')?'▧':m.startsWith('video/')?'▶':m.startsWith('audio/')?'♫':m.includes('pdf')?'PDF':'▤';
const backdrop=document.getElementById('previewBackdrop');
const stage=document.getElementById('previewStage');
const previewTitle=document.getElementById('previewTitle');
function closePreview(){const video=stage.querySelector('video');if(video){video.pause();video.removeAttribute('src');video.load()}stage.replaceChildren();backdrop.classList.remove('open')}
function openPreview(file){
  previewTitle.textContent=file.name;
  stage.replaceChildren();
  if(file.mime.startsWith('video/')){
    const video=document.createElement('video');video.className='preview-video';video.controls=true;video.autoplay=true;video.playsInline=true;video.preload='metadata';video.src=withToken('/preview/'+file.id+'/media');stage.append(video);
    video.play().catch(()=>{});
  }else{
    const image=document.createElement('img');image.className='preview-large';image.alt='Ảnh gốc: '+file.name;image.src=withToken('/preview/'+file.id+'/media');stage.append(image);
  }
  backdrop.classList.add('open');
}
document.getElementById('closePreview').addEventListener('click',closePreview);
backdrop.addEventListener('click',event=>{if(event.target===backdrop)closePreview()});
document.addEventListener('keydown',event=>{if(event.key==='Escape'&&backdrop.classList.contains('open'))closePreview()});

function createPreviewButton(file){
  const button=document.createElement('button');button.type='button';button.className='preview-button';
  button.setAttribute('aria-label',file.mime.startsWith('video/')?'Phát thử video '+file.name:'Xem ảnh lớn '+file.name);
  const image=document.createElement('img');image.className='thumbnail';image.alt='Ảnh thu nhỏ: '+file.name;image.loading='lazy';image.src=withToken('/preview/'+file.id+'/thumbnail');
  image.onerror=()=>{const fallback=document.createElement('span');fallback.className='preview-fallback';fallback.textContent=file.mime.startsWith('video/')?'▶':'▧';button.replaceChildren(fallback)};
  button.append(image);
  if(file.mime.startsWith('video/')){const play=document.createElement('span');play.className='play-badge';play.textContent='▶';play.setAttribute('aria-hidden','true');button.append(play);const hint=document.createElement('span');hint.className='preview-hint';hint.textContent='Phát thử';button.append(hint)}
  else{const hint=document.createElement('span');hint.className='preview-hint';hint.textContent='Mở ảnh';button.append(hint)}
  button.addEventListener('click',()=>openPreview(file));
  return button;
}

(async()=>{
 try{
   const response=await fetch(withToken('/api/files'));
   if(!response.ok)throw new Error('Liên kết đã hết hạn hoặc không hợp lệ.');
   const list=await response.json(),root=document.getElementById('files');root.replaceChildren();
   let total=0;
   for(const file of list){
     total+=file.size;
     const row=document.createElement('article');row.className='file';
     const main=document.createElement('div');main.className='file-main';
     if(file.preview){main.append(createPreviewButton(file))}
     else{const badge=document.createElement('div');badge.className='fileicon';badge.textContent=icon(file.mime||'');main.append(badge)}
     const info=document.createElement('div');info.className='fileinfo';
     const name=document.createElement('div');name.className='filename';name.textContent=file.name;
     const size=document.createElement('div');size.className='filesize';size.textContent=bytes(file.size);
     info.append(name,size);main.append(info);
     const actions=document.createElement('div');actions.className='file-actions';
     const download=document.createElement('a');download.className='glass-action download-button';download.textContent='↓  Tải về';download.href=withToken('/download/'+file.id);download.setAttribute('aria-label','Tải về '+file.name);
     actions.append(download);
     row.append(main,actions);root.append(row);
   }
   document.getElementById('count').textContent=list.length+' tệp';
   document.getElementById('totalSize').textContent=bytes(total);
   document.getElementById('downloadAll').href=withToken('/download-all.zip');
   if(!list.length)root.innerHTML='<div class="empty">Người gửi chưa chọn tệp nào.</div>';
 }catch(error){
   document.getElementById('files').textContent=error.message;
   document.getElementById('downloadAll').style.display='none';
 }
})();
</script>
</body>
</html>
""".trimIndent()

    private companion object {
        const val MAX_THUMBNAIL_EDGE = 512
        const val TRANSFER_BUFFER_BYTES = 256 * 1024
        const val SOCKET_BUFFER_BYTES = 256 * 1024
        const val CORE_TRANSFER_THREADS = 4
        const val MAX_TRANSFER_THREADS = 8
        const val TRANSFER_QUEUE_CAPACITY = 24
        const val MAX_COMPLETED_TRANSFERS = 5
        const val ZIP_PIPE_BUFFER_BYTES = 1024 * 1024
        const val ZIP_ENTRY_OVERHEAD_BYTES = 512L
        const val ZIP_END_OVERHEAD_BYTES = 22L
        val CRLF = "\r\n".toByteArray(StandardCharsets.US_ASCII)
        val CHUNKED_END = "0\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
        val RANGE_PATTERN = Regex("^bytes=(\\d*)-(\\d*)$")
    }
}
