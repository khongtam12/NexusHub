# Kế hoạch hoàn thiện Knowledge

> Ngày lập: 2026-11-16 · Nhánh gốc: `dev` · Phạm vi: `frontend/web/src/features/dashboard/knowledge/`, `features/help-center/`, `backend/knowledge-service`, phần knowledge/analytics của `backend/ai-service`.

## 1. Hiện trạng

### 1.1 Đã hoạt động (đã đối chiếu FE ↔ BE)

| Hạng mục | Ghi chú |
|---|---|
| Folder | Cây thư mục, tạo / đổi tên / di chuyển / xoá cascade (`KnowledgeFolderController`, `knowledge-nav-sidebar.tsx`). |
| Content | Tạo, sửa, publish, archive, version + restore, tag, translation, bulk action, saved views, filter (`KnowledgeContentController`, `knowledge-page.tsx`, `content-editor-page.tsx`). Editor có `isDirty` + cảnh báo `beforeunload`. |
| Sources | Website crawl, PDF upload, GitHub (OAuth + repo public); sync tay + `SourceSyncScheduler`; lịch sử sync run. |
| Help Center | Trang cài đặt + trang public `/help/[tenantId]` (danh sách, collection, chi tiết bài). |
| Analytics | Bảng citation theo tài liệu (`/knowledge/ai/analytics/content-citations`), dữ liệu từ `info_task_processor._record_citations`. |
| Gap suggestions | Entity + API list / dismiss / promote; promote tạo draft `PENDING_REVIEW` rồi mở editor. |

### 1.2 Gap suggestions — lỗi và chỗ thiếu

| # | Vấn đề | Vị trí |
|---|---|---|
| G1 | **Không ai gọi job phát hiện gap.** Không scheduler, không nút UI → bảng gợi ý luôn rỗng. | `ai-service/app/api/routers/internal_jobs.py:12` |
| G2 | Tab **All** thực ra chỉ hiện NEW: FE không gửi `status`, BE coi `null` = `NEW`. | `knowledge-gap-suggestion.service.ts:20`, `KnowledgeGapSuggestionService.java:57` |
| G3 | Handoff bị `mark_handoff_processed` kể cả khi nhân viên **chưa trả lời** → mất vĩnh viễn nếu job chạy sớm. | `gap_detection.py` (`run`) |
| G4 | Gom nhóm theo chuỗi trùng khớp (`strip().lower()`), không theo nghĩa → impact gần như luôn = 1. | `gap_detection.py` |
| G5 | `suggested_topic` = nguyên câu hỏi đầu tiên, không được tóm tắt thành chủ đề. | `gap_detection.py` |
| G6 | `impact_score` = số câu hỏi, nhưng UI tô màu theo thang 0–100 (≥70 / ≥40). | `gap-suggestions-page.tsx:24` |
| G7 | Mỗi lần chạy tạo gợi ý mới, không gộp với NEW cùng chủ đề, không bỏ qua chủ đề đã DISMISSED. | `gap_detection.py`, `KnowledgeGapSuggestionService.createSuggestion` |
| G8 | Mô tả ghi "Fin/Copilot" nhưng chỉ handoff của Fin được ghi lại. | `gap-suggestions-page.tsx:96` |
| ~~G9~~ | ~~`detectedAt` không múi giờ~~ — **không phải lỗi**: JVM mặc định UTC (`KnowledgeServiceApplication.java:18`), FE đọc là UTC (`lib/datetime.ts › serverTime`), giống mọi entity khác. | — |
| G10 | UI chỉ hiện 3 câu hỏi mẫu, không mở được hội thoại gốc (entity không lưu `conversation_id`), không có "Run now" / lần chạy gần nhất. | `gap-suggestions-page.tsx` |

### 1.3 Analytics — thiếu

