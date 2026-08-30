# Knowledge Hub — Kế hoạch thi công gốc W1 (v1.0)

> **Đây là tài liệu gốc để bám theo khi code.** Nó gộp hai việc vào một đường đi duy nhất: (1) **sửa các lỗi đã tìm được** khi đọc code 2026-08-29, và (2) **tính năng mới — kết nối nguồn website nhiều trang**.
>
> **Quan hệ với tài liệu khác:**
> - `knowledge-w1-web-connector-and-remediation-plan-v0.1.md` — thiết kế gốc của connector v2. Vẫn là nơi tra **chi tiết thiết kế** (luật backfill §4.1, 3 chế độ crawl §4.2, luật lịch sự §4.6, khuôn outbox §6). Tài liệu này **không chép lại**, chỉ trỏ tới.
> - `knowledge-w1-web-connector-and-remediation-plan-v0.2.md` — **đánh giá** v0.1 + lý do đổi thứ tự. Nơi tra **vì sao** làm theo thứ tự này.
> - **Tài liệu này** — **làm gì, theo thứ tự nào, và làm sao biết đã xong**.
>
> Mọi số dòng trích từ code tại 2026-08-29, đã tự kiểm chứng.

---

## 0. Cách dùng tài liệu này

8 giai đoạn, ký hiệu **A → H**. Mỗi giai đoạn có:

- **Mục tiêu** — một câu, nói rõ sau giai đoạn này hệ thống làm được gì mà trước đó không làm được.
- **Việc** — bảng các task, mỗi task ghi rõ file phải sửa.
- **Xác nhận** — các bước kiểm tra **cụ thể, chạy được**. Không phải "test kỹ", mà là lệnh gõ được và thứ phải nhìn thấy.
- **Cổng** — điều kiện để đi tiếp. **Không đạt cổng thì không sang giai đoạn sau**, quay lại sửa trong chính giai đoạn đó.
- **Đường lùi** — cách quay về trạng thái trước nếu giai đoạn hỏng.

**Nguyên tắc xuyên suốt — 1 giai đoạn = 1 nhánh git = 1 PR.** Đặt tên `feat/knowledge-w1-<chữ cái>`, ví dụ `feat/knowledge-w1-a-chunker`. Cổng không đạt thì không merge.

**Về kiểm thử frontend:** trần kiểm chứng tự động của các giai đoạn frontend là **build + lint pass**. Việc bấm thử trên UI thật là của bạn — mọi cổng frontend đều ghi rõ phần nào máy xác nhận được và phần nào bạn phải tự nhìn.

### Bảng đường đi tổng quát

| GĐ | Tên | Loại | Phụ thuộc | Ước lượng |
|---|---|---|---|---|
| **A** | Chất lượng chunk (`ai-service`) | sửa lỗi | — (bắt đầu ngay) | 1–2 ngày |
| **B** | Trích xuất HTML sạch | sửa lỗi | A | 0,5–1 ngày |
| **C** | Dọn nợ nền | sửa lỗi | — (song song được với A/B) | 2–3 ngày |
| **D** | Crawl nhiều trang | tính năng | A, B, C1, C6 | 3–4 ngày |
| **E** | Frontend cho nguồn website | tính năng | D | 2–3 ngày |
| **F** | Outbox — không mất event | sửa lỗi | — (chỉ bắt buộc trước G) | 1 ngày |
| **DEC-1** | **Điểm quyết định: có làm G không?** | quyết định | D chạy thật ≥ 3 ngày | 30 phút |
| **G** | Tự động publish nội dung crawl | **tuỳ chọn** | DEC-1 = "có", + D, F, C6 | 1 ngày |
| **H** | Auto-sync theo lịch | tính năng | DEC-1 (xem §DEC-1 về giá trị của H khi bỏ G) | 1 ngày |

> **G không phải giai đoạn mặc định phải làm.** Nó là giai đoạn duy nhất trong kế hoạch này đưa nội dung web công khai đi thẳng vào câu trả lời cho khách hàng mà không ai đọc trước. Sau khi đạt cổng D, **dừng lại dùng thật vài ngày rồi mới quyết** — tiêu chí ở §DEC-1.

---

## Giai đoạn A — Chất lượng chunk

> **Lỗi đang sửa:** `chunker.py` chỉ biết cắt, không bao giờ gộp → heading thành chunk 21 ký tự, chunk không có ngữ cảnh mục, không overlap, bảng/khối code bị xé. Chi tiết đầy đủ ở `…-plan-v0.2.md §3`.
>
> **Vì sao làm đầu tiên:** mọi nội dung — viết tay, PDF, và sau này là 200 trang crawl — đều đi qua đúng hàm này. Sửa crawler trước khi sửa nó chỉ là nhân lỗi lên 200 lần, và mỗi lần nhân bản tốn tiền embedding thật.
>
> **Không có giai đoạn chuẩn bị riêng trước A.** Lưu lượng thật của `ai-service` hiện gần như bằng không, nên không có mốc "trước khi sửa" nào đáng để tốn công dựng (không traffic thật để bảo vệ, không câu hỏi khách hàng thật để so sánh trước/sau). Phần công sức đó dồn thẳng vào A: A4 dưới đây tự chụp 1 con số ngay trước khi resync, đủ để phát hiện luật gộp chạy sai — không cần một giai đoạn riêng cho việc đó.

**Mục tiêu:** một bài Markdown bất kỳ cho ra các chunk có kích thước hợp lý, mang theo ngữ cảnh tiêu đề, không xé giữa bảng/khối code.

### Việc

| # | Việc | File |
|---|---|---|
| **A1** | Viết lại `chunk_text()` theo đặc tả bên dưới. **Giữ nguyên chữ ký hàm** để `build_chunks()` và 2 caller (`seed.py`, `knowledge_sync.py`) không phải đổi | `ai-service/app/ingestion/chunker.py` |
| **A2** | Thêm `title` vào `KBChunk` + `_chunk_payload()`; `knowledge_sync.handle_content_changed()` truyền `data["title"]` xuống. **Bắt buộc kèm:** thêm `title` vào `touchesIndex` bên Java, nếu không sửa tiêu đề sẽ không đồng bộ lại chỉ mục | `ai-service/app/schemas/entities.py`, `app/ingestion/seed.py`, `app/ingestion/knowledge_sync.py`, `knowledge-service/…/KnowledgeContentService.java:129-134,149-151` |
| **A3** | `ingest_chunks()` hiện gọi embedding **tuần tự từng chunk** (`seed.py:87`), 50 trang × 10 chunk = 500 lời gọi nối đuôi. Đổi thành `asyncio.gather` + `asyncio.Semaphore(5)`, và gom OpenSearch thành 1 lần `_bulk` thay vì `index_chunk` từng cái | `ai-service/app/ingestion/seed.py`, `app/clients/opensearch.py` |
| **A4** | Trước khi resync: `curl -s http://localhost:6333/collections/kb_chunks \| jq .result.points_count` — ghi lại con số này (chỉ cần nhớ, không cần file riêng). Sau đó nạp lại toàn bộ chỉ mục: `curl -X POST "http://localhost:8090/internal/jobs/knowledge-resync?tenantId=<id>"` — endpoint đã có sẵn (`app/main.py:150`), không viết mới | — |

### Đặc tả `chunker.py` v0.2

1. **Cắt theo cấu trúc Markdown trước, đoạn sau.** Nhận biết heading `^#{1,6} `. Khối rào ba backtick và khối bảng `|…|` là **nguyên khối, không bao giờ cắt vào trong** — kể cả khi bên trong có dòng trống.
2. **Gộp có sàn.** Thêm `min_chars=300`, `target_chars=900`. Gộp các đoạn liên tiếp **trong cùng một mục** cho tới khi chạm `target_chars`. **Không bao giờ phát ra chunk < `min_chars`** trừ khi đó là toàn bộ tài liệu. Đây là thứ chữa lỗi gốc — hôm nay hàm chỉ có nhánh cắt (`_split_oversized`), không có nhánh gộp.
3. **Tiền tố đường dẫn tiêu đề.** Mỗi chunk mở đầu bằng `# A > ## B` của mục chứa nó rồi mới tới nội dung. **Embed cả tiền tố** — đó là toàn bộ mục đích. Lưu nguyên chuỗi đó vào `content`.
4. **Overlap ~100 ký tự** (1 câu trọn vẹn) giữa 2 chunk liền kề trong cùng mục. **Không** overlap qua ranh giới heading.
5. **Giữ nguyên `_SENTENCE_BOUNDARY_RE`** (`chunker.py:24-26`) làm nhánh dự phòng cho đoạn dài. Nhận xét về `490.000đ` trong đó là đúng và có giá trị — không đụng vào.
6. `target_chars` phải tính **sau khi trừ độ dài tiền tố**, không phải trước. Heading dài mà tính trước thì phần nội dung thật bị ép nhỏ lại.

### Xác nhận

1. **Unit test `chunk_text()`** (`ai-service/tests/`) — 6 ca, mỗi ca 1 khẳng định:
   - Bài có heading + 2 đoạn ngắn → **không** có chunk nào chỉ chứa dòng heading.
   - Mọi chunk trả về đều `len >= min_chars`, **trừ** khi cả tài liệu ngắn hơn thế.
   - Mọi chunk bắt đầu bằng tiền tố `#`.
   - Khối rào ba backtick có dòng trống bên trong → nằm gọn trong 1 chunk, số dấu rào trong chunk đó là số chẵn.
   - Bảng Markdown 5 dòng → không bị cắt giữa bảng.
   - `chunk_text("")` và `chunk_text("một câu.")` không nổ.
2. **Đối chiếu bằng mắt (trọng tâm của giai đoạn này):** lấy ít nhất 2 bài viết tay thật khác nhau — một bài ngắn nhiều heading, một bài dài có bảng/khối code — in ra `[(i, len(c), c[:80]) for i, c in enumerate(chunk_text(body))]` cho từng bài. Đọc từng dòng: không còn chunk < 300 ký tự, không còn chunk nào là dòng tiêu đề trần, không có khối code/bảng nào bị cắt đôi. Vì không có traffic thật để dựa vào, đây là bước xác nhận đáng tin nhất của cả giai đoạn — không được làm qua loa.
3. **Số point giảm sau khi gộp:** so con số đã ghi ở A4 (trước resync) với `curl -s http://localhost:6333/collections/kb_chunks | jq .result.points_count` sau resync — phải **nhỏ hơn** (vì đã gộp) nhưng **lớn hơn 0**. Tăng vọt = luật gộp không chạy; bằng 0 = resync hỏng.
4. **Không còn chunk mồ côi:** số point Qdrant và số doc OpenSearch (`curl -s http://localhost:9200/kb_chunks/_count | jq .count`) phải **bằng nhau**.
5. **Smoke test qua Fin:** hỏi Fin 3-5 câu bất kỳ mà KB hiện có nội dung để trả lời, đọc câu trả lời và tự đánh giá có hợp lý không (không cần file so sánh — chỉ cần câu trả lời trích đúng nội dung, không lẫn menu/rác, không cụt ý). Mục đích là bắt lỗi rõ ràng, không phải đo hồi quy chính xác.
6. **Đo A3:** ghi lại thời gian resync trước và sau A3 — phải giảm rõ rệt, không phải "chắc là nhanh hơn".

### Cổng A

- 6/6 unit test xanh.
- Số point Qdrant = số doc OpenSearch, và nhỏ hơn con số trước resync nhưng > 0.
- **Đọc chunk bằng mắt (xác nhận 2) không còn chunk vụn/mất ngữ cảnh, và smoke test (xác nhận 5) không phát hiện câu trả lời lẫn rác.** Đây là cổng nghiêm nhất của cả kế hoạch dù không có baseline để so: nếu chunk mới tệ, mọi thứ xây phía sau đều đứng trên nền xấu hơn hiện tại — không đi tiếp cho tới khi sửa `chunker.py`.

### Đường lùi

