# NQV Share

**NQV Share** là ứng dụng Android chia sẻ ảnh, video và tệp trong mạng Wi‑Fi nội bộ do chính điện thoại tạo ra. Máy nhận chỉ cần trình duyệt, không phải cài ứng dụng và không cần Internet.

> © Nông Quang Vinh

## Tính năng

- Chọn nhiều tệp qua trình chọn tệp hệ thống Android (Storage Access Framework).
- Tạo điểm phát cục bộ bằng `WifiManager.startLocalOnlyHotspot()`; không dùng dữ liệu di động hay máy chủ Internet.
- HTTP server nhúng trong ứng dụng, trang nhận tối ưu cho trình duyệt điện thoại.
- Tải từng tệp ở dạng byte gốc; không resize, chuyển mã hay nén ảnh/video.
- Tải tất cả trong một tệp ZIP tạo ở mức nén 0 (không nén dữ liệu), không làm thay đổi nội dung tệp bên trong.
- Mã QR Wi‑Fi và mã QR đường dẫn tải; hiển thị SSID, mật khẩu, URL và tiến độ từng lượt tải.
- Dừng chia sẻ sẽ đóng HTTP server và giải phóng `LocalOnlyHotspotReservation`.
- Giao diện tiếng Việt với thẻ kính mờ, nền chuyển sắc, viền sáng và góc bo tròn.

## Cấu hình

| Thuộc tính | Giá trị |
|---|---|
| Tên ứng dụng | NQV Share |
| Application ID | `vn.nongquangvinh.nqvshare` |
| Ngôn ngữ | Kotlin + Jetpack Compose |
| Android tối thiểu | Android 10 (API 29) |
| Compile / Target SDK | 35 / 35 |
| Java | 17 |
| Gradle | 8.9 |

## Build APK bằng GitHub Actions

Workflow: `.github/workflows/android.yml`

1. Đẩy mã nguồn lên nhánh `main` hoặc `master`, hoặc mở tab **Actions** và chọn **Android · Build APK** → **Run workflow**.
2. Job chạy `gradle clean testDebugUnitTest assembleDebug`.
3. Khi thành công, mở run mới nhất → **Artifacts** → `NQV-Share-debug-APK`.
4. APK nằm tại `app/build/outputs/apk/debug/app-debug.apk`.

Workflow cài Java 17, Android SDK Platform 35 và Gradle 8.9; không yêu cầu Android Studio trên máy cá nhân.

## Cấu trúc

```text
NQV-Share/
├── .github/workflows/android.yml
├── app/
│   ├── src/main/AndroidManifest.xml
│   └── src/main/java/vn/nongquangvinh/nqvshare/
│       ├── MainActivity.kt
│       ├── data/
│       ├── server/
│       ├── ui/
│       └── util/
├── docs/
│   ├── HUONG_DAN_SU_DUNG.md
│   └── TIEU_CHI_NGHIEM_THU.md
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Quyền Android

- `NEARBY_WIFI_DEVICES`: Android 13 trở lên, dùng để tạo điểm phát cục bộ.
- `ACCESS_FINE_LOCATION` (chỉ đến API 32): quyền cần thiết trên Android 10–12 cho thao tác Wi‑Fi cục bộ.
- `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE`: phục vụ máy chủ HTTP nội bộ và quản lý Wi‑Fi.
- Ứng dụng không yêu cầu `READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` hoặc quyền truy cập toàn bộ bộ nhớ. Người dùng chủ động cấp quyền đọc URI thông qua trình chọn tệp hệ thống.

## Lưu ý an toàn và giới hạn hiện tại

- LocalOnlyHotspot chỉ tạo mạng cục bộ; máy nhận cần kết nối trực tiếp vào SSID do Android cấp. Điện thoại gửi phải giữ NQV Share đang mở trong khi truyền.
- Phiên HTTP dùng token ngẫu nhiên trong URL và được bảo vệ bởi mật khẩu Wi‑Fi của điểm phát. HTTP không có TLS; không dùng phiên chia sẻ này trên mạng không tin cậy và hãy dừng chia sẻ sau khi hoàn tất.
- Cổng HTTP mặc định là `8765`. Nếu cổng bận, lần khởi động sẽ báo lỗi; hiện tại chưa có cơ chế tự chọn cổng thay thế.
- Android/OEM có thể từ chối LocalOnlyHotspot khi điểm phát thường đang hoạt động, Wi‑Fi ở chế độ không tương thích hoặc chính sách thiết bị không cho phép.
- IP hotspot được phát hiện từ giao diện mạng của thiết bị, ưu tiên dải `192.168.43.x` / `192.168.49.x`; nếu firmware dùng dải khác, cần kiểm thử thực tế và có thể phải bổ sung cách lấy địa chỉ từ `LinkProperties`.
- Đây là bản nền tảng đầu tiên; cần nghiệm thu thực tế trên Vivo X200 Pro và nhiều thiết bị nhận trước khi phát hành rộng rãi.

## Bản quyền

© Nông Quang Vinh. NQV Share.
