# F4 — Editor bài viết (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Code xong (2026-08-22).** F4.1–F4.5 đã triển khai. `tsc --noEmit` sạch; dev server compile sạch (xác nhận import tĩnh `@uiw/react-md-editor/commands` không vỡ SSR — khác `MDEditor` chính phải dynamic import, submodule `commands` chỉ export dữ liệu/hàm thuần, an toàn import tĩnh). `curl` xác nhận `200` cho `/contents` và `/contents/[id]`. **Chưa chạy** N1–N12 bằng tay — cần bạn tự kiểm ở terminal web, đặc biệt N1/N2/N3 (nguồn dữ liệu "Last updated by" là phần rủi ro cao nhất — R1 chưa xác nhận thực nghiệm) và N9/N12 (2 lệnh toolbar mới).

> Chi tiết hoá **Giai đoạn F4** của `knowledge-feature-plan-v0.2.md` §7 (đặc tả gốc ở §6.4). Tiền đề: **F1, F2, F3 đã code xong** (chờ kiểm tra tay).
>
> **Không có ảnh 5 (editor + panel Details) trong phiên làm việc này.** Nhưng khác F2/F3, phần lớn quyết định ở đây suy được từ **đọc code thư viện + backend thật**, không phải suy đoán bố cục thuần từ chữ — rủi ro thấp hơn 2 tài liệu trước.

---

## 1. Đính chính quan trọng trước khi lên kế hoạch

Giống cách v0.2 từng tự đính chính về sidebar (§4: *"tôi từng nói sidebar 'chưa dựng thành cây' — sai"*), đọc code lần này lộ ra **2 điểm v0.2 mô tả sai mức độ việc cần làm**:

### 1.1. "Toolbar chèn" — hầu hết đã có sẵn, không phải xây từ đầu

v0.2 §6.4 liệt kê: *"ảnh · video/embed · bảng · trích dẫn · divider · code · danh sách · đính kèm"*, đọc như một khối việc lớn. Đọc thẳng mã nguồn `@uiw/react-md-editor` (`esm/commands/index.js`, hàm `getCommands()` — bộ lệnh **mặc định** hiển thị khi dùng `<MDEditor>` không truyền `commands` tuỳ chỉnh, đúng cách `content-editor-page.tsx` đang dùng hôm nay):

```
getCommands() = [bold, italic, strikethrough, hr(divider), title-group,
  divider, link, quote, code, codeBlock, comment, image, table, divider,
  unorderedList, orderedList, checkedList, divider, help]
```

Đối chiếu với danh sách v0.2 muốn: **ảnh ✅ · bảng ✅ · trích dẫn ✅ · divider ✅ · code ✅ · danh sách ✅** — cả 6 mục này **đã render sẵn** ngay bây giờ mỗi khi `editableFields=true` (toolbar chỉ bị ẩn lúc `!editableFields`, không phải lúc nào cũng ẩn). Chỉ **2 mục thật sự thiếu**: **video/embed** và **đính kèm**. F4 không "xây toolbar" — F4 chỉ thêm đúng 2 lệnh vào bộ đã có.

### 1.2. "Last updated by" — dữ liệu **không** có sẵn trong `ContentResponse` như v0.2 khẳng định

v0.2 §6.4: *"Created + Created by · Last updated + Last updated by. Dữ liệu đã có sẵn trong ContentResponse, chỉ thiếu hiển thị."*

Đọc `ContentResponse.java`: chỉ có `authorId` (người tạo), `createdAt`, `updatedAt` — **không có trường nào cho "ai sửa lần cuối"**. `authorId` không đổi sau khi tạo (đúng nghĩa "Created by"), không phản ánh người sửa gần nhất.

