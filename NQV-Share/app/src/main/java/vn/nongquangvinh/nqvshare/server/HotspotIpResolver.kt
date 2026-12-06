package vn.nongquangvinh.nqvshare.server

/**
 * Chỉ chấp nhận địa chỉ IPv4 có khả năng thuộc giao diện SoftAP.
 *
 * Android không cung cấp IP máy chủ của LocalOnlyHotspot trực tiếp trong
 * LocalOnlyHotspotReservation, vì vậy phải dò giao diện mạng sau onStarted().
 * Tuyệt đối không lấy ngẫu nhiên một IP private của Wi-Fi STA/VPN làm link QR.
 */
internal object HotspotIpResolver {
    data class Candidate(val interfaceName: String, val ipv4: String)

    fun select(candidates: Iterable<Candidate>): String? {
        return candidates.mapNotNull { candidate ->
            val name = candidate.interfaceName
                .lowercase()
                .substringBefore('@')
                .substringBefore(':')
            val octets = parseIpv4(candidate.ipv4) ?: return@mapNotNull null

            val softApScore = when {
                name.contains("softap") -> 140
                name.startsWith("swlan") -> 130
                name.startsWith("ap") -> 125
                WLAN_SECONDARY.matches(name) -> 110
                name == "wlan0" && octets[3] == 1 -> 85
                else -> return@mapNotNull null
            }

            var score = softApScore
            if (octets[3] == 1) score += 30
            if (candidate.ipv4.startsWith("192.168.43.") ||
                candidate.ipv4.startsWith("192.168.49.")
            ) {
                score += 5
            }

            ScoredAddress(score, candidate.ipv4)
        }.maxWithOrNull(
            compareBy<ScoredAddress> { it.score }.thenBy { it.ipv4 }
        )?.ipv4
    }

    private data class ScoredAddress(val score: Int, val ipv4: String)

    private fun parseIpv4(value: String): List<Int>? {
        val parts = value.split('.')
        if (parts.size != 4) return null

        val octets = parts.map { it.toIntOrNull() ?: return null }
        if (octets.any { it !in 0..255 }) return null

        val first = octets[0]
        val second = octets[1]
        val isPrivate = first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168)

        if (!isPrivate || octets[3] == 0 || octets[3] == 255) return null
        return octets
    }

    private val WLAN_SECONDARY = Regex("^wlan[1-9][0-9]*(?:[._-].*)?$")
}
