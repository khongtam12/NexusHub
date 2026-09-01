# Knowledge Hub — Phân loại nguồn gốc content trên UI — v0.1

> **Bối cảnh.** Phản hồi người dùng 2026-08-31 sau khi B5 (Connect GitHub account)
> xong: "phải di chuyển vào phần Website rồi mới add source from GitHub", "tài liệu
> nằm chung với các tài liệu khác và khó phân biệt". Đọc code xác nhận đây là 2 lỗ
> hổng kiến trúc thật, không phải cảm nhận chủ quan — ghi lại ở đây vì code đã tham
> chiếu tài liệu này ở nhiều chỗ (post-hoc: viết SAU khi code, không phải trước —
> khác B3/B4/B5, việc này người dùng chọn code thẳng thay vì duyệt plan trước).

## 1. Hiện trạng đã xác nhận bằng đọc code

| Thành phần | Vấn đề |
|---|---|
| `sources-page.tsx` | `GROUP_ORDER`/`GROUP_META` chỉ có 5 nhóm cứng (`PUBLIC_ARTICLE/INTERNAL_ARTICLE/SNIPPET/WEBSITE/DOCUMENT`) — **không có dòng nào cho GitHub**, dù B4 đã xong từ trước. Đường vào GitHub duy nhất là thẻ ẩn trong "New content". |
| `knowledge-page.tsx` | Gom MỌI content import (Website + PDF + GitHub public + GitHub private) vào chung 1 bucket "Documents", không tách theo connector. |
| `content-table.tsx` | Cột: Title, Type, Status, Fin AI, Help Center, Updated — **không cột nào cho biết nguồn gốc**. |
| `content-filters.tsx` | Type, Status, Fin AI, Copilot, Help Center, Locale, Review — **không filter theo connector**. |
| `SearchContentParams` (FE+BE) | Có `sourceId` (khớp đúng 1 source cụ thể) nhưng không có `connectorKind` (khớp theo LOẠI connector). |
| `manage-sources-page.tsx` | Cột Type chỉ hiện "GitHub" trần trụi — không phân biệt public repo (B4) với repo riêng tư qua connect account (B5), dù 2 loại đó tồn tại thật. |

## 2. Quyết định thiết kế

| # | Vấn đề | Quyết định |
|---|---|---|
| D1 | Cách biết content từ đâu ra | `KnowledgeContent` không có quan hệ JPA sang `KnowledgeSource` (chỉ `sourceId` dạng chuỗi) — `KnowledgeContentService` tự tra cứu GỘP theo `sourceId` sau khi MapStruct map xong (`toEnrichedSummaries()`), không phải N+1 query. `ContentSummaryResponse` thêm field `connectorKind` (nullable — null nếu viết tay). |
| D2 | Filter theo nguồn | Thêm `connectorKind` vào `SearchContentParams`/`searchContent()`. `KnowledgeContent` không JOIN thẳng được sang `KnowledgeSource` (không có quan hệ JPA) nên tra trước danh sách `sourceId` khớp connectorKind rồi lọc `sourceId IN (...)`. 0 nguồn khớp → `cb.disjunction()` (rỗng tường minh), không để `IN ()` mập mờ. |
| D3 | GitHub trên mặt tiền Sources | Thêm `SourceGroupKind` thứ 6: `GITHUB`. Gộp CHUNG 1 dòng cho cả public repo (B4) và connected/private (B5) — cùng 1 `ConnectorKind`, chỉ khác `connectionId` trong config. Bấm vào ra Manage Sources đã lọc, nơi `GithubConnectionPanel` xử lý cả 2 luồng tạo. |
| D4 | Phân biệt GitHub public/private trong bảng Manage Sources | Parse `source.config` (JSON) client-side, kiểm `connectionId` có giá trị → hiện icon khoá cạnh Tag "GitHub". Không đổi backend (không đáng để thêm field boolean riêng chỉ cho 1 icon UI). |
| D5 | CTA của dòng GitHub khi 0 source | Khác Website/PDF (luôn có ĐÚNG 1 luồng tạo): GitHub có 2 luồng (dán tay / connect account). CTA lúc 0 source **không** mở `CreateSourceModal` khoá cứng như Website/PDF — luôn đưa sang Manage Sources, nơi cả 2 lựa chọn cùng hiện qua `GithubConnectionPanel`. |

## 3. Bẫy phát hiện lúc code (không phải lúc thiết kế)

- **`Map.of().get(null)` ném `NullPointerException`.** Bản đầu của `toEnrichedSummaries()` dùng `Map.of()` cho ca "0 sourceId cần tra" (tối ưu tưởng chừng hợp lý). Content viết tay có `sourceId=null` nên LUÔN đụng đúng nhánh này — `Map.of()` (immutable) từ chối `null` cả ở `.get()`, khác `HashMap` trả `null` bình thường. Test `KnowledgeContentConnectorKindEnrichmentTest` bắt được lỗi này TRƯỚC khi kịp deploy. Sửa: bỏ hẳn nhánh đặc biệt, `findAllById(emptySet())` vốn đã an toàn.

## 4. Việc đã làm

**Backend:**
- `ContentSummaryResponse` — thêm `connectorKind`
- `KnowledgeSourceRepository` — thêm `findByTenantIdAndConnectorKind`
- `KnowledgeContentService` — `toEnrichedSummaries()` (dùng chung cho `listContent`/`searchContent`), filter `connectorKind` trong `buildSearchSpec()`
- `KnowledgeContentController` — thêm query param `connectorKind`
- Test: `KnowledgeContentConnectorKindEnrichmentTest` (3 ca, bắt được bug NPE)

**Frontend:**
- `knowledge-content.service.ts` — `connectorKind` trong `ContentResponse` + `SearchContentParams`
- `content-table.tsx` — cột "Source" (icon + nhãn connector, hoặc "Manual")
- `content-filters.tsx` — dropdown "Source" (Any/Website/PDF/GitHub)
- `knowledge-page.tsx` — nối `filters.connectorKind` vào query
- `saved-views-dropdown.tsx` — lưu/khôi phục `connectorKind` trong saved view
- `use-knowledge-source-groups.ts` — thêm nhóm `GITHUB` (đếm content + sourceCount)
- `sources-page.tsx` — thêm dòng "GitHub" vào mặt tiền, CTA riêng khi 0 source
- `manage-sources-page.tsx` — icon khoá cho GitHub source đã connect (private)

**Nghiệm thu:** `mvn clean test` 101/101 xanh (backend). `tsc --noEmit` + `next build` production sạch (frontend, 29 route). Xác nhận bằng dữ liệu thật qua `curl`: `connectorKind` xuất hiện đúng trong response, filter theo connector trả đúng số lượng (kể cả ca 0 kết quả).

## 5. Ngoài phạm vi

- Google Drive chưa có backend — không thêm vào `GROUP_META`/`CONNECTOR_LABELS` tới khi có.
- Không đổi UI badge "Live articles" ở Help Center settings (đã có sẵn ngữ cảnh riêng, không lẫn với vấn đề bucket Documents).
