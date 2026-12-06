package vn.nongquangvinh.nqvshare.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import vn.nongquangvinh.nqvshare.MainActivity
import vn.nongquangvinh.nqvshare.data.SharedFile
import vn.nongquangvinh.nqvshare.server.ShareReady
import vn.nongquangvinh.nqvshare.util.createQrBitmap

private val White = Color(0xFFF6F7FF)
private val Muted = Color(0xFFB8C2DF)
private val Glass = Color.White.copy(alpha = 0.105f)
private val GlassLine = Color.White.copy(alpha = 0.19f)
private val ButtonGlass = Color(0xFF26385D).copy(alpha = .96f)
private val ButtonGlassBorder = Color(0xFFD5E2FF).copy(alpha = .72f)
private val ButtonGlassShine = Color.White.copy(alpha = .28f)

@Composable
fun MainScreen(
    activity: MainActivity,
    onPickFiles: () -> Unit,
    onStartSharing: () -> Unit,
    onStopSharing: () -> Unit,
    onRemoveFile: (android.net.Uri) -> Unit,
    onClearError: () -> Unit
) {
    var showAbout by remember { mutableStateOf(false) }

    LaunchedEffect(activity.isSharing) {
        while (activity.isSharing) {
            activity.refreshProgress()
            delay(750)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF080D1D), Color(0xFF111A35), Color(0xFF1C1533), Color(0xFF0B1022))
                )
            )
    ) {
        Box(Modifier.size(230.dp).align(Alignment.TopStart).padding(start = 12.dp, top = 80.dp).blur(75.dp).background(Color(0xFF526FE2).copy(alpha = .28f), CircleShape))
        Box(Modifier.size(210.dp).align(Alignment.TopEnd).padding(end = 16.dp, top = 210.dp).blur(85.dp).background(Color(0xFF9B67D7).copy(alpha = .25f), CircleShape))
        Box(Modifier.size(190.dp).align(Alignment.BottomCenter).padding(bottom = 80.dp).blur(80.dp).background(Color(0xFF3C9EBC).copy(alpha = .13f), CircleShape))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 22.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Header(onAbout = { showAbout = true })
            HeroCard(isSharing = activity.isSharing, isStarting = activity.isStarting, status = activity.statusText)

            AnimatedVisibility(visible = activity.errorText != null) {
                GlassCard {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("⚠", color = Color(0xFFFFD18B), fontSize = 20.sp)
                        Column(Modifier.weight(1f)) {
                            Text("Cần chú ý", color = White, fontWeight = FontWeight.Bold)
                            Text(activity.errorText.orEmpty(), color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        TextButton(
                            onClick = onClearError,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(ButtonGlass).border(1.dp, ButtonGlassBorder, RoundedCornerShape(12.dp)).testTag("dismiss_error_button"),
                            colors = ButtonDefaults.textButtonColors(contentColor = White)
                        ) { Text("Đóng", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            SectionHeading("Tệp đã chọn", "${activity.selectedFiles.size} tệp")
            GlassCard {
                if (activity.selectedFiles.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 15.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = Color(0xFFC8D6FF), modifier = Modifier.size(28.dp))
                        }
                        Text("Chưa có tệp nào", color = White, fontWeight = FontWeight.SemiBold)
                        Text("Chọn nhiều ảnh, video hoặc tài liệu để gửi đi.", color = Muted, fontSize = 12.sp)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        activity.selectedFiles.forEach { file ->
                            SelectedFileRow(file = file, onRemove = { onRemoveFile(file.uri) })
                        }
                    }
                }
                OutlinedButton(
                    onClick = onPickFiles,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(54.dp).testTag("add_file_button"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Brush.linearGradient(listOf(ButtonGlassShine, ButtonGlassBorder, Color(0xFF9DB4FF).copy(alpha = .78f)))),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ButtonGlass,
                        contentColor = White
                    )
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (activity.selectedFiles.isEmpty()) "Chọn tệp từ thiết bị" else "Thêm tệp khác", fontWeight = FontWeight.SemiBold)
                }
            }

            if (activity.session == null) {
                Button(
                    onClick = onStartSharing,
                    enabled = !activity.isStarting && activity.selectedFiles.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(58.dp).shadow(20.dp, RoundedCornerShape(22.dp), ambientColor = Color(0xFF829BFF).copy(alpha = .34f)).border(1.dp, ButtonGlassShine, RoundedCornerShape(22.dp)).testTag("start_share_button"),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF435FAE).copy(alpha = .98f),
                        contentColor = Color(0xFFFFFFFF),
                        disabledContainerColor = Color(0xFF263149).copy(alpha = .96f),
                        disabledContentColor = Color(0xFFB4BED4)
                    )
                ) {
                    Icon(Icons.Outlined.Wifi, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(if (activity.isStarting) "Đang tạo mạng nội bộ…" else "Bắt đầu chia sẻ", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            } else {
                ShareSessionCard(
                    ready = activity.session!!,
                    onCopy = activity::copyText,
                    onStop = onStopSharing
                )
                if (activity.transfers.isNotEmpty()) {
                    val activeCount = activity.transfers.count { !it.finished }
                    val interruptedCount = activity.transfers.count { it.finished && !it.complete }
                    SectionHeading(
                        "Tiến độ & tốc độ truyền",
                        when {
                            activeCount > 0 -> "$activeCount lượt đang truyền"
                            interruptedCount > 0 -> "$interruptedCount lượt bị ngắt"
                            else -> "Đã truyền xong"
                        }
                    )
                    if (activeCount > 0) {
                        val aggregateBytesPerSecond = activity.transfers
                            .filter { !it.finished }
                            .sumOf { it.speedBytesPerSecond }
                        Text(
                            "Tổng tốc độ các kết nối: ${formatRate(aggregateBytesPerSecond)}",
                            color = Color(0xFFDCE5FF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                            activity.transfers.forEach { transfer ->
                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(transfer.name, color = White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                        Text(
                                            when {
                                                transfer.complete -> "Hoàn tất"
                                                transfer.finished -> "Bị ngắt"
                                                else -> "${transfer.percent}%"
                                            },
                                            color = when {
                                                transfer.complete -> Color(0xFF8DE4BC)
                                                transfer.finished -> Color(0xFFFFB7C4)
                                                else -> Color(0xFFC9D5FF)
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (transfer.percent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                        color = when {
                                            transfer.complete -> Color(0xFF75D6AC)
                                            transfer.finished -> Color(0xFFCF7188)
                                            else -> Color(0xFF9BB5FF)
                                        },
                                        trackColor = Color.White.copy(alpha = .13f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            if (transfer.total > 0L) "${formatBytes(transfer.sent)} / ${formatBytes(transfer.total)}" else formatBytes(transfer.sent),
                                            color = Muted,
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "${formatRate(transfer.speedBytesPerSecond)} · ${formatDuration(transfer.elapsedMillis)}",
                                            color = Color(0xFFDCE5FF),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                            Text(
                                "Tốc độ trung bình được tính từ byte đã gửi qua kết nối. Tải nhiều tệp hoặc nhiều đoạn Range có thể chạy song song.",
                                color = Muted,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                } else {
                    Text("Chưa có thiết bị nhận nào tải tệp. Tiến độ và MB/s sẽ xuất hiện tại đây.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Truyền trực tiếp · Không cần Internet", color = Muted.copy(alpha = .9f), fontSize = 11.sp)
            }
            Text("© Nông Quang Vinh", color = Color.White.copy(alpha = .55f), fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = Color(0xFF19223E),
            titleContentColor = White,
            textContentColor = Muted,
            title = { Text("Giới thiệu NQV Share", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("NQV Share giúp gửi ảnh, video và tệp dung lượng lớn giữa các thiết bị trong mạng Wi‑Fi nội bộ, không cần Internet và không làm giảm chất lượng tệp gốc.")
                    Text("Máy nhận dùng trình duyệt, không cần cài ứng dụng.")
                    Text("Phiên bản 1.0.3 · Android 10 trở lên")
                    Text("© Nông Quang Vinh", color = White, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAbout = false },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(ButtonGlass).border(1.dp, ButtonGlassBorder, RoundedCornerShape(12.dp)).testTag("close_about_button"),
                    colors = ButtonDefaults.textButtonColors(contentColor = White)
                ) { Text("Đóng", fontWeight = FontWeight.SemiBold) }
            }
        )
    }
}

@Composable
private fun Header(onAbout: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .shadow(15.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF9FB6FF).copy(alpha = .25f))
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(Color.White.copy(alpha = .34f), Color.White.copy(alpha = .08f))))
                .border(1.dp, Color.White.copy(alpha = .28f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("NQ", color = White, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = (-1).sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("NQV SHARE", color = Color(0xFFC0CDF3), fontSize = 10.sp, letterSpacing = 2.4.sp, fontWeight = FontWeight.Bold)
            Text("Chia sẻ thật dễ dàng", color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        IconButton(
            onClick = onAbout,
            modifier = Modifier.size(43.dp).shadow(10.dp, CircleShape).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF405782).copy(alpha = .96f), Color(0xFF202F50).copy(alpha = .96f))))
                .border(1.dp, ButtonGlassBorder, CircleShape)
                .testTag("about_button")
        ) {
            Icon(Icons.Outlined.Info, contentDescription = "Giới thiệu", tint = White)
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun HeroCard(isSharing: Boolean, isStarting: Boolean, status: String) {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (isSharing) Color(0xFF78E0B0) else Color(0xFF9EB2FF)))
                Text(if (isSharing) "ĐANG PHÁT MẠNG RIÊNG" else if (isStarting) "ĐANG KHỞI TẠO" else "SẴN SÀNG KẾT NỐI", color = Color(0xFFC6D4FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            }
            Text("Chuyển tệp\nkhông mất chất lượng.", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp, letterSpacing = (-.4).sp, modifier = Modifier.fillMaxWidth().testTag("hero_title"))
            Text("Tạo Wi‑Fi nội bộ ngay trên điện thoại. Thiết bị nhận quét mã QR và tải bằng trình duyệt.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.testTag("hero_description"))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 2
            ) {
                FeaturePill("Không Internet", "feature_no_internet")
                FeaturePill("Không nén gốc", "feature_no_compression")
                FeaturePill("Không cần app nhận", "feature_no_receiver_app")
            }
            Text(status, color = Color.White.copy(alpha = .63f), fontSize = 11.sp)
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ShareSessionCard(ready: ShareReady, onCopy: (String) -> Unit, onStop: () -> Unit) {
    SectionHeading("Thiết bị nhận kết nối", "Đang hoạt động")
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Wifi, contentDescription = null, tint = Color(0xFFBCCDFF), modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("Mạng Wi‑Fi riêng của NQV Share", color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            CredentialRow("Tên Wi‑Fi", ready.ssid, onCopy)
            CredentialRow("Mật khẩu", ready.password, onCopy)
            Text(
                "Băng tần Android cấu hình: ${ready.wifiBand}",
                color = Color(0xFFD4E1FF),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 3.dp)
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = .12f)))
            Text("Quét hai mã theo thứ tự", color = White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("1. Quét mã Wi‑Fi để kết nối vào mạng nội bộ. 2. Sau khi kết nối, quét mã trang tải bằng camera hoặc trình quét QR.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            // Put each QR on its own row on narrow phones so both codes remain large,
            // square and easy to scan. Use a two-column layout only when there is room.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 344.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        QrCard(
                            title = "1 · Kết nối Wi‑Fi",
                            subtitle = "Quét mã này để vào mạng NQV Share",
                            value = ready.wifiQr,
                            tag = "qr_wifi_card",
                            modifier = Modifier.fillMaxWidth(),
                            qrSize = 160.dp
                        )
                        QrCard(
                            title = "2 · Mở trang tải",
                            subtitle = "Quét sau khi đã kết nối Wi‑Fi",
                            value = ready.linkQr,
                            tag = "qr_link_card",
                            modifier = Modifier.fillMaxWidth(),
                            qrSize = 160.dp
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QrCard(
                            title = "1 · Kết nối Wi‑Fi",
                            subtitle = "Mã mạng",
                            value = ready.wifiQr,
                            tag = "qr_wifi_card",
                            modifier = Modifier.weight(1f),
                            qrSize = 142.dp
                        )
                        QrCard(
                            title = "2 · Mở trang tải",
                            subtitle = "Mã đường dẫn",
                            value = ready.linkQr,
                            tag = "qr_link_card",
                            modifier = Modifier.weight(1f),
                            qrSize = 142.dp
                        )
                    }
                }
            }
            Text("Đường dẫn tải", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color(0xFF101B33).copy(alpha = .94f)).border(1.dp, Color(0xFF9DB9F2).copy(alpha = .46f), RoundedCornerShape(15.dp)).padding(start = 12.dp, end = 5.dp, top = 6.dp, bottom = 6.dp).testTag("download_link_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    ready.url,
                    color = Color(0xFFE1E8FF),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f).testTag("download_url"),
                    maxLines = 3,
                    overflow = TextOverflow.Clip
                )
                IconButton(
                    onClick = { onCopy(ready.url) },
                    modifier = Modifier.size(42.dp).shadow(8.dp, CircleShape).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF526B9E), Color(0xFF283A60))))
                        .border(1.dp, ButtonGlassBorder, CircleShape)
                        .testTag("copy_url_button")
                ) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Sao chép liên kết", tint = White, modifier = Modifier.size(18.dp)) }
            }
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth().height(52.dp).shadow(14.dp, RoundedCornerShape(17.dp)).border(1.dp, Color(0xFFFFD9E2).copy(alpha = .60f), RoundedCornerShape(17.dp)).testTag("stop_share_button"),
                shape = RoundedCornerShape(17.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E3E58).copy(alpha = .98f), contentColor = Color.White)
            ) {
                Icon(Icons.Outlined.StopCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Dừng chia sẻ", fontWeight = FontWeight.Bold)
            }
            Text("Khi dừng, điểm phát Wi‑Fi và liên kết tải sẽ đóng ngay.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun QrCard(
    title: String,
    subtitle: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    qrSize: Dp = 150.dp
) {
    Card(
        modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(21.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .085f)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .19f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                title,
                color = White,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2
            )
            Image(
                bitmap = remember(value) { createQrBitmap(value, 420) }.asImageBitmap(),
                contentDescription = title,
                modifier = Modifier
                    .size(qrSize)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(8.dp)
            )
            Text(
                subtitle,
                color = Color(0xFFD0D9F4),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun CredentialRow(label: String, value: String, onCopy: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = Muted, fontSize = 11.sp)
            Text(value, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
        }
        IconButton(
            onClick = { onCopy(value) },
            modifier = Modifier.size(40.dp).shadow(7.dp, CircleShape).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF526B9E), Color(0xFF283A60))))
                .border(1.dp, ButtonGlassBorder, CircleShape)
                .testTag(if (label == "Tên Wi‑Fi") "copy_ssid_button" else "copy_password_button")
        ) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Sao chép $label", tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun SelectedFileRow(file: SharedFile, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).padding(vertical = 10.dp, horizontal = 2.dp).testTag("selected_file_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = .09f)), contentAlignment = Alignment.Center) {
            val icon = when {
                file.mimeType.startsWith("image/") -> Icons.Outlined.Image
                file.mimeType.startsWith("video/") -> Icons.Outlined.Movie
                else -> Icons.Outlined.Description
            }
            Icon(icon, contentDescription = null, tint = Color(0xFFC4D2FF), modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(file.name, color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp, modifier = Modifier.testTag("selected_file_name"))
            Text(if (file.size >= 0) formatBytes(file.size) else "Dung lượng không xác định", color = Muted, fontSize = 11.sp, modifier = Modifier.testTag("selected_file_size"))
        }
        TextButton(
            onClick = onRemove,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF65334A).copy(alpha = .96f))
                .border(1.dp, Color(0xFFFFC5D3).copy(alpha = .68f), RoundedCornerShape(12.dp))
                .testTag("remove_file_button"),
            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
        ) { Text("Xóa", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
    }
}

