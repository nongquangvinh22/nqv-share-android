package vn.nongquangvinh.nqvshare.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HotspotNetworkTest {
    @Test
    fun selectsSoftApAddressInsteadOfRegularWifiClientAddress() {
        val selected = HotspotIpResolver.select(
            listOf(
                HotspotIpResolver.Candidate("wlan0", "192.168.1.23"),
                HotspotIpResolver.Candidate("ap0", "192.168.49.1"),
                HotspotIpResolver.Candidate("rmnet_data0", "10.12.0.2")
            )
        )

        assertEquals("192.168.49.1", selected)
    }

    @Test
    fun refusesToGuessFromUnrelatedPrivateInterfaces() {
        val selected = HotspotIpResolver.select(
            listOf(
                HotspotIpResolver.Candidate("wlan0", "192.168.1.23"),
                HotspotIpResolver.Candidate("tun0", "10.8.0.1"),
                HotspotIpResolver.Candidate("rmnet_data0", "10.12.0.2")
            )
        )

        assertNull(selected)
    }

    @Test
    fun allowsWlan0OnlyWhenItHasTheHotspotHostAddress() {
        assertEquals(
            "192.168.43.1",
            HotspotIpResolver.select(listOf(HotspotIpResolver.Candidate("wlan0", "192.168.43.1")))
        )
        assertNull(
            HotspotIpResolver.select(listOf(HotspotIpResolver.Candidate("wlan0", "192.168.43.27")))
        )
    }

    @Test
    fun createsValidLinkWithPrivateHotspotAddressAndSessionToken() {
        assertEquals(
            "http://192.168.49.1:8765/?t=0123456789abcdef0123456789abcdef",
            ShareQrPayload.link("192.168.49.1", "0123456789abcdef0123456789abcdef")
        )
    }

    @Test
    fun bothWifiAndDownloadPayloadsFitIntoQrCodes() {
        val wifi = ShareQrPayload.wifi("NQV Share", "12345678")
        val link = ShareQrPayload.link(
            "192.168.49.1",
            "0123456789abcdef0123456789abcdef"
        )
        val writer = com.google.zxing.qrcode.QRCodeWriter()
        val hints = mapOf(com.google.zxing.EncodeHintType.MARGIN to 4)

        listOf(wifi, link).forEach { payload ->
            val matrix = writer.encode(payload, com.google.zxing.BarcodeFormat.QR_CODE, 420, 420, hints)
            org.junit.Assert.assertEquals(420, matrix.width)
            org.junit.Assert.assertEquals(420, matrix.height)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesToCreateLinkWithNonPrivateIp() {
        ShareQrPayload.link("8.8.8.8", "0123456789abcdef0123456789abcdef")
    }

    @Test
    fun escapesWifiQrReservedCharacters() {
        assertEquals(
            "WIFI:T:WPA;S:NQV\\;Room\\,One;P:a\\:b\\\\c\\\"z;;",
            ShareQrPayload.wifi("NQV;Room,One", "a:b\\c\"z")
        )
    }
}