Dữ liệu đó **có tồn tại, nhưng ở chỗ khác**: `KnowledgeContentVersion`/`ContentVersionResponse` có trường `editedBy` — mỗi lần publish hoặc sửa nội dung đã publish (B0.6: *"Version snapshot ghi thêm khi sửa bài đã publish, kèm triggerType PUBLISH|EDIT"*) đều ghi 1 bản snapshot kèm người thực hiện. `content-versions-panel.tsx` đã giả định `listVersions()` trả về **mới nhất trước** (dùng `index === 0` để gắn nhãn "Latest") — dùng lại đúng giả định đó.

**Hệ quả cho thiết kế:** "Last updated by" = `editedBy` của bản version mới nhất, **chỉ tồn tại sau lần publish đầu tiên**. Content còn ở DRAFT chưa từng publish thì không có version nào → không có "Last updated by" đáng tin cậy, phải fallback về `authorId` (§3 quyết định D3).

---

## 2. Hiện trạng thật khác (đọc code 2026-08-22)

### 2.1. Không có sẵn cách quy đổi ID người dùng → tên hiển thị trong feature Knowledge

`authorId`/`editedBy` là ID thô (chuỗi UUID) từ `X-User-Id` — header này được `api-gateway` set từ `principal.getName()` sau khi xác thực JWT (`SecurityConfig.java:119-131`), tức **ID người dùng ở tầng identity-service**. Feature Knowledge hôm nay **không quy đổi ID này ra tên** ở bất kỳ đâu.

Tiền lệ đã có ở feature khác: `features/dashboard/inbox/hooks/use-mention-agents.ts` gọi `membershipService.getTeammates(tenantId)` (trả về `Teammate[]` có `userId` + `name`) để dựng danh sách gợi ý @mention cho **mọi agent**, không riêng admin — xác nhận endpoint `GET /member/tenant/{tenantId}` không giới hạn quyền truy cập ở tầng controller (`MemberController.java` không có annotation permission nào). F4 tái dùng đúng service này để quy đổi `authorId`/`editedBy` → tên, theo đúng khuôn `use-mention-agents.ts` đã có.

**Bẫy đã đọc thấy:** `membershipService.getTeammates(tenantId, params)` chỉ gửi `limit` lên backend nếu `params.limit` được truyền — backend mặc định `limit=10` (`MemberController.java:64`). Không truyền `limit` tường minh sẽ khiến workspace >10 người chỉ quy đổi được tên cho 10 người đầu, còn lại rơi về hiển thị ID thô một cách im lặng, khó phát hiện bằng mắt ở workspace nhỏ lúc test.

### 2.2. Ma trận kênh × loại chưa được phản ánh ở UI (chỉ chặn ở backend)

`content-metadata-panel.tsx` hiện hiện đủ 3 switch (`finEnabled`/`copilotEnabled`/`helpcenterEnabled`) **luôn bật được**, kèm chú thích cũ *"(chưa có kênh dùng)"* trên Copilot/Help Center — chú thích này **đã lỗi thời**: B0.5 làm `copilotEnabled` có tác dụng thật, B1.2 đã enforce ma trận (chỉ `helpcenterEnabled` mới bị chặn — Snippet/Internal article bật Help Center sẽ nhận lỗi 400 im lặng bị `toast.error` bắt được, nhưng người dùng phải bấm sai rồi mới biết).

### 2.3. Scheduling (effective_from/to) — UI **đã có sẵn**, chỉ thiếu ngữ cảnh

Trái với việc đọc v0.2 §6.4 như "chưa xây", 2 trường `DatePicker` cho `effectiveFrom`/`effectiveTo` **đã tồn tại** ở cuối `content-metadata-panel.tsx` từ trước (v0.1). Cái thật sự "chờ backend" (B1.4 — lọc `effective_from` ở tầng index) **đã xong** (2026-08-21). Việc còn lại chỉ là **trình bày**: gắn nhãn "Scheduling" rõ ràng cho 2 field này (hiện chúng nằm trơ trọi không có tiêu đề nhóm) và một dòng chú thích ngắn về giới hạn đã biết (Scheduling ở đây là **cấp nội dung**, không tách theo từng kênh — đúng kết luận §5.4 của v0.2).

