# F3 — Luồng "New content" hợp nhất (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Code xong (2026-08-22).** F3.1–F3.5 đã triển khai đúng thiết kế — kể cả D3 (đổi luôn CTA "Add article" ở Sources) và D4 (xoá `create-content-modal.tsx`, xác nhận `grep` không còn import nào). `tsc --noEmit` sạch; dev server compile và phục vụ `200` cho `/contents`, `/sources`, `/sources/manage`. **Chưa chạy** N1–N11 bằng tay — cần bạn tự kiểm ở terminal web, đặc biệt N2/N8 (tạo tức thời có thật sự "vào thẳng editor" từ cả 2 điểm vào) và N9 (nút Back).

> Chi tiết hoá **Giai đoạn F3** của `knowledge-feature-plan-v0.2.md` §7 (đặc tả gốc ở §6.3). Tiền đề: **F1, F2 đã xong** (khung điều hướng tồn tại; 2 modal `CreateContentModal`/`CreateSourceModal` đã nhận preset prop từ F2.4).
>
> **Cùng cảnh báo như F2:** không có ảnh 4 (lưới chọn nguồn) trong phiên làm việc này. Quyết định bố cục ở §3 là suy luận có cơ sở từ chính văn v0.2 §6.3, cộng với hành vi thật của Intercom Content Library (sản phẩm đối chiếu gốc của cả dự án) mà tôi biết từ trước — không phải đối chiếu trực tiếp ảnh người dùng từng cung cấp.

---

## 1. F3 giải quyết cái gì

v0.2 §6.3 và §7:

> *"Nút `+ New content` mở điểm rẽ 2 nhánh: Tạo thủ công → Public/Internal/Snippet → vào thẳng editor. Kết nối nguồn ngoài → lưới chọn nguồn... Điều này hợp nhất `create-content-modal` và `create-source-modal` hiện đang tách rời thành một điểm vào duy nhất."*

**Định nghĩa "xong F3":** có đúng 1 điểm vào "+ New content" ở trang Content, mở ra bộ chọn 2 nhánh; nhánh thủ công tạo nội dung ngay và vào thẳng editor (không dừng ở modal nhập tiêu đề); nhánh nguồn ngoài dẫn tới đúng modal tạo source đã có (tái dùng nguyên vẹn, không viết lại). Các CTA theo hàng ở trang Sources (đã xây ở F2) tiếp tục hoạt động, có thể đổi cách gọi API bên trong nhưng **hành vi nhìn thấy được không đổi**.

---

## 2. Hiện trạng thật (đọc code 2026-08-22, sau F2)

### 2.1. Đúng 3 điểm vào tạo nội dung/nguồn, không phải 1

| Điểm vào | File | Mở gì | Có preset không |
|---|---|---|---|
| Nút **"+ New content"** ở trang Content | `knowledge-page.tsx` | `CreateContentModal` (form Type + Title) | Không — luôn mặc định `PUBLIC_ARTICLE` |
| CTA **"Add article"** mỗi dòng thủ công ở Sources | `sources-page.tsx` (F2) | `CreateContentModal` | Có — `initialType` theo dòng bấm |
| CTA **"Sync or Import"/"Upload document"** mỗi dòng nguồn ngoài ở Sources | `sources-page.tsx` (F2) | `CreateSourceModal` | Có — `initialConnectorKind` theo dòng bấm |
| Nút **"New source"** ở trang Manage | `manage-sources-page.tsx` (F2) | `CreateSourceModal` | Có, nếu đang lọc `?connectorKind=` |

Chỉ điểm vào đầu tiên là "chưa hợp nhất" theo đúng nghĩa v0.2 nói — 3 điểm còn lại **đã có ngữ cảnh cụ thể** (người dùng vừa bấm đúng vào 1 dòng/1 loại), đưa chúng qua một bộ chọn 2 nhánh sẽ là bước thừa, đi ngược lại chính lý do các CTA đó tồn tại (§3 quyết định D1).

### 2.2. `CreateContentModal` hôm nay là form 2 field (Type + Title), không "vào thẳng editor"