Revert nhánh + chạy lại `knowledge-resync`. Chỉ mục dựng lại được hoàn toàn từ Postgres — `knowledge_contents.body` là nguồn sự thật, Qdrant/OpenSearch chỉ là bản dẫn xuất. Không có dữ liệu nào mất được ở giai đoạn này.

### Đã thi công (2026-08-29) — 2 phát hiện phụ ngoài phạm vi A1-A4

Lúc chạy A4 thật trên stack sống (Docker), phát hiện 2 vấn đề không nằm trong kế hoạch gốc:

1. **Đã sửa — `seed.py::seed_document()` không xoá chunk cũ trước khi nạp lại.** Khác `knowledge_sync.py::handle_content_changed()` (đã xoá-trước-nạp-lại đúng từ đầu, có hẳn docstring giải thích lý do), `seed_document()` chỉ upsert. Khi hình dạng chunker đổi (như A1 vừa làm), số chunk mỗi bài giảm (5→2 cho mỗi bài demo) nhưng chunk dư từ lần chạy trước không bị xoá — mồ côi, vẫn retrievable được. Xác nhận thật: reset sạch `kb_chunks` rồi seed lại ra đúng 6 điểm (2/bài × 3 bài), khớp Qdrant=OpenSearch; seed lại lần 2 vẫn giữ nguyên 6, không tăng. Đã thêm 2 dòng `delete_by_document()` (Qdrant + OpenSearch) vào đầu `seed_document()`, đúng khuôn đã có ở `handle_content_changed()`. Chỉ ảnh hưởng đường demo/dev (`scripts/seed_kb.py`) — content khách hàng thật luôn đi qua `handle_content_changed()`, không đụng tới hàm này bao giờ.
2. **Không sửa, không phải bug.** Tenant test `b0test-1787269772` trong DB dev có `tenant_id` không phải UUID → `UUID(event.tenant_id)` trong `handle_content_changed()` ném lỗi "badly formed hexadecimal UUID string" cho 2 content của tenant đó khi resync. Tenant thật trong hệ thống luôn là UUID (sinh bởi workspace-service) — đây là dữ liệu test rác để lại, không phải ca có thể xảy ra ở production. Không nới lỏng `UUID()` để chiều theo nó. Nếu muốn dọn thì xoá row đó khỏi DB (dọn dữ liệu), không phải sửa code.

---

## Giai đoạn B — Trích xuất HTML sạch

> **Lỗi đang sửa (N3):** `KnowledgeSourceService.java:91` dùng `doc.body().text()` → trả về **một chuỗi duy nhất không có ký tự xuống dòng nào**, kèm menu/breadcrumb/footer/banner cookie trộn vào đầu. Chi tiết `…-plan-v0.2.md §3.3`.

**Mục tiêu:** một URL `SINGLE_PAGE` cho ra Markdown sạch, có cấu trúc — **chưa có crawler, vẫn đúng 1 trang.**

### Việc

| # | Việc | File |
|---|---|---|
| **B1** | `HtmlContentExtractor` — 3 bước: (a) chọn vùng nội dung theo thứ tự `main`, `article`, `[role=main]`, `#content`, `.content`, `.markdown-body`, fallback `body`; (b) `select("script,style,nav,footer,header,aside,form,noscript,iframe,svg,button").remove()`; (c) sinh Markdown: `h1..h6`→`#`…`######`, `p`→đoạn cách nhau 1 dòng trống, `li`→`- `, `pre/code`→khối rào, `a`→`[text](href)` với `abs:href`, `table`→giữ text từng hàng | `knowledge-service/…/service/HtmlContentExtractor.java` (mới) |
| **B2** | Thay `body = doc.body().text()` bằng `body = HtmlContentExtractor.toMarkdown(doc)` | `KnowledgeSourceService.java:91` |

Không thêm dependency — Jsoup đã có trong `pom.xml`. Quyết định này giữ nguyên từ `…-plan-v0.1.md §3` #5.

### Xác nhận

1. Unit test `HtmlContentExtractor` với 3 file HTML mẫu đặt trong `src/test/resources/`: một trang có `<main>`, một trang chỉ có `<body>`, một trang có `<nav>` + `<footer>` dày.
   - Kết quả **chứa** `\n\n` (điều kiện tiên quyết để giai đoạn A hoạt động).
   - Kết quả **không chứa** text của `<nav>`/`<footer>` trong file mẫu.
   - Link tương đối `/docs/x` ra thành URL tuyệt đối.
2. **Nối đầu-cuối với A:** tạo 1 source `WEBSITE_CRAWL` trỏ vào 1 trang docs thật → `POST /sources/{id}/sync` → mở content vừa tạo, `body` phải đọc được như Markdown (có `#`, có dòng trống), **không phải một khối chữ liền**.
3. Publish content đó, bật Fin, chờ index → đổ chunk của nó ra và đọc: chunk 0 **không được** là menu/breadcrumb.

### Cổng B

- Test B1 xanh.
- Sync 1 trang thật ra Markdown đọc được, và chunk 0 của nó là nội dung thật chứ không phải điều hướng.

### Đường lùi

Đổi 1 dòng `KnowledgeSourceService.java:91` về `doc.body().text()`. Content đã sync ra sai thì xoá tay rồi sync lại.

### Đã thi công (2026-08-29)

- 6 unit test (không phải 3 như đề bài tối thiểu — thêm ca kiểm bảng, code block, và ca `<div>` bọc lẫn text-tự-do-quanh-`<a>` mà lúc code phát hiện dễ mất nếu đệ quy sai). `mvn -o test` (module trước đó **chưa hề có `src/test`** — không có test dependency, không có test nào — đây là test Java đầu tiên của `knowledge-service`).
- Xác nhận #2/#3 chạy thật trên Docker: tạo source `WEBSITE_CRAWL` trỏ `developer.mozilla.org/.../table` (trang thật, nhiều heading/code/bảng/link) → sync → `body` ra Markdown sạch 52KB, có `#`/`##`, có dòng trống, bảng ra đúng `| ô | ô |`, không lẫn 1 chữ nào của sidebar/nav/footer MDN (kiểm tường minh 7 cụm chữ đặc trưng của khung trang MDN — "Skip to main content", "In this article"... — không cụm nào xuất hiện).
- Publish + bật Fin → event tới `ai-service` qua RabbitMQ đúng, nhưng **`embed_text()` bị Gemini free-tier chặn 429** (đã dùng hết quota trong ngày từ các lần đo A3/A4 sớm hơn) — giới hạn ngoài, không phải lỗi code, đã ghi rõ ngay trong `llm_gateway.py`. Vòng qua bằng cách gọi thẳng `chunker.chunk_text()` cục bộ (không cần API) trên `body` vừa fetch được: 98 chunk, chunk 0 là đoạn mở đầu bài viết thật, không phải điều hướng — đúng yêu cầu Cổng B.
- Dọn sạch source/content test sau khi xong (không để lại rác trong DB dev).

---

## Giai đoạn C — Dọn nợ nền

> **Lỗi đang sửa:** N7, N8, N10, N11, N12 + payload nặng (`body` bị kéo về trong mọi list/search).
>
> **Chạy song song được với A/B** — không đụng file nào của hai giai đoạn đó. **C1 và C6 là điều kiện cần của D và G**, làm sớm.

**Mục tiêu:** trang Sources dùng được tử tế **ngay cả trước khi có crawler**, và có đường lùi khi nội dung bị ghi đè sai.

### Việc

| # | Việc | Nợ | File chính |
|---|---|---|---|
| **C1** | `ContentSummaryResponse` — bản rút gọn **không có `body`**, dùng cho `listContent()`/`searchContent()`. `getContent()` giữ nguyên `ContentResponse` đầy đủ. Sửa kèm frontend | `KnowledgeContentService.java:99,292`, `dto/response/`, `KnowledgeMapper`, FE `services/knowledge-content.service.ts`, `content-table.tsx` |
| **C2** | `PATCH /sources/{id}` — cho sửa `name`, `config`, `folderId`. **Không** cho đổi `contentType` (nhất quán với luật `type` của content không đổi được sau khi tạo) | N7 | `KnowledgeSourceController`, `KnowledgeSourceService`, `UpdateSourceRequest` (mới) |
| **C3** | `DELETE /sources/{id}?deleteContents=true\|false`. `false` (mặc định) = hành vi hiện tại nhưng response trả `orphanedContentCount`. `true` = gọi `deleteContent()` **qua service** cho từng content (để tự bắn event → tự xoá khỏi index) + xoá file S3 qua Feign | N8 | `KnowledgeSourceService.java:68-71`, `client/StorageServiceClient` (mới, theo khuôn `client/TaxonomyServiceClient.java`) |
| **C4** | Thêm param + nhánh `reviewStatus` vào `buildSearchSpec()` | N12 | `KnowledgeContentService.java:292,310` |
| **C5** | Bulk `SET_HELPCENTER_ENABLED` — đi qua `updateContent()` để B1.2 tự enforce ma trận `PUBLIC_ARTICLE` | N11 | `BulkActionType.java`, `KnowledgeContentBulkService` |
| **C6** | `POST /contents/{id}/versions/{versionId}/restore` — ghi đè `title`/`body` từ snapshot, tạo version mới `triggerType=RESTORE` | N10 | `KnowledgeContentService`, `KnowledgeContentController`, `VersionTrigger` |

### Hai bẫy của C6

1. **`VersionTrigger` là enum ĐANG CÓ DỮ LIỆU.** Hibernate sinh CHECK constraint và `ddl-auto=update` **không** tự cập nhật nó. Phải chạy tay trước khi deploy:
   ```sql
   ALTER TABLE knowledge_content_versions DROP CONSTRAINT <tên_check_constraint>;
   ALTER TABLE knowledge_content_versions ADD CONSTRAINT <tên> CHECK (trigger_type IN ('EDIT','PUBLISH','RESTORE'));
   ```
   Tra tên thật: `\d+ knowledge_content_versions` trong `psql`. Quên bước này thì code Java đúng hoàn toàn nhưng restore lỗi ở tầng DB.
2. **Snapshot được ghi SAU khi mutate, không phải trước.** `KnowledgeContentService.java:195-208`: `contentRepository.save(content)` chạy ở dòng 195, `bodySnapshot(saved.getBody())` mới chụp ở dòng 203. Nên danh sách version là chuỗi **trạng thái sau mỗi lần sửa**. Muốn "quay về bản trước đó" phải lấy **phần tử thứ 2** của `findByContentIdOrderByCreatedAtDesc`, không phải phần tử đầu. Làm sai chỗ này thì nút Restore khôi phục về đúng cái đang hiển thị và trông như không có tác dụng gì.

### Xác nhận

| Task | Cách xác nhận |
|---|---|
| C1 | `curl` `/contents/search` → response **không có** field `body`. `curl` `/contents/{id}` → **có** `body`. FE `npm run build` + `npm run lint` xanh |
| C2 | `PATCH` đổi `name` → `GET` thấy tên mới. `PATCH` gửi kèm `contentType` → phải bị **bỏ qua hoặc 400**, không được âm thầm đổi |
| C3 | Tạo source → sync ra 1 content → `DELETE ?deleteContents=false` → content còn, response có `orphanedContentCount: 1`. Làm lại với `=true` → content mất **và** point tương ứng biến khỏi Qdrant (`points/scroll` lọc `document_id`) |
| C4 | `/contents/search?reviewStatus=PENDING_REVIEW` trả đúng tập con, tổng số nhỏ hơn khi không lọc |
| C5 | Bulk 3 content trong đó 1 cái là `SNIPPET` → 2 thành công, **1 lỗi lẻ**, cả lô không bị chặn |
| C6 | Sửa bài 3 lần (v1→v2→v3) → gọi restore về v1 → `body` đúng nội dung v1 **và** danh sách version có thêm 1 dòng `RESTORE`. Nếu bài đang `PUBLISHED`: kiểm tra chunk trong Qdrant cũng đổi theo |

### Cổng C