### 2.4. Chưa có cảnh báo bắt buộc theo B1.0

Không có đâu trong code hiện tại cảnh báo người dùng khi bật "Use for Fin AI" trên `INTERNAL_ARTICLE`/`SNIPPET`. Đây là hạng mục **hoàn toàn mới**, không có gì để tái dùng.

---

## 3. Quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Khối Data đặt ở đâu | **Bên trong tab Metadata, ở đầu** (không phải tab riêng, không phải header cố định ngoài Tabs) | v0.2 §6.4 liệt kê Khối Data cùng hơi với Khối kênh/Khối Scheduling — cả 2 khối sau chắc chắn nằm trong tab Metadata hiện có; đọc thống nhất là cả 3 khối cùng một chỗ. Không có ảnh 5 để xác nhận khác — đây là lựa chọn **bám sát chữ nhất**, ít rủi ro suy diễn nhất |
| D2 | "Created by" lấy từ đâu | `authorId` trên `ContentResponse`, quy đổi qua `membershipService.getTeammates()` | Đúng nghĩa, không đổi theo thời gian |
| D3 | "Last updated by" lấy từ đâu | Bản ghi **version mới nhất** (`listVersions()[0].editedBy`) nếu tồn tại; **fallback về `authorId`** nếu content chưa từng publish (chưa có version nào) | §1.2 — dữ liệu không nằm ở `ContentResponse` như v0.2 tưởng; fallback hợp lý vì content DRAFT chưa publish coi như chỉ có 1 người từng chạm (người tạo) trong đa số trường hợp thực tế, dù không tuyệt đối chính xác (ghi chú ở rủi ro R3) |
| D4 | Quy đổi ID → tên thất bại (rời workspace, lỗi mạng) thì hiển thị gì | Fallback về ID thô (rút gọn, vd 8 ký tự đầu) thay vì để trống hoặc lỗi | Không chặn hiển thị phần còn lại của panel vì 1 lookup thất bại |
| D5 | Ẩn hay disable switch không áp dụng theo ma trận | **Disable** (không ẩn), kèm tooltip giải thích | Ẩn hẳn khiến người dùng không hiểu vì sao thiếu 1 switch so với bài Public article khác; disable + tooltip giữ được tính nhất quán bố cục giữa các loại nội dung |
| D6 | Cảnh báo bắt buộc bật Fin AI trên Internal/Snippet — cơ chế nào | `Modal.confirm` chặn trước khi gọi API, không phải banner thụ động | Đúng tiền lệ đã dùng ngay trong file này cho Publish/Archive (`content-editor-page.tsx`); banner có thể bị lướt qua, confirm bắt buộc phải xác nhận mới áp dụng — khớp yêu cầu "cảnh báo RÕ" của B1.0 |
| D7 | Cảnh báo có áp dụng khi tạo nội dung mới (F3 instant-create) không | **Không cần** — `createUntitledContent()` không gửi `finEnabled` (backend mặc định `false`), Fin chỉ bật được sau đó qua đúng switch này | Không có đường nào khác bật Fin trên Internal/Snippet ngoài switch trong Metadata tab — chặn đúng 1 chỗ là đủ |
| D8 | Video/Embed — quy ước cú pháp gì | **Không phát minh cú pháp mới — chèn Markdown link thường**, có nhãn rõ ("🎬 Video: <tên>"), y hệt cơ chế lệnh `link` có sẵn | Đọc `chunker.py` (`ai-service/app/ingestion`): **không có bất kỳ xử lý đặc biệt nào cho cú pháp Markdown** — toàn bộ `body` được chunk theo đoạn/câu như văn bản thường, không có regex tách ảnh/link/code riêng. Rủi ro thật của v0.2 §8 mục 5 (*"chunker.py hiểu nhầm cú pháp"*) **không áp dụng cho link thường** vì link vốn đã là cú pháp chunker đang xử lý ổn định mỗi ngày (câu có link vẫn chunk bình thường). Phát minh cú pháp riêng (vd `<!-- embed: url -->`) mới là thứ tạo ra rủi ro chunker không hiểu — chọn phương án **không** làm vậy |
| D9 | Đính kèm (attachment) hoạt động thế nào | Tái dùng `storageService.uploadFile()` (đã dùng y hệt ở `create-source-modal.tsx` cho PDF) — lệnh toolbar mới mở file picker, upload, chèn `[tên file](url)` | Không viết thêm client upload nào mới, đúng nguyên tắc tái dùng đã áp dụng suốt F2/F3 |
| D10 | Giữ nguyên 6 lệnh mặc định của thư viện hay định nghĩa lại toàn bộ toolbar | **Giữ nguyên `getCommands()` mặc định, `.concat()` thêm 2 lệnh mới** | Không viết lại thứ đã chạy đúng — rủi ro thấp nhất, đúng §1.1 |