Bấm submit → gọi `createContent()` → nhận `ContentResponse` → `onCreated` mới điều hướng sang editor. Có một bước dừng lại bắt nhập tiêu đề ở giữa. Câu *"vào thẳng editor"* trong v0.2 đọc sát nghĩa là: sau khi chọn loại, **không còn màn hình trung gian nào khác** — tiêu đề được đặt mặc định (vd `"Untitled"`) và sửa ngay trong ô tiêu đề đã có sẵn ở đầu editor (`content-editor-page.tsx` đã có `<Input placeholder="Title" value={title} .../>`, không cần hỏi lại).

### 2.3. `CreateSourceModal` không thể bỏ bước hỏi — cần cấu hình thật (URL/file)

Khác nội dung thủ công, tạo source **bắt buộc** phải nhập cấu hình (URL trang web, hoặc upload PDF thật) trước khi có gì để lưu — không thể "instant-create" như nội dung thủ công. Nhánh nguồn ngoài của F3 vẫn phải mở một modal có form, đúng như `CreateSourceModal` đã làm — F3 chỉ cần **bàn giao** sang modal này sau khi người dùng chọn connector ở lưới, không viết lại logic upload/URL/submit.

### 2.4. `CreateSourceModal.connectorKind` Select đã tự chứa đúng danh sách lưới cần

Field `connectorKind` hiện là 1 dropdown với đúng 6 lựa chọn: `WEBSITE_CRAWL`/`PDF_UPLOAD` bật, 4 connector OAuth (`CONFLUENCE`/`NOTION`/`GURU`/`ZENDESK`) disable "coming soon". Đây chính xác là nội dung của "lưới chọn nguồn" mà v0.2 §6.3 mô tả — F3 không phát minh danh sách mới, chỉ nâng đúng 6 lựa chọn này lên thành 1 bước chọn riêng (card/lưới thay vì dropdown), và khi đã chọn thì `CreateSourceModal` không cần hỏi lại field `connectorKind` nữa (khoá/ẩn nó, chỉ hỏi Name + URL/Upload + Content type).

### 2.5. Permission hiện có đủ để gate 2 nhánh riêng

`knowledge:manage_content` gate nhánh thủ công (đã dùng ở nút "+ New content" hiện tại và CTA "Add article"). `knowledge:manage_sources` gate nhánh nguồn ngoài (đã dùng ở "Sync or Import"/"Upload document"/"New source"). Không cần permission key mới.

---

