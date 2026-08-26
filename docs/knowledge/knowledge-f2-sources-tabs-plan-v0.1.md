# F2 — Trang Sources theo tab kênh (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Code xong (2026-08-22).** F2.1(B2)–F2.6 đã triển khai. `tsc --noEmit` sạch; dev server compile và phục vụ đúng `200` cho mọi route mới (`/sources`, `/sources?tab=fin|copilot|helpcenter`, `/sources/manage`, `/sources/manage?connectorKind=`, `/contents?type=&finEnabled=`) — xác nhận qua `curl`, không dùng browser. **Chưa chạy** N1–N14 bằng tay với dữ liệu thật — cần bạn tự kiểm ở terminal web, đặc biệt N1/N3 (tenant trống / source chưa sync) vì đó là chỗ dễ sai nhất của thuật toán gộp §4.3. Lưu ý riêng: eslint báo lỗi `react-hooks/set-state-in-effect` trên các file đụng tới, nhưng đã xác minh đây là **lỗi nền có sẵn trên toàn repo** (tái hiện được trên file chưa từng sửa ở `features/dashboard/settings/`), không phải do F2 gây ra — không sửa vì ngoài phạm vi.

> Chi tiết hoá **Giai đoạn F2** của `knowledge-feature-plan-v0.2.md` §7. Tiền đề: **F1 đã xong** (khung điều hướng tồn tại, `Sources` là mục cấp cao trong sidebar, mục điều hướng luôn hiện diện) và **B1.1 đã xong** (API đếm nội dung theo kênh/nguồn).
>
> **Cảnh báo quan trọng:** phiên làm việc này **không có 6 ảnh UI Intercom thật** mà v0.2 §2 dùng làm chuẩn đối chiếu — những ảnh đó chỉ tồn tại trong một hội thoại trước, không phải file lưu trong repo. Mọi quyết định bố cục ở §3 dưới đây là **suy luận có cơ sở từ chính văn v0.2** (đặc biệt §6.2 và ví dụ `"No snippets for AI Agent"`), không phải đối chiếu trực tiếp ảnh thật. Đánh dấu rõ để nếu bố cục thật khác, đây là chỗ cần sửa trước tiên.

---

## 1. F2 giải quyết cái gì

Theo v0.2 §5.1 mục 2 và §7:

| Việc | F2 làm |
|---|---|
| Trang Sources có 4 tab theo kênh tiêu thụ | ✅ |
| Mỗi tab có các card nhóm nguồn kèm số đếm | ✅ (dùng B1.1) |
| Bấm vào một dòng → điều hướng sang Content/Manage đã lọc sẵn | ✅ (2/4 tab cần thêm backend nhỏ — xem `knowledge-b2-content-search-channel-filters-plan-v0.1.md`) |
| Giữ nguyên trang quản lý source hiện tại, chuyển thành màn chi tiết sau CTA `Manage` | ✅ |

**Định nghĩa "xong F2":** vào `/dashboard/knowledge/sources` thấy 4 tab, mỗi tab hiện đúng 5 dòng tổng hợp kèm số đếm thật (không phải placeholder), bấm một dòng đưa đúng tới màn chi tiết đã lọc sẵn, và trang quản lý source cũ (sync/xoá/tạo) vẫn hoạt động y hệt trước — chỉ đổi vị trí truy cập.

---

## 2. Hiện trạng thật (đọc code 2026-08-22)

### 2.1. `SourcesPage` hôm nay là bảng phẳng, không phải tổng quan theo kênh

`features/dashboard/knowledge/sources-page.tsx` gọi `knowledgeSourceService.listSources()` → bảng Name/Type/Status/Last synced/Sync/Delete. Không tab, không đếm nội dung, không phân biệt kênh. Đây chính là màn cần **chuyển thành "Manage"** (D9), không xoá.

### 2.2. Ngữ nghĩa thật của `GET /knowledge/stats/content-counts` (đọc `KnowledgeContentRepository.countByTypeAndSource` + `KnowledgeContentStatsService`)

Đây là phần quan trọng nhất phải hiểu đúng trước khi dựng UI — sai chỗ này thì card hiện số sai:

