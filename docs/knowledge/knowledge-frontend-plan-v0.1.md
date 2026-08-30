# Knowledge Hub — Kế hoạch Frontend (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md). Trước khi viết đã đọc code frontend hiện có (`app/dashboard/knowledge/page.tsx` — hiện là placeholder; `contacts-page.tsx`, `contacts-nav-sidebar.tsx`, `dashboard-sidebar.tsx`, `use-permissions.ts`, `services/api.ts`, `services/tag.service.ts`) để bám đúng convention đã có, không bịa pattern mới. Route `/dashboard/knowledge` **đã có sẵn** trong nav chính (`dashboard-sidebar.tsx` dòng 214, icon "book") — chỉ cần thay `RoutePlaceholder` bằng nội dung thật.

**Chưa code phần nào — đây là tài liệu kế hoạch để bạn review trước.**

---

## 0. Quy ước kỹ thuật đã xác nhận từ code hiện tại (không đoán)

| Việc | Convention thật đang dùng |
|---|---|
| Framework | Next.js 16 App Router, `"use client"` cho mọi component có state/interaction |
| UI library | Ant Design (`antd`) — Table/Tree/Drawer/Modal/Tabs/Select/Upload... — không có design system riêng, chỉ 2 component dùng chung (`confirm-modal.tsx`, `toast.tsx`) |
| Route | `app/dashboard/<feature>/page.tsx` là wrapper mỏng (`Suspense` + import component thật) — logic thật nằm ở `features/dashboard/<feature>/` |
| Service gọi API | Class pattern: `class XService { async method() {...} } export const xService = new XService();`, dùng chung `apiClient` (axios) từ `services/api.ts` |
| Header tự động | `apiClient` tự gắn `X-Tenant-Id` (từ workspace đang active) — **không cần code gắn tay**. `X-User-Id` do `api-gateway` tự chèn sau khi xác thực JWT (không phải frontend gửi) |
| Phân quyền UI | Hook `usePermissions()` → `hasPermission("module:action")`, khớp đúng key đã đăng ký ở `PermissionRegistry.java` bên backend (vd `knowledge:manage_content`) |
| Bố cục 2-pane | Nav sidebar riêng cho feature (trái, cố định `w-60`, nền tối `bg-[#0c0d11]`) + nội dung chính (phải) — xem `ContactsNavSidebar` |
| State | `useState`/`useCallback` cục bộ trong component trang, không có store Zustand riêng cho từng feature (Zustand chỉ dùng cho `auth-store`) |
| Filter qua URL | `useSearchParams()` — filter/selection phản ánh vào query string, không giữ riêng trong state không đồng bộ với URL |

---

## 1. Khám phá quan trọng — 3 lỗ hổng backend chặn frontend (ĐÃ VÁ — xem 1.4)

Phát hiện khi thiết kế màn hình (đọc lại API thật, không phải đoán):

### 1.1. Analytics + Copilot **không tới được từ trình duyệt** — chưa có route gateway cho `ai-service`

Đã kiểm tra `api-gateway/application.properties`: **không có route nào trỏ tới `ai-service`**. 3 endpoint đã build (`GET /internal/analytics/content-citations`, `POST /internal/jobs/gap-detection`, `POST /copilot/suggest`) chỉ gọi được container-to-container trong mạng Docker nội bộ — **trình duyệt không gọi được**. Lúc build, các endpoint này được đặt tên `/internal/...` với ý định ban đầu chỉ phục vụ gọi giữa service, nhưng Analytics (Epic 4.3) và Copilot (trong Inbox) lại là tính năng **người dùng cuối cần dùng trực tiếp** — đây là điểm chưa tính tới lúc thiết kế backend.