## 3. Quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | 3 CTA có ngữ cảnh sẵn ở Sources có đi qua bộ chọn 2 nhánh không | **Không.** Giữ nguyên hành vi mở thẳng modal cụ thể | Người dùng đã tuyên bố ý định bằng việc bấm đúng dòng/nút đó — ép qua thêm 1 bước chọn là thừa (§2.1) |
| D2 | Nhánh thủ công có còn modal Type+Title không | **Không — tạo tức thời**, dùng tiêu đề mặc định `"Untitled"`, điều hướng thẳng vào editor | Đọc sát *"vào thẳng editor"*; khớp hành vi Content Library thật của Intercom (bấm loại bài → vào thẳng trình soạn, không có màn hình xác nhận tiêu đề trung gian) |
| D3 | Nhánh thủ công có đổi luôn cả 2 CTA "Add article" ở Sources không | **Có.** Đổi CTA "Add article" (F2) từ mở `CreateContentModal` sang cùng hàm tạo-tức-thời | Cùng một hành động ("tạo nội dung thủ công loại X") phải cho cùng cảm giác bất kể bấm từ đâu — để 2 hành vi khác nhau (1 nơi hỏi tiêu đề, 1 nơi không) cho cùng một việc là không nhất quán, đúng tinh thần "hợp nhất" mà F3 hướng tới, không chỉ hợp nhất *điểm vào* mà cả *hành vi* |
| D4 | `CreateContentModal` (form Type+Title) sau D2/D3 còn ai dùng không | **Không còn ai dùng → xoá file** | Đúng nguyên tắc dự án: chắc chắn không dùng thì xoá hẳn, không để lại code chết |
| D5 | Nhánh nguồn ngoài triển khai thế nào | Modal mới (bộ chọn) tự vẽ lưới 6 thẻ connector (2 bật, 4 "coming soon") thay cho bước gốc; bấm 1 connector thật → **bàn giao sang `CreateSourceModal` y nguyên**, truyền `initialConnectorKind`, thêm 1 prop mới `lockConnectorKind` để ẩn dropdown chọn lại (D6) | Tái dùng toàn bộ logic upload/URL/submit đã có, không viết lại (§2.3) |
| D6 | `CreateSourceModal` có cần sửa gì không | Thêm 1 prop optional `lockConnectorKind?: boolean` — khi bật, ẩn `Form.Item connectorKind` (thay bằng dòng chữ tĩnh hiển thị loại đã chọn), form còn lại giữ nguyên | Đã chọn connector ở bước lưới rồi, hỏi lại là thừa — nhưng 3 điểm vào cũ (Sources CTA, Manage "New source") **vẫn cho sửa lại** dropdown như trước, nên phải là prop optional, mặc định `false` giữ nguyên hành vi cũ |
| D7 | Bộ chọn 2 nhánh có bỏ qua bước gốc khi chỉ có 1 quyền không | **Có.** Nếu chỉ có `manage_content` (không có `manage_sources`) → mở thẳng nhánh thủ công, bỏ qua màn 2 thẻ. Ngược lại tương tự | Tránh ép người dùng chỉ có 1 lựa chọn thật phải bấm qua 1 màn hình chọn vô nghĩa |
| D8 | Sau khi tạo source từ bộ chọn (không phải từ Sources page), điều hướng đi đâu | `/dashboard/knowledge/sources/manage?connectorKind=<kind>` — đúng nơi vừa tạo, sẵn sàng bấm Sync | Nhất quán với hành vi source vừa tạo từ chính trang Manage hôm nay (không tự sync, người dùng bấm Sync tay) |
| D9 | Nút "+ New content" hiện ở đâu | Giữ nguyên vị trí (trang Content, `knowledge-page.tsx`) | v0.2 không yêu cầu thêm nút này ở Sources — Sources đã có đủ CTA theo dòng (F2) |
| D10 | Gate hiển thị nút "+ New content" | Hiện nếu có **ít nhất 1 trong 2** quyền (`manage_content` hoặc `manage_sources`) — trước đó chỉ gate theo `manage_content` | Sau F3 nút này còn dẫn tới cả nhánh nguồn ngoài, không gate hẹp như cũ nữa sẽ chặn nhầm người chỉ có `manage_sources` |

---

## 4. Kiến trúc đích

### 4.1. Sơ đồ luồng

```
[+ New content] (trang Content, gate: manage_content OR manage_sources)
        │
        ▼
  Chỉ 1 quyền? ──có──► mở thẳng nhánh tương ứng (D7)
        │ không (có cả 2)
        ▼
  ┌─────────────────────────────┐
  │   Bước gốc: 2 thẻ lớn        │
  │   "Write content" (manage_content) │
  │   "Connect a source" (manage_sources) │
  └─────────────────────────────┘
        │                    │
        ▼                    ▼
  3 thẻ loại            Lưới 6 connector
  Public/Internal/       (2 bật, 4 "coming soon")
  Snippet                     │
        │                     ▼ bấm connector thật
        ▼              ┌──────────────────┐
  Tạo tức thời          │ CreateSourceModal │
  title="Untitled"      │ (lockConnectorKind)│
        │               └──────────────────┘
        ▼                     │
  /contents/{id}         onCreated →
  (editor)            /sources/manage?connectorKind=X
```

### 4.2. File

