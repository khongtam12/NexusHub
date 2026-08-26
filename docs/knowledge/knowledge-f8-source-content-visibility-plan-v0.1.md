# Knowledge Hub — F8: Source hiện content ngay + cây folder thật khi tạo (v0.1)

> Nối tiếp F7. Người dùng phát hiện 2 vấn đề thật sau khi dùng F7: (1) source mới tạo
> không hiện content ở đâu cả cho tới khi tự vào Manage bấm Sync tay; (2) folder picker
> ở F7 chỉ là `Select` phẳng thụt lề bằng text, không phải cây thật, không cho tạo
> folder mới "ngay tại node đang chọn" theo kiểu UX mong muốn (giống "Add bookmark"
> của trình duyệt, nhưng theo phong cách UI project này). Điều tra 2026-08-22, đọc code
> thật, chưa sửa gì.

---

## 1. Vấn đề #1 — Source tạo xong không thấy content ở đâu

### Nguyên nhân (đã xác nhận, không suy đoán)

`KnowledgeSourceController.java:22-24` (`createSource`) và `:33-35` (`syncSource`) là **2 endpoint độc lập hoàn toàn**. `KnowledgeSourceService.createSource()` (dòng 49-60) chỉ `sourceRepository.save()` — không có dòng nào gọi `syncSource()`. `KnowledgeContent` (cái thật sự hiện ra ở `/dashboard/knowledge/contents`) chỉ được tạo trong `upsertContent()`, và hàm đó **chỉ được gọi từ `syncSource()`** (dòng 106).

Grep toàn bộ nơi mount `CreateSourceModal` — không nơi nào gọi `syncSource()` sau khi tạo:
- `sources-page.tsx`: `onCreated={() => { setCreateSourceKind(null); reload(); }}`
- `new-content-entry-modal.tsx`: `onCreated={() => { router.push(".../sources/manage?..."); onClose(); }}`
- `manage-sources-page.tsx`: `onCreated={() => { setShowCreateModal(false); loadSources(); }}`

Cả 3 chỉ đóng modal + tải lại danh sách **source**, không tải/tạo **content**. Đây là lý do đúng như bạn mô tả: `contents?folderId=X` trống vì content chưa tồn tại; vào Manage thấy được (F7 vừa thêm nút "Open content") **chỉ sau khi tự bấm Sync tay** — vì đó là hành động duy nhất trong toàn app thật sự tạo ra `KnowledgeContent`.

### Quyết định sửa

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | Có nên tự động sync ngay sau khi tạo source? | **Có** — gọi `syncSource(id)` ngay sau `createSource()` thành công, cho cả 2 nhánh (PDF_UPLOAD nhiều file, WEBSITE_CRAWL đơn) | Mọi dữ liệu cần cho lần sync đầu (file đã upload lên S3 / URL đã nhập) đã có sẵn ngay lúc tạo — bắt người dùng phải nhớ qua trang khác bấm 1 nút riêng chỉ để "kích hoạt" content vừa tạo là chi phí UX không cần thiết. `syncSource()` cho lần đầu luôn rơi vào nhánh CREATE (an toàn, không có rủi ro ghi đè content đã publish — rủi ro đó chỉ áp dụng cho các lần sync SAU) |
| 2 | Vẫn giữ nút "Sync" tay trên Manage chứ? | **Giữ nguyên** | Vẫn cần cho lần sync LẠI sau này (nội dung nguồn đổi, hoặc lần đầu tự-sync bị lỗi mạng/PDF hỏng) |
| 3 | Auto-sync thất bại thì sao? | Source vẫn được tạo (đã tạo xong trước khi gọi sync) — báo rõ trong kết quả best-effort: "N source created, M synced, K failed to sync (lý do)" thay vì gộp chung 1 câu | Không giấu lỗi; người dùng biết cần vào Manage bấm Sync lại cho đúng dòng bị lỗi |
| 4 | Multi-file PDF: sync có làm chậm luồng submit không? | Chạy sync trong **cùng worker của pool tạo-source** (tạo xong 1 file → sync ngay file đó → worker rảnh nhận file tiếp theo), không tách thành 2 pha tuần tự (tạo hết 10 cái rồi mới sync hết 10 cái) | Giữ đúng nguyên tắc "lấp chỗ trống ngay khi vừa hở" đã dùng ở F6 §3.2, không thêm độ trễ toàn cục |

