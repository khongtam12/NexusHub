---
title: Hướng dẫn tạo Webhook trong FlowDesk
authority_level: PRODUCT_DOC
visibility: PUBLIC
effective_from: "2026-05-15T00:00:00Z"
effective_to: null
owner_id: null
---

Webhook cho phép FlowDesk gửi thông báo tự động tới hệ thống ngoài mỗi khi có sự kiện xảy ra (tạo công việc mới, đổi trạng thái dự án, thêm thành viên). Tính năng này chỉ có ở gói Pro và Team.

Cách tạo webhook mới: vào Cài đặt workspace > mục Tích hợp > chọn Webhook > bấm "Thêm webhook". Nhập URL đích (phải là HTTPS), chọn loại sự kiện muốn nhận (có thể chọn nhiều loại cùng lúc), rồi bấm Lưu.

Sau khi tạo, hệ thống sẽ gửi một request thử (test ping) tới URL đó. Nếu URL trả về mã 2xx trong vòng 5 giây thì webhook được kích hoạt. Nếu thất bại, có thể bấm "Gửi lại test" để thử lại mà không cần tạo webhook mới.

Mỗi webhook có một khoá bí mật (signing secret) riêng, dùng để xác thực request thực sự đến từ FlowDesk — hệ thống nhận cần kiểm chữ ký trong header `X-FlowDesk-Signature` trước khi xử lý payload.

Webhook gửi lỗi liên tục (không phản hồi 2xx) trong 24 giờ sẽ tự động bị tạm ngưng; chủ workspace sẽ nhận email thông báo và có thể bật lại thủ công sau khi đã sửa lỗi ở hệ thống nhận.