- 6/6 task xác nhận đạt.
- **`ALTER TABLE` của C6 đã chạy thật trên DB dev** — không phải "đã viết vào doc".
- `npm run build` frontend xanh. **Bạn tự kiểm trên UI**: bảng content còn hiển thị đúng sau khi bỏ `body` khỏi response (C1 là thay đổi có thể làm vỡ chỗ nào đó đang đọc `row.body`).

### Đường lùi

C1 là task rủi ro nhất vì đụng cả hai đầu — revert cả FE và BE cùng lúc, không revert lẻ một bên. C6 revert code thì CHECK constraint dư giá trị `RESTORE` là vô hại, để nguyên.

### Đã thi công (2026-08-29)

- **`ALTER TABLE` của C6 đã chạy thật** trên DB dev (`knowledge_content_versions_trigger_type_check` — xác nhận lại bằng `\d+` sau khi chạy, giá trị `RESTORE` đã có trong constraint).
- Cả 6 task xác nhận **chạy thật trên container sống** (rebuild + restart `knowledge-service`), không chỉ đọc code:
  - C1: `/contents/search` không có `body`, `/contents/{id}` có `body` đầy đủ.
  - C2: `PATCH` đổi tên thành công; gửi kèm `contentType` bị bỏ qua hoàn toàn (DTO không có field đó).
  - C3: `deleteContents=false` → content còn, `orphanedContentCount:1`; `deleteContents=true` → content mất **và** point biến khỏi Qdrant (đã publish + bật Fin trước khi xoá để phép thử có ý nghĩa: 1 điểm → 0 điểm).
  - C4: `reviewStatus=NONE` lọc đúng tập con.
  - C5: bulk 3 content (2 `PUBLIC_ARTICLE` + 1 `SNIPPET`) → 2 succeeded, đúng 1 failed với lý do rõ ràng, không chặn cả lô.
  - C6: sửa 3 lần → 3 version; restore về bản đầu (`PUBLISH` snapshot) → `body` đúng, có thêm 1 dòng `RESTORE`; với content đã `PUBLISHED` + bật Fin, chunk trong Qdrant **đổi nội dung theo** sau restore (đã đo trực tiếp payload, không suy đoán).
  - Frontend: `npm run build` xanh (27/27 route). `npm run lint` có 156 vấn đề nhưng toàn bộ **thuộc file không đụng tới** (đối chiếu `git diff` xác nhận 2 file duy nhất tôi sửa — `knowledge-page.tsx`, `content-table.tsx` — không phát sinh lỗi mới).
- Dọn sạch toàn bộ dữ liệu test (tenant ngẫu nhiên, content, source, point Qdrant/OpenSearch mồ côi do xoá thẳng qua DB) sau khi xác nhận xong.
- Phát hiện phụ: `.next/dev/` của frontend ở trạng thái hỏng từ trước (file `routes.d.ts` sinh lỗi cú pháp) — không liên quan gì tới thay đổi của tôi, đã xoá `.next` để build lại sạch.

---

## Giai đoạn D — Crawl nhiều trang

> **Tính năng chính.** Thiết kế chi tiết ở `…-plan-v0.1.md §4.1–§4.6` — **đọc §4.1 và §4.6 trước khi code**, tài liệu này không chép lại.
>
> **Phụ thuộc:** A (chunk tốt), B (Markdown sạch), C1 (`body` khỏi list — không có thì bảng content 20 dòng kéo về 20 trang web), C6 (có đường lùi).

**Mục tiêu:** 1 nguồn website → N `KnowledgeContent`, mỗi trang một bài, chạy nền, xem được tiến độ.

### Việc

| # | Việc | Ghi chú |
|---|---|---|
| **D1** | Schema: 2 cột `external_ref` (String, nullable) + `external_hash` (String(64), nullable) trên `knowledge_contents`; unique index **tạo tay bằng psql**; repository đổi `Optional findByTenantIdAndSourceId` → `List` + thêm `findByTenantIdAndSourceIdAndExternalRef` | **Luật backfill dữ liệu cũ ở §4.1 v0.1 là bắt buộc**, không phải tuỳ chọn |
| **D2** | `UrlNormalizer` — bỏ fragment, hạ host về chữ thường, bỏ `/` cuối, bỏ `utm_*`/`fbclid`/`gclid`, bỏ đuôi không phải HTML | |
| **D3** | `SitemapReader` — `robots.txt` → dòng `Sitemap:` → fallback `/sitemap.xml`, parse `<loc>`, đệ quy sitemap index tối đa 3 cấp | Jsoup parse XML được, không thêm thư viện |
| **D4** | `WebCrawler` — BFS cùng host theo `maxDepth`/`maxPages`. **Trần cứng `maxPages ≤ 200`, `maxDepth ≤ 5`**, vượt thì `400` chứ không âm thầm cắt. Tôn trọng `robots.txt`, nhịp **≥1 giây/request cùng host**, UA `NexusHubBot/1.0 (+https://<domain>/bot)`, xử lý `429`/`Retry-After`, timeout 20s | **Mọi request đi qua `fetchBytesSafely()` có sẵn** (`KnowledgeSourceService.java:167-190`) — hàm này validate SSRF ở **từng hop redirect**. Không viết đường fetch thứ hai |
| **D5** | Entity `SourceSyncRun` + repository + enum `PENDING/RUNNING/SUCCEEDED/PARTIAL/FAILED` | Enum **mới trên bảng mới** → không đụng CHECK constraint cũ |
| **D6** | `syncSource()` viết lại: trả `202` + `runId`, `@Async` với executor riêng (`corePoolSize=2`, `queueCapacity=20`), upsert từng trang, so `external_hash` để bỏ qua trang không đổi, đếm số liệu, `pruneMissing` mặc định tắt | **`@Async` + `@Transactional`**: hàm `@Transactional` phải ở **bean khác** được gọi vào, không ở chính hàm `@Async`. Cùng bẫy self-invocation đã giải bằng `KnowledgeContentBulkService` |
| **D7** | `GET /sources/{id}/runs?limit=10` và `GET /sources/{id}/runs/{runId}` | |
| **D8** | Thêm `external_ref` vào chunk payload (nối tiếp A2) → citation của Fin trỏ được về URL trang gốc | Đây là **lý do chính** v0.1 chọn mô hình 1 trang = 1 content; không làm D8 thì lợi ích đó không tồn tại |

### Xác nhận

1. **D1 backfill — kiểm trước khi làm gì khác.** Lấy 1 source **đã có content từ trước** (không phải source mới tạo), sync lại:
   ```sql
   SELECT source_id, count(*) FROM knowledge_contents WHERE source_id IS NOT NULL GROUP BY source_id;
   ```
   Số trước và sau phải **giống nhau** cho source cũ đó. Tăng gấp đôi = luật backfill sai → **dừng ngay**, đây là rủi ro #1 của v0.1.
2. **D2** unit test: `https://A.com/x/?utm_source=b#top` và `https://a.com/x` chuẩn hoá ra cùng một chuỗi.
3. **D3** trên 1 site thật có sitemap: số URL đọc được > 1 và mọi URL cùng host.
4. **D4 — lịch sự với web.** Bật log mỗi request kèm timestamp, crawl 10 trang, kiểm khoảng cách 2 request liên tiếp **≥ 1000ms**. Đây là thứ dễ bị bỏ qua nhất và là cách nhanh nhất để bị chặn IP.
5. **D4 — SSRF vẫn kín.** Tạo source trỏ vào `http://localhost:5432` và vào một URL công khai redirect về IP nội bộ → **cả hai phải bị chặn**. Crawler đi đường fetch riêng là lỗ hổng, test này bắt được.
6. **D6 — đường dài.** Crawl một site docs thật 30–50 trang:
   - `POST /sync` trả **`202` ngay**, không treo.
   - `GET /runs/{runId}` thấy `RUNNING` rồi `SUCCEEDED`, số liệu cộng lại đúng: `found = created + updated + unchanged + skipped + failed`.
   - `SELECT count(*) FROM knowledge_contents WHERE source_id = '<id>'` ≈ số trang crawl được.
   - **Chạy `POST /sync` lần thứ hai ngay:** lần này `pages_unchanged` phải ≈ tổng số trang, `created`/`updated` ≈ 0. Đây là bằng chứng `external_hash` chạy đúng — và là thứ khiến auto-sync (giai đoạn H) khả thi về chi phí.
   - Gọi `POST /sync` khi đang `RUNNING` → **`409`**.
7. **D8:** publish 1 trang crawl, chờ index, đọc payload point trong Qdrant → có `external_ref` đúng URL trang đó.

### Cổng D

- **Không nhân đôi content ở source cũ** (kiểm chứng 1).
- Sync lần 2 ra gần như toàn bộ `unchanged` (kiểm chứng 6).
- Nhịp ≥1s/request và **cả 2 ca SSRF đều bị chặn**.
- Crawl 50 trang không làm treo request thường nào của `knowledge-service`.

Đạt cổng D là **mốc "dùng được thật"**: crawl 50 trang → 50 `DRAFT` → dùng bulk `PUBLISH` + `SET_FIN_ENABLED` đã có sẵn là 1 thao tác, không phải 50. **Dừng ở đây, dùng thật ít nhất 3 ngày, rồi sang §DEC-1.**

### Đường lùi

`DELETE /sources/{id}?deleteContents=true` (đã có từ C3) dọn sạch một lần crawl hỏng. Cột `external_ref`/`external_hash` nullable nên revert code không làm vỡ bản ghi cũ.

### Đã thi công (2026-08-29)

**Kiến trúc thực tế** (khác đôi chút so với mô tả D6 trong bảng, ghi lại để đọc code không bỡ ngỡ): `KnowledgeSourceService` chỉ còn CRUD + `startSync()`. Phần crawl chuyển hẳn sang `service/crawl/` (`UrlNormalizer`, `RobotsTxt`, `SitemapReader`, `WebCrawler`, `CrawlConfig`, `SafeHttpFetcher`) + 3 bean mới ở tầng service (`SourceSyncRunner` chạy `@Async`, `SourceSyncRunService` giữ vòng đời run, `SourceContentUpserter` upsert từng trang). Chia bean theo đúng ràng buộc đã cảnh báo: **method `@Async` không được `@Transactional`**, và `SourceSyncRunner` cố ý KHÔNG phụ thuộc `KnowledgeSourceService` (chiều ngược lại) để không tạo phụ thuộc vòng.

`fetchBytesSafely()` được **tách ra** thành `SafeHttpFetcher` chứ không nhân bản — đúng yêu cầu "không viết đường fetch thứ hai". Phần lịch sự (`User-Agent`, nhịp 1s/host, `Retry-After`, timeout 20s) nằm luôn trong đó, nên không có đường nào ra Internet mà bỏ qua được.

**Migration đã chạy thật trên DB dev:** `CREATE UNIQUE INDEX CONCURRENTLY idx_kcontent_source_ref` (xác nhận lại bằng `\d knowledge_contents`). Bảng `source_sync_runs` + enum `SourceSyncRunStatus` do Hibernate tự tạo kèm CHECK constraint đầy đủ — đúng như §3 quyết định #3 dự đoán: enum mới trên bảng mới thì không phải `ALTER TABLE` tay.

**Test tự động:** 30/30 xanh (`UrlNormalizerTest` 10, `RobotsTxtTest` 8, `CrawlConfigTest` 6, `HtmlContentExtractorTest` 6). `ai-service` 89/89 vẫn xanh sau D8.

**7 kiểm chứng của §D — chạy thật trên Docker:**

