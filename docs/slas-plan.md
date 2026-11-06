# Kế hoạch: SLAs

> Cập nhật: 2026-11-06 · Nhánh: `feat/inbox-macros` · Thuộc P2 trong [inbox-settings-backlog.md](./inbox-settings-backlog.md)
>
## 0. Quyết định đã chốt

| # | Câu hỏi | Quyết định |
|---|---|---|
| 1 | Chỉ số trong MVP | **Cả 3**: FRT, NRT, TTR |
| 2 | FRT bắt đầu từ lúc nào | **Khi bot chuyển cho người** (`PENDING_AGENT`), không tính thời gian bot tự xử lý |
| 3 | Cách chọn policy | **Theo team inbox + một policy mặc định** của workspace, không có điều kiện khác |
| 4 | Hội thoại mở lại | **Bắt đầu TTR mới**, NRT chạy như bình thường, không tạo FRT mới |
| 5 | Chuyển team inbox | **Giữ nguyên SLA đang chạy**, không áp lại policy của inbox mới |
| 6 | Ngưỡng "sắp trễ" | **Cố định: còn dưới 20% thời gian** của mục tiêu |
| 7 | Ai quản lý SLA policy | **Người có `settings:general`** (Owner/Admin mặc định; custom role được cấp quyền này cũng quản lý được) |
| 8 | Thông báo khi trễ hạn | **Không làm trong MVP**, để giai đoạn mở rộng |

**Tiến độ:** Giai đoạn 1 (backend lõi), 2 (Settings › SLAs) và 3 (inbox) đã xong trên nhánh `feat/inbox-macros`. Còn giai đoạn 4 (mở rộng).

## 1. SLA là gì

SLA (Service Level Agreement) là **cam kết thời gian phản hồi và xử lý** của đội hỗ trợ với khách hàng, ví dụ "phản hồi lần đầu trong 1 giờ, xử lý xong trong 1 ngày làm việc".

Trong inbox, SLA giúp:
- Agent biết hội thoại nào cần ưu tiên: có đồng hồ đếm ngược, đổi màu khi sắp trễ.
- Quản lý theo dõi các hội thoại sắp trễ hoặc đã trễ ở view **SLA Warning**.
- Sau này đo được tỉ lệ đạt SLA trong Reports.

Các chỉ số thường dùng:

| Chỉ số | Bắt đầu tính | Đạt khi |
|---|---|---|
| **First response time (FRT)**: phản hồi lần đầu | Hội thoại cần người xử lý | Agent gửi tin đầu tiên |
| **Next response time (NRT)**: phản hồi các lần sau | Khách nhắn sau khi agent đã trả lời | Agent trả lời tin đó |
| **Time to resolution (TTR)**: thời gian xử lý | Hội thoại cần người xử lý | Hội thoại được đóng (Resolved) |

## 2. Hiện trạng trong project (đã kiểm tra code)

**Đã có nhưng chưa có logic phía sau:**
- View **"SLA Warning"** ở sidebar inbox (`sidebar-config.ts`, quyền `inbox:view_management`). Bộ đếm `slaWarning` đang **hardcode bằng 2** ở `ConversationService.getSidebarSummary`. Chưa có API lấy danh sách cho view này.
- Permission `inbox:remove_sla` trong `PermissionRegistry`.
- Tab Settings › SLAs đang hiện "Coming soon".

**Dùng lại được:**
- `ConversationMetrics` (conversation-service) đã ghi `firstHandoffAt`, `firstAgentReplyAt`, `firstResolvedAt`, cập nhật qua `ConversationMetricsService.onTransition` (khi đổi trạng thái) và `onMessage` (khi có tin nhắn, gọi từ `RedisMessageSubscriber`). Đây chính là các điểm cần móc vào để bắt đầu hoặc dừng đồng hồ SLA.
- Office hours theo **team inbox** (`TeamInbox`: `workingDays`, `startTime`, `endTime`, `timezone`, `officeHoursEnabled`) và `OfficeHoursEvaluator`. Hiện evaluator chỉ kiểm tra một thời điểm có nằm ngoài giờ làm việc không. Cần **viết thêm** phép "cộng N phút làm việc" để tính hạn SLA theo giờ làm việc.
- Scheduler: conversation-service đã bật `@EnableScheduling` và có job chạy định kỳ (`ConversationAutoResolveJob`).
- Realtime: sự kiện `conversation.updated` (qua outbox, message-service đẩy xuống) đã được frontend xử lý trong `use-inbox-realtime.ts`. Có thể gắn thêm dữ liệu SLA vào sự kiện này.

