package vn.nongquangvinh.nqvshare.server

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import vn.nongquangvinh.nqvshare.data.SharedFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

 data class ShareReady(
    val ssid: String,
    val password: String,
    val url: String,
    val wifiQr: String,
    val linkQr: String
)

/** Quản lý vòng đời LocalOnlyHotspot và HTTP server; không dùng dữ liệu di động/Internet. */
class HotspotController(context: Context) {
    private companion object {
        const val SOCKET_READ_TIMEOUT = 10_000
    }
    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var server: ShareHttpServer? = null

    fun start(
        files: List<SharedFile>,
        onReady: (ShareReady) -> Unit,
        onError: (String) -> Unit
    ) {
        if (files.isEmpty()) {
            onError("Bạn chưa chọn tệp nào để chia sẻ.")
            return
        }
        if (reservation != null || server != null) {
            onError("Phiên chia sẻ đang hoạt động. Hãy dừng phiên hiện tại trước.")
            return
        }
        try {
            wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(newReservation: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = newReservation
                    try {
                        val credentials = readCredentials(newReservation)
                        val token = secureToken()
                        val ip = findHotspotIp()
                        val httpServer = ShareHttpServer(appContext, files.toList(), token, bindAddress = ip)
                        httpServer.start(SOCKET_READ_TIMEOUT, false)
                        server = httpServer
                        val url = "http://$ip:8765/?t=$token"
                        val wifiQr = "WIFI:T:WPA;S:${escapeWifi(credentials.first)};P:${escapeWifi(credentials.second)};;"
                        mainHandler.post {
                            onReady(
                                ShareReady(
                                    ssid = credentials.first,
                                    password = credentials.second,
                                    url = url,
                                    wifiQr = wifiQr,
                                    linkQr = url
                                )
                            )
                        }
                    } catch (e: Exception) {
                        stop()
                        mainHandler.post { onError("Không thể khởi chạy máy chủ chia sẻ: ${e.localizedMessage ?: "lỗi không xác định"}") }
                    }
                }

                override fun onStopped() {
                    server?.stop()
                    server = null
                    reservation = null
                    mainHandler.post { onError("Điểm phát nội bộ đã bị hệ thống dừng. Hãy bắt đầu chia sẻ lại.") }
                }

                override fun onFailed(reason: Int) {
                    reservation?.close()
                    reservation = null
                    val message = when (reason) {
                        ERROR_NO_CHANNEL -> "Không tìm được kênh Wi‑Fi phù hợp. Hãy tắt/bật Wi‑Fi rồi thử lại."
                        ERROR_GENERIC -> "Android không thể bật điểm phát Wi‑Fi nội bộ. Hãy kiểm tra Wi‑Fi và thử lại."
                        ERROR_INCOMPATIBLE_MODE -> "Thiết bị đang dùng chế độ Wi‑Fi không tương thích. Hãy ngắt chia sẻ điểm phát Wi‑Fi khác rồi thử lại."
                        ERROR_TETHERING_DISALLOWED -> "Điểm phát Wi‑Fi đang bị hệ thống hoặc chính sách thiết bị vô hiệu hóa."
                        else -> "Không thể bật điểm phát nội bộ (mã lỗi $reason). Hãy kiểm tra Wi‑Fi và quyền lân cận."
                    }
                    mainHandler.post { onError(message) }
                }
            }, mainHandler)
        } catch (e: SecurityException) {
            onError("Thiếu quyền Wi‑Fi lân cận hoặc vị trí. Hãy cấp quyền được yêu cầu rồi thử lại.")
        } catch (e: Exception) {
            onError("Không thể khởi động điểm phát nội bộ: ${e.localizedMessage ?: "lỗi không xác định"}")
        }
    }

    fun progressSnapshot() = server?.progressSnapshot().orEmpty()

    fun stop() {
        try { server?.stop() } catch (_: Exception) { }
        server = null
        try { reservation?.close() } catch (_: Exception) { }
        reservation = null
    }

    private fun readCredentials(res: WifiManager.LocalOnlyHotspotReservation): Pair<String, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val config = res.softApConfiguration
            val ssid = config.ssid?.trim()?.takeIf { it.isNotBlank() } ?: "NQV-Share"
            val password = config.passphrase?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Android không cung cấp mật khẩu điểm phát. Hãy thử khởi động lại Wi‑Fi.")
            ssid to password
        } else {
            @Suppress("DEPRECATION")
            val config = res.wifiConfiguration
            val ssid = config?.SSID?.trim('"')?.takeIf { it.isNotBlank() } ?: "NQV-Share"
            val password = config?.preSharedKey?.trim('"')?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Không đọc được mật khẩu Wi‑Fi nội bộ trên thiết bị này.")
            ssid to password
        }
    }

    private fun findHotspotIp(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue
                val addresses = network.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                        val ip = address.hostAddress ?: continue
                        if (ip.startsWith("192.168.43.") || ip.startsWith("192.168.49.")) return ip
                    }
                }
            }
        } catch (_: Exception) { }
        // Android/AOSP thường dùng 192.168.43.1; không chọn IP Wi‑Fi/di động tùy ý.
        // Server sẽ báo lỗi nếu firmware không gán địa chỉ này cho interface hotspot.
        return "192.168.43.1"
    }

    private fun secureToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun escapeWifi(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace(":", "\\:")
        .replace("\"", "\\\"")
}