| File | Việc |
|---|---|
| `components/create-content-modal.tsx` | **Xoá** (D4) |
| `components/new-content-entry-modal.tsx` | **Mới** — bộ chọn 2 nhánh + lưới connector + hàm tạo-tức-thời, tự quản lý toàn bộ điều hướng nội bộ (nhận `folderId`, `onClose`; không cần `onCreated` ra ngoài — điều hướng làm trong này) |
| `components/create-source-modal.tsx` | Thêm prop `lockConnectorKind?: boolean` (D6) |
| `features/dashboard/knowledge/knowledge-page.tsx` | Đổi `showCreateModal` (mở `CreateContentModal`) → mở `NewContentEntryModal`; gate nút theo D10 |
| `features/dashboard/knowledge/sources-page.tsx` | CTA "Add article": đổi từ mở `CreateContentModal` sang gọi thẳng hàm tạo-tức-thời dùng chung (D3), điều hướng vào editor y như trước |

### 4.3. Hàm tạo-tức-thời dùng chung

Vì cả `NewContentEntryModal` (nhánh thủ công) và `sources-page.tsx` (CTA "Add article") đều cần đúng 1 hành động — gọi `knowledgeContentService.createContent({ folderId, type, title: "Untitled", body: "", authorityLevel: "PRODUCT_DOC" })` rồi điều hướng `/dashboard/knowledge/contents/{id}` — nên tách thành 1 hàm dùng chung (vd `createUntitledContent(type, folderId)` trong file hook/util nhỏ), tránh lặp lại đúng 1 lệnh gọi API + điều hướng ở 2 nơi.

---

## 5. WBS

### F3.1 — Hàm tạo-tức-thời dùng chung
Tách hàm `createUntitledContent` (§4.3). File mới nhỏ trong `features/dashboard/knowledge/`, không có UI.
**Xong khi:** gọi được từ cả 2 nơi sẽ dùng ở F3.2/F3.4, trả về `ContentResponse` để bên gọi tự `router.push`.

### F3.2 — `CreateSourceModal`: prop `lockConnectorKind`
Thêm prop, ẩn `Form.Item connectorKind` khi bật (thay bằng dòng tĩnh: icon + tên connector đã chọn), giữ nguyên mọi field/logic còn lại.
**Bẫy:** `connectorKind` vẫn phải nằm trong `form initialValues` để `handleFinish` đọc đúng giá trị dù ẩn field — không xoá field khỏi Form, chỉ ẩn phần hiển thị.
**Xong khi:** mở qua đường cũ (Sources CTA, Manage "New source") vẫn thấy dropdown như trước; mở qua đường mới (F3.3) thấy dòng tĩnh, không có dropdown.

### F3.3 — `NewContentEntryModal`
Dựng bộ chọn 2 nhánh + lưới connector theo §4.1, áp dụng D7 (bỏ qua bước gốc nếu chỉ 1 quyền). Nhánh thủ công gọi `createUntitledContent` (F3.1). Nhánh nguồn ngoài bàn giao sang `CreateSourceModal` với `lockConnectorKind=true` (F3.2), `onCreated` điều hướng theo D8.
**Xong khi:** cả 2 nhánh chạy end-to-end, nút Back hoạt động giữa bước gốc và bước con.

### F3.4 — Nối vào 2 điểm vào
`knowledge-page.tsx`: thay `CreateContentModal` bằng `NewContentEntryModal`, gate nút theo D10.
`sources-page.tsx`: CTA "Add article" gọi `createUntitledContent` trực tiếp (F3.1) thay vì mở modal.
**Xong khi:** cả 2 nơi hoạt động, không còn import `CreateContentModal` ở đâu trong repo.

### F3.5 — Xoá `create-content-modal.tsx`
Xoá file sau khi xác nhận F3.4 không còn import nào trỏ tới (D4).

### F3.6 — Rà lại theo checklist
Xem §6.

---