**Chưa có trong hệ thống:** priority của hội thoại, snooze. Vì vậy MVP không phân biệt SLA theo mức ưu tiên.

## 3. Đề xuất MVP

### 3.1 Khái niệm

- **SLA policy**: tên, các mục tiêu (FRT / NRT / TTR, mục nào để trống thì không áp dụng), có tính theo giờ làm việc hay không, và áp dụng cho team inbox nào.
- **Gắn SLA vào hội thoại**: khi hội thoại chuyển sang cần người xử lý lần đầu, hệ thống chọn policy theo team inbox của hội thoại: policy gắn riêng cho inbox đó, nếu không có thì policy mặc định của workspace, nếu cũng không có thì hội thoại không có SLA. Policy bị tắt (`active = false`) thì bỏ qua. Mục tiêu được **chụp lại (snapshot)** tại thời điểm gắn, sau này sửa policy không làm đổi hạn của hội thoại đang chạy.
- **Trạng thái của mỗi mục tiêu** trên một hội thoại: `ACTIVE` (đang đếm), `MET` (đạt), `BREACHED` (trễ hạn), `CANCELLED` (bị gỡ hoặc không còn áp dụng).

### 3.2 Khi nào đồng hồ chạy và dừng

| Sự kiện | FRT | NRT | TTR |
|---|---|---|---|
| Hội thoại chuyển sang `PENDING_AGENT` lần đầu (bot chuyển cho người) | bắt đầu | | bắt đầu |
| Agent gửi tin | đạt (nếu đang chạy) | đạt (nếu đang chạy) | |
| Khách nhắn khi không có NRT nào đang chạy và FRT đã đạt | | bắt đầu mục mới | |
| Hội thoại `RESOLVED` | huỷ nếu chưa đạt | huỷ | đạt |
| Hội thoại mở lại | | chạy như bình thường | bắt đầu mục tiêu mới (theo policy đã gắn) |
| Chuyển sang team inbox khác | giữ nguyên | giữ nguyên | giữ nguyên |
| Người có quyền `inbox:remove_sla` gỡ SLA | huỷ hết | | |

Tin của bot và tin nội bộ (internal note) **không** tính là phản hồi.

Trường hợp biên:
- Hội thoại được tạo thẳng ở trạng thái cần người xử lý (không qua bot) cũng tính là "lần đầu cần người xử lý"; mốc bắt đầu là lúc tạo, giống `ConversationMetrics.firstHandoffAt`.
- Lúc gắn SLA mà chưa có policy phù hợp thì hội thoại không có SLA; tạo policy sau đó **không** áp ngược cho hội thoại cũ.
- Mục tiêu đã `BREACHED` vẫn ghi `completed_at` khi agent phản hồi hoặc hội thoại được đóng, để báo cáo sau này biết trễ bao lâu; trạng thái giữ `BREACHED`.
- Sửa hoặc xoá policy không ảnh hưởng mục tiêu đang chạy (đã snapshot).
- Cần kiểm tra khi code: email agent gửi đi có đi qua `RedisMessageSubscriber` → `onMessage` với `senderType = AGENT` không. Nếu không, phải móc thêm vào luồng email.

### 3.3 Giờ làm việc

- Policy có tuỳ chọn "Chỉ tính trong giờ làm việc".
- Khi bật: hạn = thời điểm bắt đầu + N phút **làm việc**, theo office hours của team inbox của hội thoại. Ngoài giờ thì đồng hồ dừng. Team inbox tắt office hours thì tính 24/7.
- Cần viết thêm hàm `addBusinessMinutes(inbox, start, minutes)` cạnh `OfficeHoursEvaluator`, có unit test kỹ cho qua đêm, cuối tuần và timezone.