1. Chỉ có 1 bảng citation; không lọc theo khoảng thời gian (dù `CitationRecord.created_at` có sẵn).
2. Không hiện bài **chưa từng được trích dẫn** (ứng viên lỗi thời / cần sửa).
3. Không có số liệu cấp tổng: tỷ lệ Fin trả lời được bằng KB vs handoff, xu hướng gap.
4. Copilot (`/copilot/suggest`) không ghi citation → không có trong analytics (cần xác minh).
5. Không có lượt xem / phản hồi bài Help Center (xem 1.4).

### 1.4 Help Center public — thiếu

1. Tìm kiếm lọc phía client trên toàn bộ danh sách đã tải (`help-center-list-page.tsx:45`) — chậm khi nhiều bài, không tìm trong nội dung.
2. Không có "Bài viết này có hữu ích không?" và không đếm lượt xem → không có tín hiệu chất lượng nội dung.

### 1.5 Content / Sources — chưa rà kỹ

Mới đối chiếu ở mức endpoint ↔ service ↔ component; chưa chạy thử từng luồng. Một điểm đã thấy: `knowledgeContentService.deleteContent` không được component nào gọi (chỉ xoá qua bulk).

## 2. Quyết định (đã chốt 2026-11-16)

> Chốt: D1–D7 theo đúng cột Đề xuất.

| # | Câu hỏi | Đề xuất |
|---|---|---|
| D1 | Job gap detection chạy ở đâu? | **Vòng lặp nền trong ai-service** (lifespan FastAPI, `asyncio`), duyệt các `tenant_id` có handoff `processed=false` trong Mongo. Dữ liệu nằm sẵn ở ai-service nên không phải gọi chéo. Phương án khác: `@Scheduled` ở knowledge-service gọi `/internal/jobs/gap-detection` theo từng tenant (cần danh sách tenant). |
| D2 | Chu kỳ chạy | Mỗi 1 giờ; chỉ xét handoff cũ hơn **2 giờ** (đợi nhân viên trả lời). |
| D3 | Handoff mà nhân viên **không bao giờ trả lời** (quá 48 giờ)? | Đánh `processed`, **không** tính là gap (không có câu trả lời thật để đối chiếu). |
| D4 | Gom nhóm theo nghĩa bằng gì? | Embedding sẵn có của pipeline retrieval + ngưỡng cosine (~0.85), rồi gọi LLM **1 lần mỗi cụm** để đặt tên chủ đề. Không thêm thư viện clustering mới. |
| D5 | Thang impact | 0–100: `min(100, round(100 * log(1+n) / log(1+N_max)))` với `n` = số câu hỏi trong cụm, có thêm hệ số theo độ gần đây. |
| D6 | Copilot có tính vào gap / citation không? | **Có cho citation** (giai đoạn 5); gap chỉ từ handoff của Fin, sửa lại dòng mô tả. |
| D7 | Phản hồi bài Help Center | Làm 👍/👎 ẩn danh, chống spam theo cookie/IP; lưu ở knowledge-service. |

## 3. Kế hoạch theo giai đoạn

Mỗi giai đoạn = 1 nhánh / 1 PR, merge vào `dev` rồi mới sang giai đoạn sau.

### Giai đoạn 1 — Gap suggestions: sửa lỗi nhanh (nhỏ)

- [x] **G2** BE: `status` null → trả **tất cả** trạng thái (thêm `findByTenantIdOrderByImpactScoreDesc`); test service.
- [x] **G3** `gap_detection.run`: chỉ `mark_handoff_processed` khi đã tìm thấy reply **hoặc** handoff quá hạn (D3); bỏ qua handoff mới hơn ngưỡng D2 (lọc ngay ở Mongo, cũ nhất trước). Đánh processed **sau** oracle check.
- [x] **G8** Sửa mô tả trang cho đúng nguồn dữ liệu.
- [x] Test: `KnowledgeGapSuggestionServiceTest` (7/7), `tests/unit/test_gap_detection.py` (5 case).
- Ghi chú: test `@DataJpaTest` của knowledge-service hỏng sẵn vì Flyway chạy `V1__baseline.sql` (cú pháp Postgres) trên H2 — phải chạy với `-Dspring.flyway.enabled=false`. Nên sửa riêng (tắt Flyway trong `application-test.properties`).

