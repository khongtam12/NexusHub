# Kế hoạch: Macros

> Cập nhật: 2026-11-06 · Nhánh: `feat/inbox-macros` · Thuộc P1 trong [inbox-settings-backlog.md](./inbox-settings-backlog.md)

## 0. Quyết định đã chốt

| # | Câu hỏi | Quyết định |
|---|---|---|
| 1 | Action chạy khi nào | **Lúc gửi tin**, sau khi tin nhắn gửi thành công |
| 2 | Giới hạn theo team inbox | **Có, ngay từ MVP** (xem 3.2) |
| 3 | Cách mở picker | Gõ **`/`** trong ô soạn thảo (dùng được cả trên điện thoại), giữ thêm nút trên toolbar để người dùng dễ tìm thấy |
| 4 | Định dạng nội dung | **Plain text, biến hiển thị dạng chip.** Không có định dạng (đậm, nghiêng, danh sách). Link để nguyên URL. Rich text cho email để giai đoạn sau (xem 3.3) |
| 5 | Quyền cha `manage_shared_macros` | **Phải có cả quyền cha và quyền con.** Quan hệ này được đảm bảo khi tính quyền hiệu lực, nên gateway chỉ cần kiểm tra quyền con (xem 3.5) |

**Tiến độ:** Giai đoạn 1 (backend), 2 (Settings UI), 3 (composer) và 4 (actions) đã xong trên nhánh `feat/inbox-macros`.

## 1. Macros là gì

Macro là **câu trả lời soạn sẵn, có thể kèm theo một số thao tác**, để agent xử lý các tình huống lặp lại chỉ bằng một lần chọn.

Ví dụ macro "Hoàn tiền đã xử lý":
- Nội dung: `Chào [customer_name], yêu cầu hoàn tiền của bạn đã được duyệt...` (`[customer_name]` là chip biến)
- Thao tác kèm theo: gắn tag `refund`, chuyển trạng thái sang `RESOLVED`.

Các tình huống thường dùng: chào hỏi và kết thúc hội thoại, trả lời câu hỏi lặp lại (thường kèm link hướng dẫn), xin thêm thông tin, chuyển tiếp sang bộ phận khác, lọc spam.

Hai loại macro, khớp với các permission đã có trong `PermissionRegistry.java`:

| Loại | Ai thấy | Ai quản lý | Permission |
|---|---|---|---|
| **Shared** | Thành viên của các team inbox được chọn (không chọn inbox nào thì cả workspace thấy) | Người có quyền quản lý macro dùng chung | `inbox:manage_shared_macros` (cha) và `inbox:create_macros` / `edit_macros` / `delete_macros` |
| **Personal** | Chỉ người tạo, ở mọi inbox | Chính người tạo | `inbox:personal_macros` |

Macros **khác với** `EmailTemplate` đang có trong conversation-service. EmailTemplate dùng cho auto-reply và email gửi đi tự động, còn Macros do agent chủ động chọn trong lúc trả lời. Không gộp hai thứ này lại.

Macros cũng sẽ **thay cho nút "Quick replies"** đang hardcode 4 câu trong `MessageComposer.tsx`.

## 2. Đặt ở service nào

**conversation-service**, vì:
- Macros là một phần của nghiệp vụ inbox: các thao tác của macro (assign, đổi inbox, đổi trạng thái) và bảng `team_inboxes` dùng để giới hạn phạm vi đều nằm ở service này.
- Đã có sẵn mẫu CRUD tương tự (`EmailTemplate`): Postgres, JPA, `ddl-auto=update`, `ApiResponse`, header `X-Tenant-Id` / `X-User-Id`.
- Không cần tạo service mới cho một bảng dữ liệu.

## 3. Backend

### 3.1 Data model