| # | Kết quả |
|---|---|
| 1 (backfill) | Sync source `193458a7…` **đã có content từ trước** (`external_ref` NULL): `created=0, updated=1`, count trước/sau đều **1**, vẫn đúng content id `7630c0de…`, `external_ref` được ghi vào chính nó. **Không nhân đôi** — rủi ro #1 của v0.1 đã được chặn |
| 2 (URL) | 10 test, gồm đúng ca đề bài (`https://A.com/x/?utm_source=b#top` ≡ `https://a.com/x`) |
| 3 (sitemap) | Có `SitemapReader` + test robots (8 ca). *Chưa chạy trên site thật có sitemap* — xem "còn tồn" bên dưới |
| 4 (nhịp) | Crawl 12 trang thật: **13/13 khoảng cách ≥ 1000ms, 0 vi phạm** (đo từ log `[crawl-fetch]`) |
| 5 (SSRF) | **Cả 3 ca bị chặn**: trỏ thẳng `localhost:5432`; DNS trỏ nội bộ (`127.0.0.1.nip.io`); **redirect 302 thật qua httpbin về `127.0.0.1`** — ca cuối chứng minh validate ở từng hop hoạt động, không chỉ hop đầu |
| 6 (đường dài) | `POST /sync` trả **202 trong 0.57s**; gọi lại khi đang chạy → **409**; thấy cả `RUNNING` lẫn `SUCCEEDED`; `found=12 = 12+0+0+0+0` (bất biến đúng); DB có đúng **12 content / 12 external_ref phân biệt**; **sync lần 2: `unchanged=12, created=0, updated=0`** |
| 7 (D8) | `external_ref` có mặt trong payload Qdrant (`https://quotes.toscrape.com/tag/life/page/1`) — citation trỏ được về trang gốc |

**1 lỗi tự phát hiện và sửa ngay trong lúc test:** run kết thúc `PARTIAL` nhưng `lastError` để `null` → UI chỉ thấy "PARTIAL" trống trơn, người dùng phải mò log server mới biết vì sao (lộ ra đúng lúc chạy 3 ca SSRF). Đã sửa: giữ lỗi trang **đầu tiên** vào `lastError`.

**Frontend:** mới ở mức *thích ứng tối thiểu* — `syncSource()` đổi sang `{runId}`, thêm `listRuns`/`getRun`, và `manage-sources-page.tsx` poll tới khi run xong rồi tóm tắt (`X mới, Y cập nhật, Z không đổi`). Thanh tiến độ + lịch sử run đầy đủ vẫn là **Giai đoạn E2**. `npm run build` xanh (27/27 route).

**Còn tồn, cố ý:**
- ~~Kiểm chứng #3 mới dừng ở mức unit test~~ → **đã đóng 2026-08-29 (lúc thi công H)**, xem bên dưới.
- ~~Chưa đo "crawl 50 trang không làm treo request thường"~~ → **đã đóng 2026-08-29 (lúc thi công H)**, xem bên dưới.
- Dọn sạch dữ liệu test sau khi xong: 12 content crawl + 3 source test + 5 dòng run; DB và index trở lại đúng mốc trước D (5 source cũ, Qdrant = OpenSearch = 10).

### Bổ sung 2026-08-29 — đóng 2 mục "còn tồn" của D

**Kiểm chứng #3 (SITEMAP trên site thật) — ĐẠT.** Nguồn `mode=SITEMAP` trỏ `https://jsoup.org/` (site thật, robots.txt có dòng `Sitemap:` nên đi đúng nhánh ưu tiên chứ không phải nhánh dự phòng `/sitemap.xml`; sitemap có 350 `<loc>`, `maxPages=6`). Kết quả: `found=6, created=6, SUCCEEDED`, cả 6 URL cùng host và > 1. Nhịp đo từ log `[crawl-fetch]`: 8 request, khoảng cách 999–1941ms — con số 999 là sai số ±1ms của việc *ghi log* (mốc nhịp được đóng dấu trước khi in log), không phải vi phạm nhịp; cơ chế chặn nằm ở `throttlePerHost()` nên khoảng cách thật luôn ≥1000ms.

**"Crawl 50 trang không làm treo request thường" — ĐẠT, đã đo thật.** 3 nguồn crawl bắn `POST /sync` gần như đồng thời (`quotes.toscrape.com` 25 trang + `books.toscrape.com` 25 trang + `jsoup.org` 8 trang = **58 trang**, executor 2 luồng nên nguồn thứ 3 vào hàng đợi đúng thiết kế). Cả 3 trả **202 trong 75–135ms**. Trong lúc 3 run chạy nền, bắn 30 request `GET /contents/search`:

| | baseline (không crawl) | trong lúc crawl 58 trang |
|---|---|---|
| non-200 | 0/10 | **0/30** |
| trung bình | ~45ms | **49ms** |
| lớn nhất | 95ms | **94ms** |

Không có chênh lệch đáng kể — executor tách riêng làm đúng việc của nó. Cả 3 run kết thúc `SUCCEEDED` (25/25, 25/25, 8/8, `failed=0`).

---

## DEC-1 — Điểm quyết định: có làm giai đoạn G không?

> **Đặt ở đây có chủ đích.** Mọi giai đoạn khác trong kế hoạch này đều làm hệ thống tốt lên theo hướng không tranh cãi. **G thì khác:** nó đánh đổi công sức con người lấy rủi ro chất lượng — nội dung crawl từ web công khai đi thẳng vào câu trả lời cho khách hàng mà không ai đọc trước. Đó là quyết định sản phẩm, không phải quyết định kỹ thuật, nên nó phải được **quyết bằng dữ liệu từ D chạy thật**, không phải quyết từ trước khi biết crawl ra cái gì.

### Điều kiện tiên quyết

Đã dùng D thật **≥ 3 ngày** với ít nhất 1 nguồn website thật. Chưa đủ dữ liệu thì chưa quyết được — làm E hoặc F trước, quay lại đây sau.

### 4 câu hỏi, trả lời bằng số

| # | Câu hỏi | Đo bằng cách nào | Nghiêng về **LÀM G** | Nghiêng về **BỎ G** |
|---|---|---|---|---|
| **1** | Một lần crawl ra bao nhiêu trang? | `pages_created` trong `SourceSyncRun` | > 30 trang/lần | ≤ 20 trang — bulk publish tay chỉ là 2 cú click, không đáng đổi lấy rủi ro |
| **2** | Tỉ lệ trang crawl ra **cần sửa tay** là bao nhiêu? | Mở **20 bài** crawl gần nhất, đếm số bài có rác (menu lọt vào, trang lỗi trả 200, trang trùng nội dung, trang rỗng) | < 5% | **≥ 10% → BỎ G, không bàn thêm.** Auto-publish khi cứ 10 bài có 1 bài rác nghĩa là đẩy rác vào miệng Fin theo lô |
| **3** | Site nguồn có thật sự đổi không? | Sau 1 tuần, chạy `POST /sync` lần nữa, xem `pages_updated` | Có trang đổi đều đặn | ~100% `unchanged` — site tĩnh, G lẫn H đều gần như vô giá trị |
| **4** | Có ai chịu trách nhiệm duyệt hàng đợi `PENDING_REVIEW` không? | Hỏi thật, không giả định | Có người và có nhịp duyệt cụ thể | Không ai → G biến "chưa duyệt" thành "không bao giờ duyệt", chỉ là ẩn vấn đề đi |

**Luật quyết:** câu 2 là **quyền phủ quyết** — ≥ 10% trang cần sửa tay thì bỏ G bất kể 3 câu còn lại. Ba câu còn lại: từ 2 câu nghiêng "BỎ" trở lên thì bỏ.

### Nếu quyết BỎ G — hệ quả phải biết trước

Bỏ G **không** làm D vô dụng, nhưng có một hệ quả dây chuyền dễ bỏ sót:

- Luật `SKIPPED_ALREADY_PUBLISHED` hiện tại nghĩa là sync **không bao giờ** cập nhật bài đã `PUBLISHED`. Nên **H (auto-sync) khi không có G chỉ còn tác dụng "phát hiện trang mới"**, không phải "giữ KB đồng bộ với website". Giá trị của H tụt đi đáng kể — cân nhắc hoãn H luôn.
- Đổi lại, mọi nội dung vào Fin đều qua mắt người. Với KB dùng để trả lời khách hàng thật thì đó thường là đánh đổi đúng.

### Nếu chưa quyết được — có đường giữa, rẻ, không rủi ro

**G0 — báo cáo thay đổi, không ghi đè.** D6 đã so `external_hash` rồi, nên dữ liệu đã có sẵn, chỉ là chưa ai nhìn thấy:

| # | Việc | Chi phí |
|---|---|---|
| G0.1 | Thêm cột đếm `pages_changed_but_skipped` vào `SourceSyncRun` — số trang đã đổi trên site nhưng bị bỏ qua vì content đang `PUBLISHED` | ~1 giờ |
| G0.2 | Ghi `external_hash` mới vào một cột `pending_hash` để biết bài nào đang lệch với nguồn | ~1 giờ |
| G0.3 | UI: badge "5 trang đã thay đổi trên nguồn" ở trang chi tiết nguồn (E6) + filter tương ứng | ~2 giờ |

Kết quả: người dùng **biết** site đã đổi và tự vào cập nhật, mà không có gì tự động đi vào Fin. Đây là ~80% giá trị của G với ~0% rủi ro của G. **Nếu DEC-1 nghiêng về "bỏ" hoặc bạn còn phân vân, làm G0 thay cho G.**

### Cổng DEC-1

Ghi kết luận vào chính tài liệu này (sửa dòng dưới đây), kèm 4 con số đã đo. Không ghi số thì không tính là đã quyết.

> **Kết luận DEC-1 (2026-08-30):**
> - Câu 1 — trang/lần crawl: **không đo được**. Nguồn thật dùng để test (`crawl intercom`) có `config.maxPages=4` (tự gõ đè lúc tạo, mặc định UI là 50) — dưới xa ngưỡng `>30` cần để câu này có ý nghĩa (xem cảnh báo ở đầu §DEC-1). Không dùng số 4 làm bằng chứng.
> - Câu 2 — tỉ lệ trang cần sửa tay: **0/3 = 0%** (mẫu 3 bài thật, bỏ qua 1 bài seed là trang collection chứ không phải article). Mẫu nhỏ hơn nhiều so với khuyến nghị 20 bài, nhưng tín hiệu sạch — không phát hiện rác thuộc 4 loại đã định nghĩa (menu lẫn nội dung, trang lỗi trả 200, nội dung trùng, trang rỗng).
> - Câu 3 — `pages_updated` sau 1 tuần: **chưa đo, không cần đo thêm** (xem quyết định bên dưới — câu 4 đã đủ quyết).
> - Câu 4 — người duyệt: **không có ai/nhịp cụ thể** cho hàng đợi `PENDING_REVIEW`. Đây là câu quyết định: G khiến "chưa duyệt" thành "không bao giờ duyệt" nếu không ai chủ động quay lại xem sau khi nội dung đã lên thẳng cho khách.
> - **Quyết định: BỎ G, LÀM G0.** Đã triển khai G0 (2026-08-30): thêm `pages_changed_but_skipped` vào `SourceSyncRun` (G0.1), thêm `pending_hash` vào `KnowledgeContent` — set/clear ở `SourceContentUpserter.upsertPage()` (G0.2), badge "N trang đã thay đổi trên nguồn" + filter `hasPendingChange` ở trang chi tiết nguồn (G0.3). Không có gì tự động ghi đè hay publish — chỉ báo, đúng tinh thần G0. `autoPublish` giữ nguyên mặc định `false` cho mọi nguồn (không đổi hành vi cũ).

### Đã thi công (2026-08-30)

**G0.1** — `SourceSyncRun.pagesChangedButSkipped` (mới), tăng song song với `pagesSkipped` mỗi khi `SourceContentUpserter.PageOutcome.SKIPPED_ALREADY_PUBLISHED` xảy ra (`SourceSyncRunner.applyOutcome()`). `pagesSkipped` giữ nguyên ý nghĩa cũ (gộp robots/filter/already-published) — cột mới chỉ tách riêng phần "đáng lẽ nên cập nhật" ra cho UI đọc.