---

## 4. Kiến trúc đích

### 4.1. File

| File | Việc |
|---|---|
| `hooks/use-teammate-names.ts` | **Mới** — tải `membershipService.getTeammates(tenantId, { limit: 200 })` 1 lần, trả `Map<userId, displayName>` + hàm `resolve(id)` có fallback D4 |
| `components/content-metadata-panel.tsx` | Thêm khối Data ở đầu (D1); disable `helpcenterEnabled` switch khi `type !== "PUBLIC_ARTICLE"` (D5) kèm tooltip; xoá chú thích lỗi thời "(chưa có kênh dùng)"; gắn nhãn "Scheduling" cho khối effective_from/to; chặn `finEnabled` bằng `Modal.confirm` khi bật trên Internal/Snippet (D6) |
| `content-editor-page.tsx` | Thêm `commands={[...getCommands(), attachmentCommand, videoLinkCommand]}` vào `<MDEditor>`; import `getCommands` từ `@uiw/react-md-editor/commands` (module con, import tĩnh được — không phải component, không dính lỗi SSR của import động) |
| `components/editor-commands.ts` (hoặc đặt cạnh `content-editor-page.tsx`) | **Mới** — định nghĩa 2 `ICommand`: `attachmentCommand` (file picker + upload + chèn link), `videoLinkCommand` (prompt nhập URL + tên hiển thị + chèn link nhãn video) |

### 4.2. Khối Data — nội dung chính xác

| Trường | Nguồn |
|---|---|
| Type | `content.type`, hiển thị dạng `Tag` |
| Article ID | `content.id` |
| Language | `content.locale`, tra nhãn từ `KNOWLEDGE_LOCALES` (đã có, B1.5) |
| Created | `content.createdAt` |
| Created by | `resolve(content.authorId)` |
| Last updated | `content.updatedAt` |
| Last updated by | `resolve(latestVersion?.editedBy ?? content.authorId)` (D3) |

Cần gọi thêm `knowledgeContentService.listVersions(content.id)` trong `content-metadata-panel.tsx` (hoặc nhận qua prop nếu `content-editor-page.tsx` đã tải sẵn — hiện `ContentVersionsPanel` tự tải riêng, không có state dùng chung; F4 tải riêng một lần nữa trong Metadata tab, chấp nhận gọi API 2 lần cho 2 tab khác nhau, không đáng để refactor chia sẻ state giữa 2 tab độc lập).

---

## 5. WBS

### F4.1 — Hook quy đổi ID người dùng → tên
Tạo `use-teammate-names.ts` theo §2.1, dùng `tenantId` từ `useAuthStore(s => s.user?.lastActiveTenantId)`.
**Bẫy:** phải truyền `limit` đủ lớn tường minh (§2.1).
**Xong khi:** `resolve(authorId thật)` trả đúng tên; `resolve(id không tồn tại)` trả về ID rút gọn, không throw.