- Một dòng response = một cặp `(type, sourceId)`. `sourceId = null` gộp **mọi nội dung tạo thủ công (origin=MANUAL)** của loại đó vào **đúng 1 dòng**; `sourceId != null` tách riêng theo **từng** `KnowledgeSource`.
- `totalActive` = đếm mọi status **trừ** `ARCHIVED`.
- `finCount` / `copilotCount` / `helpcenterCount` = đếm **chỉ** `status=PUBLISHED` **và** cờ kênh tương ứng bật. `helpcenterCount` còn ràng buộc thêm `type=PUBLIC_ARTICLE` tường minh (phòng dữ liệu cũ trước B1.2).
- **Response chỉ có dòng cho (type, sourceId) đã từng có content.** Loại chưa từng tạo bài nào (vd. tenant mới, chưa ai tạo Snippet) → **không xuất hiện trong response**, không phải xuất hiện với số 0. Frontend phải tự khởi tạo đủ khung 5 nhóm = 0 rồi merge đè lên, **không được** suy luận "không có trong response = ẩn nhóm đó" (D4).

### 2.3. Một `KnowledgeSource` sinh ra **tối đa 1** `KnowledgeContent`

`KnowledgeSourceService` dùng `findByTenantIdAndSourceId()` trả `Optional` (không phải `List`) để quyết định tạo mới hay cập nhật lúc sync (`SyncOutcome.CREATED/UPDATED`). Quan hệ là 1 source ↔ 0 hoặc 1 content — không phải 1-nhiều. Nghĩa là:
- Một source **chưa sync lần nào** → 0 content → **không xuất hiện** trong `content-counts` dù source đã tồn tại thật (D5, cần union với `listSources()`).
- Không có khái niệm "sync tạo ra nhiều bài từ 1 nguồn" trong mô hình hiện tại — mỗi nguồn = tối đa 1 bài.

### 2.4. `KnowledgeSource` có `contentType` cố định từ lúc tạo

`CreateSourceRequest.contentType` (mặc định `PUBLIC_ARTICLE` ở `create-source-modal.tsx:86`) quyết định loại nội dung mà nguồn đó sinh ra, chọn 1 lần lúc tạo source, **độc lập với** `connectorKind`. Một source `WEBSITE_CRAWL` có thể tạo `INTERNAL_ARTICLE` nếu người tạo chọn vậy. Điều này có nghĩa nhóm "Websites"/"Documents" ở trang Sources **không nhóm theo `type`** — nhóm theo `connectorKind` (`WEBSITE_CRAWL` / `PDF_UPLOAD`), cắt ngang trục `type`.

### 2.5. Khoảng trống backend chặn 2/4 tab — đã tách thành B2

`GET /knowledge/contents/search` (`KnowledgeContentController.searchContent` + `KnowledgeContentService.buildSearchSpec`) có tham số lọc: `q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, locale`. **Có `finEnabled`, không có `copilotEnabled` hay `helpcenterEnabled`.**

Hệ quả: tab **AI Agent** lọc được ngay hôm nay; tab **Copilot** và **Help Center** thì chưa có cách yêu cầu backend trả đúng tập nội dung đang bật đúng kênh đó. Đã tách thành `knowledge-b2-content-search-channel-filters-plan-v0.1.md` — bổ sung cơ học, đúng khuôn `finEnabled` đã có, rủi ro thấp.

### 2.6. Ma trận kênh × loại đã enforce ở backend (B1.2, xong)

`KnowledgeContentService` từ chối (400) `helpcenterEnabled=true` trên bất kỳ loại nào khác `PUBLIC_ARTICLE`. Nghĩa là ở tab Help Center, nhóm Internal articles/Snippets **luôn đọc đúng 0** một cách tự nhiên — không cần frontend tự ẩn chúng, số 0 đã đúng sự thật.

### 2.7. Modal tạo nội dung/nguồn hiện chưa nhận preset

- `CreateContentModal` (`components/create-content-modal.tsx`): nhận `folderId`, không nhận `type` khởi tạo — luôn mặc định `PUBLIC_ARTICLE` trong `initialValues`.
- `CreateSourceModal` (`components/create-source-modal.tsx`): không nhận `connectorKind` khởi tạo — luôn mặc định `WEBSITE_CRAWL`.

F2 cần bấm CTA "Add article" từ card Internal/Snippet mở đúng loại đó, và CTA "Upload document" mở đúng `PDF_UPLOAD` — cả hai modal cần thêm đúng 1 prop optional mỗi cái.