**Bảng `macros`**

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | varchar(36), UUID | |
| `tenant_id` | varchar | bắt buộc, mọi truy vấn đều lọc theo cột này |
| `name` | varchar | duy nhất trong phạm vi (tenant, visibility, owner) |
| `body` | text | plain text, biến lưu dạng token `{{key\|fallback}}` (xem 3.3) |
| `visibility` | enum `SHARED` / `PERSONAL` | |
| `owner_id` | varchar, nullable | chỉ có giá trị khi `PERSONAL` |
| `actions` | jsonb | danh sách `{ type, params }`, xem 3.4 |
| `usage_count` | int | thống kê, để sắp xếp gợi ý |
| `last_used_at` | timestamp | |
| `created_by`, `updated_by` | varchar | |
| `created_at`, `updated_at` | timestamp | |

**Bảng `macro_team_inboxes`** (`@ElementCollection`): gồm `macro_id` và `inbox_id`. Phạm vi team inbox của macro shared.

### 3.2 Giới hạn theo team inbox

- Chỉ áp dụng cho macro **shared**. Không chọn inbox nào nghĩa là dùng được ở mọi inbox.
- Macro **personal** không giới hạn, chủ sở hữu dùng được ở mọi inbox.
- Khi lưu: kiểm tra mọi `inboxId` đều thuộc đúng tenant (bảng `team_inboxes` nằm cùng database).
- Khi lấy danh sách cho composer (`GET /macros?scoped=true&inboxId=X`), trả về:
  - macro shared không giới hạn inbox,
  - macro shared có chứa inbox X,
  - macro personal của chính người gọi.
- Conversation chưa thuộc inbox nào: chỉ trả về macro shared không giới hạn và macro personal.
- `scoped=false` (mặc định, dùng cho trang Settings) trả về toàn bộ macro shared và macro personal của người gọi, không lọc theo inbox.
- Hiện chưa có API xoá team inbox. Response trả nguyên `inboxIds` đã lưu, frontend tự bỏ qua id không còn tồn tại. Service cố ý **không** tự lọc bỏ id cũ, vì nếu macro chỉ gắn với một inbox đã mất thì sau khi lọc nó sẽ thành "không giới hạn" và hiện ra ở mọi inbox. Sau này nếu có API xoá inbox thì dọn luôn bảng `macro_team_inboxes`.

### 3.3 Nội dung và biến

**Định dạng lưu trữ.** Nội dung là plain text. Biến được lưu dạng token:

```
Chào {{customer_name|bạn}}, yêu cầu hoàn tiền của bạn đã được duyệt.
Xem chi tiết tại https://help.example.com/refund
```

- Token có dạng `{{key}}` hoặc `{{key|fallback}}`. Giá trị dự phòng không được chứa `|` hoặc `}`.
- Người soạn **không gõ token bằng tay**: editor hiển thị token thành chip (xem 4.2).
- Khi lưu, server parse các token và **từ chối** (lỗi 400) nếu có biến không nằm trong danh sách.
- Link để nguyên URL. Telegram, Facebook, widget và dashboard đều tự nhận diện link.

**Danh sách biến cho MVP:**

| Biến | Ý nghĩa |
|---|---|
| `customer_name` | Tên khách hàng |
| `customer_email` | Email khách hàng |
| `agent_name` | Tên agent đang trả lời |
| `inbox_name` | Tên team inbox |
| `workspace_name` | Tên workspace |

Danh sách này được định nghĩa ở một chỗ duy nhất ở backend (`GET /macros/variables`) để editor, phần validate và phần render dùng chung.

**Vì sao MVP không có rich text.** Trong 4 kênh hiện có, 3 kênh chỉ nhận plain text. Luồng thực tế của project (đã kiểm tra trong code):