**Cần bổ sung trước khi làm 2 màn hình liên quan** (Analytics, Copilot panel):
- Thêm route gateway cho `ai-service` (`spring.cloud.gateway.routes[16]`, vd path `/api/v1/ai-agent/**`), map thêm module permission tương ứng trong `AuthorizationFilter.PATH_MODULE_MAP` (gợi ý: dùng lại module `automation`/`operator` đã có sẵn key `automation:view_settings`/`operator:access_fin`, khớp đúng ý nghĩa "Fin Operator" đã có trong `PermissionRegistry.java`).
- Đổi tên 3 endpoint khỏi tiền tố `/internal/...` (tiền tố đó nên giữ nghĩa "không public" — giữ nguyên sẽ gây hiểu lầm khi thực ra được gọi từ trình duyệt).

### 1.2. Version history (Epic 1.4) — có ghi, không có đọc

`KnowledgeContentVersionRepository.findByContentIdOrderByCreatedAtDesc()` tồn tại và **không được gọi ở bất kỳ đâu** — không có controller/service nào expose ra API. Dữ liệu version vẫn được ghi đúng mỗi lần publish (đã test thật), nhưng **không có cách nào xem lại lịch sử qua API**. Cần thêm `GET /api/v1/knowledge/contents/{id}/versions` trước khi làm UI lịch sử phiên bản.

### 1.3. "Tạo bài từ gợi ý" (Epic 3.4) — thiếu hẳn endpoint, không chỉ thiếu UI

`CreateContentRequest` không có field `source`/`reviewStatus` — không có cách nào tạo content với `source=AGENT_ANSWER_PROMOTED` qua API hiện tại (`createContent()` luôn mặc định `source=MANUAL`). `ContentGapSuggestion` cũng chưa có cách nào được đánh dấu `status=PROMOTED` kèm `promotedContentId` — `KnowledgeGapSuggestionService` chỉ có `createSuggestion`/`listSuggestions`/`dismissSuggestion`, không có `promoteSuggestion`. Cần thêm 1 endpoint mới, gợi ý `POST /api/v1/knowledge/gap-suggestions/{id}/promote` — tạo `KnowledgeContent` (source=AGENT_ANSWER_PROMOTED, reviewStatus=PENDING_REVIEW, title/body điền sẵn từ gợi ý) + set `promotedContentId`/`status=PROMOTED` trên suggestion, cùng 1 transaction.

### 1.4. Cả 3 gap đã vá (bước 5 của §6) — thực tế làm KHÁC đề xuất ban đầu ở vài điểm, ghi lại ở đây

**1.1 — route gateway `ai-service`:** không dùng path `/api/v1/ai-agent/**` + module `automation`/`operator` như đề xuất ban đầu. Thay vào đó dùng `/api/v1/knowledge/ai/**` (route `routes[15]`, phải đứng **trước** route `knowledge-service` trong `application.properties` vì `/api/v1/knowledge/**` cũng khớp — first-match-wins theo thứ tự khai báo) — rơi thẳng vào module `knowledge` đã có sẵn trong `PATH_MODULE_MAP`, không cần thêm module quyền mới, đúng tinh thần "tái dùng, không thêm khái niệm mới" đã theo suốt tài liệu này. 2 endpoint đổi tên khỏi `/internal/...`:
  - `GET /internal/analytics/content-citations` → `GET /api/v1/knowledge/ai/analytics/content-citations`
  - `POST /copilot/suggest` → `POST /api/v1/knowledge/ai/copilot/suggest`
  - `POST /internal/jobs/gap-detection` **giữ nguyên** — không có UI nào gọi (trigger tay qua curl bởi admin/ops, đúng thiết kế Epic 3 gốc), không cần lộ ra gateway.
  - `tenantId` đổi từ query/body param (client tự đặt tên field, không có gì ràng buộc) sang đọc từ header `X-Tenant-Id` bắt buộc — cùng ranh giới tin cậy mọi service Java khác trong hệ thống đang dùng, thay vì tự bịa ra 1 cơ chế tin cậy riêng cho 2 endpoint này.
  - **Gap phát sinh thêm, đã vá luôn:** `documentId` trả về từ `content-citations` là hash 1 chiều (`content_document_id()`, uuid5) — **không suy ngược được** ra `content_id`/title thật, đúng như tài liệu §3.4 đã lo trước. Giải pháp: `ai-service` gọi `GET /api/v1/knowledge/contents` (không phân trang, lấy toàn bộ content của tenant) rồi băm lại từng `id` để dựng map ngược `documentId -> {contentId, title}`, đúng đề xuất "BE trả kèm title" đã ghi ở §3.4 — không phải đoán, quyết định lúc code phần này.