### 2.8. Tiền lệ kỹ thuật có thể tái dùng

| Tiền lệ | Ở đâu | Dùng cho |
|---|---|---|
| Tab lưu ở query param `?tab=` | `app/dashboard/settings/page.tsx` | Trạng thái 4 tab Sources — bookmark/share được |
| `antd Tabs` với `items` prop | `content-editor-page.tsx` | Component tab chính |
| Gate CTA theo permission có sẵn | `knowledge-page.tsx` (`manage_content` cho "+New content"), `sources-page.tsx` (`manage_sources` cho Sync/Delete) | Giữ nguyên, không phát minh permission key mới |

---

## 3. Quyết định thiết kế (chốt trước khi code)

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Mỗi nhóm trong mỗi tab hiện bao nhiêu dòng | **Đúng 1 dòng tổng hợp** — không liệt kê từng bài, từng source | Đúng nguyên tắc đã chốt ở v0.2 §6.1: *"trang Sources chỉ hiện thông tin tổng hợp... không đổ toàn bộ danh sách ra"* |
| D2 | Tab có ẩn dòng có số 0 không | **Không.** Tab chỉ đổi **trường số đếm nào được đọc** (`totalActive`/`finCount`/`copilotCount`/`helpcenterCount`), không lọc dòng | Bằng chứng trong chính văn v0.2 §6.2: ví dụ `"No snippets for AI Agent"` — nghĩa là dòng 0 vẫn hiện, có nhãn riêng |
| D3 | 5 nhóm cố định là gì | **Public articles · Internal articles · Snippets** (theo `type`, `sourceId=null`) **· Websites · Documents** (theo `connectorKind`, gộp mọi source loại đó) | Khớp bảng §6.2 của v0.2; không thêm card cho 4 connector OAuth "coming soon" — ngoài scope theo quyết định #5 v0.2 §3 |
| D4 | Nhóm chưa có content nào (response thiếu dòng) | Frontend khởi tạo khung 5 nhóm mặc định `= 0` trước, rồi merge đè dữ liệu thật lên | §2.2 — response API không tự đảm bảo đủ dòng |
| D5 | Websites/Documents có source nhưng 0 content | Vẫn phải merge thêm `listSources()` để CTA đổi đúng trạng thái dù `content-counts` không có dòng cho source đó | §2.3 |
| D6 | Bấm vào dòng dẫn đi đâu | Public/Internal/Snippet → `/dashboard/knowledge/contents?type=X[&channel]`. Websites/Documents → `/dashboard/knowledge/sources/manage?connectorKind=Y` | Đơn vị quản lý của Websites/Documents là **Source**, không phải Content — dẫn sang Content sẽ lạc chủ đề (một source có thể chưa có content, dẫn sang Content rỗng là ngõ cụt) |
| D7 | CTA nút riêng khác với bấm dòng | Có. Public/Internal/Snippet → luôn **"Add article"** (mở `CreateContentModal` preset `type`). Websites/Documents → **"Sync or Import"/"Upload document"** khi nhóm đó **chưa có source nào**, đổi thành **"Manage"** khi đã có ≥1 source | Dung hoà 2 câu trong v0.2 §6.2/§7: *"bấm vào dòng → điều hướng"* (thân dòng) và *"nút hành động (Add article/Sync or Import/Upload document/Manage)"* (nút riêng) — 4 nhãn đó khớp gọn nếu đọc là 2 trạng thái của cùng 1 nút cho nhóm nguồn ngoài, cộng 1 nhãn cố định cho 3 nhóm thủ công |
| D8 | Trang bảng phẳng cũ đi đâu | Chuyển route sang `/dashboard/knowledge/sources/manage`, logic giữ nguyên 100%, chỉ thêm filter `?connectorKind=` (client-side, không cần đổi backend) | Đúng v0.2 §7: *"giữ nguyên trang quản lý source hiện tại, chuyển thành màn chi tiết"* |
| D9 | Route `/dashboard/knowledge/sources` sau F2 | Trở thành trang tab tổng quan mới — **route không đổi** | Sidebar F1 đã trỏ đúng `/dashboard/knowledge/sources`, không cần sửa lại F1 |
| D10 | Lưu trạng thái tab ở đâu | Query param `?tab=all\|fin\|copilot\|helpcenter`, mặc định `all` khi thiếu | Đúng tiền lệ `/dashboard/settings?tab=` đã có trong repo (§2.8), bookmark/share được |
| D11 | Quyền xem trang tổng quan Sources | **Giữ nguyên** `knowledge:manage_sources` như sidebar F1 đã gate — không nới theo gợi ý trong comment backend (*"ai vào Knowledge Hub cũng thấy được số đếm"*) | Rà lại mô hình quyền tổng thể là việc của **F5** (§Rà quyền), F2 không tự ý đổi phạm vi nhìn thấy |
| D12 | Số hiển thị cho Websites/Documents khi tab đổi | Tổng (`sum`) của trường tương ứng (`totalActive`/`finCount`/`copilotCount`/`helpcenterCount`) **cộng dồn qua mọi source** cùng `connectorKind` | Nhất quán với cách 3 nhóm thủ công đọc field, tránh phát minh quy tắc riêng cho 2 nhóm còn lại |