### 3.4 Sắp trễ và trễ hạn

- **Sắp trễ** (hiện ở view SLA Warning, badge màu cam): mục tiêu `ACTIVE` còn dưới **20% thời gian** của mục tiêu. Với mục tiêu tính theo giờ làm việc, 20% tính trên số phút làm việc (ví dụ mục tiêu 60 phút thì sắp trễ khi còn dưới 12 phút làm việc).
- Backend tính sẵn **`warn_at`** (thời điểm bắt đầu "sắp trễ", tức start + 80% mục tiêu, có tính giờ làm việc) cùng lúc với `due_at`. Frontend chỉ so `now` với `warn_at` và `due_at`, không cần biết office hours; view SLA Warning lọc theo `warn_at <= now`.
- **Trễ hạn**: một job chạy mỗi phút quét các mục tiêu `ACTIVE` đã quá hạn, chuyển sang `BREACHED`, rồi phát `conversation.updated` để giao diện cập nhật.
- Đồng hồ đếm ngược trên giao diện được tính ở frontend từ `dueAt`, nên không cần đẩy dữ liệu mỗi giây.

## 4. Backend (conversation-service)

### 4.1 Data model

**`sla_policies`**: `id`, `tenant_id`, `name`, `is_default`, `first_response_minutes`, `next_response_minutes`, `resolution_minutes` (nullable, để trống = không áp dụng), `business_hours_only`, `active`, `created_by`, `updated_by`, `created_at`, `updated_at`.

**`sla_policy_team_inboxes`**: `policy_id`, `inbox_id`. Một team inbox chỉ thuộc tối đa một policy.

**`conversation_slas`** (thêm khi code, chi tiết hiện thực của quyết định "snapshot"): `conversation_id` (PK), `tenant_id`, `policy_id`, `policy_name`, 3 mục tiêu (phút), `business_hours_only`, `attached_at`, `removed`, `removed_at`, `removed_by`. Lưu policy đã gắn cho hội thoại để NRT và TTR mở lại dùng đúng mục tiêu lúc gắn. Bảng `conversation_sla_targets` vì thế không cần lưu `policy_id`/`policy_name`.

**`conversation_sla_targets`**: `id`, `tenant_id`, `conversation_id`, `metric` (`FIRST_RESPONSE` / `NEXT_RESPONSE` / `RESOLUTION`), `target_minutes`, `business_hours_only`, `started_at`, `warn_at`, `due_at`, `completed_at`, `status`. Index theo `(tenant_id, status, due_at)` và `(tenant_id, status, warn_at)` để phục vụ job quét và view SLA Warning.

### 4.2 Thành phần

- `SlaPolicyService` / `SlaPolicyController`: CRUD policy, đảm bảo mỗi workspace có tối đa một policy mặc định và mỗi inbox thuộc tối đa một policy.
- `SlaClockService`: bắt đầu, đạt hoặc huỷ mục tiêu theo bảng 3.2. Được gọi từ `ConversationTransitionRecorder` (`record` và `trackCascaded`, nơi mọi lần đổi trạng thái đều đi qua, kể cả job tự đóng) và từ `RedisMessageSubscriber` ngay sau phần metrics. Cả hai chỗ bọc try/catch để lỗi SLA không làm hỏng luồng chính.
- `BusinessHoursCalculator`: tính hạn theo giờ làm việc.
- `SlaBreachJob` (`@Scheduled`, mỗi phút): đánh dấu trễ hạn và phát sự kiện realtime.
- Sửa `getSidebarSummary`: thay số 2 hardcode bằng số hội thoại đang mở có mục tiêu sắp trễ hoặc đã trễ.
- API danh sách cho view SLA Warning, sắp theo hạn gần nhất.
- Bổ sung thông tin SLA (mục tiêu đang chạy gần hạn nhất: metric, `dueAt`, status) vào dữ liệu danh sách hội thoại, chi tiết hội thoại và sự kiện `conversation.updated`.

### 4.3 Endpoints (dự kiến)