| Kênh | Lưu vào message (Mongo, message-service) | Gửi ra ngoài |
|---|---|---|
| Telegram, Facebook | chỉ `content` (plain text) | channel-service (`OutboundMessageListener` → `TelegramChatSender` / `FacebookChatSender`) gửi nguyên `content`. Telegram không bật `parse_mode`, Facebook Messenger không hỗ trợ HTML |
| Web widget | chỉ `content` | `widget.js` hiển thị bằng `textContent` |
| Email | `content` = text, `content_html` = HTML | `EmailReplyRequest` có `htmlBody` và `textBody`, notification-service gửi qua SMTP/Gmail |

Hệ quả: tin chat **không bao giờ được chứa HTML**. Nếu lỡ đưa `<b>hello</b>` vào `content` thì khách trên Telegram, Facebook và widget sẽ thấy nguyên chuỗi `<b>hello</b>`.

### 3.4 Action types (MVP)

Chỉ dùng những thao tác **đã có API**:

| Type | Params | API có sẵn |
|---|---|---|
| `ASSIGN_TEAMMATE` | `agentId` (hoặc rỗng để unassign) | `PUT /conversations/{id}/assign` |
| `ASSIGN_TEAM_INBOX` | `inboxId` | `PUT /conversations/{id}/inbox` |
| `ADD_TAG` | `tagId` | `POST /tags/{tagId}/assignments` (taxonomy-service) |
| `SET_STATUS` | `status` (MVP chỉ cho `RESOLVED`) | `PATCH /conversations/{id}/status` |

Snooze và priority **chưa có trong hệ thống** nên chưa đưa vào.

### 3.5 Permission

Ý nghĩa của các quyền:
- `manage_shared_macros` (cha): được quản lý macro dùng chung.
- `create_macros`, `edit_macros`, `delete_macros` (con): được làm từng thao tác cụ thể.
- Muốn tạo, sửa hay xoá macro shared thì phải có **cả quyền cha và quyền con tương ứng**.

Vấn đề hiện tại: checkbox quyền trong role editor (`invite-teammate-page.tsx`) hoạt động độc lập, và mỗi rule ở gateway chỉ kiểm tra được 1 key.

Cách làm:
- **Đảm bảo quan hệ cha/con khi tính quyền hiệu lực** (đã làm).
  - `PermissionDependencies` ở membership-service khai báo rõ: `create/edit/delete_macros → manage_shared_macros`. Chỉ áp dụng cho nhóm Macros để không ảnh hưởng các module khác.
  - Được gọi trong `RoleDefaults.resolve()`, nơi mọi đường đọc quyền đều đi qua: gateway khi cache miss và `AuthorizationService`. Quyền con nào thiếu quyền cha thì bị loại khỏi quyền hiệu lực.
  - Vì làm lúc đọc chứ không phải lúc ghi, nên áp dụng được cho cả 3 đường ghi quyền (member, invitation, custom role) lẫn dữ liệu cũ, không cần migrate. Dữ liệu lưu trong DB không bị sửa.
- **Role editor ở UI:**
  - Bỏ tick quyền cha thì các quyền con tự bỏ theo.
  - Tick quyền con thì quyền cha tự được tick.
- Nhờ hai bước trên, ở **gateway chỉ cần kiểm tra quyền con** (bảng 3.6).
- **Trang Settings › Macros** mở được nếu có `manage_shared_macros` hoặc `personal_macros` (đã làm).
  - Ai vào được trang thì cũng xem được danh sách shared ở chế độ chỉ đọc.
  - Các nút tạo, sửa, xoá chỉ hiện khi có quyền con tương ứng.

**Ai quản lý macro:**
- **Macro cá nhân** là công cụ riêng của từng agent: tự tạo, tự quản lý, không ai khác thấy (kể cả admin).
- **Macro dùng chung** là câu trả lời chính thức của đội: Owner/Admin mặc định có toàn quyền; trưởng nhóm được cấp qua custom role; agent chỉ dùng.
- Sau này: cho quản lý của team inbox (`InboxRole.MANAGER`) tự quản lý macro của team mình.

