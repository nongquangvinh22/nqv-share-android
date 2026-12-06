package vn.nongquangvinh.nqvshare.server

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import vn.nongquangvinh.nqvshare.data.SharedFile
import java.net.BindException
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

/**
 * Starts the Android LocalOnlyHotspot first, then discovers the IPv4 address
 * actually assigned to the hotspot interface. The HTTP listener binds to
 * 0.0.0.0 so a guessed/stale interface address can never cause EADDRNOTAVAIL.
 */
class HotspotController(context: Context) {
    private companion object {
        const val SOCKET_READ_TIMEOUT = 10_000
        const val HOTSPOT_IP_RETRY_COUNT = 12
        const val HOTSPOT_IP_RETRY_DELAY_MS = 250L
    }

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    @Volatile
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

                    // Network interfaces may appear a moment after onStarted().
                    // Do the bounded lookup and server startup off the UI thread.
                    Thread({
                        try {
                            val credentials = readCredentials(newReservation)
                            val ip = findHotspotIpWithRetry()

                            if (reservation !== newReservation) return@Thread

                            val token = secureToken()
                            val httpServer = ShareHttpServer(
                                appContext = appContext,
                                files = files.toList(),
                                accessToken = token,
                                bindAddress = "0.0.0.0"
                            )
                            httpServer.start(SOCKET_READ_TIMEOUT, false)

                            if (reservation !== newReservation) {
                                httpServer.stop()
                                return@Thread
                            }

                            server = httpServer
                            val url = "http://$ip:8765/?t=$token"
                            val wifiQr = "WIFI:T:WPA;S:${escapeWifi(credentials.first)};P:${escapeWifi(credentials.second)};;"
                            val ready = ShareReady(
                                ssid = credentials.first,
                                password = credentials.second,
                                url = url,
                                wifiQr = wifiQr,
                                linkQr = url
                            )

                            mainHandler.post {
                                if (reservation === newReservation) {
                                    onReady(ready)
                                } else {
                                    httpServer.stop()
                                }
                            }
                        } catch (e: SecurityException) {
                            stop()
                            mainHandler.post {
                                onError("Thiếu quyền cần thiết để khởi chạy chia sẻ Wi‑Fi nội bộ. Hãy cấp quyền Wi‑Fi lân cận trong Cài đặt ứng dụng rồi thử lại.")
                            }
                        } catch (e: Exception) {
                            stop()
                            val detail = when (e) {
                                is BindException -> "Không thể mở cổng máy chủ 8765 trên thiết bị. Hãy đóng phiên chia sẻ cũ rồi thử lại."
                                else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                                    ?: "lỗi không xác định"
                            }
                            mainHandler.post {
                                onError("Không thể khởi chạy máy chủ chia sẻ: $detail")
                            }
                        }
                    }, "NQV-Share-Server-Startup").start()
                }

                override fun onStopped() {
                    val wasActive = reservation != null || server != null
                    server?.stop()
                    server = null
                    reservation = null
                    if (wasActive) {
                        mainHandler.post {
                            onError("Điểm phát Wi‑Fi nội bộ đã bị hệ thống dừng. Hãy kiểm tra Wi‑Fi rồi bắt đầu chia sẻ lại.")
                        }
                    }
                }

                override fun onFailed(reason: Int) {
                    reservation = null
                    server?.stop()
                    server = null

                    val message = when (reason) {
                        ERROR_NO_CHANNEL -> "Không tìm được kênh Wi‑Fi phù hợp. Hãy tắt/bật Wi‑Fi rồi thử lại."
                        ERROR_GENERIC -> "Android không thể bật điểm phát Wi‑Fi nội bộ. Hãy kiểm tra Wi‑Fi và thử lại."
                        ERROR_INCOMPATIBLE_MODE -> "Thiết bị đang dùng chế độ Wi‑Fi không tương thích. Hãy ngắt điểm phát Wi‑Fi khác rồi thử lại."
                        ERROR_TETHERING_DISALLOWED -> "Điểm phát Wi‑Fi đang bị hệ thống hoặc chính sách thiết bị vô hiệu hóa."
                        else -> "Không thể bật điểm phát Wi‑Fi nội bộ (mã lỗi $reason). Hãy kiểm tra Wi‑Fi và quyền lân cận."
                    }
                    mainHandler.post { onError(message) }
                }
            }, mainHandler)
        } catch (e: SecurityException) {
            onError("Thiếu quyền Wi‑Fi lân cận hoặc vị trí. Hãy cấp quyền được yêu cầu rồi thử lại.")
        } catch (e: Exception) {
            onError("Không thể yêu cầu Android bật điểm phát Wi‑Fi nội bộ: ${e.localizedMessage ?: "lỗi không xác định"}")
        }
    }

    fun progressSnapshot() = server?.progressSnapshot().orEmpty()

    fun stop() {
        val currentServer = server
        server = null

        // Clear the reference before close(), because Android may call onStopped
        // asynchronously as a consequence of closing the reservation ourselves.
        val currentReservation = reservation
        reservation = null

        try {
            currentServer?.stop()
        } catch (_: Exception) {
        }
        try {
            currentReservation?.close()
        } catch (_: Exception) {
        }
    }

    private fun readCredentials(res: WifiManager.LocalOnlyHotspotReservation): Pair<String, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val config = res.softApConfiguration
            val ssid = config.ssid?.trim()?.takeIf { it.isNotBlank() } ?: "NQV-Share"
            val password = config.passphrase?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Android không cung cấp mật khẩu điểm phát. Hãy thử tắt/bật Wi‑Fi rồi chia sẻ lại.")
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

    private fun findHotspotIpWithRetry(): String {
        repeat(HOTSPOT_IP_RETRY_COUNT) { attempt ->
            findHotspotIp()?.let { return it }
            if (attempt < HOTSPOT_IP_RETRY_COUNT - 1) {
                Thread.sleep(HOTSPOT_IP_RETRY_DELAY_MS)
            }
        }

        throw IllegalStateException(
            "Điểm phát Wi‑Fi đã bật nhưng Android chưa cung cấp địa chỉ IPv4 cho mạng nội bộ. " +
                "Hãy tắt/bật Wi‑Fi, ngắt các điểm phát khác rồi thử bắt đầu chia sẻ lại."
        )
    }

    /**
     * Prefer an interface that looks like Android SoftAP (ap0/softap/swlan/wlan1).
     * Some vendors reuse wlan0, so a private IPv4 on that interface is also accepted.
     * Cellular, VPN, loopback and peer-to-peer interfaces are excluded.
     */
    private fun findHotspotIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<Pair<Int, String>>()

            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue

                val interfaceName = "${network.name} ${network.displayName}".lowercase()
                val ignoredNames = listOf("rmnet", "ccmni", "pdp", "wwan", "cell", "tun", "dummy", "lo", "p2p", "aware")
                if (ignoredNames.any { interfaceName.contains(it) }) continue

                val isSoftApInterface = listOf("softap", "swlan", "wlan1").any { interfaceName.contains(it) } ||
                    interfaceName.trim().startsWith("ap")

                val addresses = network.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue

                    val octets = address.address.map { it.toInt() and 0xFF }
                    if (!isPrivateIpv4(octets)) continue

                    val ip = address.hostAddress ?: continue
                    var score = when {
                        isSoftApInterface -> 120
                        interfaceName.contains("wlan0") -> 55
                        else -> 10
                    }
                    if (ip.startsWith("192.168.43.") || ip.startsWith("192.168.49.")) score += 60
                    if (octets[3] == 1) score += 15

                    candidates += score to ip
                }
            }

            candidates.maxByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    private fun isPrivateIpv4(octets: List<Int>): Boolean {
        if (octets.size != 4) return false
        val first = octets[0]
        val second = octets[1]
        return first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168)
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
        .replace('"'.toString(), "\\\"")
}
