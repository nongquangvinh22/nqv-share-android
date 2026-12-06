# Tiêu chí nghiệm thu NQV Share

## A. Build và cấu hình

- [ ] Gradle clean build hoàn tất không có lỗi.
- [ ] `testDebugUnitTest` hoàn tất.
- [ ] Artifact `app-debug.apk` được tạo và tải được từ GitHub Actions.
- [ ] Application ID đúng `vn.nongquangvinh.nqvshare`.
- [ ] APK cài và mở được trên Android 10 trở lên.

## B. Quyền và vòng đời hotspot

- [ ] Android 10–12 yêu cầu quyền vị trí khi bắt đầu chia sẻ; ứng dụng giải thích bằng tiếng Việt.
- [ ] Android 13 trở lên yêu cầu quyền Thiết bị ở gần.
- [ ] Không yêu cầu quyền đọc toàn bộ thư viện ảnh/bộ nhớ; chọn tệp qua SAF.
- [ ] Tạo được LocalOnlyHotspot khi Wi‑Fi sẵn sàng.
- [ ] Mật khẩu và SSID hiển thị đúng theo cấu hình Android cung cấp.
- [ ] Báo lỗi dễ hiểu khi hotspot bị từ chối, không có kênh hoặc chế độ Wi‑Fi xung đột.
- [ ] Nhấn Dừng giải phóng server và reservation.

## C. Truyền dữ liệu

- [ ] Chọn một và nhiều tệp ở các định dạng khác nhau.
- [ ] Tải riêng một ảnh: so sánh SHA-256 nguồn/đích, phải trùng nhau.
- [ ] Tải riêng một video: so sánh SHA-256 nguồn/đích, phải trùng nhau.
- [ ] Tải ZIP nhiều tệp: giải nén và so sánh SHA-256 từng tệp, phải trùng nhau.
- [ ] Tên tệp Unicode và tên trùng được xử lý an toàn.
- [ ] Dung lượng lớn được truyền theo luồng, không đọc toàn bộ tệp vào RAM.
- [ ] Tiến độ mỗi lượt tải tăng theo dữ liệu truyền.
- [ ] Token thiếu/sai bị từ chối; sau khi dừng, URL cũ không còn truy cập được.

## D. Trang nhận và giao diện

- [ ] Trang nhận mở trên trình duyệt Android và iOS.
- [ ] Danh sách hiển thị tên và dung lượng từng tệp.
- [ ] Có nút tải riêng và tải tất cả ZIP.
- [ ] Mã QR Wi‑Fi được camera nhận diện đúng là mạng Wi‑Fi.
- [ ] Mã QR URL mở đúng trang tải sau khi kết nối hotspot.
- [ ] Giao diện app và trang nhận hiển thị tiếng Việt.
- [ ] Màn hình chính và Giới thiệu hiển thị `© Nông Quang Vinh`.
- [ ] Kiểm tra bố cục trên điện thoại nhỏ và Vivo X200 Pro.

## E. Kiểm thử thiết bị bắt buộc trước phát hành

- [ ] Vivo X200 Pro (OriginOS 5): bật hotspot, nhận kết nối, truyền file lớn, dừng phiên.
- [ ] Một thiết bị Android khác: quét Wi‑Fi QR và URL QR.
- [ ] Một iPhone: kết nối SSID, mở Safari và tải tệp.
- [ ] Thử truyền đồng thời từ hai trình duyệt và kiểm tra tiến độ riêng từng lượt.
- [ ] Thử tắt Wi‑Fi, đóng ứng dụng, khóa màn hình và xác nhận thông báo/trạng thái lỗi phù hợp.

## Trạng thái ban đầu

Các mục trên là checklist nghiệm thu, không phải tuyên bố đã kiểm thử. Chỉ đánh dấu hoàn thành sau khi có kết quả chạy thực tế trên thiết bị và log build tương ứng.