- **1.2 — version history:** làm đúng như đề xuất, `GET /api/v1/knowledge/contents/{id}/versions`, verify quyền qua tenant (404 nếu content không thuộc tenant gọi).
- **1.3 — promote suggestion:** làm đúng như đề xuất, `POST /api/v1/knowledge/gap-suggestions/{id}/promote`. 1 quyết định khác đề xuất: content tạo ra có `visibility=INTERNAL` (không phải `PUBLIC`) — hợp lý hơn vì nội dung chưa qua review (`reviewStatus=PENDING_REVIEW`) không nên public ngay. Body draft tự sinh gồm `suggestedTopic` + danh sách `sampleQueries` dạng bullet, kèm comment nhắc người viết thay bằng câu trả lời thật. Chỉ promote được suggestion đang `NEW` (409 nếu đã DISMISSED/PROMOTED — chặn promote trùng).

Frontend cho cả 3 (Sources đã làm ở bước 3-4 trước đó, không thuộc nhóm này): `knowledge-analytics.service.ts`, `knowledge-copilot.service.ts` (chưa có UI dùng — xem §3.7, Copilot panel nhúng Inbox vẫn chưa làm), `analytics-page.tsx` (§3.4), `content-versions-panel.tsx` (tab History trong Content Editor), nút "Tạo bài từ gợi ý" ở `gap-suggestions-page.tsx` gọi thẳng `promoteSuggestion()` (không còn dùng `CreateContentModal` tạm bợ như bản nháp đầu).

---

## 2. Sơ đồ route

```
/dashboard/knowledge                          Content List (trang chính, thay RoutePlaceholder hiện tại)
/dashboard/knowledge/contents/[id]            Content Editor (chi tiết + sửa 1 content)
/dashboard/knowledge/gap-suggestions          Gap Suggestions inbox (Epic 3.3)
/dashboard/knowledge/analytics                Content Performance (Epic 4.3) — BLOCKED bởi §1.1
/dashboard/knowledge/sources                  Quản lý nguồn ngoài (Epic 6)

/help/[tenantId]                              Help Center công khai (Epic 5.3) — NGOÀI /dashboard, không auth
/help/[tenantId]/[contentId]                  Chi tiết 1 bài viết Help Center

(Copilot: không phải route riêng — 1 panel nhúng trong khung soạn trả lời
của Inbox, /dashboard/inbox/**, xem §3.9. BLOCKED bởi §1.1.)
```

---

## 3. Chi tiết từng màn hình

### 3.1. Content List — `/dashboard/knowledge`

**Bố cục** (giống hệt `ContactsPage`): `KnowledgeNavSidebar` (trái, cây folder) + filter bar + bảng content (phải).

**`KnowledgeNavSidebar`** (mới, theo mẫu `ContactsNavSidebar`):
- Cây folder dùng Ant Design `Tree` (dữ liệu từ `GET /folders?parentId=`, gọi đệ quy theo node mở — hoặc gọi 1 lần `GET /folders` không filter rồi tự dựng cây phía client nếu số lượng folder nhỏ, đơn giản hơn cho P1).
- Click 1 node folder → set `?folderId=` trên URL → bảng content lọc theo folder đó.
- Menu chuột phải mỗi node: Rename (`PATCH /folders/{id}`), Move (`POST /folders/{id}/move` — kéo-thả hoặc chọn folder đích qua modal, P1 nên làm modal chọn trước, kéo-thả để sau), Delete (`DELETE /folders/{id}`, chặn nếu còn con — BE đã trả 409, FE hiện toast lỗi rõ ràng thay vì lỗi chung chung), tạo folder con.
- Nút "+ New folder" ở root → `POST /folders`.