---

## 4. Kiến trúc đích

### 4.1. Route

| Route | Trước F2 | Sau F2 |
|---|---|---|
| `/dashboard/knowledge/sources` | Bảng phẳng (Name/Type/Status/Sync/Delete) | **Trang tab tổng quan mới** (4 tab × 5 dòng) |
| `/dashboard/knowledge/sources/manage` | *(không tồn tại)* | Bảng phẳng cũ chuyển vào đây nguyên trạng, thêm `?connectorKind=` |
| `/dashboard/knowledge/sources?tab=fin` | — | Tab AI Agent |
| `/dashboard/knowledge/sources?tab=copilot` | — | Tab Copilot |
| `/dashboard/knowledge/sources?tab=helpcenter` | — | Tab Help Center |
| `/dashboard/knowledge/contents?type=SNIPPET&finEnabled=true` | Đã chạy (search hiện có) | Đích của việc bấm dòng "Snippets" ở tab AI Agent |
| `/dashboard/knowledge/contents?type=SNIPPET&copilotEnabled=true` | ❌ chưa lọc được | Cần B2 |

### 4.2. Mô hình dữ liệu tổng hợp (khái niệm, không phải interface thật)

5 nhóm cố định, mỗi nhóm mang: nhãn · icon · **số nguồn** (chỉ có ý nghĩa với Websites/Documents, dùng để quyết định CTA) · 4 con số (`totalActive`/`finCount`/`copilotCount`/`helpcenterCount`) · đích điều hướng khi bấm dòng · đích điều hướng khi bấm CTA.

| Nhóm | Icon gợi ý | Nguồn số liệu | Đích bấm dòng | CTA rỗng | CTA có dữ liệu |
|---|---|---|---|---|---|
| Public articles | `FileTextOutlined` | `content-counts` dòng `(PUBLIC_ARTICLE, null)` | `/contents?type=PUBLIC_ARTICLE[&channel]` | "Add article" | "Add article" *(không đổi)* |
| Internal articles | `LockOutlined` | `content-counts` dòng `(INTERNAL_ARTICLE, null)` | `/contents?type=INTERNAL_ARTICLE[&channel]` | "Add article" | "Add article" |
| Snippets | `SnippetsOutlined` | `content-counts` dòng `(SNIPPET, null)` | `/contents?type=SNIPPET[&channel]` | "Add article" | "Add article" |
| Websites | `GlobalOutlined` | Tổng mọi dòng `content-counts` có `sourceId` khớp source `WEBSITE_CRAWL`, union `listSources()` | `/sources/manage?connectorKind=WEBSITE_CRAWL` | "Sync or Import" (0 source) | "Manage" (≥1 source) |
| Documents | `FilePdfOutlined` | Tổng mọi dòng `content-counts` có `sourceId` khớp source `PDF_UPLOAD`, union `listSources()` | `/sources/manage?connectorKind=PDF_UPLOAD` | "Upload document" (0 source) | "Manage" (≥1 source) |

`[&channel]` = tham số kênh tuỳ tab đang mở: tab All sources → không thêm gì (chỉ `type`); tab AI Agent → `&finEnabled=true`; tab Copilot → `&copilotEnabled=true` (cần B2); tab Help Center → `&helpcenterEnabled=true` (cần B2).

