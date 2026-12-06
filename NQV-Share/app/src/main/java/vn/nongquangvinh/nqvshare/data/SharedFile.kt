package vn.nongquangvinh.nqvshare.data

import android.net.Uri

/** Một mục được chọn bằng Storage Access Framework; không sao chép hay biến đổi dữ liệu gốc. */
data class SharedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val mimeType: String
)

data class TransferProgress(
    val id: String,
    val name: String,
    val sent: Long,
    val total: Long
) {
    val percent: Int
        get() = if (total <= 0L) 0 else ((sent.coerceAtMost(total) * 100L) / total).toInt()
}
