# Kế hoạch hoàn thiện Knowledge

> Ngày lập: 2026-11-16 · Nhánh gốc: `dev` · Phạm vi: `frontend/web/src/features/dashboard/knowledge/`, `features/help-center/`, `backend/knowledge-service`, phần knowledge/analytics của `backend/ai-service`.

## 0. Tình trạng (cập nhật 2026-11-18)

Tất cả nằm trên nhánh `feat/knowledge-gap-fixes` (mỗi giai đoạn một commit, chưa merge vào `dev`).

| GĐ | Nội dung | Trạng thái | Commit |
|---|---|---|---|
| 1 | Gap: sửa lỗi nhanh (tab All, handoff bị mất, mô tả) | ✅ Xong code + unit test | `a5da4d17` |
| 2 | Gap: job chạy định kỳ, khoá theo tenant, Run now | ✅ Xong code + unit test · ⏳ chưa test đầu-cuối | `24838d7b` |
| 3 | Gap: gom theo nghĩa, impact 0–100, chống trùng, V9 | ✅ Xong code + unit test · ⏳ chưa chạy V9 trên Postgres, chưa hiệu chỉnh ngưỡng | `ecab0d9e` |
| 4 | Gap: UI (chi tiết, sắp xếp, bulk dismiss, restore, folder, badge) | ✅ Xong code · ⏳ chưa xem trên trình duyệt | `2ba3aec5` |
| 5 | Analytics (khoảng thời gian, Not cited, tổng quan, Copilot citation) | ✅ Xong code + unit test (tab Help Center làm cùng GĐ6) · ⏳ chưa xem trên trình duyệt | `f9a2f87a` + GĐ6 |
| 6 | Help Center: tìm kiếm server, lượt xem, 👍/👎 | ✅ Xong code + unit test · ⏳ chưa chạy V10 trên Postgres, chưa xem trên trình duyệt | `071d40ed` |
| 7 | Rà soát Content & Sources | ✅ Rà bằng đọc code, thêm Delete, sửa B1/B4/B7 · ⏳ chưa chạy thử thật; B2/B3/B6 chuyển sang GĐ8 | `9975a975` |

Ngoài kế hoạch, đã vá thêm 4 lỗ hổng phân quyền ở gateway: dismiss/promote gợi ý không kiểm tra quyền (GĐ2), mọi `/api/v1/*/internal/**` gọi được từ ngoài (GĐ3), API analytics chỉ được FE kiểm tra quyền (GĐ5), tag / translation / GitHub chỉ cần quyền vào module (GĐ7, B7).

### Vấn đề còn tồn tại

| # | Mức | Vấn đề | Chi tiết |
|---|---|---|---|
| B2 | **Cao** | `POST /contents/bulk` chỉ cần `knowledge:manage_content` cho mọi action → người không có `delete_content` / `publish_articles` vẫn xoá / publish được bằng cách gọi API trực tiếp (FE chỉ ẩn nút). | Mục 1.5 |
| B3 | Trung bình | Archive là một chiều: bài archived không sửa / publish / restore được, chỉ còn cách xoá. | Mục 1.5 |
| B6 | Thấp | Tạo translation không chặn locale trùng (kể cả trùng bài gốc). | Mục 1.5 |
| B8 | Thấp, chưa xác minh | Xoá source khi đang sync có thể để lại bài trỏ tới source đã xoá. | Mục 1.5 |
| — | Lưu ý vận hành | Rate limit Help Center lấy IP là phần tử **cuối** của `X-Forwarded-For` (gateway nối vào). Đặt thêm reverse proxy trước gateway thì phải sửa `ClientIp`. Bộ đếm rate limit và lượt xem nằm trong bộ nhớ từng instance (mất tối đa ~1 phút lượt xem nếu instance chết). | GĐ6 |
| — | Chưa kiểm chứng | Mọi giai đoạn mới có unit test; **chưa chạy đầu-cuối** trên Docker (migration V9/V10, Mongo, embedding thật, giao diện). | GĐ9 |

### Các giai đoạn cần làm tiếp

