# Backlog: Inbox Details Sidebar & Settings

> Cập nhật: 2026-11-06
> Phạm vi: `features/dashboard/inbox/components/inbox-details-sidebar.tsx` và `features/dashboard/settings/components/settings-sidebar.tsx`.
> File này chỉ liệt kê việc cần làm theo thứ tự ưu tiên. Khi bắt đầu làm tính năng nào thì mới phân tích chi tiết (viết doc riêng).

## Hiện trạng tóm tắt

- **Inbox details sidebar**: Assignee, Team Inbox, Attributes (ID/Company/Brand/Subject), Topics, User data, Recent conversations, User notes đều đã có backend chạy thật.
- **Settings**: Macros, Tickets, SLAs chưa có cả frontend lẫn backend. Hiện chỉ có các permission key trong `PermissionRegistry.java`.

---

## P0: Dọn dẹp nhanh

- [x] Sửa lỗi chính tả `Assignmets` thành `Assignments` (`settings-sidebar.tsx`)
- [x] Tab Copilot: giữ nguyên (tính năng do thành viên khác làm), chỉ thêm comment đánh dấu WIP
- [x] Xoá prop `selectedCard` không dùng trong `InboxDetailsSidebar`
- [x] Gắn badge "Coming soon" cho các mục settings chưa có: Multilingual, 6 channel chưa hỗ trợ, Macros, Tickets, SLAs, và các group Subscription / AI & Automation / Integrations

## P1: Macros ✅

Kế hoạch chi tiết: [macros-plan.md](./macros-plan.md)

Lý do làm trước: tăng năng suất agent ngay lập tức, độc lập với các module khác, permission đã có sẵn (`inbox:manage_shared_macros`, `create/edit/delete_macros`, `personal_macros`).

- [x] Backend: CRUD macro (shared và personal)
- [x] Settings › Macros: trang quản lý
- [x] Inbox composer: chèn hoặc áp dụng macro khi trả lời

## P2: SLAs ✅ (MVP)

Kế hoạch chi tiết: [slas-plan.md](./slas-plan.md)

Lý do: UI inbox đã có sẵn view "SLA Warning" nhưng chưa có logic phía sau. Office hours đã có, dùng được để tính giờ làm việc.

- [x] Backend: định nghĩa SLA policy, gắn SLA vào conversation, tính hạn và trạng thái vi phạm
- [x] Settings › SLAs: trang quản lý policy
- [x] Inbox: hiển thị SLA trên conversation, làm cho view "SLA Warning" chạy thật, cho phép gỡ SLA (`inbox:remove_sla`)
- [ ] Mở rộng (sau): thông báo khi trễ hạn, báo cáo tỉ lệ đạt SLA, SLA theo priority

## P3: Tickets

Lý do để sau: module lớn nhất, nên làm sau khi có SLA để áp SLA cho ticket luôn. Đã có sẵn cờ `convertToTickets` / `defaultTicketType` trong cấu hình kênh email.

- [ ] Backend: ticket type, ticket (hoặc chuyển conversation thành ticket), trạng thái ticket
- [ ] Settings › Tickets: quản lý ticket type
- [ ] Inbox: đổi ticket type (`inbox:change_ticket_type`), hiển thị thông tin ticket trên sidebar
- [ ] Nối với cấu hình `convertToTickets` của kênh Email

## P4: Checklist "Get set up"

- [ ] Thay checklist đang hardcode bằng trạng thái thật (đã mời teammate, đã kết nối kênh, đã thêm brand, ...)

## P5: Copilot trong inbox

> Do thành viên khác phụ trách, chỉ theo dõi ở đây.

- [ ] Nối tab Copilot với ai-service (Fin AI) để hỏi đáp và gợi ý câu trả lời từ knowledge base

## P6: Mở rộng, làm sau

- [ ] Workspace › Multilingual
- [ ] Channels: WhatsApp, Instagram, Viber, TikTok, Line, WeChat
- [ ] Các group settings rỗng: Subscription, AI & Automation, Integrations