### F4.2 — Khối Data trong Metadata tab
Thêm khối theo §4.2 vào đầu `ContentMetadataPanel`. Gọi `listVersions()` để lấy `editedBy` mới nhất (D3).
**Xong khi:** đủ 6 trường hiển thị đúng; content chưa publish hiện "Last updated by" = tên người tạo (fallback), không lỗi.

### F4.3 — Ma trận kênh trong switch + gắn nhãn Scheduling
Disable `helpcenterEnabled` switch khi `type !== PUBLIC_ARTICLE` (D5), xoá chú thích lỗi thời, thêm heading "Scheduling" phía trên 2 `DatePicker` effective_from/to kèm 1 dòng chú thích giới hạn (§2.3).
**Xong khi:** Snippet/Internal article không bấm được switch Help Center (trước đây bấm được rồi nhận lỗi 400); Public article không đổi hành vi.

### F4.4 — Cảnh báo bắt buộc bật Fin AI
Chặn `onChange` của switch `finEnabled`: nếu bật (`true`) và `content.type !== "PUBLIC_ARTICLE"` → `Modal.confirm` với nội dung đúng câu B1.0 đã chốt (*"Kiến thức trong nội dung này có thể được dùng để trả lời khách hàng"*), chỉ gọi `onChange({finEnabled: true})` trong `onOk`.
**Xong khi:** bật Fin trên Public article không hỏi gì (như cũ); bật trên Internal/Snippet luôn phải xác nhận; Cancel thì switch không đổi trạng thái.

### F4.5 — 2 lệnh toolbar mới
Định nghĩa `attachmentCommand`/`videoLinkCommand` theo D8/D9/D10, nối vào `commands` prop của `MDEditor`.
**Bẫy:** file input ẩn để trigger upload cần tạo/gỡ đúng vòng đời (tạo lúc bấm, gỡ sau khi đọc file) — không để input tồn đọng trong DOM gây rò rỉ nếu người dùng bấm nút nhiều lần.
**Xong khi:** bấm Attachment → chọn file → chèn đúng `[tên file](url)` tại vị trí con trỏ; bấm Video → nhập URL + tên → chèn đúng link có nhãn video.

### F4.6 — Rà lại theo checklist
Xem §6.

---

## 6. Kịch bản nghiệm thu

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| N1 | Mở content đã publish ≥2 lần (sửa sau publish) | "Last updated by" khớp người sửa **gần nhất**, không phải người tạo ban đầu nếu 2 người khác nhau |
| N2 | Mở content còn DRAFT, chưa từng publish | "Last updated by" = "Created by" (fallback D3), không lỗi, không trống |
| N3 | Workspace có >10 thành viên, mở content do thành viên thứ 15 tạo | Vẫn quy đổi ra tên đúng (xác nhận `limit` đã truyền đủ lớn, không rơi về ID thô) |
| N4 | Mở 1 `SNIPPET`, xem switch Help Center | Disable, có tooltip giải thích, không bấm được |
| N5 | Mở 1 `PUBLIC_ARTICLE`, xem switch Help Center | Bấm được bình thường, không đổi hành vi cũ |
| N6 | Bật "Use for Fin AI" trên `INTERNAL_ARTICLE` | `Modal.confirm` hiện đúng câu cảnh báo B1.0; bấm Cancel → switch giữ nguyên tắt |
| N7 | Xác nhận (OK) ở N6 | Switch bật thật, gọi đúng API, `finEnabled=true` lưu thành công |
| N8 | Bật "Use for Fin AI" trên `PUBLIC_ARTICLE` | Không hỏi gì, bật ngay như hành vi cũ (hồi quy) |
| N9 | Bấm nút Attachment trên toolbar, chọn 1 file | File upload qua `storageService`, chèn đúng markdown link tại vị trí con trỏ |
| N10 | Bấm nút Video, nhập URL + tên | Chèn đúng markdown link có nhãn, xem preview thấy render như link thường |
| N11 | Xem preview 1 content có sẵn image/table/quote/code/list từ trước F4 | Không đổi cách render (hồi quy — 6 lệnh mặc định không bị đụng, chỉ `.concat()` thêm) |
| N12 | Đóng/mở lại editor nhiều lần, bấm Attachment nhiều lần liên tiếp | Không tích luỹ `<input type="file">` ẩn trong DOM (kiểm tra bằng DevTools nếu cần) |