**Phân quyền theo tab của trang Settings** (đã làm, vì route guard chỉ phân biệt theo đường dẫn còn tab nằm ở query `?tab=`):
- `features/dashboard/settings/settings-nav.ts`: danh sách tab dùng chung và quyền theo tab. Tab không khai báo thì vẫn cần `settings:general` như trước, nên hành vi các tab khác không đổi.
- `route-access.ts`: `/dashboard/settings` cho vào nếu có quyền của ít nhất một tab.
- `SettingsTabGuard`: chặn tab không có quyền (kể cả gõ thẳng URL). Vào `/dashboard/settings` không kèm tab thì chuyển sang tab đầu tiên được phép.
- Sidebar settings chỉ hiện tab được phép. Widget "Get set up" chỉ hiện cho người có `settings:general`. Nút Settings ở dashboard sidebar ẩn với người không mở được tab nào.
- Nền này dùng lại được cho Tickets, SLAs và các tab dành cho trưởng nhóm sau này.

### 3.6 Endpoints

Tách path theo shared và personal để gateway kiểm tra permission bằng `ActionPermissionRegistry` hiện có.

| Method | Path | Mục đích | Permission (gateway) |
|---|---|---|---|
| GET | `/api/v1/macros` | Danh sách macro. Hỗ trợ `scoped` và `inboxId` (lọc theo phạm vi, xem 3.2), `visibility`, `search` | module `inbox` |
| GET | `/api/v1/macros/{id}` | Chi tiết | module `inbox` |
| GET | `/api/v1/macros/variables` | Danh sách biến | module `inbox` |
| POST | `/api/v1/macros/shared` | Tạo macro shared | `inbox:create_macros` |
| PUT | `/api/v1/macros/shared/{id}` | Sửa | `inbox:edit_macros` |
| DELETE | `/api/v1/macros/shared/{id}` | Xoá | `inbox:delete_macros` |
| POST/PUT/DELETE | `/api/v1/macros/personal/**` | CRUD macro cá nhân | `inbox:personal_macros` |
| POST | `/api/v1/macros/{id}/usage` | Ghi nhận lượt dùng | module `inbox` |

Service luôn kiểm tra thêm: `tenant_id` khớp với header, và với macro personal thì `owner_id` phải bằng `X-User-Id`. Payload tạo hoặc sửa macro personal mà có `inboxIds` thì bị bỏ qua.

### 3.7 Các file cần thêm hoặc sửa

**conversation-service** (`iuh.fit.conversationservice`)
- `model/Macro.java`, `model/MacroVisibility.java`, `dto/common/MacroActionDto.java`
- `dto/request/MacroRequest.java`, `dto/response/MacroResponse.java`, `mapper/MacroMapper.java`
- `repository/MacroRepository.java`: query lọc theo phạm vi inbox
- `service/MacroService.java`: CRUD, kiểm tra quyền sở hữu, validate action và inbox
- `service/MacroVariableService.java`: danh sách biến, parse và validate token trong `body`
- `controller/MacroController.java`
- `exception/ErrorCode.java`: thêm `MACRO_NOT_FOUND`, `MACRO_NAME_DUPLICATED`, `MACRO_INVALID_INBOX`, `MACRO_UNKNOWN_VARIABLE`, ...

**membership-service**
- `config/PermissionDependencies.java`, gọi trong `RoleDefaults.resolve()` (xem 3.5)

**Test**
- conversation-service: `MacroServiceTest`, `MacroVariableServiceTest`, `MacroControllerTest` (WebMvc), `MacroRepositoryTest` chạy trên Postgres thật nhờ test dependency `io.zonky.test:embedded-postgres`, không cần cài Postgres hay Docker.
- membership-service: `PermissionDependenciesTest`. api-gateway: thêm case trong `ActionPermissionRegistryTest`.