**Filter bar** (state phản ánh vào `useSearchParams`, gọi `GET /contents/search`):
- Ô tìm kiếm text (`q`)
- Select loại (`type`: PUBLIC_ARTICLE/INTERNAL_ARTICLE/SNIPPET)
- Select trạng thái (`status`)
- Toggle "Dùng cho Fin AI" (`finEnabled`)
- Date range (`dateFrom`/`dateTo`)
- Nút "Saved views" (dropdown) — load `GET /saved-views`, chọn 1 view → áp `filterJson` lên toàn bộ filter state; nút "Save current view" → `POST /saved-views` với filter hiện tại serialize thành `filterJson`.

**Bảng content** (Ant Design `Table`, phân trang theo `PageResponse` đã có sẵn `page/size/totalElements/totalPages`):
- Cột: checkbox chọn nhiều, Tiêu đề (click → điều hướng `/dashboard/knowledge/contents/[id]`), Loại, Trạng thái (tag màu), Fin AI (icon bật/tắt), Tác giả, Cập nhật lúc.
- Chọn nhiều dòng → hiện `BulkActionToolbar` (theo mẫu `bulk-action-toolbar.tsx` của Contacts): nút Publish/Archive/Delete/Move → `POST /contents/bulk`, hiển thị kết quả `{succeeded, failed}` rõ ràng (không chỉ toast chung chung — liệt kê từng id lỗi kèm `reason`, vì API đã trả đủ thông tin này).
- Nút "New content" (góc phải trên) → modal chọn loại (Public Article/Internal Article/Snippet) → tạo draft rỗng (`POST /contents`) → điều hướng thẳng sang Content Editor.

**Permission gate:** ẩn nút "New content"/bulk actions nếu không có `knowledge:manage_content`; ẩn action Delete trong bulk toolbar nếu không có `knowledge:delete_content`; ẩn thao tác folder (rename/move/delete/create) nếu không có `knowledge:manage_folders`.

### 3.2. Content Editor — `/dashboard/knowledge/contents/[id]`

Trang riêng (không phải drawer) vì nội dung dài (title + body markdown + nhiều panel metadata) — theo đúng tinh thần "route riêng cho trang chi tiết nặng" đã thấy ở cấu trúc `contacts/[id]` (suy từ pattern chung, không phải bịa).

**Bố cục:** 2 cột — trái (70%) là editor title+body, phải (30%) là panel metadata dạng Tabs.

**Cột trái:**
- Input tiêu đề.
- Editor `body` (Markdown) — **quyết định cần chốt**: chưa có thư viện markdown editor trong `package.json` hiện tại. Đề xuất `@uiw/react-md-editor` (nhẹ, phổ biến, có preview split-pane) — đây là dependency mới, cần bạn xác nhận trước khi thêm vào `package.json`.
- Nút "Save draft" (`PATCH /contents/{id}`) — autosave debounce 2s là cải tiến để sau, P1 chỉ cần nút bấm tay để đơn giản, tránh gọi API dồn dập khi đang gõ.
- Nút "Publish" (`POST /contents/{id}/publish`) — disable nếu status đã `PUBLISHED`, dialog xác nhận trước khi bấm (vì tạo version snapshot + bắn event đồng bộ AI, không phải thao tác vô hại).
- Nút "Archive" — disable nếu đã `ARCHIVED` (khớp guard vừa thêm ở BE), dialog xác nhận.