---

## 7. Rủi ro

| # | Rủi ro | Mức | Cách phòng |
|---|---|---|---|
| R1 | Giả định `X-User-Id` (identity user id) trùng không gian ID với `Teammate.userId` (membership-service) — suy từ đọc code (`SecurityConfig.java` + TS interface), **chưa chạy thử thực nghiệm** | Trung bình | N1/N3 là kịch bản trực tiếp xác nhận — nếu quy đổi ra sai tên hoặc luôn fallback ID thô, đây là chỗ đầu tiên cần soát |
| R2 | Quên truyền `limit` lớn cho `getTeammates()` → chỉ 10 người đầu quy đổi được tên | Trung bình, im lặng | N3 thiết kế riêng để bắt |
| R3 | Fallback "Last updated by" = `authorId` cho DRAFT chưa publish **không hoàn toàn chính xác** nếu người khác (không phải người tạo) từng sửa draft đó trước khi publish lần đầu — hệ thống không ghi nhận version cho sửa DRAFT | Thấp, đã biết trước (D3 chấp nhận) | Không sửa ở F4 — muốn chính xác tuyệt đối cần thêm version snapshot cho cả sửa DRAFT, ngoài phạm vi tài liệu này |
| R4 | Quyết định D8 (video = link thường, không embed thật) là **thu hẹp phạm vi** so với cách đọc "video/embed" nghe có vẻ hứa hẹn hơn (player nhúng trực tiếp) | Thấp về kỹ thuật, cần xác nhận với người dùng | Nêu rõ trong quyết định — nếu người dùng thật sự muốn player nhúng, đây là điểm cần bàn lại trước khi code, không phải sau |
| R5 | Lệnh toolbar tuỳ chỉnh (`ICommand.execute`) chạy trong ngữ cảnh đồng bộ của thư viện, còn upload file là bất đồng bộ — cần đúng kỹ thuật (tạo `<input>` ẩn ngoài luồng React, lắng nghe `onchange`, gọi `api.replaceSelection` sau khi upload xong) | Trung bình, rủi ro kỹ thuật thuần tuý khi code, không phải rủi ro thiết kế | N9/N12 kiểm tra kỹ lúc code |

---

## 8. Ranh giới — F4 **không** làm

- **Không** làm Scheduling theo từng kênh (hẹn riêng Fin, riêng Copilot) — đã chốt bất khả thi với mô hình dữ liệu hiện tại ở v0.2 §5.4, ngoài phạm vi toàn bộ v0.2.
- **Không** nhúng video/embed thật (iframe/player) — chỉ chèn link có nhãn (D8/R4).
- **Không** thêm version snapshot cho sửa DRAFT chưa publish — R3 chấp nhận là giới hạn đã biết.
- **Không** đụng `content-versions-panel.tsx`, `content-tags-panel.tsx`, `content-translations-panel.tsx` — ngoài việc `content-metadata-panel.tsx` gọi thêm `listVersions()` cho Khối Data, không sửa panel History.
- **Không** đụng danh sách locale (`KNOWLEDGE_LOCALES`) — B1.5 đã đúng, F4 chỉ đọc lại để hiện nhãn ngôn ngữ trong Khối Data.

---

## 9. Bước tiếp theo

Sau F4: **F5** (hoàn thiện — gắn Analytics/Gap suggestions vào IA mới, rà Saved views + Bulk actions theo ma trận kênh, rà quyền tổng thể). F4 là giai đoạn frontend cuối cùng chạm vào editor; F5 là giai đoạn dọn dẹp toàn IA, không giới thiệu tính năng mới.