**api-gateway**
- `application.properties`: thêm `/api/v1/macros/**` vào route `conversation-service`
- `AuthorizationFilter.java`: map `/api/v1/macros` vào module `inbox` và thêm vào danh sách prefix tenant-scoped
- `ActionPermissionRegistry.java`: thêm các rule ở bảng 3.6

## 4. Frontend

### 4.1 Cấu trúc

```
src/services/macro.service.ts                 # ✅ gọi API, kèm type Macro / MacroAction / MacroVariable
src/constants/permission-keys.ts              # ✅ thêm các key macro
src/constants/permission-dependencies.ts      # ✅ quan hệ cha/con, dùng cho role editor
src/features/dashboard/macros/                # dùng chung cho settings và inbox
  ├─ hooks/use-macro-variables.ts             # ✅ tải danh sách biến (cache cả phiên)
  ├─ hooks/use-composer-macros.ts             # ✅ danh sách cho composer theo inbox (cache 60s, có invalidate)
  ├─ hooks/use-macro-values.ts                # ✅ giá trị biến từ conversation, user, workspace
  ├─ hooks/use-slash-picker.ts                # ✅ trạng thái picker dùng chung (lọc, phím, Esc)
  ├─ hooks/use-editor-macro-slash.tsx         # ✅ gắn picker vào editor tiptap (email)
  ├─ components/macro-picker.tsx              # ✅ danh sách gợi ý, xem trước nội dung, link "Quản lý macro"
  ├─ editor/macro-variable-node.tsx           # ✅ tiptap node: chip biến, bấm để sửa fallback
  ├─ editor/macro-body-editor.tsx             # ✅ editor nội dung có chip (không có định dạng)
  ├─ editor/macro-slash-extension.ts          # ✅ extension tiptap dựa trên @tiptap/suggestion, nhận diện "/" bằng findSlashQuery
  ├─ utils/macro-slash.ts                     # ✅ nhận diện "/từ-khoá", xếp hạng tìm kiếm (bỏ dấu)
  ├─ utils/macro-tokens.ts                    # ✅ parse token, body <-> tiptap doc, thay biến, preview
  └─ types.ts                                 # ✅ ComposerMacroProps dùng chung cho chat và email
src/features/dashboard/settings/components/macros/
  ├─ macros-settings.tsx                      # ✅ danh sách, tab Dùng chung/Cá nhân, search, lọc theo inbox
  ├─ macro-editor-modal.tsx                   # ✅ form: tên, nội dung, phạm vi inbox (giữ nguyên actions)
  └─ macro-action-editor.tsx                  # ✅ danh sách action: loại + giá trị, thêm/xoá
src/features/dashboard/inbox/components/chat/
  ├─ MessageComposer.tsx                      # ✅ gõ "/" hoặc nút "/ Macro", bỏ Quick replies hardcode
  ├─ EmailComposer.tsx, EmailRichEditor.tsx   # ✅ gõ "/" trong email, nút "/ Macro"
  └─ chat-stream.tsx, ConversationComposerRouter.tsx  # ✅ truyền dữ liệu macro xuống composer
```

Ghi chú giai đoạn 4:
- File mới: `macros/utils/macro-actions.ts` (gộp, thứ tự chạy), `macros/hooks/use-macro-lookups.ts` (teammate, team inbox, tag và mô tả action), `macros/hooks/use-macro-runner.ts` (chạy action, ghi lượt dùng), `macros/hooks/use-composer-macro-session.ts` (action chờ gửi theo hội thoại), `macros/components/macro-action-chips.tsx`, `inbox/utils/resolve-conversation.ts` (dùng chung với nút Resolve).
- Thứ tự chạy cố định: gắn tag, chuyển team inbox, assign, đóng hội thoại. Chèn nhiều macro thì action được gộp: assign / chuyển inbox / đóng hội thoại lấy theo macro chèn sau, tag cộng dồn không trùng.
- Action chạy qua handler có sẵn của inbox (`handleAssignAgent`, `handleChangeTeamInbox` giờ trả về thành công/thất bại) nên danh sách hội thoại tự cập nhật; action lỗi báo riêng, không chặn action khác.
- `handleSendMessage` trả `true`/`false`; gửi thất bại thì action vẫn được giữ. Email chạy action sau khi gửi thành công.
- Đổi hội thoại thì bỏ hẳn action đang chờ (quay lại cũng không khôi phục). Lưu ý có sẵn từ trước: nội dung đang soạn (`replyText`) không lưu theo từng hội thoại.
- Panel Topics ở sidebar tự tải lại khi macro gắn tag.
- Lượt dùng được ghi khi gửi tin có macro (kể cả macro không có action) và khi áp dụng macro chỉ có action.
- Đã thử trên trình duyệt với runner giả (không gọi API thật): 11 tình huống, chạy 3 lần đều pass.