**Cột phải — Tabs:**
1. **Metadata**: Select folder (di chuyển content — dùng `PATCH` với `folderId`, khác `KnowledgeFolder` move), Select visibility/authorityLevel, input locale, 3 switch `fin_enabled`/`copilot_enabled`/`helpcenter_enabled` (2 switch sau đánh dấu "chưa có kênh tiêu thụ" — xem §1.1, vẫn cho bật lưu trạng thái, chỉ chưa có nơi dùng), date picker effectiveFrom/effectiveTo.
2. **Tags**: danh sách tag hiện tại (`GET /contents/{id}/tags`) + ô thêm tag (autocomplete từ `GET /tags?entityType=KNOWLEDGE_CONTENT` — cần thêm `entityType` này vào enum phía FE `tag.service.ts`, hiện chỉ có `CONTACT | COMPANY`) + nút xoá từng tag (`DELETE /contents/{id}/tags/{tagId}`).
3. **Translations**: danh sách bản dịch cùng nhóm (`GET /contents/{id}/translations`), mỗi dòng hiện locale + status, click → điều hướng sang content đó. Nút "+ Add translation" → modal nhập locale/title/body → `POST /contents/{id}/translations`.
4. **Version history** (Epic 1.4) — **BLOCKED bởi §1.2**, hiện placeholder "Sắp có" cho tới khi backend thêm endpoint đọc.

**Permission gate:** toàn bộ nút sửa/publish/archive ẩn nếu không có `knowledge:draft_articles` (sửa) hoặc `knowledge:publish_articles` (publish) tương ứng — khớp đúng phân tách quyền đã có sẵn ở `PermissionRegistry.java` (draft vs publish là 2 quyền riêng).

### 3.3. Gap Suggestions — `/dashboard/knowledge/gap-suggestions` (Epic 3.3)

Danh sách đơn giản, không cần nav sidebar riêng (dùng chung `KnowledgeNavSidebar` hoặc ẩn hẳn, tuỳ bạn — đề xuất ẩn, vì đây không phải duyệt theo folder).

- Bảng: Chủ đề gợi ý, số câu hỏi mẫu (badge), Impact score (cột sort được, mặc định sort giảm dần — khớp đúng `findByTenantIdAndStatusOrderByImpactScoreDesc` BE đã làm), thời điểm phát hiện.
- Click 1 dòng → expand xem `sampleQueries` đầy đủ.
- Nút "Dismiss" mỗi dòng → `POST /gap-suggestions/{id}/dismiss`.
- Nút "Tạo bài từ gợi ý" — **BLOCKED bởi §1.3**, cần endpoint `promote` mới trước khi làm nút này; tạm thời có thể làm nút "Tạo bài thủ công" điều hướng sang Content Editor với title prefill từ `suggestedTopic` (không gọi endpoint promote, không đánh dấu suggestion — giải pháp tạm nếu muốn có UI trước khi backend bổ sung).
- Filter theo status (mặc định `NEW`).

**Permission gate:** cần quyền xem tương đương `knowledge:manage_content` (chưa có key riêng cho gap suggestion — dùng chung quyền quản lý nội dung là hợp lý, không cần thêm permission key mới chỉ cho màn hình này).

### 3.4. Analytics — `/dashboard/knowledge/analytics` (Epic 4.3) — BLOCKED bởi §1.1

Khi backend đã có route: bảng đơn giản từ `GET .../content-citations?tenantId=`: Tên bài viết (join `documentId` với `KnowledgeContent.id` — gọi thêm `GET /contents` để map tên, hoặc đề xuất BE trả kèm title luôn để đỡ phải join phía FE — ghi chú lại đây, không tự ý đổi API), Tổng lượt trích dẫn, Tỉ lệ SUPPORTED (progress bar màu), số UNSUPPORTED/CONFLICTING (cảnh báo đỏ nếu > 0). Sort theo tổng lượt trích dẫn giảm dần mặc định.

**Permission gate:** `knowledge:view_analytics` (key đã có sẵn, đúng mục đích).

### 3.5. Sources — `/dashboard/knowledge/sources` (Epic 6)

- Bảng nguồn: Tên, Loại connector (badge), Trạng thái đồng bộ (màu theo `syncStatus`: xanh ACTIVE/đỏ BROKEN/xám UNVERIFIED), lần đồng bộ cuối, lỗi gần nhất (nếu có, hiện tooltip).
- Nút "+ New source" → modal:
  - Chọn connector: PDF hay Website (2 connector còn lại — OAuth — disable kèm ghi chú "sắp có", khớp đúng §6.4 hoãn có chủ đích).
  - Nếu PDF: dùng `storageService` có sẵn (`services/storage.service.ts`, đã đọc thấy tồn tại — không cần viết mới) để upload file lấy `fileUrl`, rồi gửi vào `config`.
  - Nếu Website: input URL trực tiếp.
  - Select loại content sẽ tạo ra (`contentType`).
