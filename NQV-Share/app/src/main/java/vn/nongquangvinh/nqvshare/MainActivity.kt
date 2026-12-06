package vn.nongquangvinh.nqvshare

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import vn.nongquangvinh.nqvshare.data.SharedFile
import vn.nongquangvinh.nqvshare.data.TransferProgress
import vn.nongquangvinh.nqvshare.server.HotspotController
import vn.nongquangvinh.nqvshare.server.ShareReady
import vn.nongquangvinh.nqvshare.ui.NQVShareTheme
import vn.nongquangvinh.nqvshare.ui.MainScreen

class MainActivity : ComponentActivity() {
    internal val selectedFiles = mutableStateListOf<SharedFile>()
    internal val transfers = mutableStateListOf<TransferProgress>()
    internal var session by mutableStateOf<ShareReady?>(null)
    internal var isStarting by mutableStateOf(false)
    internal var isSharing by mutableStateOf(false)
    internal var statusText by mutableStateOf("Sẵn sàng chia sẻ trong mạng nội bộ")
    internal var errorText by mutableStateOf<String?>(null)
    private lateinit var hotspotController: HotspotController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hotspotController = HotspotController(this)
        setContent {
            NQVShareTheme {
                val documentPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris -> addSelectedFiles(uris) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    if (grants.values.all { it }) startSharing()
                    else showError("NQV Share cần quyền Wi‑Fi lân cận để tạo điểm phát nội bộ. Hãy cấp quyền trong Cài đặt ứng dụng.")
                }

                MainScreen(
                    activity = this,
                    onPickFiles = { documentPicker.launch(arrayOf("*/*")) },
                    onStartSharing = {
                        val permissions = requiredHotspotPermissions()
                        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
                        if (missing.isEmpty()) startSharing() else permissionLauncher.launch(missing.toTypedArray())
                    },
                    onStopSharing = { stopSharing() },
                    onRemoveFile = { uri -> selectedFiles.removeAll { it.uri == uri } },
                    onClearError = { errorText = null }
                )
            }
        }
    }

    private fun requiredHotspotPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun addSelectedFiles(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        var added = 0
        uris.forEach { uri ->
            if (selectedFiles.any { it.uri == uri }) return@forEach
            try {
                contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) { /* Một số DocumentsProvider không hỗ trợ giữ quyền; quyền phiên hiện tại vẫn dùng được. */ }
            val nameAndSize = queryFileInfo(uri)
            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
            selectedFiles.add(SharedFile(uri, nameAndSize.first, nameAndSize.second, mime))
            added++
        }
        errorText = null
        statusText = if (added > 0) "Đã thêm $added tệp vào danh sách" else "Các tệp này đã có trong danh sách"
    }

    private fun queryFileInfo(uri: android.net.Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Tệp không tên"
        var size = -1L
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        return name to size
    }

    private fun startSharing() {
        if (selectedFiles.isEmpty()) {
            showError("Bạn chưa chọn tệp nào. Hãy chọn ít nhất một ảnh, video hoặc tệp trước khi chia sẻ.")
            return
        }
        val wifiManager = getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) {
            showError("Wi‑Fi đang tắt. Hãy bật Wi‑Fi trên điện thoại rồi nhấn Bắt đầu chia sẻ.")
            return
        }
        isStarting = true
        errorText = null
        statusText = "Đang tạo mạng Wi‑Fi nội bộ…"
        hotspotController.start(
            files = selectedFiles.toList(),
            onReady = { ready ->
                session = ready
                isStarting = false
                isSharing = true
                statusText = "Đang chia sẻ · ${selectedFiles.size} tệp sẵn sàng"
            },
            onError = { message ->
                isStarting = false
                isSharing = false
                session = null
                showError(message)
            }
        )
    }

    internal fun refreshProgress() {
        val latest = hotspotController.progressSnapshot()
        transfers.clear()
        transfers.addAll(latest)
    }

    private fun stopSharing() {
        hotspotController.stop()
        session = null
        transfers.clear()
        isStarting = false
        isSharing = false
        statusText = "Đã dừng chia sẻ. Mạng Wi‑Fi nội bộ đã được đóng."
        Toast.makeText(this, "Đã dừng chia sẻ", Toast.LENGTH_SHORT).show()
    }

    private fun showError(message: String) {
        errorText = message
        statusText = "Cần kiểm tra lại kết nối hoặc quyền truy cập"
    }

    internal fun copyText(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("NQV Share", text))
        Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        if (::hotspotController.isInitialized) hotspotController.stop()
        super.onDestroy()
    }
}