## 6. Kịch bản nghiệm thu

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| N1 | Tài khoản có cả 2 quyền, bấm "+ New content" | Thấy 2 thẻ: "Write content" / "Connect a source" |
| N2 | Bấm "Write content" → chọn "Snippet" | Tạo ngay content type=SNIPPET, title="Untitled", vào thẳng `/contents/{id}`, không dừng ở modal nào khác |
| N3 | Bấm "Connect a source" → chọn "Website" | Modal `CreateSourceModal` mở, dòng "Source type" là chữ tĩnh "Website", không phải dropdown |
| N4 | Ở bước lưới connector, bấm "Confluence" (disabled) | Không có phản ứng — đúng "coming soon" |
| N5 | Điền URL, submit ở N3 | Source tạo xong, điều hướng `/sources/manage?connectorKind=WEBSITE_CRAWL` |
| N6 | Tài khoản chỉ có `manage_content` (không có `manage_sources`), bấm "+ New content" | Vào thẳng bước 3-thẻ loại nội dung, không thấy màn 2-nhánh gốc |
| N7 | Tài khoản không có quyền nào trong 2 | Không thấy nút "+ New content" |
| N8 | Ở trang Sources, bấm CTA "Add article" trên dòng Internal articles | Tạo ngay content type=INTERNAL_ARTICLE, title="Untitled", vào thẳng editor — **giống hệt cảm giác N2**, không hiện modal Type+Title |
| N9 | Bấm Back ở bước 3-thẻ loại nội dung | Quay lại bước gốc 2 nhánh (chỉ khi tài khoản có cả 2 quyền — nếu chỉ 1 quyền thì không có Back vì không có bước gốc) |
| N10 | `grep -r "CreateContentModal"` toàn repo sau F3.5 | Không còn kết quả nào (đã xoá sạch, không còn import chết) |
| N11 | Mở `CreateSourceModal` qua "New source" ở trang Manage (đường cũ) | Vẫn thấy dropdown "Source type" như trước — hồi quy F2 không vỡ |

---

## 7. Rủi ro

| # | Rủi ro | Mức | Cách phòng |
|---|---|---|---|
| R1 | Suy luận sai vì không có ảnh 4 thật (đã cảnh báo đầu tài liệu) | Cao | Đối chiếu lại khi có dịp; phần rủi ro nhất là hình dạng lưới connector — nhưng nội dung của nó (6 lựa chọn, 2 bật) đã chắc chắn đúng vì lấy thẳng từ `CreateSourceModal` hiện có, chỉ đổi cách trình bày |
| R2 | Xoá `CreateContentModal` (D4) sớm trong khi còn sót 1 chỗ import | Trung bình nhưng dễ bắt | N10 (`grep`) bắt được ngay, làm F3.5 sau cùng, sau khi F3.4 xác nhận xong |
| R3 | Tiêu đề mặc định "Untitled" trùng nhau nhiều bản ghi nếu người dùng tạo liên tiếp rồi không đổi tên | Thấp | Chấp nhận được — đúng hành vi Notion/Intercom thật, không phải lỗi; người dùng luôn thấy ngay và đổi trong editor |
| R4 | `lockConnectorKind` quên giữ `connectorKind` trong `initialValues` khi ẩn field → `handleFinish` nhận `undefined` | Trung bình, im lặng nếu không test | N3/N5 bắt được (source tạo ra sai connector hoặc lỗi validate) |

---

## 8. Ranh giới — F3 **không** làm

- **Không** làm wizard 4 bước cho connector OAuth (Connect → Metadata → Target → Review) — vẫn thuộc **Giai đoạn X** (X.1), 4 thẻ đó chỉ hiện "coming soon" trong lưới, không bấm được.
- **Không** đổi API tạo content/source, không đổi schema — thuần frontend.
- **Không** đụng editor, Scheduling, toolbar Markdown — **F4**.
- **Không** đụng trang Sources ngoài đúng 1 chỗ (CTA "Add article" đổi cách gọi, hành vi nhìn thấy được không đổi) — phần còn lại của F2 giữ nguyên.

---

## 9. Bước tiếp theo

Sau F3: **F4** (editor bài viết — khối Data, switch kênh theo ma trận, Scheduling dùng B1.4, toolbar chèn Markdown, danh sách locale dùng B1.5, cảnh báo bắt buộc khi bật Fin cho nội dung internal).
