# Hướng dẫn sử dụng NQV Share

## 1. Chuẩn bị

- Điện thoại gửi chạy Android 10 trở lên, bật Wi‑Fi và mở NQV Share.
- Thiết bị nhận có camera quét QR và trình duyệt hiện đại.
- Không cần bật dữ liệu di động hoặc kết nối Internet.

## 2. Chọn tệp

1. Nhấn **Chọn tệp từ thiết bị**.
2. Chọn một hoặc nhiều ảnh, video, tài liệu hoặc tệp bất kỳ trong trình chọn của Android.
3. Có thể nhấn **Thêm tệp khác** để bổ sung. Tệp đã chọn được liệt kê cùng tên và dung lượng.
4. Nhấn **Xóa** cạnh một tệp nếu không muốn gửi tệp đó.

Ứng dụng chỉ đọc URI được người dùng chọn. Không có bước resize ảnh, chuyển mã video hoặc thay đổi nội dung tệp.

## 3. Bắt đầu chia sẻ

1. Nhấn **Bắt đầu chia sẻ**.
2. Cấp quyền **Thiết bị ở gần** trên Android 13 trở lên; Android 10–12 cần quyền vị trí. Android sẽ hiển thị hộp thoại quyền tương ứng khi bắt đầu phiên.
3. Chờ Android tạo điểm phát Wi‑Fi nội bộ.
4. NQV Share hiển thị tên Wi‑Fi, mật khẩu, hai mã QR và URL tải.

### Vì sao có hai mã QR?

- **Mã Wi‑Fi** dùng định dạng QR chuẩn `WIFI:` để điện thoại nhận có thể nhận diện thông tin mạng.
- **Mã trang tải** là QR URL `http://...` để mở trang nhận trong trình duyệt.

Đây là hai hành động khác nhau của hệ điều hành và camera, nên dùng hai mã riêng để tương thích tốt hơn với trình quét QR thông dụng.

## 4. Trên thiết bị nhận

1. Quét **Mã Wi‑Fi** và xác nhận kết nối vào mạng NQV Share.
2. Sau khi đã kết nối Wi‑Fi, quét **Mã trang tải**. Có thể nhập URL hiển thị trên máy gửi nếu camera không tự mở liên kết.
3. Trang NQV Share liệt kê tên và dung lượng từng tệp.
4. Nhấn **Tải về** để tải riêng một tệp hoặc **Tải tất cả tệp (.ZIP)** để tải gộp.

Tải riêng giữ nguyên byte gốc. ZIP được tạo ở mức nén 0 để tránh tốn thời gian nén; các tệp bên trong không bị biến đổi.

## 5. Theo dõi và kết thúc

- Máy gửi hiển thị tiến độ từng lượt tải khi trình duyệt nhận dữ liệu.
- Giữ ứng dụng mở trong lúc truyền.
- Khi xong, nhấn **Dừng chia sẻ**. Điểm phát Wi‑Fi và HTTP server được giải phóng; các URL của phiên đó không còn sử dụng được.

## 6. Xử lý lỗi thường gặp

| Thông báo / hiện tượng | Cách xử lý |
|---|---|
| Chưa chọn tệp | Chọn ít nhất một tệp rồi bắt đầu lại. |
| Thiếu quyền Wi‑Fi lân cận / vị trí | Cấp quyền trong hộp thoại hoặc Cài đặt ứng dụng. |
| Wi‑Fi đang tắt | Bật Wi‑Fi rồi thử lại. |
| Không thể bật điểm phát nội bộ | Tắt điểm phát cá nhân/điểm truy cập đang hoạt động, ngắt chế độ Wi‑Fi không tương thích rồi thử lại. |
| Không tìm được kênh Wi‑Fi | Tắt/bật Wi‑Fi rồi bắt đầu phiên mới. |
| Không mở được liên kết | Xác nhận máy nhận đã kết nối đúng SSID; quét lại URL mới nhất. |
| Liên kết hết hạn / không hợp lệ | Dừng phiên cũ và tạo phiên chia sẻ mới. |
| Tệp không tải hết | Không dừng ứng dụng hoặc hotspot; thử tải lại tệp đó. |

## Quyền riêng tư

NQV Share không gửi tệp lên dịch vụ đám mây. Phiên chia sẻ dùng mạng do Android tạo và mã token ngẫu nhiên. Vì trang tải chạy qua HTTP nội bộ, chỉ chia sẻ với người nhận mà bạn tin tưởng và dừng phiên ngay sau khi hoàn tất.