Ghi chú giai đoạn 3:
- Email dùng `@tiptap/suggestion` (thư viện lo bật/tắt, Esc, ghi nhớ đã đóng, trạng thái IME); `findSuggestionMatch` gọi `findSlashQuery` nên chat và email nhận diện "/" giống hệt nhau. Picker do React hiển thị, không dùng popup của thư viện.
- Hành vi của thư viện: sau khi Esc, nếu con trỏ rời đi rồi quay lại ngay sau dấu "/" thì picker mở lại.
- Picker chỉ chặn Enter khi có macro khớp; không khớp thì Enter gửi tin như bình thường. Từ khoá có khoảng trắng mà không khớp thì picker tự ẩn.
- Macro chỉ có action (không có nội dung) chưa hiện trong picker; nút "Apply" và ghi nhận lượt dùng làm ở giai đoạn 4 cùng luồng chạy action sau khi gửi.
- Đã thử trên trình duyệt (Playwright, trang thử với dữ liệu giả, không commit): 20 tình huống ở chat, email và editor Settings, gồm Esc, rời editor và mô phỏng gõ bằng IME qua CDP; chạy lặp 5 lần đều pass. Mô phỏng IME không thay thế được việc gõ thử bằng bộ gõ tiếng Việt thật.

Sửa thêm:
- `package.json`: thêm `@tiptap/suggestion` (cùng phiên bản với các gói tiptap đang dùng)
- `app/dashboard/settings/page.tsx`: thêm tab `macros`
- `settings-sidebar.tsx`: bỏ `comingSoon` ở Macros
- `MessageComposer.tsx`, `EmailComposer.tsx`, `use-composer.ts`: gắn picker, bắt `/`, lưu các action đang chờ
- Role editor (`invite-teammate-page.tsx` và nơi sửa role): xử lý tick/bỏ tick quyền cha/con của macro

### 4.2 Editor nội dung (Settings)

- Dùng tiptap (đã có sẵn trong project) với cấu hình tối thiểu: chỉ có đoạn văn, xuống dòng, undo/redo và node chip biến. **Không có toolbar định dạng.**
- Nút **"Chèn biến"** thêm chip vào vị trí con trỏ. Bấm vào chip để đặt giá trị dự phòng.
- Chuyển đổi hai chiều với `body`:
  - Khi lưu: mỗi đoạn văn thành một dòng, mỗi chip thành token `{{key|fallback}}`.
  - Khi mở để sửa: tách token trong `body` và dựng lại thành chip.

### 4.3 Thay biến khi chèn vào composer

- Thay biến ở **frontend**, ngay lúc chèn vào composer, bằng dữ liệu đã có trên màn hình (conversation detail, user hiện tại, inbox, workspace).
- Biến không có giá trị thì dùng giá trị dự phòng. Không có cả giá trị dự phòng thì để trống.
- **Chat composer** (textarea): chèn nguyên text đã thay biến.
- **Email composer** (tiptap): escape text để chống XSS, chuyển mỗi dòng thành một đoạn văn rồi chèn vào editor. Composer email vốn đã tự sinh `textBody` từ HTML khi gửi.

