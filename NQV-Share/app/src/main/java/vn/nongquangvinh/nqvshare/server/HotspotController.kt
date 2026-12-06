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
import java.util.concurrent.Executor

data class ShareReady(
    val ssid: String,
    val password: String,
    val url: String,
    val wifiQr: String,
    val linkQr: String,
    val wifiBand: String = "Android tự chọn"
)

/**
 * Starts the Android LocalOnlyHotspot first, then discovers the IPv4 address
 * actually assigned to the hotspot interface. The HTTP listener binds to
 * 0.0.0.0 so a guessed/stale interface address can never cause EADDRNOTAVAIL.
 */
class HotspotController(context: Context) {
    private companion object {
        const val SOCKET_READ_TIMEOUT = 10_000
        const val SERVER_PORT = 8765
        const val HOTSPOT_IP_RETRY_COUNT = 24
        const val HOTSPOT_IP_RETRY_DELAY_MS = 300L
        const val SOFT_AP_BAND_2GHZ = 1
        const val SOFT_AP_BAND_5GHZ = 2
        const val WPA2_PSK_SECURITY_TYPE = 1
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

        var preferred5GhzAttempted = false
        var fallbackStarted = false

        val hotspotCallback = object : WifiManager.LocalOnlyHotspotCallback() {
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
                                bindAddress = "0.0.0.0",
                                port = SERVER_PORT
                            )
                            // NanoHTTPD.start() returns only after the socket has bound.
                            // Check the listener again before generating or publishing any QR.
                            httpServer.start(SOCKET_READ_TIMEOUT, false)
                            if (!httpServer.isAlive || httpServer.listeningPort != SERVER_PORT) {
                                httpServer.stopAndClear()
                                throw IllegalStateException(
                                    "Máy chủ chưa mở được cổng chia sẻ. Hãy dừng phiên cũ, kiểm tra Wi‑Fi rồi thử lại."
                                )
                            }

                            if (reservation !== newReservation) {
                                httpServer.stopAndClear()
                                return@Thread
                            }

                            server = httpServer
                            val url = ShareQrPayload.link(ip, token, SERVER_PORT)
                            val wifiQr = ShareQrPayload.wifi(credentials.first, credentials.second)
                            val ready = ShareReady(
                                ssid = credentials.first,
                                password = credentials.second,
                                url = url,
                                wifiQr = wifiQr,
                                linkQr = url,
                                wifiBand = readWifiBand(newReservation)
                            )

                            mainHandler.post {
                                if (reservation === newReservation &&
                                    httpServer.isAlive &&
                                    httpServer.listeningPort == SERVER_PORT
                                ) {
                                    onReady(ready)
                                } else {
                                    httpServer.stopAndClear()
                                    if (reservation === newReservation) {
                                        stop()
                                        onError("Máy chủ chia sẻ đã dừng trước khi tạo mã QR. Hãy thử bắt đầu chia sẻ lại.")
                                    }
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
                    server?.stopAndClear()
                    server = null
                    reservation = null
                    if (wasActive) {
                        mainHandler.post {
                            onError("Điểm phát Wi‑Fi nội bộ đã bị hệ thống dừng. Hãy kiểm tra Wi‑Fi rồi bắt đầu chia sẻ lại.")
                        }
                    }
                }

                override fun onFailed(reason: Int) {
                    if (preferred5GhzAttempted && !fallbackStarted) {
                        // Some Android 16 devices expose the configurable LocalOnlyHotspot API
                        // but the Wi-Fi driver or country policy may reject 5 GHz.
                        fallbackStarted = true
                        preferred5GhzAttempted = false
                        try {
                            wifiManager.startLocalOnlyHotspot(this, mainHandler)
                            return
                        } catch (_: Exception) {
                            // Fall through to the regular localized error below.
                        }
                    }

                    reservation = null
                    server?.stopAndClear()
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
        }

        try {
            preferred5GhzAttempted = tryStartPreferred5Ghz(hotspotCallback)
            if (!preferred5GhzAttempted) {
                wifiManager.startLocalOnlyHotspot(hotspotCallback, mainHandler)
            }
        } catch (e: SecurityException) {
            onError("Thiếu quyền Wi‑Fi lân cận hoặc vị trí. Hãy cấp quyền được yêu cầu rồi thử lại.")
        } catch (e: Exception) {
            onError("Không thể yêu cầu Android bật điểm phát Wi‑Fi nội bộ: ${e.localizedMessage ?: "lỗi không xác định"}")
        }
    }

    /**
     * Android 16/API 36 adds a public configurable LocalOnlyHotspot API. Older
     * releases cannot request a band and remain on Android's automatic choice.
     */
    private fun tryStartPreferred5Ghz(
        callback: WifiManager.LocalOnlyHotspotCallback
    ): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            val password = "NQV-" + ByteArray(9).also { SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }

            // The API 36 Builder, band constants and WifiManager overload are
            // resolved reflectively so the project can keep compileSdk 35.
            val configClass = Class.forName("android.net.wifi.SoftApConfiguration")
            val builderClass = Class.forName("android.net.wifi.SoftApConfiguration\$Builder")
            val builder = builderClass.getConstructor().newInstance()

            builderClass.getMethod("setSsid", String::class.java)
                .invoke(builder, "NQV-Share")
            builderClass.getMethod(
                "setPassphrase",
                String::class.java,
                Int::class.javaPrimitiveType!!
            ).invoke(builder, password, WPA2_PSK_SECURITY_TYPE)
            builderClass.getMethod("setBand", Int::class.javaPrimitiveType!!)
                .invoke(builder, SOFT_AP_BAND_5GHZ)

            val config = builderClass.getMethod("build").invoke(builder)
            val callbackExecutor = Executor { command: Runnable ->
                mainHandler.post(command)
            }
            val method = WifiManager::class.java.getMethod(
                "startLocalOnlyHotspotWithConfiguration",
                configClass,
                Executor::class.java,
                WifiManager.LocalOnlyHotspotCallback::class.java
            )
            method.invoke(wifiManager, config, callbackExecutor, callback)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun readWifiBand(
        reservation: WifiManager.LocalOnlyHotspotReservation
    ): String {
        // Public band identifiers are defined by Android 16/API 36.
        // Older versions cannot reliably expose a selectable band to apps.
        if (Build.VERSION.SDK_INT < 36) return "Android tự chọn"
        return try {
            val config = reservation.softApConfiguration
            val band = (config.javaClass.getMethod("getBand").invoke(config) as? Number)?.toInt()
                ?: return "Android tự chọn"
            val has2 = (band and SOFT_AP_BAND_2GHZ) != 0
            val has5 = (band and SOFT_AP_BAND_5GHZ) != 0
            when {
                has2 && has5 -> "2.4 + 5 GHz"
                has5 -> "5 GHz"
                has2 -> "2.4 GHz"
                else -> "Android tự chọn"
            }
        } catch (_: Exception) {
            "Android tự chọn"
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
            currentServer?.stopAndClear()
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
     * Find the IPv4 assigned to the active SoftAP interface. An ordinary private
     * Wi‑Fi/VPN address is not a safe QR target: only known SoftAP-style interface
     * names are accepted, with the wlan0/.1 case for devices that reuse wlan0.
     */
    private fun findHotspotIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<HotspotIpResolver.Candidate>()
            val ignoredNames = listOf(
                "rmnet", "ccmni", "pdp", "wwan", "cell", "tun", "dummy",
                "lo", "p2p", "aware", "clat", "rndis", "usb", "eth"
            )

            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue

                val interfaceName = network.name.lowercase()
                if (ignoredNames.any { interfaceName.contains(it) }) continue

                val addresses = network.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address !is Inet4Address ||
                        address.isLoopbackAddress ||
                        address.isLinkLocalAddress
                    ) continue

                    val ip = address.hostAddress ?: continue
                    candidates += HotspotIpResolver.Candidate(network.name, ip)
                }
            }

            HotspotIpResolver.select(candidates)
        } catch (_: Exception) {
            null
        }
    }

    private fun secureToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
