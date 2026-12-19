# Nối Google bằng Apps Script (làm 1 lần, dùng cho cả iPhone và Samsung)

Cách này chạy bằng quyền tài khoản Google của mày nên không bị bắt đăng nhập lại mỗi tuần. Dữ liệu được lưu vào thư mục `TaiSanBackup` trên Drive và các tab trong Google Sheet.

1. Vào https://script.google.com, bấm **Dự án mới (New project)**.
2. Xoá hết code mẫu, dán toàn bộ file `Code.gs` vào.
3. Tìm dòng `const TOKEN = 'DOI-CHUOI-NAY'` và đổi thành một chuỗi bí mật do mày tự đặt, dài và khó đoán (ví dụ `meo-9xK2pQ7vLm4`). Ghi lại chuỗi này.
4. Bấm **Deploy (Triển khai) > New deployment (Triển khai mới)**, bấm bánh răng chọn **Web app**.
   - **Execute as (Thực thi với tư cách):** Me (Tôi).
   - **Who has access (Ai có quyền truy cập):** **Anyone (Bất kỳ ai)**. Mã TOKEN ở bước 3 chính là khoá bảo vệ.
5. Bấm **Deploy**, cho phép quyền khi Google hỏi (nếu có cảnh báo chưa xác minh: **Advanced > Go to … (unsafe)**).
6. Copy **Web app URL** (kết thúc bằng `/exec`).
7. Trong app: **Cài đặt > Google Sheet / Drive > Cấu hình**, dán URL và TOKEN, tick "Tự đẩy lên sau mỗi thay đổi", bấm **Lưu**.

Đã dùng bản web trước đó thì dùng lại đúng URL và TOKEN cũ. Sau này sửa `Code.gs` thì phải **Deploy > Manage deployments > sửa > New version**, link không đổi.
Giá vàng app tự lấy trực tiếp, nên bản `Code.gs` cũ vẫn dùng tốt.
