package vn.nongquangvinh.nqvshare.ui

import android.net.Uri
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import vn.nongquangvinh.nqvshare.MainActivity
import vn.nongquangvinh.nqvshare.data.SharedFile
import vn.nongquangvinh.nqvshare.server.ShareReady

@RunWith(AndroidJUnit4::class)
class MainScreenLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun criticalTextButtonsAndQrCardsNeverOverlap() {
        composeRule.runOnIdle {
            val activity = composeRule.activity
            activity.selectedFiles.add(
                SharedFile(
                    uri = Uri.parse("content://nqv-share-test/image"),
                    name = "Anh chup man hinh thu nghiem ten tep rat dai 06-12-2026.jpg",
                    size = 6_700_000L,
                    mimeType = "image/jpeg"
                )
            )
            activity.session = ShareReady(
                ssid = "NQV Share Test",
                password = "NQV-Share-1234",
                url = "http://192.168.49.1:8765/?t=0123456789abcdef0123456789abcdef",
                wifiQr = "WIFI:T:WPA;S:NQV Share Test;P:NQV-Share-1234;;",
                linkQr = "http://192.168.49.1:8765/?t=0123456789abcdef0123456789abcdef"
            )
            activity.isSharing = true
            activity.errorText = "Lỗi mẫu để kiểm tra nút đóng"
            activity.statusText = "Đang chia sẻ · 1 tệp sẵn sàng"
        }

        val heroTitle = bounds("hero_title")
        val heroDescription = bounds("hero_description")
        assertNoOverlap("Tiêu đề hero và mô tả", heroTitle, heroDescription)

        val pills = listOf(
            bounds("feature_no_internet"),
            bounds("feature_no_compression"),
            bounds("feature_no_receiver_app")
        )
        pills.forEachIndexed { index, first ->
            pills.drop(index + 1).forEach { second ->
                assertNoOverlap("Các chip tính năng", first, second)
            }
        }

        val fileName = bounds("selected_file_name")
        val fileSize = bounds("selected_file_size")
        val fileRow = bounds("selected_file_row")
        val addButton = bounds("add_file_button")
        assertTrue("Tên file phải nằm trên dòng dung lượng", fileName.bottom <= fileSize.top)
        assertTrue("Dòng file phải kết thúc trước nút Thêm tệp", fileRow.bottom <= addButton.top)

        val wifiQr = bounds("qr_wifi_card")
        val linkQr = bounds("qr_link_card")
        assertNoOverlap("Hai thẻ QR", wifiQr, linkQr)

        bounds("download_link_row")
        bounds("download_url")

        listOf(
            "about_button",
            "dismiss_error_button",
            "add_file_button",
            "copy_ssid_button",
            "copy_password_button",
            "copy_url_button",
            "stop_share_button",
            "remove_file_button"
        ).forEach(::assertAction)

        composeRule.onNodeWithTag("about_button", useUnmergedTree = true).performClick()
        assertAction("close_about_button")
    }

    @Test
    fun startAndFilePickerActionsAreVisibleAndClickable() {
        composeRule.runOnIdle {
            composeRule.activity.selectedFiles.add(
                SharedFile(
                    uri = Uri.parse("content://nqv-share-test/second"),
                    name = "video-test.mp4",
                    size = 128_000L,
                    mimeType = "video/mp4"
                )
            )
        }
        assertAction("about_button")
        assertAction("add_file_button")
        assertAction("start_share_button")
        assertAction("remove_file_button")
    }

    private fun assertAction(tag: String) {
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertHasClickAction()
    }

    private fun bounds(tag: String): Rect {
        // Use unclipped layout coordinates: boundsInRoot is clipped to the
        // visible viewport, so off-screen children of verticalScroll can appear
        // as 0x0 even though their measured layout has a real position and size.
        val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
        val position = node.positionInRoot
        val size = node.size
        val bounds = Rect(
            left = position.x,
            top = position.y,
            right = position.x + size.width,
            bottom = position.y + size.height
        )
        assertTrue("Thành phần $tag phải có kích thước dương: $bounds", bounds.width > 0f && bounds.height > 0f)
        return bounds
    }

    private fun assertNoOverlap(label: String, first: Rect, second: Rect) {
        val overlaps = first.left < second.right &&
            first.right > second.left &&
            first.top < second.bottom &&
            first.bottom > second.top
        assertFalse("$label đang chồng nhau: $first / $second", overlaps)
    }
}
