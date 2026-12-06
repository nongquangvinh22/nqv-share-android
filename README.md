# NQV Share

Ứng dụng Android chia sẻ ảnh, video và tệp qua mạng Wi-Fi cục bộ do điện thoại tạo bằng `LocalOnlyHotspot`. Thiết bị nhận chỉ cần trình duyệt; không cần Internet và không cần cài ứng dụng.

**Bản quyền: © Nông Quang Vinh**

## Mã nguồn

Mã nguồn Kotlin, Gradle và tài liệu được giải nén vào thư mục `NQV-Share/` bởi workflow ở lần chạy đầu tiên. Các tệp trong `archive-parts/` chỉ là gói truyền tải tạm thời; workflow sẽ loại bỏ chúng sau khi giải nén và commit toàn bộ cây dự án vào nhánh `main`.

Sau lần build đầu tiên, mở thư mục `NQV-Share/` để xem toàn bộ mã nguồn trực tiếp.

## Build APK

Workflow: `.github/workflows/android.yml`

Các bước:
- `gradle clean testDebugUnitTest assembleDebug`
- Kiểm tra tệp APK, định dạng và SHA-256.
- Đính kèm `app-debug.apk` thành artifact `NQV-Share-debug-APK`.

Mở **Actions → Android · Build APK → run mới nhất → Artifacts** để tải APK.

## Thông tin ứng dụng

- Application ID: `vn.nongquangvinh.nqvshare`
- Android tối thiểu: Android 10 (API 29)
- Kotlin + Jetpack Compose
- Tải riêng giữ nguyên byte dữ liệu gốc; ZIP dùng mức nén 0.

> `NQV-Share/docs/TIEU_CHI_NGHIEM_THU.md` là checklist nghiệm thu, không thay thế kiểm thử thực tế trên Vivo X200 Pro và thiết bị nhận.