## 5. Flow

### 5.1 Quản lý (Settings › Macros)

1. Người dùng mở Settings › Macros, gọi `GET /macros` (không truyền `inboxId` để lấy tất cả).
2. Tab **Shared**: ai cũng xem được, nút tạo, sửa, xoá hiện theo quyền con. Tab **Personal** cần `personal_macros`.
3. Tạo hoặc sửa macro:
   - nhập tên,
   - soạn nội dung và chèn chip biến,
   - chọn team inbox (chỉ với shared),
   - thêm action.

   Sau đó gọi `POST/PUT /macros/shared` hoặc `/macros/personal`.
4. Gateway kiểm tra quyền con. Service kiểm tra tenant, owner, inbox và biến rồi lưu.

### 5.2 Dùng trong inbox

1. Agent gõ **`/`** ở đầu ô soạn thảo hoặc sau một khoảng trắng (hoặc bấm nút trên toolbar).
   - Picker mở ra, lấy danh sách từ `GET /macros?scoped=true&inboxId=<inbox của conversation>` (có cache).
   - Phần chữ gõ sau `/` dùng để lọc theo tên.
   - Dùng phím mũi tên để di chuyển, Enter để chọn, Esc để đóng.
   - `/` nằm giữa một từ (ví dụ trong `http://`) thì không mở picker.
2. Chọn macro thì đoạn `/từ-khoá` được thay bằng nội dung đã thay biến (xem 4.3).

   Tin nhắn **chưa gửi**. Các action được lưu vào `pendingMacroActions` và hiện thành chip phía trên ô soạn thảo. Agent có thể bỏ từng action.
3. Agent sửa nội dung nếu cần, rồi bấm Send:
   - Gửi tin như bình thường (`POST /messages` hoặc email reply).
   - Gửi thành công thì chạy lần lượt từng action bằng API có sẵn (bảng 3.4), sau đó gọi `POST /macros/{id}/usage`.
   - Action nào lỗi (ví dụ thiếu quyền assign) thì báo lỗi riêng cho action đó, không ảnh hưởng tin đã gửi.
   - Gửi tin thất bại thì không chạy action nào, các action vẫn được giữ lại.
4. Macro chỉ có action mà không có nội dung: picker hiện nút **"Apply"** để agent chủ động chạy action ngay. Đây là ngoại lệ duy nhất của quy tắc "action chạy lúc gửi".

Vì sao điều phối ở frontend thay vì làm một endpoint `apply` ở backend:
- Tận dụng nguyên các API và permission rule hiện có (ví dụ assign vẫn cần `inbox:reassign_ownership`).
- Agent được sửa nội dung trước khi gửi.
- Nếu sau này cần chạy macro tự động (automation), lúc đó mới chuyển logic xuống backend.

## 6. Các giai đoạn

1. **Backend** ✅: model, phạm vi inbox, validate biến, API, rule ở gateway, phụ thuộc quyền ở membership-service.
2. **Settings UI** ✅: danh sách, editor có chip biến, chọn phạm vi inbox (lúc đầu chưa có action). Sửa role editor để xử lý quyền cha/con.
3. **Composer** ✅: picker, bắt `/` ở cả chat và email, thay biến, bỏ Quick replies hardcode.
4. **Actions** ✅: editor action trong settings, action chờ gửi (chip), chạy action sau khi gửi, macro chỉ có action chạy ngay, ghi nhận lượt dùng.
5. **Mở rộng (sau)**:
   - Rich text cho email: thêm `body_html`, sanitize ở server (jsoup), sinh bản text cho kênh chat.
   - Định dạng riêng theo kênh, ví dụ Telegram hỗ trợ `parse_mode=HTML` với `b, i, u, s, a` (làm trong channel-service).
   - Đính kèm file, thống kê sử dụng, cho phép manager của team inbox tự quản lý macro của inbox mình.
