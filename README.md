# Bunny Assistant
1 app gồm 3 app nhỏ: **Giao dịch** (cũ: Thỏ thủ quỹ), **Tiết kiệm** (cũ: Mèo tiết kiệm), **Lịch sử thông báo** (cũ: Sổ Thông Báo).

## Dùng
- Vuốt từ trái sang phải (ở bất kỳ đâu trừ thanh menu dưới) để kéo app trượt ra, lộ 3 biểu tượng trắng trên nền đen ở giữa màn hình. Bấm biểu tượng để chuyển app, bấm vào app hoặc vuốt ngược để đóng.
- Giao dịch và Tiết kiệm: đổi tab bằng cách bấm hoặc nhấn giữ rồi lướt ngón tay trên thanh menu dưới (vuốt nội dung phía trên không còn đổi tab).
- Khoá ứng dụng (PIN / Face ID) chỉ cài trong Giao dịch, khoá cả 3 app.
- Lịch sử thông báo có tab Lưu trữ: mở 1 thông báo, bấm Lưu trữ để sao chép sang đó (không bị xoá theo thời hạn lưu).
- Sao lưu / Apps Script / máy chính-phụ vẫn cài riêng trong từng app (file Apps Script nằm ở thư mục AppsScript).

## Phím tắt (tự động hoá "Thông báo")
Trong 1 tự động hoá có thể thêm cả 2 tác vụ của Bunny Assistant:
- "Thêm giao dịch từ thông báo" -> vào Giao dịch (ô Nội dung).
- "Lưu thông báo" -> vào Lịch sử thông báo (Ứng dụng, Tiêu đề, Phụ đề, Nội dung, Ngày, Bundle ID).

## Cài đè
Bundle id là com.thothuquy.app, giống Thỏ thủ quỹ v4, nên cài đè giữ nguyên dữ liệu Giao dịch.
Tiết kiệm và Lịch sử thông báo là dữ liệu mới (khác app gốc): dùng Nhập file JSON / Tải về từ Sheet để chuyển sang.

## Build
- GitHub: đẩy cả thư mục (có .github) lên nhánh main, tab Actions > Build IPA > tải BunnyAssistant-ipa. Workflow dùng macos-26 (giữ phần AI của Lịch sử thông báo); nếu runner không có thì đổi thành macos-15.
- Mac: bấm đúp Build-iOS.command hoặc chạy ./build-ipa.sh.

## Sao lưu Lịch sử thông báo
- "Đẩy lên Sheet" / "Tải về từ Sheet" giờ sao lưu cả cài đặt, lưu trữ, ảnh đại diện, gộp hội thoại, quy tắc tài chính, icon app tự đặt.
  Cần dán bản `AppsScript/LichSu-Code.gs` mới vào Google Sheet rồi Triển khai lại (phiên bản mới).
- URL và khóa bí mật không nằm trong bản sao lưu: máy mới nhập lại 2 ô này rồi bấm "Tải về từ Sheet".
- Xuất JSON cũng chứa toàn bộ. Lưu file JSON vào iCloud Drive qua bảng chia sẻ (Lưu vào Tệp).

## Bản Android (Galaxy Z Flip 7)
Thư mục `android/` là cùng 3 app nhỏ, dùng chung giao diện web ở `Web/`. Cài đè lên bản Android cũ của Thỏ thủ quỹ được
(cùng `com.thothuquy.app` và cùng khóa ký `thothuquy.p12`).

**Build:** đẩy cả thư mục lên GitHub, tab Actions > "Build Android APK" > tải `BunnyAssistant-apk`. Hoặc tự build bằng Android Studio (mở thư mục `android`)
hoặc `cd android && gradle assembleRelease` (cần JDK 17, gradle 8.9).

**Lần đầu dùng:**
1. Cài APK. Nếu Android chặn mục Truy cập thông báo ("Cài đặt bị hạn chế"): Cài đặt > Ứng dụng > Bunny Assistant > ⋮ > Cho phép cài đặt bị hạn chế.
2. Mở app > Lịch sử thông báo > Cài đặt > "Cấp quyền đọc thông báo" và bật Bunny Assistant. Nên tắt tối ưu pin cho app để không bị hệ thống ngắt.
3. Chọn app được lưu vào Lịch sử thông báo: bánh răng ⚙ trong ngăn kéo bên trái (vuốt từ trái sang phải).
4. Giao dịch: chọn app ngân hàng trong Rule như bản Android cũ.

**Khác bản iPhone:** không có Recap AI và AI nhận giao dịch (tạm bỏ). Dịch tiếng Trung dùng Google. Icon app lấy thẳng từ app đã cài. Bấm tên app để mở đúng app.

## Mở app bằng địa chỉ (iPhone)
`bunny://giaodich`, `bunny://tietkiem`, `bunny://lichsu` mở thẳng app nhỏ tương ứng (dùng được trong Phím tắt, Safari, widget). Đang bật khóa thì sau khi mở khóa sẽ vào đúng app nhỏ đó.

## Android: huy hiệu không gian khác
Thông báo từ Dual Messenger, hồ sơ công việc, Thư mục bảo mật có huy hiệu nhỏ ở góc icon app (và được tách nhóm riêng).

## Lưu ý khi tạo Phím tắt trên iPhone (hay bị miss thông báo)
**Đừng gom tất cả app vào 1 Phím tắt / 1 tự động hóa.** Khi 1 thông báo đến, Phím tắt đó chạy; nếu nó chưa chạy xong mà thông báo kế tiếp đã tới thì
lần chạy kế tiếp không kịp khởi động và thông báo đó bị miss (hay gặp khi nhiều thông báo đến liên tục).

**Cách khắc phục (đã kiểm chứng):** mỗi app 1 tự động hóa riêng.
1. Phím tắt > Tự động hóa > Tạo > **Thông báo** > chọn **đúng 1 app**.
2. Thêm tác vụ **Lưu thông báo** (Lịch sử thông báo) và/hoặc **Thêm giao dịch từ thông báo** (Giao dịch) của Bunny Assistant, điền các trường như hướng dẫn.
3. Chọn "Chạy ngay" và tắt "Thông báo khi chạy".
4. Lặp lại cho từng app. Mỗi app có Phím tắt riêng nên các thông báo của các app khác nhau không còn chờ nhau.

## Android: AI bằng Gemini (khóa API của bạn)
Lịch sử thông báo > Cài đặt > Gemini: dán khóa API (lấy miễn phí ở aistudio.google.com), có nút Thử kết nối. Bật các tính năng: tóm tắt thông báo chưa đọc ở đầu trang,
Recap thống kê, nhận xét thu chi. Thông báo OTP không bao giờ được gửi đi, dãy số dài (số tài khoản, thẻ) bị che. Khóa chỉ lưu trên máy, không vào bản sao lưu.
