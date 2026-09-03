# B2 — Bổ sung filter kênh cho Content Search API (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Xong (2026-08-22).** `mvn package` build sạch trong Docker, image `nexushub-knowledge-service` đã rebuild và redeploy, gateway route thông (`401` đúng nghĩa — thiếu JWT, không phải lỗi kết nối). Chưa chạy kịch bản B2-1..B2-4 bằng tay với dữ liệu thật.

> Phát hiện khi lên kế hoạch **F2** (`knowledge-f2-sources-tabs-plan-v0.1.md`), đọc code thật 2026-08-22. Nhỏ, cơ học, rủi ro thấp — không cần điều tra sâu như B0/B1.

---

## 1. Vấn đề

v0.2 §7 yêu cầu F2: *"Bấm vào một dòng [ở trang Sources] → điều hướng sang trang Content đã lọc sẵn đúng loại + kênh tương ứng."*

Đọc `KnowledgeContentController.searchContent()` (`GET /api/v1/knowledge/contents/search`) và `KnowledgeContentService.buildSearchSpec()`: tham số lọc hiện có là `q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, locale`. Có `finEnabled` nhưng **không có `copilotEnabled` hay `helpcenterEnabled`**.

Hệ quả: tab **AI Agent** ở Sources (F2) lọc được (`finEnabled=true` đã có sẵn), nhưng tab **Copilot** và **Help Center** thì không — bấm vào một dòng ở 2 tab đó không có cách nào yêu cầu backend trả đúng tập nội dung đang bật đúng kênh đó.

## 2. Hướng sửa

Thêm `copilotEnabled` và `helpcenterEnabled` làm tham số optional, **giống hệt khuôn `finEnabled`** đã có — cùng kiểu `Boolean`, cùng cách thêm vào `Specification` (`cb.equal(root.get("copilotEnabled"), copilotEnabled)`), cùng chỗ trong controller/service. Không đổi schema, không đổi index, không đổi enum — chỉ mở rộng một method đã có sẵn khuôn mẫu.

| File | Việc |
|---|---|
| `KnowledgeContentController.java` — `searchContent()` | Thêm 2 `@RequestParam(required = false) Boolean copilotEnabled` / `helpcenterEnabled`, truyền xuống service |
| `KnowledgeContentService.java` — `searchContent()` + `buildSearchSpec()` | Thêm 2 tham số, thêm 2 nhánh `if (x != null) spec = spec.and(...)` ngay cạnh nhánh `finEnabled` đã có |
| `frontend/web/src/services/knowledge-content.service.ts` — `SearchContentParams` | Thêm `copilotEnabled?: boolean`, `helpcenterEnabled?: boolean` |

**Không đụng:** `sourceId` — F2 không cần nó (xem `knowledge-f2-sources-tabs-plan-v0.1.md` §3 quyết định D6: nhóm Websites/Documents dẫn sang màn Manage-sources đã lọc theo `connectorKind`, không dẫn sang Content).

## 3. Kịch bản nghiệm thu

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| B2-1 | `GET /contents/search?copilotEnabled=true` | Chỉ trả content có `copilotEnabled=true` (mọi status, đúng hành vi như `finEnabled`) |
| B2-2 | `GET /contents/search?helpcenterEnabled=true` | Chỉ trả content có `helpcenterEnabled=true` — nhờ B1.2 đã enforce, tập này luôn là con của `PUBLIC_ARTICLE` |
| B2-3 | `GET /contents/search?type=SNIPPET&copilotEnabled=true` | Kết hợp đúng 2 điều kiện (AND), khớp cách `type`+`finEnabled` đã kết hợp hôm nay |
| B2-4 | Không truyền 2 tham số mới | Hành vi y hệt trước khi sửa (regression) |

## 4. Rủi ro

Không có — đây là phép mở rộng cộng thêm (additive), không sửa đường code hiện có, không đổi tương thích ngược với 2 tham số đã tồn tại.

## 5. Vị trí trong WBS

Chặn **F2** đúng 2/4 tab (Copilot, Help Center). Nên làm trước hoặc song song với phần frontend F2 tương ứng — xem `knowledge-f2-sources-tabs-plan-v0.1.md` §5 hạng mục F2.4.
