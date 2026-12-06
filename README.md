# NQV Share

Ứng dụng Android chia sẻ ảnh, video và tệp qua mạng Wi‑Fi nội bộ do điện thoại tạo bằng `LocalOnlyHotspot`. Thiết bị nhận chỉ cần trình duyệt; không cần Internet và không cần cài ứng dụng.

**Bản quyền: © Nông Quang Vinh**

## Mã nguồn

Gói nguồn ban đầu: [NQV-Share-source.zip](./NQV-Share-source.zip).

Workflow GitHub Actions sẽ giải nén thành thư mục `NQV-Share/` và commit cây mã nguồn đầy đủ vào repository trước khi chạy build. Sau đó có thể xem trực tiếp mã Kotlin, tài liệu và cấu hình trong thư mục này.

## Build APK

Workflow: `.github/workflows/android.yml`

Thực hiện:
- `gradle clean testDebugUnitTest assembleDebug`
- Kiểm tra APK đầu ra.
- Đính kèm `app-debug.apk` thành artifact `NQV-Share-debug-APK`.

Mở **Actions → Android · Build APK → run mới nhất → Artifacts** để tải APK.

## Thông tin ứng dụng

- Application ID: `vn.nongquangvinh.nqvshare`
- Android tối thiểu: Android 10 (API 29)
- Kotlin + Jetpack Compose
- Không nén hoặc chuyển mã tệp khi tải riêng; tải tất cả đóng gói ZIP mức nén 0.

> Checklist trong `NQV-Share/docs/TIEU_CHI_NGHIEM_THU.md` là tiêu chí kiểm thử, không thay thế kiểm thử thực tế trên Vivo X200 Pro và thiết bị nhận.
