# Kế hoạch: Tickets

> Cập nhật: 2026-11-06 · Nhánh: `feat/inbox-macros` · Thuộc P3 trong [inbox-settings-backlog.md](./inbox-settings-backlog.md)
>
> Các quyết định ở mục 0 đã chốt; câu 8 hiểu là "để sau" (câu trả lời trong file chỉ có dấu ".").

## 0. Quyết định

| # | Câu hỏi | Quyết định |
|---|---|---|
| 1 | Hướng thiết kế | **Hướng A, lưu ticket ở bảng riêng** để sau này mở rộng sang hướng B mà không phải làm lại (xem mục 3) |
| 2 | Trạng thái ticket | **4 trạng thái cố định, có tự động chuyển trạng thái** (xem mục 4) |
| 3 | Trường tuỳ chỉnh theo loại ticket | **Làm ngay trong MVP**: 5 kiểu trường, có trường bắt buộc (xem mục 5) |
| 4 | Ai được chuyển conversation thành ticket | **Người có `inbox:reply_conversations`** |
| 5 | Ai quản lý ticket type | **Người có `settings:general`** (Owner/Admin) |
| 6 | Email tự thành ticket (`convertToTickets`) | **Làm luôn trong MVP** |
| 7 | Mã ticket `#1024` tăng dần theo workspace | **Có** |
| 8 | Khách thấy trạng thái ticket (email "Ticket updates") | **Để sau** |
| 9 | Mức ưu tiên (priority) cho ticket | **Có**, 4 mức (xem mục 6) |

## 1. Ticket là gì, khác conversation thế nào

**Conversation** là luồng trao đổi: khách hỏi, agent trả lời. Trạng thái conversation trong hệ thống (`BOT_HANDLED`, `PENDING_AGENT`, `AGENT_HANDLED`, `RESOLVED`) cho biết **ai đang giữ** hội thoại (bot, hàng chờ, agent), không cho biết **yêu cầu của khách đã tiến triển tới đâu**.

**Ticket** dùng cho yêu cầu **cần theo dõi qua nhiều bước hoặc nhiều ngày**: báo lỗi cần đội kỹ thuật, hoàn tiền cần duyệt, khiếu nại cần điều tra. Ticket trả lời được những câu mà conversation không trả lời được:
- Đây là loại yêu cầu gì? (loại ticket)
- Đang ở bước nào, đang chờ ai? (trạng thái ticket)
- Gấp tới mức nào? (mức ưu tiên)
- Có đủ thông tin để xử lý chưa? (trường tuỳ chỉnh: mã đơn hàng, số tiền...)
- Khách và agent nhắc tới nó bằng gì? (mã `#1024`)

## 2. Hiện trạng trong project (đã kiểm tra code)

**Đã có nhưng chưa có logic phía sau:**
- Tab Settings › Tickets đang "Coming soon".
- Permission `inbox:change_ticket_type` trong `PermissionRegistry`.
- Settings › Email có công tắc **"Convert all inbound emails to tickets"** và ô **"Choose default ticket type"** (chỉ có "Tickets"). Giá trị lưu vào `TenantChannel.config` (jsonb) ở channel-service **nhưng không backend nào đọc**. Công tắc "Ticket updates" cũng chưa có tác dụng.

**Dùng lại được:** conversation (trạng thái, assign, team inbox, realtime), **SLA** (FRT/NRT/TTR), macro, auto-resolve job, `ChannelClient` để đọc cấu hình kênh.

## 3. Câu 1: ticket "gắn lên conversation" khác ticket "độc lập" thế nào

Ví dụ để so sánh: khách nhắn "Tôi chưa nhận được tiền hoàn của đơn #A123".

### Hướng A: ticket gắn lên conversation (1 ticket = 1 conversation)

- Agent bấm "Chuyển thành ticket" ngay trên hội thoại đó. Hội thoại trở thành ticket `#1024`, loại "Hoàn tiền".
- Mọi trao đổi tiếp theo với khách vẫn diễn ra **trong chính hội thoại đó**, dùng composer, macro, SLA như bình thường.
- Ticket hiện trong inbox như mọi hội thoại khác, kèm mã, loại, trạng thái; có view "Tickets" để lọc riêng.
- **Không làm được:** một ticket chung cho nhiều khách (ví dụ 50 khách cùng báo một lỗi), hoặc ticket nội bộ không có khách (ví dụ "Kế toán duyệt hoàn tiền").

### Hướng B: ticket độc lập

- Ticket là một đối tượng riêng, có trang riêng, **có thể không gắn với khách nào**, hoặc **liên kết với nhiều hội thoại**.
- Ví dụ: tạo ticket "Lỗi thanh toán thẻ Visa", liên kết 50 hội thoại của 50 khách; sửa xong thì đổi trạng thái ticket và báo cho cả 50 khách.
- Phải làm thêm: trang chi tiết ticket, danh sách ticket riêng, cách liên kết/bỏ liên kết hội thoại, gán người cho ticket tách khỏi gán hội thoại, SLA cho đối tượng không có tin nhắn.