- Nút "Sync now" mỗi dòng → `POST /sources/{id}/sync`, hiện kết quả rõ ràng theo `outcome` (CREATED/UPDATED/SKIPPED_ALREADY_PUBLISHED/FAILED — 4 case UI nên xử lý khác nhau, không gộp chung 1 toast: CREATED/UPDATED → toast xanh kèm link tới content vừa tạo/sửa; SKIPPED → toast vàng giải thích lý do; FAILED → toast đỏ kèm `message` lỗi thật).
- Nút xoá nguồn (`DELETE /sources/{id}`) — dialog xác nhận, ghi rõ "không xoá content đã tạo trước đó" (khớp đúng hành vi BE).

**Permission gate:** `knowledge:manage_sources`.

### 3.6. Help Center — `/help/[tenantId]` + `/help/[tenantId]/[contentId]` (Epic 5.3)

Route **ngoài** `/dashboard` — không qua `AuthBootstrap`, dùng `marketing-shell.tsx` đã có sẵn (route public, không cần đăng nhập — đúng bản chất API `GET /public/{tenantId}/contents` không cần JWT).

- Trang danh sách: gọi `GET /public/{tenantId}/contents`, hiển thị grid/list tiêu đề + snippet đầu bài.
- Trang chi tiết: `GET /public/{tenantId}/contents/{id}`, render markdown thành HTML (cùng thư viện chọn ở §3.2 — nếu chọn `@uiw/react-md-editor`, phần preview của nó dùng `react-markdown` bên dưới, có thể tái dùng riêng `react-markdown` cho trang này mà không cần cả editor).

**Không cần permission gate** (public thật sự) — nhưng cần validate `tenantId` trong URL là UUID hợp lệ trước khi gọi API, tránh gọi API với giá trị rác.

**Phạm vi cố ý giới hạn** (đã thống nhất từ kế hoạch backend): không phải portal builder — không theme tuỳ biến, không domain riêng, không SEO nâng cao. Chỉ 2 trang đọc.

### 3.7. Copilot panel — nhúng trong Inbox — BLOCKED bởi §1.1

Không phải màn hình Knowledge — nhúng vào khung soạn trả lời ở `/dashboard/inbox/**` (ngoài phạm vi trực tiếp của tài liệu này, nhưng ghi nhận vì phụ thuộc `ai-service`). Khi backend đã có route: 1 nút "Gợi ý AI" trong composer → gọi `POST /copilot/suggest` với `query` = nội dung agent đang gõ hoặc tin nhắn cuối của khách → hiện gợi ý trong 1 popover/panel nhỏ kèm nguồn trích dẫn, nút "Chèn vào ô soạn" hoặc "Bỏ qua". Nếu `confident:false` → hiện "Không đủ tự tin để gợi ý" thay vì im lặng.

---

## 4. Component dùng chung cần dựng mới

| Component | Dùng ở | Ghi chú |
|---|---|---|
| `KnowledgeNavSidebar` | 3.1 | Theo mẫu `ContactsNavSidebar`, thay segment bằng folder tree |
| `ContentTable` | 3.1 | Theo mẫu `ContactTable` |
| `ContentFilters` | 3.1 | Theo mẫu `ContactFilters` |
| `BulkActionToolbar` (biến thể) | 3.1 | Tái dùng cấu trúc `bulk-action-toolbar.tsx`, đổi action set |
| `CreateContentModal` | 3.1 | Theo mẫu `CreateContactModal` |
| Markdown editor wrapper | 3.2, 3.6 | **Cần chốt thư viện trước** — xem §3.2 |
| `SyncOutcomeToast` | 3.5 | Nhỏ, xử lý 4 case `outcome` khác nhau thành thông báo phù hợp |

## 5. Bảng permission → hành động UI (tổng hợp từ §3, khớp `PermissionRegistry.java`)