**GĐ8 — Sửa các lỗi còn lại của Content (cần chốt trước khi làm)**
- [ ] B2: tách bulk theo action trên URL (`POST /contents/bulk/{action}`), gateway thêm rule riêng cho từng action (`publish` → `publish_articles`, `delete` → `delete_content`, `archive` → `publish_articles`, `move` / `set-*` → `draft_articles`); FE `bulkAction` đổi đường dẫn; test registry + service.
- [ ] B3: thêm `POST /contents/{id}/unarchive` (ARCHIVED → DRAFT, lưu version, cần `publish_articles`); nút "Restore to draft" trong editor cho bài archived.
- [ ] B6: `createTranslation` trả 409 khi locale đã có trong nhóm (hoặc trùng bài gốc); FE lọc locale đã dùng.

**GĐ9 — Kiểm thử đầu-cuối bằng Docker**
- [ ] Chạy migration `V9__gap_suggestion_question_count.sql` và `V10__help_center_views_and_feedback.sql` trên Postgres thật; kiểm tra upsert `ON CONFLICT` cộng dồn lượt xem (H2 không chạy được câu này nên chưa có test).
- [ ] Gap: handoff → nhân viên trả lời → Run detection → gợi ý hiện trên UI (tạm hạ `REPLY_GRACE` khi test); khoá Mongo (`gap_detection_locks`) với nhiều lần chạy đồng thời; gateway chuyển `X-User-Id` sang ai-service; hiệu chỉnh `GAP_CLUSTER_SIMILARITY_THRESHOLD` (0.85) với model embedding thật.
- [ ] Help Center: tìm kiếm (cả tiếng Việt có dấu), xem bài → sau ~1 phút lượt xem hiện ở Analytics › Help Center, 👍/👎 đổi phiếu, bấm liên tục → 429.
- [ ] Content & Sources (GĐ7 mới rà bằng đọc code): tạo / sửa / publish / archive / restore version / translation / tag / bulk / saved view / delete; crawl, PDF, GitHub gồm sync lại và xoá; xác minh B8.
- [ ] Giao diện: Gap suggestions, sidebar badge, Analytics (cả tab Help Center), AI Agent với người không có `knowledge:view_analytics`, Help Center public, nút Delete / Restore trong editor.

**GĐ10 — Nợ kỹ thuật có từ trước**
- [ ] Test `@DataJpaTest` của knowledge-service hỏng vì Flyway chạy `V1__baseline.sql` (Postgres) trên H2 — đang phải chạy với `-Dspring.flyway.enabled=false`; nên tắt Flyway trong `application-test.properties`.
- [ ] 35 test lỗi sẵn trên HEAD (thiếu bean `PlanEntitlementGuard` / `MediaMirrorService` trong context test): `HelpCenterSettingsControllerTest`, `ContentChildrenLinkTest`, `KnowledgeContentTranslationTest`, `KnowledgeSourceFolderLinkTest`, `SourceSyncRunServiceLinkTest`.
- [ ] `ai-service/tests/unit/test_orchestrator.py` treo khi không có Mongo (không mock `analytics_store.record_citation`).
- [ ] Chưa có test cho kiểm tra folder thuộc tenant trong `KnowledgeContentService.createFromGapSuggestion`.
- [ ] Lỗi ESLint `react-hooks/set-state-in-effect` có sẵn ở `help-center-detail-page.tsx` và `content-versions-panel.tsx`.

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

GĐ7 (2026-11-18) rà bằng đọc code FE ↔ gateway ↔ service (chưa có Docker để chạy thử).