### Giai đoạn 2 — Gap suggestions: cho job chạy thật

- [x] Vòng lặp nền trong ai-service (`application/analytics/gap_detection_jobs.py › run_forever`, nối ở `bootstrap/lifespan.py`): chờ 60 giây sau khi khởi động, sau đó cứ mỗi `GAP_DETECTION_INTERVAL_SECONDS` (mặc định 3600) quét các tenant có handoff chờ xử lý; tắt bằng `GAP_DETECTION_ENABLED=false`.
- [x] Khoá theo tenant trong Mongo (`gap_detection_locks`, hạn 30 phút) để nhiều replica và các lần chạy tay không chạy chồng; `/internal/jobs/gap-detection` cũng đi qua khoá (409 khi đang chạy).
- [x] Lưu mỗi lần chạy (`gap_detection_runs`: trigger SCHEDULED/MANUAL/INTERNAL, người bấm, thời gian, số handoff đã xét / đang chờ, số gợi ý, lỗi).
- [x] API qua gateway: `POST /knowledge/ai/gap-detection/run` (202, chạy nền; 409 khi đang chạy) và `GET .../gap-detection/last-run` (204 khi chưa chạy lần nào), cả hai cần `knowledge:manage_content`.
- [x] Sửa thêm: gateway chưa chặn `POST /knowledge/gap-suggestions/{id}/dismiss|promote` → thêm rule `knowledge:manage_content`.
- [x] FE: nút **Run detection now**, dòng "Last run … · N handoff(s) checked · M new suggestion(s)", hỏi lại last-run 3 giây/lần khi đang chạy, xong thì toast và tải lại danh sách.
- [x] Test: `test_gap_detection_jobs.py` (5 case), `test_api_contract.py`, `ActionPermissionRegistryTest` (13/13).
- [ ] Kiểm thử đầu-cuối với Docker: tạo handoff → nhân viên trả lời → đợi quá 2 giờ (hoặc tạm hạ `REPLY_GRACE`) → bấm Run → gợi ý xuất hiện trên UI.

### Giai đoạn 3 — Gap suggestions: chất lượng gợi ý

- [x] **G4** Gom cụm theo nghĩa (D4): embed từng câu hỏi (`EmbeddingTaskType.QUERY`), gom tham lam theo centroid với ngưỡng `GAP_CLUSTER_SIMILARITY_THRESHOLD` (mặc định 0.85) — `application/analytics/gap_clustering.py`, không thêm thư viện.
- [x] **G5** LLM (`route_call`) đặt tên chủ đề ≤ 8 từ cùng ngôn ngữ với câu hỏi; lỗi LLM thì dùng câu hỏi đầu tiên.
- [x] **G6** Impact 0–100 do knowledge-service tính (`GapImpactScore`): `100·ln(1+n)/ln(1+50)` (mốc bão hoà cố định 50 câu, để điểm một gợi ý không đổi theo gợi ý khác), nhân hệ số giảm một nửa sau mỗi 30 ngày không có câu hỏi mới; tính lúc đọc và sắp xếp theo điểm đó.
- [x] **G7** Chống trùng: centroid của mỗi gợi ý lưu ở Mongo (`gap_suggestion_vectors`; gợi ý cũ được embed bù một lần). Cụm giống gợi ý NEW → `POST /internal/gap-suggestions/{id}/merge` (cộng câu hỏi, cập nhật `lastSeenAt`); giống DISMISSED → bỏ qua; merge bị 409 → tạo mới.
- [x] Migration `V9`: thêm `question_count`, `last_seen_at`, `conversation_ids` (backfill `question_count = impact_score` cũ).
- [x] Handoff thuộc gap chỉ đánh processed sau khi ghi gợi ý xong (lỗi → lần sau xét lại, merge chống trùng).
- [x] Sửa thêm: gateway chặn mọi `/api/v1/*/internal/**` (404) — trước đó `/api/v1/knowledge/internal/**` gọi được qua route `/api/v1/knowledge/**`.
- [x] Test: `test_gap_detection.py` (10), `test_gap_clustering.py` (5), `GapImpactScoreTest` (3), `KnowledgeGapSuggestionServiceTest` (10), `AuthorizationFilterTest` (16).
- [ ] Hiệu chỉnh ngưỡng 0.85 với model embedding thật trên dữ liệu thật (cần Docker).