**G0.2** — `KnowledgeContent.pendingHash` (mới, nullable, không đụng `externalHash`/`body`). Set trong nhánh `SKIPPED_ALREADY_PUBLISHED` của `upsertPage()` (kể cả khi `backfilled`, giờ luôn `save()` thay vì chỉ save có điều kiện như code cũ); xoá về `null` khi hash quay lại khớp `externalHash` (nhánh `SKIPPED_UNCHANGED` — site revert) hoặc khi `autoPublish=true` cập nhật thật (phòng trường hợp bật G sau này).

**G0.3** — `GET /contents/search` thêm param `hasPendingChange` (boolean, lọc `pendingHash IS NOT NULL`/`IS NULL`); `SourceResponse.pendingChangeCount` tính trong `KnowledgeSourceService.listSources()` qua `contentRepository.countByTenantIdAndSourceIdAndPendingHashIsNotNull()` (MapStruct không tự tính được, set tay sau khi map). `hasPendingChange` (boolean dẫn xuất, không lộ hash thô) thêm vào `ContentResponse`/`ContentSummaryResponse` qua `@Mapping` expression ở `KnowledgeMapper`. Frontend: badge vàng cạnh tên nguồn ở `source-detail-page.tsx` (bấm để lọc), cột "Site status" trong bảng.

**Migration đã chạy thật trên DB dev:** `pending_hash` (nullable) do Hibernate tự thêm qua `ddl-auto=update`, không vấn đề gì. `pages_changed_but_skipped` (NOT NULL) thì **không** — đúng vướng mắc đã biết (`ALTER TABLE ADD COLUMN NOT NULL` trên bảng đã có dữ liệu bị Postgres từ chối), phải chạy tay `ALTER TABLE source_sync_runs ADD COLUMN pages_changed_but_skipped INTEGER NOT NULL DEFAULT 0;` trước khi khởi động lại container.

**Test:** 43 unit test (module `knowledge-service`) + 2 integration test chạy tay (`SourceContentUpserterG2IT` 3/3, `SourceSyncSchedulerH2IT` 7/7 — không có failsafe binding, phải gọi `-Dtest=...` trực tiếp) đều xanh. Frontend: `tsc --noEmit` 0 lỗi; 1 lỗi `eslint` (`react-hooks/set-state-in-effect`) ở `source-detail-page.tsx:82` xác nhận **có từ trước**, không phải do đổi lần này (test bằng `git stash`).

**Container:** rebuild + restart `nexushub-knowledge-service` qua `docker compose -f docker-compose.yml up -d --build knowledge-service`, khởi động sạch.

**Ghi chú cho §Giai đoạn G bên dưới:** phần thiết kế G1/G2 mô tả trong tài liệu **đã có sẵn trong code** (xây trước theo yêu cầu trực tiếp, không phải kết luận DEC-1 — xem ghi chú ở đầu §G) nhưng **ở trạng thái dormant**: `autoPublish=false` mặc định mọi nguồn, và theo kết luận DEC-1 ở trên, **không có kế hoạch bật nó lên**. Không xoá code — giữ nguyên as-is, chỉ không đầu tư thêm (UI bật/tắt, tài liệu vận hành...) cho tới khi có quyết định khác.

---

## Giai đoạn E — Frontend cho nguồn website

**Mục tiêu:** làm được mọi thứ của D và C trên UI, không phải qua `curl`.

| # | Việc | Nối với |
|---|---|---|
| **E1** | Wizard nguồn Website thay modal 1 bước hiện tại: URL → chế độ (Single/Sitemap/Crawl) → giới hạn & pattern → Review | D |
| **E2** | Trang Manage sources: cột tiến độ (poll `GET /runs/{runId}` mỗi 2s khi `RUNNING`), lịch sử run, badge `BROKEN` + `last_error` | D7 |
| **E3** | Sửa nguồn + hộp thoại xoá có lựa chọn "xoá luôn N bài đã tạo" | C2, C3 |
| **E4** | Nút Restore ở `content-versions-panel.tsx` kèm hộp xác nhận | C6 |
| **E5** | Bulk "Change Help Center state" + filter "Cần duyệt" (`reviewStatus=PENDING_REVIEW`) | C4, C5 |
| **E6** | Trang chi tiết nguồn: danh sách trang đã crawl (lọc theo `sourceId`), trạng thái từng trang, link tới URL gốc | D |

### Xác nhận

**Máy xác nhận được:** `npm run build` và `npm run lint` xanh; không còn `any` mới; các service call khớp đúng shape response backend (đặc biệt C1 — `ContentSummaryResponse` không còn `body`).

**Bạn phải tự kiểm trên UI** (tôi không dùng trình duyệt để kiểm frontend):

- E1: tạo nguồn Crawl → wizard đi hết 4 bước → nguồn xuất hiện đúng ở danh sách.
- E2: bấm Sync → thanh tiến độ **thật sự nhích**, không đứng im rồi nhảy 100%.
- E3: hộp thoại xoá hiển thị **đúng số** bài sẽ bị xoá.
- E4: restore đổi nội dung hiển thị ngay.
- E5: filter "Cần duyệt" ra đúng tập.

### Cổng E

Build + lint xanh, **và** bạn xác nhận 5 điểm trên chạy đúng trên UI thật.

### Đã thi công (2026-08-29)

**File mới:** `edit-source-modal.tsx`, `delete-source-dialog.tsx`, `source-progress-cell.tsx`, `source-sync-runs-panel.tsx`, `source-detail-page.tsx` (+ route `sources/manage/[id]`), `lib/crawl-config.ts`, `lib/folder-tree.ts` (tách khỏi `create-source-modal.tsx` để dùng chung, tránh 2 bản logic cây thư mục lệch nhau). Sửa: `create-source-modal.tsx` (wizard), `manage-sources-page.tsx` (progress + history + edit/delete mới), `content-versions-panel.tsx` (nút Restore), `content-filters.tsx` + `bulk-action-toolbar.tsx` + `knowledge-page.tsx` + `saved-views-dropdown.tsx` (reviewStatus + Help Center bulk).

**Backend đi kèm, không có trong bảng D6 ban đầu:** thêm filter `sourceId` vào `/contents/search` (`KnowledgeContentService.buildSearchSpec()`) — E3 cần biết SỐ content của 1 source **trước khi** hỏi "xoá luôn N bài", E6 cần liệt kê trang theo source; cả hai chỉ cần đúng 1 field lọc này, không cần endpoint riêng.

**E1 — quyết định thiết kế đáng chú ý:** wizard chỉ áp dụng cho `WEBSITE_CRAWL`; `PDF_UPLOAD` giữ nguyên luồng batch-upload 1 bước cũ (không có "chế độ crawl" nào áp dụng lên PDF). Số bước đổi động theo `mode`: `SINGLE_PAGE` bỏ qua bước "Limits" (URL → Mode → Review, 3 bước), `SITEMAP`/`CRAWL` đủ 4 bước. Bước Review tự tính lại `buildWebsiteConfig()` để hiện đúng JSON config sẽ gửi, không phải hiện lại form.

**E4 — bẫy đã né đúng như doc cảnh báo:** nút Restore chỉ hiện từ **phần tử thứ 2** trở đi trong danh sách version (`index > 0`), không hiện ở bản mới nhất — đúng ghi chú "Hai bẫy của C6": snapshot ghi SAU khi mutate, nên phần tử đầu là ảnh của trạng thái HIỆN TẠI, restore vào nó sẽ không có tác dụng nhìn thấy được.

**Xác nhận máy làm được:**
- `npm run build`: **27/27 route xanh**, gồm route mới `sources/manage/[id]`.
- `npm run lint`: 158 vấn đề (từ 156 trước Giai đoạn E) — **soát bằng tay từng file mới/sửa**: không có `any` mới, không có unused-import mới; 2 vấn đề tăng thêm là `react-hooks/set-state-in-effect` ở 2 file mới (`source-sync-runs-panel.tsx`, `source-detail-page.tsx`) — **đúng y hệt** idiom "gọi hàm load() trong `useEffect` lúc mount" đã có sẵn ở hơn chục chỗ khác trong chính codebase này từ trước (kể cả `manage-sources-page.tsx`/`content-versions-panel.tsx` chưa từng đụng tới dòng đó), không phải kiểu lỗi mới.

**Còn lại — đúng như đã nói từ đầu, không dùng trình duyệt để tự kiểm frontend.** 5 điểm Xác nhận (E1-E5) cần bạn tự bấm thử trên UI thật:
- E1: tạo nguồn Crawl → wizard đi hết 4 bước (hoặc 3 nếu Single page) → nguồn xuất hiện đúng.
- E2: bấm Sync → cột Progress/Last synced đổi thành thanh tiến độ, số nhích lên qua các lần poll 2s, không đứng im rồi nhảy thẳng 100%.
- E3: bấm Delete → thấy đúng số content sẽ mồ côi/bị xoá trước khi xác nhận; Edit lưu đúng thay đổi.
- E4: Restore đổi nội dung hiển thị ngay trên trang content.
- E5: filter "Review" ra đúng tập; bulk "Help Center" chạy đúng, item không phải Public article báo lỗi lẻ.
- E6 (không nằm trong 5 điểm gốc, nhưng cũng cần bạn tự kiểm): trang chi tiết nguồn liệt kê đúng các trang đã crawl, link "Source page" mở đúng URL gốc.

---

## Giai đoạn F — Outbox: không mất event

> **Lỗi đang sửa (N9):** `ContentChangedEventPublisher` chỉ `log.error` rồi đi tiếp khi Rabbit chết. Publish xong mà event mất = **Postgres đúng, Qdrant/OpenSearch thiếu, không ai biết**.
>
> **Vì sao ở đây chứ không sớm hơn:** `syncSource()` hiện **không bắn event nào** — nó gọi thẳng `contentRepository.save()` (`KnowledgeSourceService.java:138,154`), và giai đoạn D chỉ tạo `DRAFT`. Nên D phát sinh ~0 event. Outbox trở thành **điều kiện cần của G** (auto-publish, nơi 1 lần crawl bắn 50 event liên tiếp), không phải của D. Đây là chỗ v1.0 đổi thứ tự so với v0.1 — lý do đầy đủ ở `…-plan-v0.2.md §5`.

**Sao chép nguyên khuôn `conversation-service`** — đã chạy thật trong repo, không thiết kế mới.

| # | Việc | Khuôn có sẵn |
|---|---|---|
| **F1** | `KnowledgeOutboxEvent` (`aggregate_id`=contentId, `payload`=JSON) + `OutboxStatus` + repository | `conversation-service/model/ConversationOutboxEvent.java`, `ConversationOutboxStatus.java` |
| **F2** | `ContentChangedEventPublisher` đổi từ gửi Rabbit `AFTER_COMMIT` → **ghi row outbox trong CHÍNH transaction nghiệp vụ**. Đây là trọng tâm của outbox: content và event cùng commit hoặc cùng rollback | — |
| **F3** | `KnowledgeOutboxPublisher` (`@Scheduled` 1s, backoff nhân đôi tới 300s, `maxAttempts=5`) + `@EnableScheduling` trên `KnowledgeServiceApplication` | `ConversationOutboxPublisher` — khác đúng 1 dòng: `rabbitTemplate.convertAndSend()` thay `redisTemplate` |
| **F4** | `KnowledgeOutboxCleanupJob` (cron 3h sáng) | `ConversationOutboxCleanupJob` |

### Xác nhận — bài test rút dây

Đây là loại lỗi chỉ chứng minh được bằng cách gây ra nó:

```
1. docker stop nexushub-rabbitmq
2. Publish 3 bài trên UI  → cả 3 phải publish THÀNH CÔNG (không lỗi 500)
3. SELECT status, count(*) FROM knowledge_outbox_events GROUP BY status;
   → 3 dòng PENDING
4. docker start nexushub-rabbitmq
5. Đợi ~10 giây, KHÔNG thao tác tay gì
6. → 3 dòng chuyển PUBLISHED
7. → chunk của cả 3 bài xuất hiện trong Qdrant và OpenSearch
```