| # | Mức | Vấn đề | Trạng thái |
|---|---|---|---|
| B1 | Cao | Source **auto-publish**: bài import đã archive mà trang gốc đổi → upserter gọi `updateContent` lên bài archived → 409 → trang bị tính lỗi ở **mọi** lần sync. | ✅ Sửa: bỏ qua bài archived (`SourceContentUpserter`), test `SourceContentUpserterArchivedTest` |
| B2 | Cao | `POST /contents/bulk` ở gateway chỉ cần `knowledge:manage_content` cho mọi action → người không có `delete_content` / `publish_articles` vẫn xoá / publish được nếu gọi API trực tiếp (FE chỉ ẩn nút). Gateway không đọc body nên không phân biệt được action. | ⬜ Đề xuất: tách theo action trên URL (`POST /contents/bulk/{action}`) và thêm rule gateway cho từng action |
| B3 | Trung bình | Archive là một chiều: backend chặn sửa / publish / restore bài archived, FE ẩn mọi nút → bài chỉ còn cách xoá. | ⬜ Đề xuất: thêm "Restore to draft" (ARCHIVED → DRAFT, cần `publish_articles`) |
| B4 | Thấp | Tab History hiện nút Restore cho cả người không có `publish_articles` (gateway 403) và bài archived (409). | ✅ Sửa: chỉ hiện khi có quyền và bài chưa archive |
| B5 | Thấp | Thiếu Delete cho một bài (`deleteContent` ở FE không ai gọi). | ✅ Nút Delete trong editor (cần `knowledge:delete_content`); bài import từ source được cảnh báo là sync sau sẽ tạo lại, khuyên Archive |
| B6 | Thấp | Tạo translation không kiểm tra locale trùng (kể cả trùng locale bài gốc), cả FE lẫn BE. | ⬜ Đề xuất: 409 khi locale đã có trong nhóm; FE lọc locale đã dùng |
| B7 | Trung bình | Gateway thiếu rule cho gán / bỏ tag, tạo translation, GitHub callback, ngắt GitHub → chỉ cần quyền vào module Knowledge. | ✅ Sửa: tag + translation cần `draft_articles`, GitHub cần `manage_sources` (khớp FE) |
| B8 | Thấp, chưa xác minh | Xoá source khi đang sync có thể để lại bài trỏ tới source đã xoá (sync ghi sau khi xoá). | ⬜ Kiểm tra khi có Docker |

Ghi chú: xoá bài không xoá số liệu Help Center (GĐ6) của bài đó; tab Help Center hiện dòng "Not live" không tên trong khoảng thời gian còn số liệu — chấp nhận được.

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

Dự kiến ban đầu: mỗi giai đoạn = 1 nhánh / 1 PR. Thực tế: GĐ1–5 làm trên cùng nhánh `feat/knowledge-gap-fixes`, mỗi giai đoạn một commit (xem mục 0).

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

- [x] Bộ lọc khoảng thời gian 7 / 30 / 90 ngày / toàn bộ (`?days=` cho mọi API analytics; lọc `created_at` ngay trong Mongo).
- [x] Tab **Not cited**: bài PUBLISHED đang bật cho Fin hoặc Copilot mà không được trích dẫn trong khoảng thời gian (`GET /knowledge/ai/analytics/uncited-contents`).
- [x] Thẻ tổng quan (`GET /knowledge/ai/analytics/overview`): số turn Fin trả lời xong có citation, số handoff, tỷ lệ handoff = handoff ÷ (trả lời có citation + handoff), số gợi ý Copilot, số gợi ý gap NEW (không theo khoảng thời gian, bấm để sang trang Gap suggestions).
- [x] Copilot ghi citation (D6): `CitationRecord` thêm `source` (FIN | COPILOT, bản ghi cũ = FIN), `turn_id` có thể rỗng; chỉ ghi khi gợi ý đủ tin cậy, lỗi ghi không làm hỏng gợi ý. Bảng citation có cột Fin / Copilot.
- [x] Dòng có unsupported/conflicting > 0 hoặc supported < 50% gắn tag **Needs review**; tên bài là link mở editor (đã có sẵn).
- [x] Gateway: `GET /knowledge/ai/analytics/**` cần `knowledge:view_analytics` (trước chỉ FE kiểm tra). Trang AI Agent cũng gọi content-citations → chỉ gọi khi có quyền để không làm hỏng cả khối dữ liệu.
- [x] Test: `test_knowledge_analytics.py` (7), `test_api_contract.py`, `ActionPermissionRegistryTest` (14); ESLint + tsc sạch.
- Ghi chú: `tests/unit/test_orchestrator.py` treo khi không có Mongo (luồng Fin ghi citation thật, test không mock `analytics_store`) — có từ trước.
- [x] Lượt xem / phản hồi Help Center trên trang Analytics — tab **Help Center** (làm cùng GĐ6).