@Composable
private fun SectionHeading(title: String, trailing: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(trailing, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FeaturePill(text: String, tag: String) {
    Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .09f)).border(1.dp, Color.White.copy(alpha = .10f), CircleShape).padding(horizontal = 10.dp, vertical = 7.dp).testTag(tag)) {
        Text(text, color = Color(0xFFE5EBFF), fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GlassCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().shadow(18.dp, RoundedCornerShape(25.dp), ambientColor = Color.Black.copy(alpha = .13f)),
        shape = RoundedCornerShape(25.dp),
        colors = CardDefaults.cardColors(containerColor = Glass),
        border = BorderStroke(1.dp, GlassLine),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color.White.copy(alpha = .065f), Color.Transparent, Color.Black.copy(alpha = .025f))))
                .padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

private fun formatRate(bytesPerSecond: Long): String {
    val mbPerSecond = bytesPerSecond.toDouble() / 1_000_000.0
    return if (mbPerSecond >= 1.0) "%.2f MB/s".format(mbPerSecond)
    else "%.0f KB/s".format(bytesPerSecond.toDouble() / 1_000.0)
}

private fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return if (seconds < 60L) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "Không rõ"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = -1
    do { value /= 1024.0; index++ } while (value >= 1024 && index < units.lastIndex)
    return "%.1f %s".format(value, units[index])
}