Thêm: kiểm `queue knowledge.content.changed.dlq` vẫn rỗng (không phải mọi thứ rơi vào dead-letter).

### Cổng F

Bài test rút dây chạy đúng **cả 7 bước**, không thao tác tay ở bước 5. Đây là cổng nhị phân — không có "gần đúng".

### Đường lùi

Revert F2 để quay lại publish trực tiếp; bảng outbox để lại vô hại.

### Đã thi công (2026-08-29)

**File mới:** `model/OutboxStatus.java`, `model/KnowledgeOutboxEvent.java`, `repository/KnowledgeOutboxEventRepository.java`, `service/KnowledgeOutboxPublisher.java`, `service/KnowledgeOutboxCleanupJob.java`. Sửa: `service/KnowledgeContentService.java` (ghi row outbox trong transaction thay vì bắn `ApplicationEvent`), `KnowledgeServiceApplication.java` (`@EnableScheduling`), `application.properties`. Xoá: `event/ContentChangedEventPublisher.java` (chết hẳn sau khi F2 bỏ cơ chế event-bus).

**F2 — lệch khỏi mô tả gốc trong bảng trên, có chủ đích:** bảng F liệt "`ContentChangedEventPublisher` đổi từ `AFTER_COMMIT` → ghi row outbox", ngụ ý giữ nguyên lớp publisher qua `ApplicationEventPublisher`. Nhưng đọc thật `conversation-service/service/ConversationService.java` thì khuôn gốc **không** dùng event-bus nội bộ kiểu đó — nó gọi thẳng `outboxRepository.save(...)` ngay trong method nghiệp vụ đang `@Transactional`. Đã đổi theo đúng khuôn thật (bỏ hẳn `ApplicationEventPublisher`/`@TransactionalEventListener`, xoá `ContentChangedEventPublisher.java`) thay vì làm đúng-y-chữ mô tả trong bảng — 2 cách tương đương về hành vi (cùng ghi trong transaction), nhưng khuôn thật đơn giản hơn 1 lớp gián tiếp.

**maxAttempts=5 → 6, lệch khỏi "sao nguyên khuôn" có chủ đích, có số đo:** đo thật 2 lần độc lập, `docker start nexushub-rabbitmq` tới "Server startup complete" mất ~41-42s trong môi trường này. Backoff cộng dồn của `maxAttempts=5` (2+4+8+16+32=~31s trước lần thử cuối) ngắn hơn thời gian khởi động thật — event bị đánh FAILED vĩnh viễn sớm hơn 6-7 giây so với lúc Rabbit thật sự sẵn sàng, **tái hiện ở cả 2 lần thử độc lập** (không phải ngẫu nhiên). Đổi `maxAttempts` mặc định lên 6 (cả ở entity lẫn `app.outbox.max-attempts`, `handleFailure()` lấy MIN của 2 nơi) cho margin ~2x. Ghi chú đầy đủ + số đo tại `KnowledgeOutboxEvent.maxAttempts` và `application.properties`.

**Bài test rút dây — 3 lần chạy:**
- Lần 1, 2 (maxAttempts=5): cả 3 event FAILED vĩnh viễn, đúng như phân tích ở trên — không phải lỗi code, là tham số backoff không đủ cho môi trường thật.
- Lần 3 (maxAttempts=6): cả 3 event PENDING → PUBLISHED sau 4 lần thử (~23s), đúng cả 7 bước; chunk của cả 3 bài xác nhận có mặt trong Qdrant (`kb_chunks`) và OpenSearch (`_count` theo `document_id` = 1 cho mỗi bài, cả sau khi bật Fin lẫn sau khi bật thêm Copilot).

**Phát hiện phụ ngoài bài test rút dây — DLQ không rỗng, đã xác minh không liên quan:** bước "kiểm DLQ rỗng" ban đầu thấy `knowledge.content.changed.dlq` có 9 message. Điều tra bằng `rabbitmqadmin get messages` (bản CLI này không có chế độ peek không phá huỷ, chỉ có consume) + đối chiếu Postgres: cả 9 message đều có `x-death.time` quy về **2026-08-21** (8 ngày trước khi có Giai đoạn F) và **không có row nào tương ứng trong `knowledge_outbox_events`** — bảng này chưa tồn tại lúc đó. Đây là rác còn sót từ phiên test Giai đoạn D (qua cơ chế `ApplicationEventPublisher` cũ, đã xoá), không phải do outbox hiện tại sinh ra. Đã `rabbitmqctl purge_queue` để đưa DLQ về baseline sạch; 6 outbox row hiện có trong DB đều ở trạng thái PUBLISHED (0 PENDING/FAILED).

**Dọn dẹp sau kiểm chứng:** đã xoá 3 content test (`F-final 0/1/2`, tenant `234e3ac9-…`) cùng version, outbox row, và chunk tương ứng trong Qdrant/OpenSearch (tính lại `content_document_id()` để xoá đúng theo `document_id`).

---

## Giai đoạn G — Tự động publish nội dung crawl

> **Chỉ bắt đầu giai đoạn này khi §DEC-1 đã kết luận "LÀM G" bằng 4 con số đã đo.** Đây là giai đoạn **tuỳ chọn** — không phải bước mặc định sau F. Nếu DEC-1 nghiêng về "bỏ" hoặc còn phân vân, làm **G0** (§DEC-1) thay cho G: ~80% giá trị, ~0% rủi ro.
>
> **Phụ thuộc cứng:** DEC-1 = "có", D (có crawl), F (event không mất), **C6 (có đường lùi)**.
>
> **Đây là giai đoạn nguy hiểm nhất của cả kế hoạch.** Nó cho nội dung lấy từ web công khai đi **thẳng vào miệng Fin** mà không ai đọc trước.

| # | Việc |
|---|---|
| **G1** | 3 cờ ở `KnowledgeSource`: `auto_publish`, `default_fin_enabled`, `default_copilot_enabled` — **mặc định `false` cả ba**, để không đổi hành vi nguồn đã tạo |
| **G2** | Luật ghi đè: nguồn `autoPublish=true` được cập nhật **cả bản đã PUBLISHED** (website đổi thì KB đổi theo). Nguồn `autoPublish=false` giữ luật cũ `SKIPPED_ALREADY_PUBLISHED` |
| **G3** | Cải thiện trích xuất PDF: `setSortByPosition(true)`, ghép dòng thành đoạn (dòng không kết thúc bằng dấu câu thì nối tiếp), lọc dòng lặp trên ≥60% số trang |

### Ràng buộc bắt buộc của G1/G2

**Mọi lối ghi phải đi qua `publishContent()` / `updateContent()`. Cấm `contentRepository.save()` trực tiếp ở bất kỳ đâu trong `KnowledgeSourceService`.**

Hôm nay `upsertContent()` gọi thẳng repository (`:138`, `:154`). Với `DRAFT` thì vô hại. Nhưng khi G2 cho ghi đè bản `PUBLISHED` mà vẫn giữ lối ghi đó → **DB đổi, chỉ mục giữ nội dung cũ, không ai biết**. Đó chính xác là lỗi lớp B0-A mà `knowledge-b0-index-sync-fix-plan-v0.1.md` đã tốn công chữa một lần rồi.

**Rào an toàn phải làm cùng, không hoãn:**
- Checkbox `auto_publish` trong wizard (E1) kèm cảnh báo nguyên văn: *"Nội dung từ nguồn này sẽ được xuất bản và dùng để trả lời khách hàng mà không qua duyệt tay."*
- `reviewStatus` vẫn để `PENDING_REVIEW` **kể cả khi auto-publish** → kết hợp filter C4 dựng được hàng đợi "Cần duyệt". Duyệt sau, không chặn trước.

### Xác nhận

1. Nguồn `autoPublish=false` (mặc định): crawl → content ra `DRAFT`, `finEnabled=false`. **Hành vi cũ không đổi** — đây là kiểm chứng hồi quy quan trọng nhất.
2. Nguồn `autoPublish=true` + `defaultFinEnabled=true`: crawl 5 trang → cả 5 `PUBLISHED`, và **chunk của cả 5 có mặt trong Qdrant** mà không thao tác tay.
3. **Ghi đè có đồng bộ chỉ mục:** sửa nội dung 1 trang ở site nguồn (hoặc sửa file HTML mẫu) → sync lại → `body` trong Postgres đổi **VÀ** nội dung chunk trong Qdrant đổi theo. Postgres đổi mà Qdrant đứng im = G2 đang ghi thẳng repository → sửa lại.
4. **Đường lùi thật sự dùng được:** sau kiểm chứng 3, gọi restore (C6) về bản trước → nội dung quay lại đúng, chunk cũng quay lại.
5. G3: sync 1 PDF nhiều trang → `body` không còn header/footer lặp ở mỗi trang, các dòng đã ghép thành đoạn.

### Cổng G

- Kiểm chứng 1 (hồi quy nguồn cũ) **và** kiểm chứng 3 (ghi đè có đồng bộ chỉ mục) đều đạt.
- Cảnh báo trên UI đã có thật, không phải TODO.

### Đã thi công (2026-08-29)

> **§DEC-1 CHƯA quyết** — làm G lần này là xây + kiểm chứng KỸ THUẬT theo yêu cầu trực tiếp của người dùng, KHÔNG phải kết luận DEC-1. Lý do làm được mà không cần đợi ≥3 ngày dùng thật: G1 mặc định `autoPublish=false` cho MỌI source (cũ lẫn mới) — code tồn tại trong repo không đổi hành vi của bất kỳ source thật nào cho tới khi có người tự tay bật cờ đó, đó mới là hành động cần dữ liệu 3 ngày để quyết. 4 câu hỏi của DEC-1 (tỉ lệ trang cần sửa tay, site có đổi thật không, ai duyệt...) vẫn để trống trong tài liệu — không bịa số.

**File mới:** `dto/response/SourceResponse.java`/`dto/request/{Create,Update}SourceRequest.java` (đã sửa, không phải mới) — 3 field `autoPublish`/`defaultFinEnabled`/`defaultCopilotEnabled`. Sửa: `model/KnowledgeSource.java` (G1), `service/SourceContentUpserter.java` + `service/KnowledgeContentService.java` (thêm `createAutoPublished()`, G2), `service/KnowledgeSourceService.java` (đọc/ghi 3 cờ ở create/update), `service/SourceSyncRunner.java` (`extractPdfText()`, G3). Frontend: `create-source-modal.tsx`, `edit-source-modal.tsx`, `knowledge-source.service.ts`.

**Schema — lệch khỏi Hibernate `ddl-auto=update` bình thường, phải sửa tay:** `ALTER TABLE ... ADD COLUMN ... NOT NULL` không kèm `DEFAULT` thất bại thật trên DB dev (`knowledge_sources` đã có 15 dòng từ các giai đoạn test trước — Postgres từ chối vì dòng cũ sẽ ra NULL). Đã chạy tay `ALTER TABLE knowledge_sources ADD COLUMN ... NOT NULL DEFAULT false` cho cả 3 cột (khớp tinh thần "D1: unique index tạo tay bằng psql" đã có tiền lệ ở Giai đoạn D).

**G2 — thiết kế:** `SourceContentUpserter.upsertPage()` nhánh CREATE gọi `KnowledgeContentService.createAutoPublished()` khi `source.autoPublish=true` (PUBLISHED thẳng, `finEnabled`/`copilotEnabled` lấy default của source, `reviewStatus` vẫn `PENDING_REVIEW`, có version snapshot + outbox row — không có chỗ nào tự `contentRepository.save()` bỏ qua đồng bộ). Nhánh "đã PUBLISHED" gọi `KnowledgeContentService.updateContent()` khi `autoPublish=true` (đổi từ `SKIPPED_ALREADY_PUBLISHED` cũ) — cố ý KHÔNG đụng `finEnabled`/`copilotEnabled` ở đây (giữ lựa chọn tay của người dùng nếu họ đã tự đổi sau khi tạo).

