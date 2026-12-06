package vn.nongquangvinh.nqvshare.data

import android.net.Uri

/** Một mục được chọn bằng Storage Access Framework; không sao chép hay biến đổi dữ liệu gốc. */
data class SharedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val mimeType: String
)

/** Tốc độ trung bình tính từ số byte đã gửi thành công qua socket. */
data class TransferProgress(
    val id: String,
    val name: String,
    val sent: Long,
    val total: Long,
    val speedBytesPerSecond: Long = 0L,
    val elapsedMillis: Long = 0L,
    val complete: Boolean = false,
    val finished: Boolean = false
) {
    val percent: Int
        get() = if (complete) 100 else if (total <= 0L) 0 else
            ((sent.coerceAtMost(total).toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)

    /** Decimal MB/s, matching the usual network throughput unit. */
    val speedMegabytesPerSecond: Double
        get() = speedBytesPerSecond.toDouble() / 1_000_000.0

    /** Binary MiB/s, useful when comparing file-size-based benchmarks. */
    val speedMebibytesPerSecond: Double
        get() = speedBytesPerSecond.toDouble() / (1024.0 * 1024.0)
}