| Method | Path | Mục đích | Permission (gateway) |
|---|---|---|---|
| GET | `/api/v1/sla-policies` | Danh sách policy | module `inbox` |
| POST / PUT / DELETE | `/api/v1/sla-policies/**` | Quản lý policy | `settings:general` |
| GET | `/api/v1/conversations/sla-warning` | Danh sách cho view SLA Warning | `inbox:view_management` |
| DELETE | `/api/v1/conversations/{id}/sla` | Gỡ SLA khỏi một hội thoại | `inbox:remove_sla` |

### 4.4 Ghi chú khi hiện thực giai đoạn 1

- Mọi mốc thời gian SLA là `Instant` (UTC), lấy từ bean `Clock` (`ClockConfig`) để test được; thời điểm gửi tin lấy từ `sentAt` của sự kiện. Lý do: code hiện có dùng lẫn `LocalDateTime.now()` (múi giờ máy) và UTC.
- Đã xác nhận email agent gửi đi cũng qua `messageService.SendMessage` với `senderType = AGENT` nên tới `onMessage`; **không cần** móc thêm vào luồng email.
- `ConversationService.markAsResolved` đổi trạng thái mà không qua recorder (metrics và SLA đều không biết), nhưng hiện **không được gọi ở đâu**. Nếu sau này dùng lại phải gọi `transitionRecorder`.
- Agent trả lời sau hạn mà job chưa kịp chạy vẫn được tính `BREACHED` (so `completedAt` với `dueAt`).
- `GET /api/v1/conversations/{id}/sla` trả `data = null` nếu hội thoại chưa từng được gắn SLA.
- API danh sách cho view SLA Warning, bộ đếm thật ở sidebar và dữ liệu SLA trong danh sách hội thoại làm ở giai đoạn 3.
- Test: `BusinessHoursCalculatorTest` (20), `SlaClockServiceTest` (26), `SlaPolicyServiceTest` (9), `SlaBreachJobTest` (2), `SlaControllersTest` (4), `SlaRepositoryTest` (3, Postgres embedded), thêm 2 case trong `RedisMessageSubscriberTransitionTest`, và rule quyền trong `ActionPermissionRegistryTest`.

## 5. Frontend

- **Settings › SLAs** (bỏ "Coming soon"): danh sách policy, modal tạo/sửa gồm tên, 3 mục tiêu (nhập số phút, giờ hoặc ngày), tuỳ chọn giờ làm việc, chọn team inbox hoặc đặt làm mặc định. Tab cần `settings:general`, đúng với quy tắc mặc định trong `settings-nav.ts` nên không phải khai báo thêm.
- **Danh sách hội thoại**: badge SLA đếm ngược của mục tiêu gần hạn nhất, ví dụ `FRT 12m`. Màu: bình thường / sắp trễ (cam) / trễ hạn (đỏ, hiện "trễ 5m").
- **Sidebar chi tiết hội thoại**: mục "SLA" liệt kê các mục tiêu (đạt, đang chạy, trễ), kèm nút "Gỡ SLA" nếu có quyền `inbox:remove_sla`.
- **View SLA Warning**: gọi API thật thay cho dữ liệu hiện tại.
- Realtime: cập nhật SLA từ sự kiện `conversation.updated`.

### 5.1 Ghi chú khi hiện thực giai đoạn 2

- File: `services/sla.service.ts`, `features/dashboard/slas/utils/sla-duration.ts` (đổi phút sang giá trị + đơn vị và ngược lại, hiển thị "1 giờ 30 phút"), `settings/components/slas/` (`slas-settings.tsx`, `sla-policy-modal.tsx`, `sla-target-field.tsx`).
- Danh sách: policy mặc định lên đầu, nhãn "Mặc định" / "Giờ làm việc", phạm vi team inbox, mục tiêu, công tắc bật/tắt ngay trên bảng, sửa, xoá. Cảnh báo khi chưa có policy mặc định đang bật.
- Modal: chọn "Mặc định của workspace" hoặc "Team inbox cụ thể"; team inbox đã thuộc policy khác hiện nhưng bị khoá; mỗi mục tiêu bật/tắt riêng với giá trị + đơn vị (phút/giờ/ngày, 1 phút tới 365 ngày); lỗi ở các trường hiện cùng lúc khi bấm lưu; khi sửa có cảnh báo thay đổi chỉ áp dụng cho hội thoại gắn SLA từ bây giờ.
- Tạo mới mặc định bật FRT 1 giờ và TTR 1 ngày; nếu workspace chưa có policy mặc định thì modal chọn sẵn "Mặc định của workspace".
- Đã thử trên trình duyệt bằng component thật, API giả lập qua Playwright (`page.route`): 8 tình huống, chạy 3 lần đều pass; kiểm tra cả payload gửi lên và header `X-Tenant-Id`.