### Đề xuất: hướng A, lưu ở bảng riêng

- Hành vi theo hướng A: phục vụ đúng nhu cầu cơ bản nhất của ticket là **theo dõi yêu cầu của từng khách qua nhiều bước**, và tận dụng ngay inbox, SLA, macro đã có.
- Dữ liệu lưu ở bảng `tickets` riêng (có `conversation_id`, ràng buộc duy nhất) chứ không thêm cột vào `conversations`. Sau này muốn có ticket nội bộ hoặc ticket liên kết nhiều hội thoại (hướng B) thì chỉ cần nới ràng buộc và thêm bảng liên kết, không phải chuyển dữ liệu.

## 4. Câu 2: trạng thái ticket

### Vì sao cần trạng thái riêng

Trạng thái conversation cho biết ai đang giữ hội thoại. Trạng thái ticket cho biết **yêu cầu đang ở bước nào**. Hai thứ khác nhau: một ticket "Chờ khách gửi ảnh hoá đơn" vẫn đang được agent giữ (`AGENT_HANDLED`), nhưng thực chất đang dừng chờ khách.

### 4 trạng thái đề xuất

| Trạng thái | Ý nghĩa | Ví dụ |
|---|---|---|
| **Mới** (`SUBMITTED`) | Vừa tạo, chưa ai bắt đầu xử lý | Email tự thành ticket lúc 2h sáng |
| **Đang xử lý** (`IN_PROGRESS`) | Có người đang làm | Agent đang kiểm tra với kế toán |
| **Chờ khách** (`WAITING_ON_CUSTOMER`) | Cần khách cung cấp thêm thông tin | Đã xin ảnh hoá đơn, khách chưa gửi |
| **Đã xử lý** (`RESOLVED`) | Xong | Đã hoàn tiền |

### Để trạng thái "có tác dụng": tự động chuyển trạng thái

Nếu chỉ để agent tự chọn bằng tay thì trạng thái dễ bị bỏ quên và sai. Đề xuất các luật tự động:

| Sự kiện | Ticket chuyển sang |
|---|---|
| Ticket ở **Mới** và được assign cho agent, hoặc agent gửi tin trả lời | **Đang xử lý** |
| Ticket ở **Chờ khách** và khách nhắn lại | **Đang xử lý** (và hiện lại trong danh sách cần xử lý) |
| Ticket chuyển sang **Đã xử lý** | Hội thoại cũng `RESOLVED` (SLA TTR tính là đạt) |
| Hội thoại đóng từ chỗ khác (nút Resolve, macro, auto-resolve) | Ticket **Đã xử lý** |
| Khách nhắn lại sau khi đã xử lý (hội thoại mở lại) | Ticket về **Đang xử lý** |

Agent vẫn chọn tay được mọi trạng thái trong sidebar (ví dụ chủ động chuyển sang "Chờ khách").

Thêm hai tác dụng khác của trạng thái:
- View "Tickets" trong inbox lọc được theo trạng thái (ví dụ chỉ xem ticket "Mới").
- **Gợi ý cho sau (ngoài MVP):** thời gian "Chờ khách" không tính vào SLA thời gian xử lý (TTR), giống cách Zendesk tạm dừng SLA khi chờ khách. Việc này cần thêm cơ chế tạm dừng cho SLA, nên để giai đoạn sau.

### Trạng thái tuỳ chỉnh theo workspace là gì

Là cho admin tự đặt thêm trạng thái theo quy trình riêng, ví dụ "Chờ đội kỹ thuật", "Chờ duyệt hoàn tiền", mỗi trạng thái thuộc một trong 4 nhóm trên. Hữu ích khi quy trình phức tạp, nhưng cần thêm màn hình quản lý trạng thái và mọi luật tự động phải dựa trên nhóm. **Đề xuất:** MVP dùng 4 trạng thái cố định; trạng thái tuỳ chỉnh để sau (mô hình dữ liệu vẫn để sẵn cột nhóm nên thêm sau không phải đổi cấu trúc).

## 5. Câu 3: trường tuỳ chỉnh theo loại ticket

### Là gì

Mỗi loại ticket có bộ thông tin riêng cần thu thập:

| Loại ticket | Trường tuỳ chỉnh |
|---|---|
| Hoàn tiền | Mã đơn hàng (chữ, bắt buộc), Số tiền (số), Lý do (chọn: Hàng lỗi / Giao sai / Khác) |
| Báo lỗi | Thiết bị (chọn: iOS / Android / Web), Mức ảnh hưởng (chọn), Có thể tái hiện (có/không) |
| Khiếu nại | Bộ phận liên quan (chọn), Ngày xảy ra (ngày) |

### Vì sao đề xuất làm ngay trong MVP

- Không có trường tuỳ chỉnh thì ticket chỉ còn là "hội thoại có nhãn loại", agent vẫn phải lục lại tin nhắn để tìm mã đơn hàng.
- Có trường bắt buộc thì ticket **được tạo ra là đủ thông tin để xử lý**, đúng mục đích của ticket.
- Là nền cho lọc/báo cáo sau này (ví dụ đếm ticket hoàn tiền theo lý do).