### 4.3. Thuật toán gộp dữ liệu (mô tả, không phải code)

1. Gọi song song `knowledgeStatsService.contentCounts()` và `knowledgeSourceService.listSources()`.
2. Khởi tạo khung 5 nhóm, mọi số = 0, `sourceCount = 0` (D4).
3. Duyệt `content-counts`: dòng có `sourceId = null` → cộng vào đúng nhóm theo `type`. Dòng có `sourceId != null` → tra `connectorKind` của source đó (từ `listSources()`, không phải từ response `content-counts` — field `connectorKind` trong `ContentCountResponse` chỉ có khi backend tra được, nhưng để nhất quán nguồn sự thật duy nhất về source thì dùng danh sách source đã tải) → cộng dồn vào nhóm Websites hoặc Documents.
4. Duyệt `listSources()`: với mỗi source `WEBSITE_CRAWL`/`PDF_UPLOAD`, `sourceCount` của nhóm tương ứng `+= 1` (dùng để quyết định CTA, độc lập với việc source đó đã có content hay chưa — D5).
5. Số hiển thị trên mỗi dòng, theo tab đang mở, đọc đúng 1 trong 4 trường đã cộng dồn ở bước 3.

---

## 5. WBS

Thứ tự: **F2.1 (backend) nên xong trước F2.6**, các mục còn lại độc lập tương đối, có thể làm song song.

### F2.1 — Backend: bổ sung filter kênh

Tách thành tài liệu riêng `knowledge-b2-content-search-channel-filters-plan-v0.1.md` (mẫu B0/B1 đã dùng). Nhỏ, cơ học, đúng khuôn `finEnabled` đã có.

### F2.2 — Hook gộp dữ liệu tổng hợp

| Mục | Nội dung |
|---|---|
| **Việc** | Dựng hook mới (vd `use-knowledge-source-groups.ts`, đặt cạnh trang Sources vì chỉ 1 nơi dùng — khác `useKnowledgeFolders` vốn dùng chung 3 nơi nên mới đặt ở `src/hooks`) thực hiện đúng thuật toán §4.3, trả về mảng 5 nhóm sẵn sàng render, cập nhật khi gọi lại |
| **File đụng tới** | File hook mới trong `features/dashboard/knowledge/` |
| **Bẫy đã biết** | Đừng suy luận "nhóm vắng mặt trong `content-counts` = ẩn nhóm" (D4) — phải khởi tạo khung trước khi merge |
| **Xong khi** | Hook trả đúng 5 nhóm với dữ liệu thật khi có content/source, và đúng số 0 khi tenant trống |

### F2.3 — Trang Sources: tab bar + 5 dòng card

| Mục | Nội dung |
|---|---|
| **Việc** | Viết lại `sources-page.tsx` (hoặc tách route mới, xem F2.5) dùng `antd Tabs` (4 tab, state ở `?tab=`), mỗi tab render 5 dòng theo mô hình §4.2, đọc đúng field theo tab đang mở (D2/D12) |
| **File đụng tới** | `features/dashboard/knowledge/sources-page.tsx` (viết lại phần chính) |
| **Bẫy đã biết** | Dòng số 0 **vẫn phải hiện** với nhãn kiểu "No snippets for AI Agent" — không được `.filter()` bỏ (D2) |
| **Xong khi** | 4 tab hiện đủ 5 dòng mỗi tab, số đếm khớp dữ liệu thật, đổi tab không mất vị trí cuộn/scroll bất thường |

### F2.4 — CTA hành động + preset modal

| Mục | Nội dung |
|---|---|
| **Việc** | Thêm prop optional `initialType` cho `CreateContentModal`, `initialConnectorKind` cho `CreateSourceModal` (mặc định giữ hành vi cũ khi không truyền — không phá trang Content đang dùng `CreateContentModal` không preset). Nối CTA từng dòng theo D7 |
| **File đụng tới** | `components/create-content-modal.tsx` · `components/create-source-modal.tsx` · `sources-page.tsx` |
| **Bẫy đã biết** | `knowledge-page.tsx` cũng dùng `CreateContentModal` — thêm prop optional không được đổi chữ ký bắt buộc, tránh phải sửa 2 nơi gọi |
| **Xong khi** | Bấm "Add article" ở card Snippet mở modal với Type = Snippet sẵn; bấm "Upload document" mở modal Source với connector = PDF sẵn |