### 5.2 Ghi chú khi hiện thực giai đoạn 3

- **Backend:** `SlaSummary` (mục tiêu gấp nhất đang mở: đã trễ trước, rồi hạn sớm nhất) thêm vào `ConversationListResponse` và `ConversationDetailResponse` (field `sla`). `SlaSummaryService` gắn theo lô (một query cho cả trang) ở **tầng controller** cho các endpoint đọc của inbox: assigned to me, unassigned, theo team inbox, all conversations, SLA Warning và chi tiết hội thoại. Không gắn trong `ConversationService` để không đổi dependency của service và test cũ. Resolved/spam không cần.
- **View SLA Warning:** `GET /api/v1/conversations/tenant/{tenantId}/sla-warning` (gateway: `inbox:view_management`), lấy hội thoại chưa Resolved có mục tiêu đã qua `warn_at` hoặc đã trễ mà chưa hoàn thành, hạn sớm nhất trước. Endpoint **bắt buộc tenant trên URL khớp header `X-Tenant-Id`**.
- **Bộ đếm sidebar** `slaWarning` thay số 2 hardcode bằng số thật, đếm theo tenant trong header `X-Tenant-Id` (không tin `tenantId` trên query).
- **Frontend:** view SLA Warning trước đây không có nhánh tải riêng nên hiện nhầm danh sách "Assigned to me"; đã thêm nhánh gọi API mới (cả tải lần đầu và tải thêm). Badge `SlaBadge` trong danh sách (đồng hồ chung 30 giây, màu theo `warnAt`/`dueAt`, coi như trễ khi đã quá hạn dù job chưa chạy). Mục "SLA" trong sidebar chi tiết (`InboxConversationSla`): policy, từng mục tiêu, nút "Gỡ SLA" nếu có `inbox:remove_sla`. Realtime: sự kiện `sla.updated` cập nhật badge và phát sự kiện trình duyệt `sla:updated` cho sidebar, không đổi thứ tự danh sách.
- **Vấn đề có sẵn phát hiện khi làm (chưa sửa, ngoài phạm vi):** các endpoint cũ dạng `/api/v1/conversations/tenant/{tenantId}/...` (active, resolved, spam, unassigned) không so tenant trên URL với header và gateway cũng không kiểm tra cặp này cho nhánh `/conversations`; `getSidebarSummary` dùng `tenantId` trên query cho các bộ đếm khác.
- Đã thử trên trình duyệt bằng component thật (danh sách và sidebar), API giả lập qua Playwright: 6 tình huống, chạy 3 lần đều pass.

## 6. Các giai đoạn

1. **Backend lõi** ✅: model, CRUD policy, `BusinessHoursCalculator` (có test), `SlaClockService` móc vào luồng đổi trạng thái và tin nhắn, job trễ hạn, gateway.
2. **Settings › SLAs** ✅: quản lý policy.
3. **Inbox** ✅: badge trong danh sách, mục SLA ở sidebar, gỡ SLA, view SLA Warning và bộ đếm thật, realtime.
4. **Mở rộng (sau)**: thông báo khi sắp trễ hoặc trễ (notification-service), báo cáo tỉ lệ đạt SLA trong Reports, SLA theo priority khi hệ thống có priority, điều kiện áp dụng theo kênh hoặc tag.

## 7. Ước lượng phạm vi

Lớn hơn Macros: phần khó nằm ở backend (tính giờ làm việc, các luật bắt đầu/dừng đồng hồ, job quét) và phải test kỹ. Phần frontend ở mức trung bình.