### Phạm vi đề xuất cho MVP

- Admin thêm trường khi tạo/sửa loại ticket: tên, kiểu (**chữ, số, chọn một, ngày, có/không**), bắt buộc hay không, thứ tự.
- Agent điền khi chuyển thành ticket và sửa được trong sidebar; trường bắt buộc chưa điền thì không tạo được ticket.
- Ticket tạo tự động từ email: trường bắt buộc được phép để trống, sidebar đánh dấu "thiếu thông tin" để agent bổ sung (cùng cách xử lý mà mô tả công tắc trên giao diện đang ghi).
- Định nghĩa trường lưu trong ticket type, giá trị lưu trong ticket (jsonb), cùng ở conversation-service. Không dùng `attribute-definitions` của taxonomy-service vì ở đó thuộc tính theo cả workspace, không theo từng loại ticket, và sẽ phải gọi chéo service khi validate.
- Sửa định nghĩa trường không làm mất giá trị đã nhập ở ticket cũ (giá trị của trường đã xoá vẫn giữ trong dữ liệu, chỉ không hiện).

## 6. Mức ưu tiên (đề xuất thêm)

- 4 mức: **Thấp, Bình thường (mặc định), Cao, Khẩn cấp**. Agent chọn khi tạo và sửa được trong sidebar.
- Tác dụng: hiện trên danh sách, lọc trong view Tickets, sắp xếp ticket gấp lên trên.
- Hệ thống hiện chưa có priority ở đâu, nên đây cũng là bước đầu cho "SLA theo priority" ở phần mở rộng của SLA.

## 7. Đề xuất MVP tổng hợp

### 7.1 Khái niệm

- **Ticket type**: tên, icon (emoji), mô tả, bật/tắt, danh sách trường tuỳ chỉnh. Quản lý ở Settings › Tickets.
- **Ticket**: mã tăng dần theo workspace, loại, tiêu đề, mô tả, trạng thái, mức ưu tiên, giá trị trường tuỳ chỉnh, người tạo, nguồn tạo (agent / email tự động), thời điểm tạo và đóng. Gắn với đúng một conversation.

### 7.2 Luồng chính

1. **Chuyển thành ticket** (cần `inbox:reply_conversations`): sidebar → "Chuyển thành ticket" → chọn loại, tiêu đề (mặc định lấy tiêu đề email hoặc tin nhắn đầu), mô tả, mức ưu tiên, điền trường của loại đó.
2. **Đổi loại ticket** (cần `inbox:change_ticket_type`): chuyển giá trị các trường trùng tên, các trường còn lại để trống.
3. **Trạng thái**: chọn tay hoặc tự động theo bảng ở mục 4.
4. **Email tự thành ticket**: kênh email bật `convertToTickets` thì email **mở hội thoại mới** sẽ tạo ticket loại `defaultTicketType` (đổi sang lưu id ticket type thay vì chữ "Tickets"), trạng thái "Mới".
5. **Inbox**: mã, trạng thái, mức ưu tiên hiện trên danh sách; view "Tickets" lọc theo trạng thái, loại, mức ưu tiên; header hội thoại hiện mã ticket.

### 7.3 Đặt ở service nào

**conversation-service**: ticket gắn chặt với conversation (đồng bộ trạng thái, SLA, luật tự động móc vào cùng các điểm mà SLA đang dùng). Đọc cờ `convertToTickets` của kênh qua `ChannelClient` đã có.

## 8. Ngoài MVP (giai đoạn sau)

- Khách xem trạng thái ticket, email "Ticket updates" khi đổi trạng thái.
- Trạng thái tuỳ chỉnh theo workspace.
- Thời gian "Chờ khách" không tính vào SLA TTR.
- Ticket nội bộ và ticket liên kết nhiều hội thoại (hướng B).
- SLA theo mức ưu tiên.
- Import ticket (`data:import`), báo cáo ticket.

## 9. Các giai đoạn (dự kiến)

1. ✅ **Backend**: ticket type (kèm định nghĩa trường), ticket, mã tăng dần, trạng thái và luật tự động, mức ưu tiên, validate trường, gateway.
2. ✅ **Settings › Tickets**: quản lý ticket type và trường tuỳ chỉnh; sửa ô "default ticket type" ở Settings › Email.
3. **Inbox**: chuyển thành ticket, sidebar ticket (trạng thái, ưu tiên, trường), danh sách và view Tickets.
4. ✅ **Email tự thành ticket**: đọc `convertToTickets` khi email mở hội thoại mới. Config kênh đến sẵn qua `verifyEmailChannel` nên không gọi thêm API; loại mặc định bị xoá/tắt hoặc chưa chọn thì bỏ qua (ghi log), không làm hỏng việc nhận email.

Phạm vi lớn hơn SLA; phần nặng nhất là trường tuỳ chỉnh (cả màn hình cấu hình lẫn nhập liệu) và các luật tự động chuyển trạng thái.