### F2.5 — Chuyển bảng phẳng cũ sang `/sources/manage`

| Mục | Nội dung |
|---|---|
| **Việc** | Tạo `app/dashboard/knowledge/sources/manage/page.tsx`, chuyển nội dung bảng phẳng hiện tại (component riêng, tách khỏi `sources-page.tsx` cũ — đặt tên `manage-sources-page.tsx`) vào đó nguyên trạng. Thêm đọc `?connectorKind=` từ URL, lọc client-side trên danh sách đã tải (không cần sửa backend — `listSources()` đã trả đủ trường `connectorKind`) |
| **File đụng tới** | `app/dashboard/knowledge/sources/manage/page.tsx` (mới) · file component mới `manage-sources-page.tsx` (nội dung từ `sources-page.tsx` cũ) |
| **Bẫy đã biết** | Route `/dashboard/knowledge/sources/manage` phải **không** bị hệ thống route Next.js coi là con của `/sources` theo nghĩa kế thừa data — đây là 2 trang độc lập, không sao vì App Router vốn tách theo thư mục |
| **Xong khi** | `/sources/manage` chạy y hệt hành vi bảng phẳng cũ (sync/xoá/tạo source), `?connectorKind=WEBSITE_CRAWL` lọc đúng còn website |

### F2.6 — Nối điều hướng click-through

| Mục | Nội dung |
|---|---|
| **Việc** | Bấm dòng Public/Internal/Snippet → `router.push` sang `/contents?type=X[&channel theo tab]` (dùng tham số mới từ F2.1/B2 cho tab Copilot/Help Center). Bấm dòng Websites/Documents → `/sources/manage?connectorKind=Y`. Trang Content (`knowledge-page.tsx`) cần đọc thêm `type`/`finEnabled`/`copilotEnabled`/`helpcenterEnabled` từ URL lúc mount để seed `filters` ban đầu (hiện chỉ đọc `folderId`) |
| **File đụng tới** | `sources-page.tsx` · `features/dashboard/knowledge/knowledge-page.tsx` · `services/knowledge-content.service.ts` (`SearchContentParams` thêm 2 field, theo B2) |
| **Bẫy đã biết** | Không cần thêm dropdown hiển thị cho `copilotEnabled`/`helpcenterEnabled` ở `ContentFilters` component — F2 chỉ cần lọc **âm thầm qua URL**, việc phơi filter này ra UI dropdown là phạm vi **F5** (rà lại bộ lọc trong bối cảnh điều hướng mới). Đừng lấn |
| **Xong khi** | Bấm bất kỳ dòng nào ở bất kỳ tab nào đều tới đúng trang, lọc đúng — kể cả 2 tab cần B2 |

### F2.7 — Rà lại theo checklist

Xem §6. Không có file để sửa nhưng là hạng mục thật, theo đúng thói quen nghiệm thu của các giai đoạn trước.

---