| Permission key | Gate hành động UI |
|---|---|
| `knowledge:manage_content` | Nút New content, xem Gap Suggestions |
| `knowledge:draft_articles` | Sửa/lưu draft trong Content Editor |
| `knowledge:publish_articles` | Nút Publish |
| `knowledge:delete_content` | Nút Delete (đơn lẻ + bulk) |
| `knowledge:manage_folders` | Rename/Move/Delete/Create folder |
| `knowledge:manage_sources` | Toàn bộ màn hình Sources |
| `knowledge:view_analytics` | Màn hình Analytics |
| `knowledge:saved_views` | Save/xoá Saved View |

## 6. Thứ tự triển khai đề xuất

Theo đúng thứ tự epic đã build ở backend, phần nào không bị block làm trước:

1. ✅ **Content List + Folder nav + Content Editor cơ bản** (§3.1, §3.2 trừ version history) — giá trị lớn nhất, không bị block gì.
2. ✅ **Bulk actions + Saved Views + Tags + Translations** (đã có API đủ).
3. ✅ **Sources** (§3.5) — không bị block.
4. ✅ **Gap Suggestions** (§3.3) — list/dismiss + nút "Tạo bài từ gợi ý" thật (gọi `promoteSuggestion()`, không còn tạm bợ).
5. ✅ **Bổ sung backend** cho 3 gap ở §1 (route gateway `ai-service`, endpoint đọc version, endpoint promote) — chi tiết thực tế làm ở §1.4.
6. ✅ **Analytics** (§3.4) + **Version history UI** (tab History trong Content Editor). ⬜ **Copilot panel** (§3.7, nhúng Inbox) — backend đã sẵn sàng (`knowledge-copilot.service.ts` đã có) nhưng UI trong Inbox composer CHƯA làm — ngoài phạm vi trực tiếp của tài liệu Knowledge Hub này, cần quay lại khi làm Inbox.
7. ✅ **Help Center public site** (§3.6) — `app/help/[tenantId]/page.tsx` + `app/help/[tenantId]/[contentId]/page.tsx`, dùng `marketing-shell.tsx` có sẵn, `axios` instance riêng không qua `apiClient` (route công khai, không có JWT/X-Tenant-Id để gắn), validate `tenantId`/`contentId` là UUID trước khi gọi API. `react-markdown` thêm làm dependency trực tiếp (trước đó chỉ là transitive dep của `@uiw/react-md-editor`, cùng lý do đã làm với `dayjs`). Không dùng plugin `@tailwindcss/typography` (chưa cấu hình trong `tailwind.config.ts`, dự án đang ở Tailwind v4 không có plugin nào) — style markdown thủ công bằng Tailwind arbitrary variants (`[&_h2]:...`) thay vì `prose`, tránh thêm dependency mới cho đúng 1 trang.

**Còn lại ngoài phạm vi tài liệu Knowledge Hub:** Copilot panel nhúng Inbox composer (§3.7) — backend + service frontend đã sẵn sàng, UI thật thuộc module Inbox, chưa làm.

---

## 7. Câu hỏi cần bạn xác nhận

| # | Câu hỏi | Đề xuất mặc định |
|---|---|---|
| 1 | Thêm `@uiw/react-md-editor` làm markdown editor? | Có — nhẹ, phổ biến, đáp ứng đủ nhu cầu P1 |
| 2 | Xử lý 3 gap ở §1 — làm ngay (chèn vào giữa) hay để cuối theo thứ tự §6 mục 5? | Để cuối, theo §6 — không chặn phần lớn công việc còn lại |
| 3 | Help Center dùng thẳng `tenantId` (UUID) trên URL công khai (`/help/00000000-.../...`) hay cần 1 lớp "workspace slug" đẹp hơn? | Dùng thẳng UUID ở P1 — thêm slug là việc riêng của `workspace-service`, ngoài phạm vi Knowledge Hub |

Sau khi bạn xác nhận, tôi bắt đầu code theo thứ tự §6.
