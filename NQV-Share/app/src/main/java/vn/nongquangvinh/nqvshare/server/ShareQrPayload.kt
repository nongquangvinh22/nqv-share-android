package vn.nongquangvinh.nqvshare.server

/** Tạo nội dung QR theo chuẩn Wi-Fi và URL tải, chỉ dùng sau khi server đã bind thành công. */
internal object ShareQrPayload {
    fun wifi(ssid: String, password: String): String {
        require(ssid.isNotBlank()) { "Tên Wi‑Fi không được để trống." }
        require(password.isNotBlank()) { "Mật khẩu Wi‑Fi không được để trống." }
        return "WIFI:T:WPA;S:${escapeWifi(ssid)};P:${escapeWifi(password)};;"
    }

    fun link(ipv4: String, token: String, port: Int = 8765): String {
        require(isPrivateIpv4(ipv4)) { "Địa chỉ hotspot IPv4 không hợp lệ." }
        require(port in 1..65535) { "Cổng máy chủ không hợp lệ." }
        require(token.matches(Regex("^[a-fA-F0-9]{32}$"))) { "Mã phiên chia sẻ không hợp lệ." }
        return "http://$ipv4:$port/?t=$token"
    }

    private fun isPrivateIpv4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 } || octets[3] == 0 || octets[3] == 255) return false
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
    }

    private fun escapeWifi(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace(":", "\\:")
        .replace("\"", "\\\"")
}
