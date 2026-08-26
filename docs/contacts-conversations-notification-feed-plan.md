# Kế hoạch: "Conversations" trong Contacts nav sidebar → trang notification feed

> Trạng thái: **phân tích xong, chưa code**. File này chốt lại toàn bộ quyết định đã thống nhất
> qua trao đổi, để lần sau (hoặc người khác) đọc là code được ngay, không phải hỏi lại.

## 1. Bối cảnh & phạm vi

`ContactsNavSidebar` (`frontend/web/src/components/crm/contacts-nav-sidebar.tsx`, dùng chung bởi
`contacts-page.tsx` và `companies-page.tsx`) có 1 nhóm nav thứ 3 tên **"Conversations"** ngoài
People/Companies, hiện là placeholder tĩnh "Coming soon" (dòng 332–366, có comment sẵn "Chưa nối
vào inbox/conversation thật - chỉ là placeholder cho vị trí trong nav").

Yêu cầu: bấm vào "Conversations" **không** mở lại UI dạng bảng như People/Companies, mà điều
hướng sang **1 trang mới** — một feed thông báo hoạt động hội thoại (tin nhắn gửi/nhận), dạng
timeline nhóm theo ngày, tương tự tham khảo Intercom (`D:\screenshot-intercom\conversation-log.png`):
mỗi dòng = 1 sự kiện "X replied to this conversation with Y", icon kênh, preview nội dung, thời
gian tương đối, badge số chưa đọc, dropdown lọc theo trạng thái ("Open N ▾"). Bấm vào 1 dòng sẽ
**nhảy sang `/dashboard/inbox` và mở đúng conversation đó**.

Đây là tính năng thuộc mảng Inbox/Conversation (không phải phạm vi
`contact-service-upgrade-master-plan.md`, plan đó đã note rõ conversation history nằm ngoài phạm
vi — xem mục 7 của file đó).

## 2. Hiện trạng (đã đọc code trước khi lập kế hoạch)

- **Backend `conversation-service` đã đủ dữ liệu**, không cần thêm gì cho bản đầu:
  - `ConversationListResponse` / `ConversationListItem` (FE) đã có: `lastMessageContent`,
    `lastMessageSenderType`, `channelType`, `lastMessageSentAt`, `unreadCount`, `contactName`,
    `contactAvatarUrl`, `status`, `isSpam`.
  - Endpoint theo tenant đã có sẵn 3 nhóm khớp đúng dropdown "Open/Resolved/Spam":
    `GET /conversations/tenant/{tenantId}/active|resolved|spam` (phân trang), cộng
    `GET /conversations?agentId=` (theo agent) và `GET /conversations/mentions` (mentions).
  - `Conversation.unreadCount` / `lastReadMessageId` là **state dùng chung cho cả team inbox**,
    không phân biệt "agent nào đã xem". Riêng `ConversationMention.isRead/readAt`
    (`backend/conversation-service/.../model/ConversationMention.java`) mới có seen-state
    **theo từng agent**, nhưng chỉ áp dụng cho mention, không áp dụng cho conversation nói chung.
  - `ConversationStatus` chỉ có `BOT_HANDLED / PENDING_AGENT / AGENT_HANDLED / RESOLVED`
    (không có enum riêng cho "spam" — đó là cờ `isSpam` boolean).

- **Frontend `conversation.service.ts` đã có sẵn mọi method cần dùng** (không cần thêm gì):
  `getActiveConversationsPaged`, `getResolvedConversationsPaged`, `getSpamConversationsPaged`,
  `getConversationsPaged` (theo agent), `getMentionedConversationsPaged`,
  `getUnassignedConversationsPaged`, `getConversationById`.

- **RBAC/scope đã có sẵn** ở `frontend/web/src/hooks/use-permissions.ts`:
  `conversationAccess` ∈ `ALL_CONVERSATIONS | ASSIGNED_TO_THEM_ONLY | ASSIGNED_TO_THEIR_TEAMS_ONLY |
  ALL_EXCEPT_ASSIGNED_TO | MENTIONS_OR_URL_ONLY`, cùng các permission key
  `inbox:view_all`, `inbox:view_assigned_to_me`, `inbox:view_team_inboxes`,... Đây chính là logic
  đang quyết định agent thường vs quản lý thấy gì ở `/dashboard/inbox`
  (`inbox-sidebar.tsx` + `config/sidebar-config.ts`).

- **`/dashboard/inbox` hiện KHÔNG đọc query param nào** — category hiện tại chỉ lưu ở
  `localStorage` (`use-inbox-category.ts`, key `nexushub:active-inbox-category:{workspaceId}`),
  và `selectedConvId` là state thuần trong `use-inbox-conversations.ts`, **bị reset về `""` mỗi
  khi `inboxCategory` đổi** (effect ở dòng 36–86 của hook đó). → Đây là điểm phải sửa để hỗ trợ
  deep-link mở đúng conversation từ bên ngoài.

- **`/dashboard/inbox`** và **`/dashboard/contacts`** là 2 "app" ngang hàng trong rail chính
  (`components/shell/dashboard/dashboard-sidebar.tsx`, biến `railItems`) — "Conversations" trong
  `ContactsNavSidebar` không cạnh tranh vai trò với Inbox, nó chỉ là lối tắt xem nhanh trong ngữ
  cảnh Contacts.

- **Không có layout dùng chung** giữa các trang trong `app/dashboard/contacts/`: mỗi page
  (`contacts-page.tsx`, `companies-page.tsx`) tự render `<ContactsNavSidebar />` trong chính nó;
  `app/dashboard/contacts/layout.tsx` chỉ bọc `CrmAntdProvider`. → Trang mới cũng tự làm y vậy.

- Badge icon/màu theo kênh (Messenger/Email/WhatsApp/Phone) đã có sẵn hàm `getChannelMeta()`
  trong `frontend/web/src/features/dashboard/inbox/components/conversation-list.tsx` (dòng 31+)
  — nên tách ra dùng chung thay vì viết lại.

- Banner "Enforce identity verification..." trong ảnh tham khảo là UI mẫu của Intercom, **không
  phải thứ đã có trong repo** (banner đang có, `notification-banner.tsx`, là banner xin quyền
  browser-notification, không liên quan) — mặc định **không làm** ở bản đầu.

## 3. Quyết định kiến trúc

| # | Quyết định | Lý do |
|---|---|---|
| 1 | Route mới: **`/dashboard/contacts/conversations`** (`app/dashboard/contacts/conversations/page.tsx`) | Nằm trong `contacts` layout sẵn có (thừa hưởng `CrmAntdProvider`), đúng vị trí ngữ nghĩa (nav item nằm trong Contacts app), không đụng routing chung. |
| 2 | Trang mới tự render `<ContactsNavSidebar />` bên trái + component feed mới bên phải | Giữ đúng pattern hiện có của `contacts-page.tsx`/`companies-page.tsx`, không tạo layout mới. |
| 3 | Nguồn dữ liệu feed **bám theo RBAC đã có** (`use-permissions.ts`), không tự đặt luật riêng | 1 user thấy gì ở Inbox thì feed này show đúng tập đó: `ALL_CONVERSATIONS`/`ALL_EXCEPT_ASSIGNED_TO` → gọi active/resolved/spam theo tenant; `ASSIGNED_TO_THEM_ONLY`/`ASSIGNED_TO_THEIR_TEAMS_ONLY` → `getConversationsPaged(agentId)`; `MENTIONS_OR_URL_ONLY` → `getMentionedConversationsPaged`. |
| 4 | "Not seen yet" = `unreadCount > 0` (state dùng chung cấp conversation) | Backend chưa có seen-state theo từng agent cho conversation thường (chỉ mention có). Làm đúng "theo từng agent xem chưa" là việc BE mới — ghi nhận ở mục 6, không chặn bản đầu. |
| 5 | Dropdown "Open N ▾" = 3 tab Active / Resolved / Spam, tái dùng 3 endpoint tenant đã có | Không cần enum/status mới ở BE. |
| 6 | Bấm 1 dòng feed → điều hướng `router.push('/dashboard/inbox?conversationId=<id>&channel=<channel>')`, và **`/dashboard/inbox` được sửa để đọc 2 query param này khi mount** rồi mở đúng conversation | Đây là phần duy nhất đụng tới code hiện có của Inbox (không chỉ trang mới) — chi tiết ở mục 5.3. |

## 4. Data mapping (ảnh tham khảo → field có sẵn)

| UI trong ảnh | Nguồn dữ liệu |
|---|---|
| Icon kênh (💬 ✉️ 📞) | `channelType` → tái dùng `getChannelMeta()` tách từ `conversation-list.tsx` |
| "You replied to this conversation with Messenger" | `lastMessageSenderType` (AGENT → "You", CONTACT → tên contact) + `contactName`/`inboxName` |
| Dòng preview "[Image] This is a demo email..." | `lastMessageContent` |
| "3mth ago" | `lastMessageSentAt` → hàm relative-time mới (chưa có sẵn, `formatTimestamp` hiện chỉ format giờ:phút, không phải "Xmth ago") |
| "Not seen yet" | `unreadCount > 0` |
| Badge số bên phải (5 / 2 / 4) | `unreadCount` |
| Group theo ngày "May 18, 2026" | `lastMessageSentAt` (hoặc `createdAt` nếu null) → util group-by-day mới, viết mới hoàn toàn |
| Dropdown "Open 4 ▾" | 3 endpoint Active/Resolved/Spam theo tenant, tổng số = `totalElements` trả về |
| Avatar tròn | `contactAvatarUrl` |

## 5. Thiết kế chi tiết

### 5.1. `ContactsNavSidebar` — thay khối "Coming soon"

Thay `<span>Coming soon</span>` (dòng 364) bằng 1 `<Link href="/dashboard/contacts/conversations">`
đơn giản (không expand/collapse con như People/Companies, vì đây là 1 trang đơn, không phải danh
sách filter). Có thể thêm badge tổng unread lấy từ `conversationService.getSidebarSummary()` (đã
có sẵn, đang dùng ở `inbox-sidebar.tsx`) — tùy chọn, không bắt buộc cho bản đầu.

### 5.2. Trang mới `/dashboard/contacts/conversations`

File mới: `frontend/web/src/features/dashboard/contacts/conversations/conversations-feed-page.tsx`
(+ `app/dashboard/contacts/conversations/page.tsx` chỉ import & render).

- Hook mới `use-conversation-feed.ts`: nhận `activeTab: 'active' | 'resolved' | 'spam'`, dùng
  `usePermissions()` để chọn nguồn gọi API đúng theo mục 3.3, trả về danh sách đã nhóm theo ngày.
- Util mới `group-by-day.ts`: input `ConversationListItem[]`, output
  `{ dateLabel: string; items: ConversationListItem[] }[]`.
- Util mới (hoặc thêm vào `inbox-helpers.ts`): `formatRelativeTime(isoString)` kiểu "3mth ago",
  "2d ago" — khác `formatTimestamp` hiện có (giờ:phút cố định), cần hàm riêng.
- Tách `getChannelMeta()` từ `conversation-list.tsx` ra 1 file dùng chung (ví dụ
  `features/dashboard/inbox/utils/channel-meta.ts`), import lại ở cả 2 nơi.

### 5.3. Deep-link vào `/dashboard/inbox`

Đây là phần bắt buộc sửa code cũ, cần cẩn thận thứ tự effect:

1. Trang feed điều hướng bằng
   `router.push(\`/dashboard/inbox?conversationId=${id}&channel=${toCardChannel(channelType)}\`)`.
2. `inbox-page.tsx` dùng `useSearchParams()` đọc `conversationId`/`channel` 1 lần khi mount.
3. Vấn đề: `use-inbox-conversations.ts` có effect fetch-list-theo-category
   (dòng 36–86) **reset `selectedConvId` về `""` mỗi khi `inboxCategory` đổi**, và tự auto-chọn
   item đầu tiên nếu `inboxView.isAssignedToMe`. Nếu set category trước rồi set convId ngay, effect
   category sẽ chạy sau và ghi đè mất convId vừa set.
   → Cách xử lý: thêm tham số `deepLinkConversationId` vào `useInboxConversations`. Trong effect
   fetch-list, **sau khi fetch xong** (cuối `.then(...)`), nếu có `deepLinkConversationId` thì set
   `selectedConvId`/`selectedCard` bằng giá trị đó thay vì logic auto-select-first hiện tại (ưu
   tiên deep link hơn "isAssignedToMe → chọn item đầu"). Sau khi áp dụng xong 1 lần, xoá
   `deepLinkConversationId` (state cục bộ ở `inbox-page.tsx`) để lần đổi category tiếp theo do
   người dùng tự bấm không bị dính lại deep link cũ.
4. Vì conversation đích có thể **không nằm trong category mặc định** (`assigned_to_me`) — ví dụ
   feed cho thấy 1 conversation đã Resolved — nên khi có `conversationId` trong URL,
   `useInboxCategory` nên khởi tạo category = `{kind:"preset", id:"all_conversations"}` thay vì
   đọc từ localStorage như bình thường, để danh sách bên trái nhiều khả năng chứa đúng item đó
   (không bắt buộc match tuyệt đối — `activeConversation` trong hook đã tự fallback sang
   `getConversationById` nếu item không có trong `realConversations`, xem dòng 107–111 hook đó,
   nên ChatStream vẫn hiển thị đúng dù danh sách bên trái không chứa nó).
5. Sau khi áp dụng deep link xong, dùng `router.replace('/dashboard/inbox', { scroll: false })`
   để xoá query param khỏi URL (tránh mở lại đúng conversation đó mỗi lần refresh/back).

## 6. Ngoài phạm vi bản đầu (ghi nhận, không chặn)

- **Seen-state theo từng agent** cho conversation thường (không phải mention) — cần bảng/cột mới
  ở `conversation-service` nếu sau này muốn "Not seen yet" chính xác theo người đang đăng nhập
  thay vì theo trạng thái chung của team inbox.
- Banner "Enforce identity verification..." — không làm, đây chỉ là UI mẫu tham khảo từ Intercom.
- Cập nhật feed theo realtime (WebSocket) khi có tin nhắn mới — bản đầu chỉ fetch khi vào trang;
  có thể tái dùng `useInboxRealtime` sau nếu cần.

## 7. Checklist file sẽ đụng khi code (không cần backend)

- [ ] `frontend/web/src/components/crm/contacts-nav-sidebar.tsx` — thay placeholder bằng Link.
- [ ] `frontend/web/src/app/dashboard/contacts/conversations/page.tsx` — mới.
- [ ] `frontend/web/src/features/dashboard/contacts/conversations/conversations-feed-page.tsx` — mới.
- [ ] `frontend/web/src/features/dashboard/contacts/conversations/use-conversation-feed.ts` — mới.
- [ ] `frontend/web/src/features/dashboard/contacts/conversations/group-by-day.ts` — mới.
- [ ] `frontend/web/src/features/dashboard/inbox/utils/channel-meta.ts` — mới (tách từ `conversation-list.tsx`).
- [ ] `frontend/web/src/features/dashboard/inbox/components/conversation-list.tsx` — sửa để import `getChannelMeta` thay vì định nghĩa local.
- [ ] `frontend/web/src/features/dashboard/inbox/utils/inbox-helpers.ts` — thêm `formatRelativeTime`.
- [ ] `frontend/web/src/features/dashboard/inbox/hooks/use-inbox-category.ts` — hỗ trợ khởi tạo category = `all_conversations` khi có `conversationId` trên URL.
- [ ] `frontend/web/src/features/dashboard/inbox/hooks/use-inbox-conversations.ts` — thêm tham số `deepLinkConversationId`, ưu tiên set convId từ đó thay vì auto-select-first.
- [ ] `frontend/web/src/features/dashboard/inbox/inbox-page.tsx` — đọc `useSearchParams()`, truyền deep link xuống hook, `router.replace` sau khi áp dụng.
- [ ] `frontend/web/src/app/dashboard/inbox/page.tsx` — bọc `<Suspense>` quanh `InboxPageFeature` (bắt buộc vì `inbox-page.tsx` giờ gọi `useSearchParams()`; `next build` báo lỗi "should be wrapped in a suspense boundary" nếu thiếu — 2 page `contacts/page.tsx` và `companies/page.tsx` đã làm vậy sẵn cho `ContactsNavSidebar`, đây là cùng 1 pattern).
- [ ] `frontend/web/src/app/dashboard/contacts/conversations/page.tsx` — cũng bọc `<Suspense>` cho lý do tương tự (dùng `ContactsNavSidebar`).

**Đã implement (2026-08-20)**: toàn bộ checklist trên đã code xong, `npx tsc --noEmit` và `npx next build` chạy sạch (22/22 route static, không lỗi). `eslint` chỉ còn 2 cảnh báo tiền tồn tại không liên quan (set-state-in-effect ở dòng gốc của `use-inbox-conversations.ts`, prop `selectedCard` chưa dùng trong `conversation-list.tsx`) — không phải regression từ thay đổi này.