**G3 — cách xử lý PDF mới:** trích xuất THEO TỪNG TRANG (`setSortByPosition(true)` + lặp `setStartPage/setEndPage`), lọc dòng xuất hiện trên ≥60% số trang (header/footer lặp), ghép dòng không kết thúc bằng dấu câu vào cùng đoạn với dòng sau. `extractPdfText()` đổi thành package-private `static` để test gọi thẳng, không cần dựng cả bean `SourceSyncRunner`.

**Xác nhận chạy thật:**
- **Kiểm chứng 1 (hồi quy) + 2 (tạo mới) + 3 (ghi đè đồng bộ chỉ mục) — `SourceContentUpserterG2IT` (`@SpringBootTest` thật, nối đúng Postgres/RabbitMQ Docker đang chạy, KHÔNG mock):**
  - `autoPublishTrue_createsPublishedDirectly_withDefaultFinEnabled_andOutboxRow`: tạo qua source `autoPublish=true` ra `PUBLISHED` thẳng, đúng `finEnabled`/`copilotEnabled` theo default, `reviewStatus=PENDING_REVIEW`; **chờ tới khi outbox thật sự `PUBLISHED` rồi poll Qdrant thật (`kb_chunks`) và thấy đúng nội dung** — không dừng ở việc chỉ có outbox row.
  - `autoPublishTrue_overwritesAlreadyPublishedContent_whenSourceChanges`: sync 2 lần cùng `externalRef`, body khác nhau → `UPDATED` (không còn `SKIPPED_ALREADY_PUBLISHED`), Postgres đổi đúng, 2 version (`PUBLISH`+`EDIT`), 2 outbox row, **và chunk Qdrant đổi nội dung theo lần sync thứ 2 — đã đọc trực tiếp payload thật qua HTTP, không suy đoán** (đây chính là kiểm chứng #3 của Cổng G).
  - `autoPublishFalse_regressionUnchanged_draftThenSkipped`: source mặc định (`autoPublish=false`) — tạo vẫn ra `DRAFT`, sync lại sau khi publish tay vẫn `SKIPPED_ALREADY_PUBLISHED`, body không đổi. **Hành vi Giai đoạn D không đổi.**
  - `mvn -Dtest=SourceContentUpserterG2IT test` → `Tests run: 3, Failures: 0, Errors: 0`.
- **G3 (PDF):** `SourceSyncRunnerTest` dựng PDF 3 trang THẬT bằng chính PDFBox (header+footer lặp cả 3 trang + đoạn 2 dòng bị ngắt giữa câu) → xác nhận header/footer bị lọc, 2 dòng ghép đúng thành 1 đoạn; ca biên 1 trang (không có gì để so lặp) không bị lọc nhầm. `Tests run: 2, Failures: 0`.
  - **Giới hạn đã biết:** không test qua đường ống PDF thật (upload → `storage-service` → `syncPdf()`) vì `storage-service` **không nằm trong stack Docker đang chạy** ở môi trường này (`docker ps` chỉ có knowledge-service/ai-service/qdrant/opensearch/postgres/redis/rabbitmq). `extractPdfText()` được test trực tiếp bằng PDFBox thật (thư viện thật, không mock gì) — đủ để xác nhận thuật toán, không xác nhận toàn bộ đường ống upload.
- **Frontend:** `npx tsc --noEmit` sạch; `npm run build` — kết quả build đầy đủ đính kèm riêng (theo đúng yêu cầu của bạn: chỉ kiểm TS/build, không lint, không dùng trình duyệt).

**2 phát hiện phụ lúc soát tay (không phải bug của code G, là artefact của cách test):**
- **Lệch múi giờ host-JVM-viết vs container-JVM-đọc:** lúc soát tay Qdrant lần đầu (chạy `mvn test` từ Windows host rồi để CONTAINER Docker publish), `next_retry_at` ghi bằng `LocalDateTime.now()` của host (giờ ĐỊA PHƯƠNG, ICT/UTC+7) trong khi container luôn chạy UTC → outbox kẹt `PENDING` ~7 tiếng "ảo" trước khi container thấy nó "đã tới hạn". Vá test bằng cách chờ NGAY TRONG process JVM của chính test đó (cùng đồng hồ với dòng vừa ghi, xem javadoc `SourceContentUpserterG2IT`) — không đụng gì tới code sản phẩm, vì trong production thật mọi instance knowledge-service đều chạy trong CÙNG 1 kiểu container (cùng múi giờ), lỗi này chỉ xảy ra khi 1 JVM ghi từ host và 1 JVM khác đọc từ container.
- **DLQ nhiễm bởi fixture sai định dạng:** thử đầu dùng `tenantId = "g2-it-" + UUID` (tiền tố cho dễ đọc) làm `ai-service` (`UUID(event.tenant_id)`) ném `ValueError`, 2 message rơi DLQ. Sửa fixture dùng UUID thật, purge DLQ, xác nhận lại `knowledge.content.changed.dlq → 0`.

**Dọn dẹp sau kiểm chứng:** `SourceContentUpserterG2IT` tự dọn Postgres (`@AfterEach`) + Qdrant/OpenSearch (xoá theo `tenant_id`) sau MỖI lần chạy — không cần dọn tay. Đã xác nhận lại: 0 source `"G2 IT source"` còn sót, DLQ rỗng.

---

## Giai đoạn H — Auto-sync theo lịch

**Mục tiêu:** website đổi thì KB tự đổi theo, không cần ai nhớ bấm Sync.

| # | Việc |
|---|---|
| **H1** | 3 cột ở `KnowledgeSource`: `auto_sync_enabled` (bool, default false), `sync_interval_minutes` (Integer, nullable — gợi ý UI 60/360/1440/10080), `next_sync_at` |
| **H2** | `SourceSyncScheduler` — `@Scheduled(fixedDelayString = "${app.source-sync.poll-ms:60000}")`. Lấy source `auto_sync_enabled=true AND next_sync_at <= now`, bỏ qua source đang `RUNNING`, tạo run `PENDING` với `triggered_by="SCHEDULER"`, **claim bằng `UPDATE … SET status='RUNNING' WHERE id=? AND status='PENDING'`** — 0 dòng nghĩa là instance khác đã giành, bỏ qua im lặng. Khi bật auto-sync: `next_sync_at = now + random(0, interval)` để nhiều nguồn không cùng nổ vào một phút |
| **H3** | Ngắt mạch: `FAILED` **3 lần liên tiếp** → tự đặt `auto_sync_enabled=false`, `sync_status=BROKEN`, giữ lý do ở `last_error` |

### Xác nhận

1. Bật auto-sync `interval=60` cho 1 nguồn → `next_sync_at` được set **ngẫu nhiên trong khoảng (now, now+60p)**, không phải đúng `now+60p`.
2. Đặt tay `next_sync_at = now()` bằng SQL → trong vòng 1 phút có `SourceSyncRun` mới với `triggered_by='SCHEDULER'`.
3. **Không chạy chồng:** chạy 2 instance `knowledge-service` cùng lúc → mỗi chu kỳ chỉ có **1** run được tạo cho cùng 1 source.
4. **Ngắt mạch:** trỏ nguồn vào domain không tồn tại, ép chạy 3 lần → lần 3 xong thì `auto_sync_enabled=false` và `sync_status=BROKEN`.
5. **Không đốt tiền:** sau 2 chu kỳ auto-sync liên tiếp trên site không đổi, `points_count` của Qdrant **không đổi** và số lời gọi embedding ≈ 0 (nhờ `external_hash` từ D6).

### Cổng H

Cả 5 kiểm chứng đạt. Đặc biệt **kiểm chứng 5** — auto-sync mà mỗi chu kỳ re-embed lại toàn bộ là lỗi tốn tiền thật, và nó im lặng.

### Đã thi công (2026-08-29)

> **Không liên quan tới §DEC-1 (lúc thi công).** H1 mặc định `autoSyncEnabled=false` cho MỌI nguồn (cũ lẫn mới), y như cách G1 đã làm với `autoPublish`: code có mặt trong repo không đổi hành vi của bất kỳ nguồn thật nào cho tới khi có người tự tay bật.
>
> **Cập nhật 2026-08-30 — DEC-1 đã quyết BỎ G:** đúng hệ quả đã cảnh báo ở §DEC-1 ("Nếu quyết BỎ G — hệ quả phải biết trước") — `SKIPPED_ALREADY_PUBLISHED` nghĩa là auto-sync giờ chỉ còn tác dụng "phát hiện trang mới thêm vào site", KHÔNG "giữ KB đồng bộ với nội dung đã đổi" (đó là việc G0 đảm nhận, ở dạng báo cho người xem tự cập nhật). H vẫn giữ nguyên `autoSyncEnabled=false` mặc định, không đầu tư thêm ô bật/tắt trên UI (mục "Việc không nằm trong 2 phần trên" ở `knowledge-w1-user-tasks-guide-v1.0.md`) cho tới khi có lý do khác ngoài DEC-1 để cần nó.

**File mới:** `service/SourceSyncScheduler.java`. Sửa: `model/KnowledgeSource.java` (H1 + index `idx_ksource_next_sync`), `repository/KnowledgeSourceRepository.java` (`findDueForAutoSync` + `claimForAutoSync`), `dto/request/{Create,Update}SourceRequest.java`, `dto/response/SourceResponse.java`, `service/KnowledgeSourceService.java` (`applyAutoSyncSettings`), `service/SourceSyncRunService.java` (`hasConsecutiveFailures`), `service/SourceSyncRunner.java` (H3 + 2 bản vá bên dưới), `application.properties`.

**Schema — lại phải sửa tay đúng như G1:** `ALTER TABLE knowledge_sources ADD COLUMN auto_sync_enabled BOOLEAN NOT NULL DEFAULT false` (bảng đã có 15 dòng, `ddl-auto=update` không tự thêm cột NOT NULL không DEFAULT). `sync_interval_minutes`/`next_sync_at` nullable nên Hibernate tự làm. Đã chạy thật trên DB dev, xác nhận lại bằng `\d knowledge_sources`.

**H2 — khác mô tả gốc một chỗ, có chủ đích.** Bảng H2 mô tả claim ở tầng *run* (`UPDATE ... WHERE status='PENDING'`), nhưng cơ chế đó chỉ chặn 2 instance cùng *chạy* một run đã tồn tại — nó không chặn 2 instance cùng *tạo* 2 run cho một nguồn: cả hai đều đọc thấy nguồn tới hạn trước khi bên nào kịp ghi. Claim thật sự phải ở tầng **nguồn**: `claimForAutoSync` dời `next_sync_at` bằng một `UPDATE ... WHERE next_sync_at <= :now` — vừa giành quyền vừa đặt lịch kế tiếp trong một câu nguyên tử. Claim run cũ (từ D6) vẫn giữ nguyên, hai lớp bổ sung cho nhau.

**H1 — mốc đầu tiên rải ngẫu nhiên**, `now + random(0, interval)`, không phải `now + interval`: bật auto-sync cho 20 nguồn trong một buổi chiều mà đặt cứng thì 20 nguồn đó nổ cùng một phút ở mọi chu kỳ, trong khi executor chỉ có 2 luồng. Thêm sàn `syncIntervalMinutes >= 15` (crawl 200 trang × nhịp 1s/host đã hơn 3 phút; interval nhỏ hơn thì lần sync sau nối đuôi lần trước).

**H3 — ngắt mạch suy ra từ bảng `source_sync_runs`, không nuôi cột đếm.** Cột đếm phải nhớ reset ở mọi lối thành công và quên đúng một lối là nguồn bị tắt oan; đọc 3 run gần nhất thì một lần chạy không-FAILED chen vào là chuỗi tự đứt, không có state nào để lệch. `PARTIAL` cố ý không tính là hỏng.

#### 2 lỗi tự phát hiện và sửa trong lúc thi công H

1. **Nguồn hỏng HOÀN TOÀN vẫn báo `PARTIAL` và source vẫn `ACTIVE`** (`SourceSyncRunner.finishOk`). Bản D chỉ có `failed > 0 ? PARTIAL : SUCCEEDED`, nên domain không tồn tại / site chặn sạch bot / mọi hop bị SsrfGuard chặn đều ra `PARTIAL` — trong khi "partial" nghĩa là lấy được *phần lớn* trang, và 0/1 hay 0/12 thì không. **Hệ quả trực tiếp: ngắt mạch H3 sẽ không bao giờ nổ đúng cho ca mà §H Xác nhận #4 mô tả** ("trỏ nguồn vào domain không tồn tại"), vì chuỗi FAILED không bao giờ hình thành. Dấu vết của lỗi này đã nằm sẵn trong nhật ký D ("3 run PARTIAL mà lastError đều null" lúc chạy 3 ca SSRF) nhưng lúc đó chỉ vá phần `lastError`. Đã thêm `classify()`: mọi trang đều lỗi → `FAILED`; không phát hiện được trang nào *và* cũng không bỏ qua trang nào → `FAILED`; ca "mọi trang `SKIPPED_ALREADY_PUBLISHED`" (trạng thái ổn định bình thường của nguồn `autoPublish=false` đã publish hết) vẫn `SUCCEEDED`. Kèm theo: `FAILED` không còn `lastError=null`.
2. **Xoá nguồn để lại `source_sync_runs` mồ côi.** Lộ ra lúc dọn dữ liệu test: xoá 6 nguồn qua API xong mà bảng run vẫn còn 14 dòng trỏ vào những nguồn không còn tồn tại. Không có FK cascade giữa 2 bảng (`source_id` chỉ là id trần) — cùng lớp lỗi "content mồ côi" mà C3 đã chữa, chỉ là ở bảng D5 thêm vào sau. Đã thêm `runRepository.deleteBySourceId()` vào **cả hai nhánh** của `deleteSource` (`deleteContents` true lẫn false — lịch sử run là metadata của nguồn, không phải của content).

**Vá thêm, không phải lỗi nhưng dễ vỡ:** `markSource()` trước đây lưu lại entity đã nạp từ *đầu* lần crawl. Giữa hai mốc đó là cả lần crawl (hàng phút) — thừa thời gian để scheduler dời `next_sync_at`, và lưu bản cũ sẽ đẩy mốc lịch lùi về giá trị đã quá hạn khiến nguồn bị sync lại ngay chu kỳ kế tiếp. Đã đổi thành đọc lại từ DB ngay trước khi ghi.

**Test tự động:** `SourceSyncSchedulerH2IT` — 7/7 xanh (`@SpringBootTest` nối Postgres thật). Toàn bộ test cũ vẫn xanh: 32/32 unit, `SourceContentUpserterG2IT` 3/3.

**5 kiểm chứng của §H — chạy thật, phần lớn trên container Docker sống:**

| # | Cách chạy | Kết quả |
|---|---|---|
| 1 (rải mốc) | `PATCH /sources/{id}` bật auto-sync `interval=60` trên container | `nextSyncAt = now + 34p49s`, **không phải** `now+60p`. IT bổ sung: 5 nguồn bật cùng lúc ra 5 mốc khác nhau. `syncIntervalMinutes=1` bị **400** (dưới sàn 15) |
| 2 (tới hạn thì chạy) | `UPDATE next_sync_at = now()` bằng SQL, **không bấm gì**, để scheduler 60s của container tự phát hiện | Run mới `triggered_by='SCHEDULER'`, `SUCCEEDED`, và `next_sync_at` tự nhảy lên `+59p37s` |
| 3 (2 instance) | Dựng **thêm 2 container** knowledge-service thật (cùng image, `--app.source-sync.poll-ms=1000`), 5 lần đánh dấu tới hạn | **5/5 lần ra đúng 1 run**. Log chứng minh có va chạm thật: `inst2` thấy nguồn tới hạn 2 lần nhưng chỉ tạo run 1 lần — lần kia thua claim và bỏ qua im lặng, đúng thiết kế. IT bổ sung ép va chạm tuyệt đối bằng `CyclicBarrier`: đúng 1 winner |
| 4 (ngắt mạch) | Nguồn trỏ `https://khong-ton-tai-that.invalid/docs`, ép chạy 3 lần trên container | Lần 1 `FAILED` (auto_sync vẫn true) → lần 2 `FAILED` (vẫn true) → **lần 3 `FAILED` → `auto_sync_enabled=false`, `sync_status=BROKEN`, `last_error` giữ nguyên lý do, `next_sync_at=null`**. Chu kỳ sau không tạo thêm run nào |
| 5 (không đốt tiền) | 2 chu kỳ auto-sync liên tiếp trên nguồn jsoup.org 6 trang (2 bài đã PUBLISHED + bật Fin) | Cả 2 chu kỳ ra `unchanged=6, created=0, updated=0`. **Qdrant `points_count`: 25 → 25. Số dòng outbox: 4 → 4** — 0 event mới nghĩa là ai-service không hề được gọi, tức 0 lời gọi embedding |

**Dọn dẹp sau kiểm chứng:** gỡ 2 container instance phụ; xoá 6 nguồn test + toàn bộ content/run/chunk của tenant test qua `DELETE /sources/{id}?deleteContents=true`. Nhân tiện dọn 2 thứ rác có từ trước: 1 doc OpenSearch mồ côi (tenant đã 0 content trong Postgres — dư từ một lần chạy `SourceContentUpserterG2IT` mà phần ghi chỉ mục về sau cuộc dọn của `@AfterEach`) làm Qdrant/OpenSearch lệch 10/11, và các message trong `knowledge.content.changed.dlq`. Trạng thái cuối: **Qdrant = OpenSearch**, `orphan_runs=0`, outbox không có dòng PENDING/FAILED nào.

**Còn tồn, cố ý:**
- `SourceContentUpserterG2IT` phải nới cửa sổ chờ 8s/10s → 20s/30s. Chạy riêng từng test thì 10s luôn đủ, nhưng chạy cả lớp thì 3 test bắn event nối đuôi và ai-service xử lý tuần tự (mỗi content chờ gọi embedding của nhà cung cấp ngoài) nên test thứ 2/3 vượt trần dù đường đi hoàn toàn đúng. **Không phải hồi quy của H** — đã xác minh bằng cách chạy riêng test bị fail: xanh.
- **Chưa có UI cho H.** Cờ `autoSyncEnabled`/`syncIntervalMinutes`/`nextSyncAt` đã có đủ ở cả 3 DTO nên frontend gọi được ngay, nhưng chưa có ô chọn nào trong wizard/modal sửa nguồn. Bật auto-sync hiện phải qua `PATCH /sources/{id}`.
- Chưa kiểm ca nguồn `PDF_UPLOAD` bật auto-sync (không cấm, nhưng file S3 ở URL cố định thì gần như luôn `unchanged` — vô hại và vô nghĩa).

---

## Phụ lục 1 — Tổng hợp thay đổi schema

Gom một chỗ để không sót bước SQL tay. **Bốn việc phải chạy tay, `ddl-auto=update` không tự làm được** (bảng dưới đã cập nhật sau khi thi công G1/H1 — hai dòng đó lúc lập kế hoạch ghi nhầm là "tự động"):

| GĐ | Thay đổi | Tự động? |
|---|---|---|
| D1 | `knowledge_contents.external_ref` (String, nullable) | Tự động (Hibernate) |
| D1 | `knowledge_contents.external_hash` (String(64), nullable) | Tự động (Hibernate) |
| **D1** | `CREATE UNIQUE INDEX CONCURRENTLY idx_kcontent_source_ref ON knowledge_contents (tenant_id, source_id, external_ref) WHERE source_id IS NOT NULL AND external_ref IS NOT NULL;` | **Thủ công (psql)** |
| **C6** | `VersionTrigger` thêm `RESTORE` → `ALTER TABLE … DROP/ADD CONSTRAINT` | **Thủ công (psql)** |
| D5 | Bảng `source_sync_runs` + enum mới | Tự động (Hibernate, bảng mới) |
| **G1** | `knowledge_sources`: `auto_publish`, `default_fin_enabled`, `default_copilot_enabled` | **Thủ công (psql)** — `ADD COLUMN ... NOT NULL` không kèm `DEFAULT` thất bại trên bảng đã có dòng |
| **H1** | `knowledge_sources`: `auto_sync_enabled` | **Thủ công (psql)** — cùng lý do G1: `ADD COLUMN auto_sync_enabled BOOLEAN NOT NULL DEFAULT false` |
| H1 | `knowledge_sources`: `sync_interval_minutes`, `next_sync_at` (nullable) + index `idx_ksource_next_sync` | Tự động (Hibernate) |
| F1 | Bảng `knowledge_outbox_events` | Tự động (Hibernate, bảng mới) |

**Quy luật rút ra:** cột **mới trên bảng CŨ đã có dữ liệu** mà `NOT NULL` thì luôn phải chạy tay kèm `DEFAULT`; cột nullable và bảng hoàn toàn mới thì Hibernate tự lo. Áp dụng cho mọi cột thêm sau này.

---

## Phụ lục 2 — Liên kết ngầm giữa 2 service, dễ vỡ im lặng

`knowledge-service` (Java) và `ai-service` (Python) nối với nhau bằng **quy ước, không bằng kiểu dữ liệu**. Ba chỗ sửa một bên thì phải sửa bên kia:

1. **`touchesIndex` ↔ `_chunk_payload()`** — `KnowledgeContentService.java:129-134` đã ghi sẵn cảnh báo này trong comment. Thêm field vào payload (A2 thêm `title`, D8 thêm `external_ref`) mà quên `touchesIndex` → sửa field đó không đồng bộ lại chỉ mục, **không có lỗi nào được ném ra**.
2. **Tên queue** `knowledge.content.changed` — `RabbitMQConfig.java:31` khai báo, `ai-service` tham chiếu bằng chuỗi. Đổi tên = mất toàn bộ event, im lặng.
3. **`LocalDateTime` không kèm timezone** — `_parse_java_ts()` trong `knowledge_sync.py` giả định UTC tường minh. Đổi kiểu thời gian bên Java là phá chỗ này.

---

## Phụ lục 3 — Việc còn tồn, không thuộc giai đoạn nào

- **Hồi quy tay F1→F8 và B2 chưa ai bấm thử trên UI thật** (`knowledge-feature-plan-v0.2.md §7` — mọi giai đoạn tự đánh dấu xong, "chờ kiểm tra tay"). Giai đoạn E xây trực tiếp lên trang Sources/Manage sources của F2/F8; nếu hai trang đó đang có lỗi chưa phát hiện thì lỗi mới của E sẽ trộn lẫn vào và rất khó tách. **Nên làm hồi quy đó trước khi bắt đầu E.**
- Hai task hoãn từ `…-plan-v0.1.md §7`: R7 (nút chèn ảnh có upload thật trong editor) và R8 (sửa trạng thái Epic 5.3 và bổ sung mục F9 vào tài liệu cũ). Không chặn gì, làm khi rảnh.

---

## Phụ lục 4 — Ngoài phạm vi, cố ý

Giữ nguyên `…-plan-v0.1.md §10`, nhắc lại để không bị kéo phạm vi giữa chừng:

- Connector OAuth (Confluence/Notion/Guru/Zendesk) — vẫn hoãn.
- RSS/Atom, YouTube transcript, Google Docs/Sheets công khai.
- **Render JavaScript** — SPA không có SSR sẽ crawl ra trang rỗng. Cần headless browser, chi phí hạ tầng khác hẳn.
- **Né bot protection** — Cloudflare trả `403` cho `NexusHubBot` là giới hạn **chấp nhận được**. Không giả UA trình duyệt, không giải captcha. Báo lỗi rõ ở `last_error`.
- Trích xuất bảng/hình trong PDF thành cấu trúc; OCR cho PDF scan.
- Duyệt lô (batch review) trước khi publish.
- Đa ngôn ngữ tự động cho nội dung crawl.