---

## 2. Vấn đề #2 — Folder picker phải là cây thật, tạo mới ngay tại node đang chọn

### Hiện trạng F7 (đúng như bạn phản ánh)

`create-source-modal.tsx` hiện dùng:
```tsx
<Select
  options={folders.map((f) => ({ value: f.id, label: `${"— ".repeat(f.depth)}${f.name}` }))}
  popupRender={...+ New folder...}
/>
```
Đây là **danh sách phẳng có thụt lề bằng ký tự** — không phải cây (`Tree`/`TreeSelect` thật), không có expand/collapse, không phân biệt trực quan node cha/con ngoài vài dấu gạch ngang. "+ New folder" luôn tạo con của **giá trị đang chọn trong Select**, không phải "node đang click trong cây" — vì làm gì có cây để click.

### Tham chiếu đúng đã có sẵn trong chính codebase này

`knowledge-nav-sidebar.tsx` đã dựng **2 kiểu cây thật**, dùng lại được nguyên xi tư duy (không phải viết mới từ đầu):
1. **`Tree`** (hiển thị, có icon + tên + menu "..." — vừa sửa lỗi layout tuần trước) — dùng cho sidebar chính.
2. **`TreeSelect`** (chọn đích trong modal "Move folder", dòng 369-375) — `treeData` dựng qua `buildMoveTreeOptions()`, `treeDefaultExpandAll` — **đây chính xác là loại component cần dùng lại** cho modal tạo source, thay vì `Select` phẳng.

### Thiết kế UX "giống bookmark trình duyệt, đúng phong cách project"

- Thay `Select` bằng **`TreeSelect`**: dropdown mở ra hiện cây thật (thụt cấp bằng thu gọn/mở rộng node thật, không phải text), icon folder giống hệt sidebar (`FolderOutlined`, cùng màu `text-slate-400` đã dùng ở `knowledge-nav-sidebar.tsx` sau khi sửa lỗi layout).
- Node đang chọn tô sáng (antd TreeSelect tự có, khớp theme dark đã cấu hình ở `CrmAntdProvider`).
- **"+ New folder" nằm NGAY DƯỚI CÂY trong cùng dropdown** (không phải 1 hàng input tách rời khỏi ngữ cảnh cây như F7) — bấm vào thì tạo folder mới làm con của **node đang được tô sáng/chọn trong cây lúc đó**, cây tự thêm node mới + tự chọn node đó, dropdown không đóng lại (giống "New folder" trong bookmark manager: tạo xong thấy ngay trong cây, không phải mở lại từ đầu).
- Nếu chưa chọn node nào → "+ New folder" tạo ở root, đúng hành vi hiện tại giữ nguyên.
- Trạng thái rỗng (chưa có folder nào) → hiện gợi ý ngay trong cây: "No folders yet — create one below" thay vì cây trống trơn khó hiểu.

### WBS