### Giai đoạn 6 — Help Center: tìm kiếm và phản hồi

- [x] Tìm kiếm phía server: `GET /knowledge/public/{tenantId}/contents?q=` — `LOWER(..) LIKE` trên title + body (body là Markdown), escape `%`/`_`, chỉ bài PUBLIC_ARTICLE + PUBLISHED + bật Help Center; khớp tiêu đề xếp trước rồi bài mới; tối đa 50 kết quả, từ khoá ≥ 2 ký tự; trả kèm `snippet` (đoạn văn quanh chỗ khớp, đã bỏ cú pháp Markdown). FE debounce 300 ms, huỷ request cũ, hiện snippet.
  - Ghi chú: dùng LIKE thay vì `tsvector` của Postgres để chạy được cả trên H2 trong test và không phụ thuộc cấu hình ngôn ngữ (tiếng Việt). Cần nhanh hơn khi rất nhiều bài thì thêm index `pg_trgm` sau.
- [x] Lượt xem: `POST .../contents/{id}/view` → `HelpCenterViewCounter` đếm trong bộ nhớ, mỗi 60 s (`knowledge.help-center.view-flush-ms`) upsert cộng dồn vào `help_center_article_daily_views` (một dòng / bài / ngày UTC); ghi lỗi thì giữ lại số đếm cho lần sau; flush khi tắt service. FE chỉ gọi một lần mỗi bài mỗi phiên (`sessionStorage`).
- [x] 👍/👎 (D7): `POST .../contents/{id}/feedback` `{visitorId, helpful}` → bảng `help_center_article_feedback`, unique (bài, khách); bấm lại thì đổi phiếu. `visitorId` sinh ở trình duyệt, giữ trong `localStorage`.
- [x] Rate limit theo IP (`PublicRequestRateLimiter`, Caffeine có sẵn, cửa sổ cố định, đếm theo từng instance): view 120/phút, feedback 20/10 phút → 429. Bài không còn công khai → 404.
- [x] Analytics: `GET /api/v1/knowledge/analytics/help-center?days=` (knowledge-service; gateway yêu cầu `knowledge:view_analytics`) — lượt xem, 👍, 👎, tỷ lệ theo bài, gồm cả bài chưa có lượt xem và bài đã gỡ còn số liệu. FE: tab **Help Center** trên trang Analytics, tag Needs review khi ≥ 5 phiếu và < 50% hữu ích.
- [x] Test: `HelpCenterSearchRepositoryTest` (4, H2), `KnowledgePublicContentSearchTest` (6), `HelpCenterEngagementServiceTest` (8), `HelpCenterViewCounterTest` (4), `PublicRequestRateLimiterTest` (2), `ActionPermissionRegistryTest` (15); tsc sạch.
- Ghi chú: 35 lỗi ở `HelpCenterSettingsControllerTest`, `ContentChildrenLinkTest`, `KnowledgeContentTranslationTest`, `KnowledgeSourceFolderLinkTest`, `SourceSyncRunServiceLinkTest` có sẵn trên HEAD (thiếu bean `PlanEntitlementGuard` / `MediaMirrorService` trong context test) — không do GĐ6.

### Giai đoạn 7 — Rà soát Content & Sources

- [~] Chạy thử từng luồng: mới rà bằng đọc code (FE ↔ gateway ↔ service), chưa chạy thật — chờ Docker.
- [x] Thêm Delete cho một bài trong editor (B5).
- [x] Ghi lỗi tìm được vào mục 1.5 (B1–B8). Đã sửa B1, B4, B5, B7; B2, B3, B6 chờ chốt cách làm.
- [x] Test: `SourceContentUpserterArchivedTest` (2), `ActionPermissionRegistryTest` (16); tsc sạch.

## 4. Thứ tự đề xuất

1 → 2 → 3 → 4 làm liền nhau vì Gap suggestions hiện không dùng được. 5 và 6 độc lập, làm song song được (6 phải xong trước bước cuối của 5). 7 làm bất cứ lúc nào, nên xen vào giữa để phát hiện lỗi sớm.