### Giai đoạn 4 — Gap suggestions: hoàn thiện UI

- [x] **G10** Mỗi dòng: mở rộng để xem toàn bộ câu hỏi mẫu và link tới hội thoại gốc (`/dashboard/inbox?conversationId=…`, inbox đã hỗ trợ deep-link).
- [x] Sắp xếp theo impact / hỏi gần nhất / mới nhất; phân trang 20 dòng **phía client** — lệch so với dự kiến "BE trả `Page`": impact hiện tại được tính lúc đọc nên BE vẫn phải nạp hết để sắp xếp, phân trang ở BE không đỡ tải DB; số gợi ý mỗi tenant nhỏ.
- [x] Bulk dismiss (`POST /gap-suggestions/bulk-dismiss`, chỉ đổi gợi ý NEW của tenant) và **Restore** gợi ý đã dismiss về NEW (`POST /gap-suggestions/{id}/restore`); gateway yêu cầu `knowledge:manage_content`.
- [x] Promote: modal chọn folder đích (`promote` nhận `{folderId}`, folder phải thuộc tenant, không gửi = gốc).
- [x] Badge số gợi ý NEW ở `knowledge-nav-sidebar.tsx` (`GET /gap-suggestions/count`), cập nhật qua sự kiện `knowledge:gap-suggestions-changed` mà trang phát sau mỗi thay đổi.
- [x] Test: `KnowledgeGapSuggestionServiceTest` (14), `ActionPermissionRegistryTest` (13); ESLint + tsc sạch.
- [ ] Kiểm tra giao diện trên trình duyệt (cần Docker).

### Giai đoạn 5 — Analytics

- [ ] Bộ lọc khoảng thời gian (7 / 30 / 90 ngày) cho `aggregate_citations_by_document` (`$match created_at`).
- [ ] Tab **Chưa được trích dẫn**: bài PUBLISHED không có citation trong khoảng thời gian (ghép danh sách content với kết quả aggregate).
- [ ] Thẻ tổng quan: số câu hỏi Fin trả lời có citation, số handoff, tỷ lệ; số gợi ý gap mới.
- [ ] Copilot ghi citation (D6) — xác minh luồng `/copilot/suggest` trước.
- [ ] Từ dòng bài viết có `unsupported`/`conflicting` cao → link mở editor.

### Giai đoạn 6 — Help Center: tìm kiếm và phản hồi

- [ ] Tìm kiếm phía server: `GET /knowledge/public/{tenantId}/contents?q=` (full-text title + body, chỉ PUBLISHED + PUBLIC); FE debounce.
- [ ] Đếm lượt xem bài (ghi gộp theo ngày, không ghi mỗi request vào bảng chính).
- [ ] 👍/👎 cuối bài (D7) + API công khai có rate limit.
- [ ] Đưa lượt xem và tỷ lệ hữu ích vào trang Analytics (cột mới hoặc tab "Help Center").

### Giai đoạn 7 — Rà soát Content & Sources

- [ ] Chạy thử từng luồng: tạo / sửa / publish / archive / restore version / translation / tag / bulk / saved view; từng loại source (crawl, PDF, GitHub) gồm sync lại và xoá.
- [ ] Thêm Delete cho một bài trong editor hoặc menu dòng (`deleteContent` đang không dùng).
- [ ] Ghi lỗi tìm được vào mục 1.5 rồi tách thành việc nhỏ.

## 4. Thứ tự đề xuất

1 → 2 → 3 → 4 làm liền nhau vì Gap suggestions hiện không dùng được. 5 và 6 độc lập, làm song song được (6 phải xong trước bước cuối của 5). 7 làm bất cứ lúc nào, nên xen vào giữa để phát hiện lỗi sớm.