| # | Việc |
|---|---|
| H1 | ⚠️ **Đổi khi triển khai**: không chain ở backend -- orchestrate ở frontend (xem H2). `createSource`/`syncSource` giữ nguyên 2 API tách biệt; đơn giản hơn, không cần đổi response shape, và cho phép tách rõ lỗi "tạo" vs lỗi "sync" ngay trong worker | |
| H2 | ✅ `create-source-modal.tsx` — sau mỗi `createSource()` thành công, gọi `syncSource(id)` trong cùng worker (§1 quyết định #4) qua `createAndSyncOne()`; 3 trạng thái (`synced`/`syncFailed`/`createFailed`), toast tổng hợp riêng cho từng loại |
| H3 | ✅ Thay `Select` phẳng bằng `TreeSelect` thật cho field Folder — `buildFolderTreeData()` dựng cây theo đúng khuôn `buildMoveTreeOptions()` ở `knowledge-nav-sidebar.tsx` |
| H4 | ✅ "+ New folder" trong `popupRender` của `TreeSelect`: tạo con của `form.getFieldValue("folderId")` hiện tại, `reloadFolders()` + tự chọn node mới, dropdown không đóng (menu re-render tại chỗ) |
| H5 | ⚠️ **Thu hẹp khi triển khai**: antd `TreeSelect` che `showTreeIcon` khỏi props công khai (xác nhận qua `.d.ts`) — không hỗ trợ icon per-node như `Tree` ở sidebar. Giữ tree thật (cấu trúc/thụt cấp/expand-collapse) đúng yêu cầu chính, bỏ icon thư mục trong dropdown này | |
| H6 | ⬜ Hồi quy tay — chưa làm, cần bạn tự kiểm tra qua UI | |

---

## 2b. Vấn đề #3 (thêm lúc triển khai) — Document phải nằm ở bảng riêng, tách khỏi Article viết tay

Yêu cầu: khi bấm vào 1 folder, content sinh ra từ Source (PDF/Website) phải hiện ở
**bảng riêng**, không trộn chung với content viết tay trong cùng 1 bảng như hiện tại
(`knowledge-page.tsx` chỉ có 1 `ContentTable` duy nhất).

**Đã có sẵn field phân biệt**: `KnowledgeContent.source` (`ContentSource`: `MANUAL` |
`AGENT_ANSWER_PROMOTED` | `IMPORT`) đã tồn tại ở cả backend (`ContentResponse.java`) lẫn
frontend (`knowledge-content.service.ts`), chỉ chưa được `searchContent()` cho lọc theo
field này (`KnowledgeContentController.java` endpoint `/search` không có param `source`).

**Quyết định**: 2 bucket — "Articles" = `MANUAL` + `AGENT_ANSWER_PROMOTED` (viết tay hoặc
draft do AI gợi ý rồi người duyệt, không phải import), "Documents" = `IMPORT` (từ
PDF_UPLOAD/WEBSITE_CRAWL). Thêm 2 param lọc riêng cho `/search` — `source` (bằng, dùng
cho query Documents) và `sourceNot` (khác, dùng cho query Articles) — để mỗi bảng có
phân trang server-side độc lập, đúng đắn (không lọc phía client trên 1 trang dữ liệu
trộn sẵn, sẽ làm sai `totalElements`/số dòng mỗi trang).

`knowledge-page.tsx` gọi **2 lần `searchContent()`** song song (không phải 1 lần rồi tách
client-side), mỗi bucket có `page`/`totalElements` riêng, render 2 `ContentTable` với
tiêu đề "Articles" / "Documents" — áp dụng luôn khi lọc theo `folderId` (bấm vào 1 folder
trong sidebar) lẫn ở "All content" không lọc.

### WBS bổ sung

| # | Việc |
|---|---|
| I1 | ✅ Backend: `searchContent()` + `buildSearchSpec()` nhận thêm `source`/`sourceNot` (ContentSource, optional) |
| I2 | ✅ Backend: `KnowledgeContentController` `/search` nhận 2 param mới, truyền xuống service |
| I3 | ✅ Frontend: `SearchContentParams` type nhận `source`/`sourceNot` |
| I4 | ✅ `knowledge-page.tsx`: tách thành component `ContentSection` tái dùng 2 lần — Articles (`sourceNot=IMPORT`) và Documents (`source=IMPORT`), mỗi bảng `page`/`totalElements`/`isLoading` độc lập; bulk-action selection gộp qua `handleSelectionChange` (theo dõi id thuộc bảng nào để không xoá nhầm lựa chọn của bảng kia) |
| I5 | ✅ `ContentTable` nhận thêm prop `emptyText`; bảng Documents tự ẩn hoàn toàn khi rỗng (`hideWhenEmpty`), Articles luôn hiện kể cả rỗng |

**Xác nhận build**: `docker compose build knowledge-service` → `BUILD SUCCESS` (2 lần, F7 và F8). `npx tsc --noEmit` + `eslint` sạch toàn bộ phía frontend (chỉ còn lỗi `react-hooks/set-state-in-effect` có sẵn từ trước, không phải do các thay đổi này).

---

## 3. Ngoài phạm vi

- Tự động RE-sync định kỳ (cron) — F8 chỉ tự sync đúng 1 lần lúc tạo, các lần sau vẫn thủ công qua nút Sync ở Manage (đúng quyết định X đã hoãn ở v0.2).
- Đổi `TreeSelect` thành kéo-thả (drag & drop) node trong dropdown — chỉ click-để-chọn + "+ New folder", không làm reorder/drag trong phạm vi này.