## 6. Kịch bản nghiệm thu

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| N1 | Tenant trống (chưa có content/source nào) → mở tab All sources | Đủ 5 dòng, tất cả số 0, CTA đúng: 3 dòng thủ công "Add article", 2 dòng nguồn ngoài "Sync or Import"/"Upload document" |
| N2 | Tạo 1 Public article thủ công, publish, bật Fin | Tab All sources: dòng Public articles = 1. Tab AI Agent: dòng Public articles = 1. Tab Copilot: dòng Public articles = 0 (chưa bật Copilot) |
| N3 | Tạo 1 source Website, **chưa sync** | Tab All sources: dòng Websites = 0 bài nhưng CTA đã đổi thành **"Manage"** (không phải "Sync or Import") — đúng D5 |
| N4 | Sync source Website ở trên | Dòng Websites tăng lên 1 ở tab tương ứng số kênh đã bật |
| N5 | Bấm dòng "Snippets" ở tab AI Agent | Sang `/contents?type=SNIPPET&finEnabled=true`, danh sách đúng lọc |
| N6 | Bấm dòng "Snippets" ở tab Copilot | Sang `/contents?type=SNIPPET&copilotEnabled=true`, danh sách đúng lọc (cần B2 chạy trước) |
| N7 | Bấm dòng "Websites" ở bất kỳ tab nào | Luôn sang `/sources/manage?connectorKind=WEBSITE_CRAWL`, **không** sang Content |
| N8 | Bấm CTA "Add article" ở card Internal articles | Modal mở với Type = Internal article đã chọn sẵn |
| N9 | Bấm CTA "Upload document" ở card Documents | Modal Source mở với connector = PDF file đã chọn sẵn |
| N10 | Vào `/sources/manage` trực tiếp (không qua Sources) | Bảng phẳng chạy đúng như trước F2 — sync/xoá/tạo không hồi quy |
| N11 | `/sources/manage?connectorKind=PDF_UPLOAD` | Bảng chỉ còn dòng PDF |
| N12 | Đổi tab rồi bấm Back trình duyệt | Quay lại đúng tab trước đó (nhờ query param, không phải state cục bộ) |
| N13 | Tài khoản không có `knowledge:manage_sources` | Không thấy mục Sources ở sidebar (hồi quy F1 N12) — không cần test riêng trang Sources vì không vào được |
| N14 | Có 1 nội dung `INTERNAL_ARTICLE` đã publish, bật Fin | Tab Help Center: dòng Internal articles vẫn = 0 (đúng, không lộ ra kênh này — bằng chứng B1.2 hoạt động đúng, không phải bug hiển thị) |

---

## 7. Rủi ro

| # | Rủi ro | Mức | Cách phòng |
|---|---|---|---|
| R1 | **Suy luận bố cục sai vì không có ảnh thật** (đã cảnh báo đầu tài liệu) | Cao nhất | Đối chiếu lại với người dùng ngay khi họ thấy bản dựng đầu tiên, sửa sớm trước khi lan ra F3/F4 |
| R2 | Quên merge `listSources()` → card Websites/Documents luôn hiện "Sync or Import" dù đã có source chưa sync | Trung bình | N3 bắt được |
| R3 | Nhầm `connectorKind` lấy từ `content-counts` (chỉ có khi backend tra được qua `sourceId`) thay vì từ `listSources()` (nguồn sự thật đầy đủ hơn) | Thấp nhưng khó phát hiện bằng mắt | Đã chốt rõ ở thuật toán §4.3 bước 3 |
| R4 | B2 trễ tiến độ → tab Copilot/Help Center không lọc được khi bấm dòng | Trung bình | F2.6 phụ thuộc tường minh vào F2.1; có thể tạm lùi 2 tab đó, không chặn 2 tab All sources/AI Agent |
| R5 | Đổi hành vi trang Content (đọc thêm query param lúc mount) có thể phá tương tác với Saved views đang lưu filter cũ | Thấp | Saved views chỉ ghi đè `filters` qua `onApply`, không đọc URL — seed từ URL chỉ chạy lúc mount, không xung đột. Ghi nhận để F5 rà lại khi mở rộng bộ lọc |

---

## 8. Ranh giới — F2 **không** làm

- **Không** hợp nhất `create-content-modal` với `create-source-modal` thành một điểm rẽ nhánh — đó là **F3**. F2 chỉ thêm preset prop, không đổi luồng gọi.
- **Không** phơi `copilotEnabled`/`helpcenterEnabled` thành dropdown trong `ContentFilters` — chỉ lọc âm thầm qua URL khi điều hướng từ Sources. Phơi ra UI là **F5**.
- **Không** đổi permission gate của mục Sources ở sidebar (D11) — rà quyền tổng thể là **F5**.
- **Không** đụng editor, không đụng Scheduling, không đụng toolbar Markdown — **F4**.
- **Không** thêm card cho 4 connector OAuth (Confluence/Notion/Guru/Zendesk) — cố ý hoãn theo v0.2 §3 quyết định #5, thuộc **Giai đoạn X**.

---

## 9. Bước tiếp theo

1. Nếu người dùng còn giữ 6 ảnh UI Intercom gốc, nên đối chiếu lại §3/§4 trước khi code — đây là rủi ro cao nhất (R1).
2. Làm **B2** trước hoặc song song F2.1 — nhỏ, không phụ thuộc gì khác.
3. Sau F2: **F3** (hợp nhất luồng New content) — có sẵn 2 modal đã thêm preset prop ở F2.4, tận dụng được ngay.
