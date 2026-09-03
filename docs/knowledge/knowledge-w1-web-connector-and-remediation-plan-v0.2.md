# Knowledge Hub — W1 v0.2: đánh giá lại v0.1 + kế hoạch điều chỉnh

> **Trạng thái: 📋 Kế hoạch, chưa code.** Viết 2026-08-29 sau khi đọc lại code thật (`knowledge-service`, `ai-service/app/ingestion`, `ai-service/app/pipeline/retrieval.py`, `docker-compose.yml`). Mọi số dòng dưới đây trích từ code tại thời điểm viết, đã tự kiểm chứng lại từng dòng chứ không chép từ v0.1.
>
> **Quan hệ với v0.1** (`knowledge-w1-web-connector-and-remediation-plan-v0.1.md`): **kế thừa, không thay thế toàn bộ.** Phần lớn v0.1 vẫn đúng và giữ nguyên (§6 liệt kê rõ). Tài liệu này sửa **thứ tự thi công** và bổ sung **4 việc v0.1 bỏ sót**, trong đó có 1 việc là điều kiện cần của chính §4.3 v0.1.

---

## 1. Kết luận ngắn

**v0.1 không sai và không lỗi thời.** Đã kiểm chứng lại 12/12 khoản nợ N1→N12: tất cả vẫn còn nguyên trong code, không có gì được sửa từ 2026-08-26 tới nay (`git log -- backend/knowledge-service` không có commit code nào sau `e947f36 docs:`). Mô hình dữ liệu v0.1 chốt (1 trang = 1 `KnowledgeContent`, khoá `(sourceId, external_ref)`, 2 cột nullable thay vì bảng mới) là **lựa chọn đúng**, tôi không đề xuất đổi.

**Nhưng v0.1 có một khẳng định sai ở đúng chỗ quan trọng nhất**, và nó kéo theo sai thứ tự thi công:

> §4.3 v0.1: *"Đầu ra là Markdown có dòng trống giữa các đoạn → `chunker.py` chạy đúng nhánh chính, chunk khớp ranh giới ngữ nghĩa. **Không cần sửa một dòng nào ở `ai-service`.**"*

Khẳng định này **ngược với thực tế**. `chunker.py` chỉ biết **cắt**, không bao giờ **gộp**. Cho nó Markdown đẹp thì nó cắt đúng ranh giới nhưng sinh ra một đống chunk vụn (mỗi dòng heading = 1 chunk = 1 vector). Nói cách khác: W2 (trích xuất Markdown sạch) **một mình nó sẽ làm chất lượng crawl xấu đi ở một mặt khác**, chứ không phải cải thiện thuần. Xem §3.

Hệ quả về kế hoạch: **phải sửa `chunker.py` trước khi xây crawler**, không phải sau. Xây crawler 200 trang trên một chunker hỏng chỉ là nhân bản lỗi lên 200 lần — và mỗi lần nhân bản đó tốn tiền embedding thật.

---

## 2. Phần v0.1 đã kiểm chứng lại: còn đúng nguyên

| # | Khoản nợ v0.1 nêu | Kiểm chứng 2026-08-29 | Kết luận |
|---|---|---|---|
| N1 | 1 source ↔ tối đa 1 content | `KnowledgeContentRepository.java:44` — `Optional<KnowledgeContent> findByTenantIdAndSourceId(...)` | ✅ còn |
| N2 | Crawl đúng 1 trang | `KnowledgeSourceService.java:88-93` — `Jsoup.parse(...)` một lần | ✅ còn |
| N3 | `doc.body().text()` nuốt cấu trúc | `KnowledgeSourceService.java:91` | ✅ còn — xem §3 |
| N4 | Sync đồng bộ | `KnowledgeSourceController.java:33-37` trả `SyncResultResponse` ngay | ✅ còn |
| N5 | Không có lịch | `KnowledgeServiceApplication.java` chỉ có `@EnableFeignClients` + `@SpringBootApplication` | ✅ còn |
| N6 | Content từ nguồn không tới AI | `upsertContent()` tạo `DRAFT`, `finEnabled` mặc định `false` | ✅ còn — và **nặng hơn v0.1 mô tả**, xem §4.2 |
| N7 | Không sửa được source | `KnowledgeSourceController.java` đúng 4 endpoint: `POST` / `GET` / `POST /{id}/sync` / `DELETE /{id}` | ✅ còn |
| N8 | Xoá source để lại content mồ côi | `KnowledgeSourceService.java:70` — chỉ `sourceRepository.delete(source)` | ✅ còn |
| N9 | Event mất khi Rabbit chết | `ContentChangedEventPublisher.java` — `catch { log.error }` rồi đi tiếp | ✅ còn |
| N10 | Version không restore được | `KnowledgeContentService` chỉ có `listVersions()` (:116) | ✅ còn — và có bẫy mới, xem §4.3 |
| N11 | Bulk thiếu `SET_HELPCENTER_ENABLED` | `BulkActionType.java` — 6 giá trị, không có | ✅ còn |
| N12 | Search không lọc `reviewStatus` | `buildSearchSpec()` không có nhánh | ✅ còn |

**Khuôn outbox v0.1 định sao chép cũng có thật:** `conversation-service/model/ConversationOutboxEvent.java`, `ConversationOutboxStatus.java`, `service/ConversationOutboxPublisher.java`, `ConversationOutboxCleanupJob.java`. Sao chép được, không phải thiết kế mới.

**Hạ tầng: không cần thêm gì.** `docker-compose.yml` đã có postgres 18.4, redis 8.6, rabbitmq 4.3, **qdrant v1.19.0**, opensearch 2.19.1 (dòng 55–82). Toàn bộ kế hoạch W1 (cả v0.1 lẫn v0.2) **không thêm một service nào vào compose** — crawler chạy trong `knowledge-service`, scheduler chạy trong `knowledge-service`; không cần headless browser, không cần ShedLock, không cần message broker thứ hai.

---

## 3. Trả lời câu hỏi: chia theo `\n\n` có phải bug không?

**Câu trả lời ngắn: không phải bug theo nghĩa "code chạy sai so với ý định", nhưng là một khiếm khuyết thiết kế thật, và nó đang làm hỏng chất lượng trả lời của Fin ngay bây giờ.**

### 3.1. Vì sao "không phải bug"

`app/ingestion/chunker.py:1-12` khai báo tường minh phạm vi của chính nó:

> *"v0.1 scope: paragraph-based splitting (blank-line-delimited) — the 3 demo docs (`seed_data/kb/*.md`) were written with one self-contained fact per paragraph, so this needs no NLP."*

Và đúng là như vậy. Mở `seed_data/kb/pricing.md` ra: mỗi đoạn là một sự thật trọn vẹn dài 200–400 ký tự ("Gói Pro: 490.000đ/tháng… lưu trữ 50GB, hỗ trợ qua email trong 24 giờ làm việc."). Corpus đó được **viết riêng cho chunker này**. Code làm đúng cái nó nói nó làm.

### 3.2. Vì sao vẫn là khiếm khuyết thật

Giả định "1 đoạn = 1 sự thật trọn vẹn 200–800 ký tự" **không đúng với Markdown người dùng thật gõ trong editor**. Bốn lỗi cụ thể, tất cả đều đọc được từ `chunk_text()` (`chunker.py:45-55`):

**(a) Không có sàn kích thước, không bao giờ gộp.** `chunk_text()` chỉ có nhánh *cắt nhỏ* (`_split_oversized` khi đoạn > `max_chars`), **không có nhánh gộp** khi đoạn quá ngắn. Hệ quả với một bài viết tay bình thường:

```markdown
## Chính sách đổi trả

Áp dụng cho đơn hàng trong 7 ngày kể từ khi nhận hàng.

- Sản phẩm còn nguyên tem
- Có hoá đơn
```

→ ra **3 chunk**, trong đó chunk đầu là chuỗi `"## Chính sách đổi trả"` (21 ký tự). Chunk đó được:

- gọi 1 lần API embedding (`seed.py:87`) — tốn tiền
- ghi 1 point vào Qdrant + 1 doc vào OpenSearch
- và **cạnh tranh một suất** trong `RERANK_CANDIDATES = 10` rồi `RESULT_LIMIT = 5` (`retrieval.py:25-26`)

Một câu hỏi của khách chỉ được 5 chunk cuối cùng đi vào prompt. Để một suất cho chuỗi 21 ký tự không mang thông tin là mất 20% ngân sách ngữ cảnh.

**(b) Không có ngữ cảnh tiêu đề.** Chunk `"- Sản phẩm còn nguyên tem\n- Có hoá đơn"` được lưu **trần**. Nó không biết mình thuộc mục "Chính sách đổi trả". Khi retrieval trả nó về, LLM nhận được một danh sách điều kiện không rõ là điều kiện của cái gì. Đây là lỗi thầm lặng nhất: hệ thống không báo lỗi, chỉ trả lời sai một cách tự tin.

**(c) Không có overlap.** Sự thật nằm vắt qua ranh giới đoạn (định nghĩa ở đoạn 1, điều kiện ở đoạn 2) thì **không bao giờ** lấy được nguyên vẹn trong 1 chunk.

**(d) Cấu trúc Markdown bị xé không lường trước.** Bảng Markdown, khối code rào ba backtick có chứa dòng trống, danh sách viết cách dòng — tất cả bị `_PARAGRAPH_SPLIT_RE` (`chunker.py:22`, `r"\n\s*\n"`) cắt giữa chừng. Một khối code bị cắt đôi giữa hai dấu rào thì cả hai nửa đều vô nghĩa.

### 3.3. Điểm mấu chốt cho kế hoạch crawl

Nội dung crawl **hiện đang đi đường khác** với nội dung viết tay, và đó là lý do §4.3 v0.1 sai:

| Nguồn | `body` trông thế nào | `chunk_text()` chạy nhánh nào | Kết quả |
|---|---|---|---|
| Viết tay (Markdown editor) | Có `\n\n` thật | **Nhánh chính** — cắt theo đoạn | Chunk vụn, không ngữ cảnh (§3.2) |
| `WEBSITE_CRAWL` hôm nay | `doc.body().text()` = **1 dòng duy nhất, 0 ký tự xuống dòng** (`KnowledgeSourceService.java:91`) | Regex **không khớp gì** → toàn bộ trang rơi vào `_split_oversized()` | Chunk **đều 800 ký tự** nhưng ranh giới tuỳ tiện + menu/footer trộn vào chunk 0 |

Nếu làm W2 của v0.1 (trích xuất ra Markdown đẹp) mà **không** sửa chunker, nội dung crawl chuyển từ cột dưới lên cột trên — tức là **đổi từ lỗi "chunk đều nhưng cắt sai" sang lỗi "chunk đúng ranh giới nhưng vụn và mất ngữ cảnh"**. Không phải cải thiện thuần. Đó là lý do §5 đặt việc sửa chunker **trước** crawler, không phải sau.

---

## 4. Bốn việc v0.1 bỏ sót

### 4.1. K1 — Citation của Fin **không thể** trỏ về trang gốc (v0.1 khẳng định ngược lại)

v0.1 §3 quyết định #1 lấy lý do chính là: *"citation của Fin trỏ đúng trang, không trỏ vào một khối gộp 50 trang"*. Lý do đó đúng về nguyên tắc, nhưng **đường ống hiện tại không có chỗ nào mang URL đi**:

- `_chunk_payload()` (`seed.py:60-77`) mang: `document_id`, `tenant_id`, `chunk_index`, `content`, `visibility`, `owner_id`, `effective_from/to`, `authority_level`, `fin_enabled`, `copilot_enabled`. **Không có `title`, không có URL.**
- `CitationForAssembly` (`schemas/pipeline_io.py:278-280`) chỉ có `chunk_id` + `effective_to`.

Nghĩa là dù có cắt đúng 1 trang = 1 content, Fin vẫn **không hiển thị được** "nguồn: https://docs.example.com/refund". Muốn đạt được lợi ích mà v0.1 lấy làm lý do chính, phải thêm `title` + `external_ref` vào chunk payload — **một thay đổi ở `ai-service`**, đúng thứ v0.1 nói là không cần.

Ràng buộc ngầm đã được ghi sẵn trong code: `KnowledgeContentService.java:129-134` cảnh báo `touchesIndex` phải khớp đúng danh sách field có trong `_chunk_payload()`. Thêm `title` vào payload thì **phải** thêm `title` vào `touchesIndex`, nếu không sửa tiêu đề sẽ không đồng bộ lại chỉ mục.

### 4.2. K2 — `syncSource()` **không bắn event nào cả**

v0.1 ghi N6 là *"content từ nguồn không bao giờ tự tới AI"* vì nó ở trạng thái `DRAFT`. Đọc kỹ hơn thì vấn đề sâu hơn thế: `KnowledgeSourceService` **không có `ApplicationEventPublisher`**, và `upsertContent()` gọi thẳng `contentRepository.save()` (:138, :154) chứ không đi qua `KnowledgeContentService`. Nghĩa là:

- Sync tạo DRAFT → không event (đúng, DRAFT chưa cần index).
- **Nhưng nếu sau này cho phép sync ghi đè bản đã PUBLISHED** (đúng thứ v0.1 §4.4 đề xuất cho nguồn `autoPublish`) mà vẫn giữ `contentRepository.save()` trực tiếp → **DB đổi, Qdrant/OpenSearch giữ nội dung cũ, không ai biết**. Đây chính xác là lỗi lớp B0-A mà `knowledge-b0-index-sync-fix-plan-v0.1.md` đã tốn công chữa một lần.

v0.1 §4.7 đã cẩn thận yêu cầu nhánh *tạo mới* auto-publish phải đi qua `publishContent()`. Cần nói rõ thêm: **nhánh cập nhật cũng phải đi qua `updateContent()`**, và W8 không được viết `contentRepository.save()` ở bất kỳ đâu.

### 4.3. K3 — Restore version (R3) là **tiền đề** của W8, không phải việc độc lập

v0.1 §8 xếp R3 vào "Giai đoạn R — độc lập, không phụ thuộc gì". Nhưng §4.4 lại cho nguồn `autoPublish=true` **ghi đè cả bản PUBLISHED**. Ghép hai điều đó: một crawl hỏng (site đổi layout, trả trang lỗi 200 OK có nội dung rác) sẽ đè lên bài người thật đã biên tập, và **không có đường lùi** vì restore chưa tồn tại. → **R3 phải xong trước W8.**

**Bẫy đi kèm khi làm R3** (v0.1 không nêu): snapshot version được ghi **SAU** khi mutate, không phải trước — `KnowledgeContentService.java:195-208`: `contentRepository.save(content)` chạy ở dòng 195, rồi `bodySnapshot(saved.getBody())` ở dòng 203 mới chụp. Nên danh sách version là chuỗi **trạng thái sau mỗi lần sửa**, không phải trạng thái trước. Endpoint restore vì vậy phải lấy **phần tử thứ 2** trong `findByContentIdOrderByCreatedAtDesc` để có "bản trước đó", không phải phần tử đầu. Làm sai chỗ này thì nút Restore sẽ khôi phục về đúng cái đang hiển thị và trông như không có tác dụng gì.

### 4.4. K4 — Embedding gọi tuần tự từng chunk một

`ingest_chunks()` (`seed.py:80-93`) lặp `for chunk in chunks` và `await llm_gateway.embed_text(...)` **một lần cho mỗi chunk**, tuần tự; `osc.index_chunk` cũng nằm trong cùng vòng lặp đó, cũng từng cái một. Với 1 bài viết tay 10 chunk thì không ai để ý. Với crawl 50 trang × ~10 chunk = **500 lời gọi HTTP nối đuôi**.

Đây chính là rủi ro #7 v0.1 đã linh cảm ("`ai-service` chưa từng nhận 50 event trong vài giây") nhưng chưa chỉ ra được nguyên nhân. Nguyên nhân nằm ở đây, và cách chữa rẻ: gom batch embedding (Gemini nhận nhiều text một lượt) + `bulk` thay cho `index_chunk` từng cái. Không đổi kiến trúc, chỉ đổi hình dạng vòng lặp.

---

## 5. Kế hoạch điều chỉnh

Bốn lát cắt. Khác v0.1 ở **thứ tự** và ở lát Q (hoàn toàn mới).

### Lát Q — Chất lượng chunk (MỚI, làm trước tất cả)

Mục tiêu: **chứng minh 1 trang cho ra chunk tốt, trước khi xây thứ sinh ra 200 trang.** Ước lượng 1–2 ngày.

| # | Việc | File |
|---|---|---|
| Q1 | `HtmlContentExtractor` — chọn vùng nội dung (`main`/`article`/`[role=main]`/`#content`/`.content`, fallback `body`), xoá `script,style,nav,footer,header,aside,form,noscript,iframe,svg,button`, sinh Markdown (`h1..h6`→`#`, `p`→đoạn cách dòng trống, `li`→`- `, `pre/code`→khối rào, `a`→`[text](abs:href)`). **Vẫn chỉ `SINGLE_PAGE`, chưa có crawler.** (= W2 của v0.1, kéo lên trước) | `knowledge-service/service/HtmlContentExtractor.java` (mới) |
| Q2 | **`chunker.py` v0.2** — xem đặc tả bên dưới | `ai-service/app/ingestion/chunker.py` |
| Q3 | Thêm `title` vào `_chunk_payload()` + `KBChunk`; thêm `title` vào `touchesIndex` bên Java (K1). Phần `external_ref` chờ W1 có cột rồi nối sau (W11) | `ai-service/app/ingestion/seed.py`, `schemas/entities.py`, `knowledge-service/…/KnowledgeContentService.java:129` |
| Q4 | Batch embedding + bulk index trong `ingest_chunks()` (K4) | `ai-service/app/ingestion/seed.py`, `app/clients/llm_gateway.py`, `app/clients/opensearch.py` |
| Q5 | **Cổng kiểm chứng:** lấy 1 trang docs thật + 1 bài viết tay thật, chạy qua Q1→Q2, **đổ danh sách chunk ra file và đọc bằng mắt**. Chunk còn vụn / còn mất ngữ cảnh → quay lại Q2, **không đi tiếp lát W** | thủ công |

**Đặc tả `chunker.py` v0.2** — giữ chữ ký `chunk_text(text, max_chars)` để `build_chunks()` và 2 caller hiện có (`seed.py`, `knowledge_sync.py`) không phải đổi:

1. **Cắt theo cấu trúc Markdown trước, đoạn sau.** Nhận biết dòng heading `^#{1,6} `; giữ khối rào ba backtick và khối bảng `|…|` **nguyên vẹn, không bao giờ cắt vào trong**.
2. **Gộp có sàn.** Thêm `min_chars` (đề xuất 300) và `target_chars` (đề xuất 900): gộp các đoạn liên tiếp **trong cùng một mục** cho tới khi đạt `target_chars`; không bao giờ phát ra chunk < `min_chars` trừ khi đó là toàn bộ tài liệu. Đây là thứ chữa lỗi (a) §3.2 — hôm nay hàm chỉ biết cắt.
3. **Tiền tố đường dẫn tiêu đề.** Mỗi chunk mở đầu bằng `# A > ## B` của mục chứa nó, rồi tới nội dung. Embed **cả tiền tố** (đó là điểm của việc này) và lưu nguyên chuỗi đó vào `content` — chữa lỗi (b).
4. **Overlap ~100 ký tự** (1 câu trọn vẹn) giữa 2 chunk liền kề **trong cùng mục**; không overlap qua ranh giới heading — chữa lỗi (c).
5. Giữ nguyên `_SENTENCE_BOUNDARY_RE` (`chunker.py:24-26`) làm nhánh dự phòng cho đoạn quá dài — nhận xét về số tiền Việt `490.000đ` trong đó là đúng và có giá trị, không đụng vào.

**Sau Q2 phải nạp lại toàn bộ chỉ mục.** Công cụ đã có sẵn, không phải viết mới: `knowledge_sync.resync_tenant()` — nó bắn 1 event `PUBLISHED` giả cho mỗi content, đi qua đúng đường xoá-rồi-nạp-lại đã idempotent. `chunk_id` là `uuid5(document_id, chunk_index)` và `handle_content_changed()` xoá theo `document_id` **trước** khi nạp, nên số chunk thay đổi vẫn an toàn, không để lại chunk mồ côi.

### Lát R — Dọn nợ (giữ v0.1, sửa thứ tự)

| # | Việc | Đổi so với v0.1 |
|---|---|---|
| R6 | `ContentSummaryResponse` — bỏ `body` khỏi list/search | **Giữ nguyên vị trí đầu tiên.** v0.1 đúng: đây là điều kiện cần của W7 |
| R1 | `PATCH /sources/{id}` | giữ nguyên |
| R2 | `DELETE /sources/{id}?deleteContents=` + Feign xoá file S3 | giữ nguyên |
| R5 | Filter `reviewStatus` trong search | giữ nguyên |
| R4 | Bulk `SET_HELPCENTER_ENABLED` | giữ nguyên |
| **R3** | **Restore version** (+ `ALTER TABLE` enum `VersionTrigger`) | **Đổi từ "độc lập" → tiền đề bắt buộc của W8** (K3). Kèm bẫy "lấy phần tử thứ 2" ở §4.3 |
| R7, R8 | Nút chèn ảnh có upload; cập nhật trạng thái 2 tài liệu cũ | **Hoãn** — không chặn gì, làm khi rảnh |

### Lát W — Web connector v2

**W'a — crawl dùng được (chưa tự động):**

| # | Việc | Ghi chú |
|---|---|---|
| W1 | Schema `external_ref` + `external_hash` + unique index tạo tay + repository `List`/`…AndExternalRef` + **luật backfill dữ liệu cũ** | Giữ **nguyên xi** §4.1 v0.1 — phần đó viết đúng và kỹ, đặc biệt luật backfill |
| W3 | `UrlNormalizer` + lọc host/đuôi/pattern | giữ nguyên |
| W4 | `SitemapReader` (robots.txt → `Sitemap:` → `/sitemap.xml`, đệ quy sitemap index) | giữ nguyên |
| W5 | `WebCrawler` — BFS theo `maxDepth`/`maxPages`, nhịp ≥1 req/s cùng host, tôn trọng robots, UA `NexusHubBot/1.0`, xử lý `429`/`Retry-After` | giữ nguyên. §4.6 v0.1 đúng và không thương lượng |
| W6 | `SourceSyncRun` + enum mới trên bảng mới | giữ nguyên (né CHECK constraint — đúng) |
| W7 | `syncSource()` viết lại: `202` + `runId`, `@Async` executor riêng, upsert theo trang, so `external_hash`, đếm số liệu, `pruneMissing` | giữ nguyên |
| W9 | `GET /sources/{id}/runs(/{runId})` | giữ nguyên |
| **W11** | **Nối `external_ref` vào chunk payload** (phần còn lại của Q3/K1) → Fin trích dẫn được URL trang gốc | **MỚI** |

Sau W'a: crawl 50 trang → 50 `DRAFT`. Người dùng dùng bulk `PUBLISH` + `SET_FIN_ENABLED` đã có sẵn — **1 thao tác, không phải 50**. Đây là mốc "dùng được thật" và nên dừng lại kiểm chứng ở đây trước khi đi tiếp.

**W'b — tự động hoá (chỉ làm sau khi W'a chạy đúng trên 1 site thật):**

| # | Việc |
|---|---|
| O1–O5 | **Outbox** (nguyên khuôn `conversation-service`, giữ y §6 v0.1) |
| W8 | 3 cờ `auto_publish`/`default_fin_enabled`/`default_copilot_enabled` + luật ghi đè bản PUBLISHED. **Mọi lối ghi đi qua `publishContent()`/`updateContent()`, cấm `contentRepository.save()` trực tiếp** (K2) |
| W10 | Cải thiện trích xuất PDF (`setSortByPosition`, ghép dòng thành đoạn, lọc header/footer lặp) |

> **Đổi thứ tự đáng kể so với v0.1:** v0.1 xếp Outbox (giai đoạn O) **trước cả** giai đoạn W, lý do là "W sinh event theo lô 50". Đọc code kỹ thì lý do đó chỉ đúng với **W8**: W'a chỉ tạo `DRAFT`, mà `syncSource()` hiện **không bắn event nào** (§4.2) — nên W'a phát sinh ~0 event và không cần outbox. Chuyển outbox thành tiền đề của **W8** thay vì của toàn bộ W giúp có crawler chạy được sớm hơn ~5 hạng mục, mà không nhận thêm rủi ro nào.

### Lát S — Auto-sync theo lịch

Giữ **nguyên** §5 v0.1: 3 cột `auto_sync_enabled`/`sync_interval_minutes`/`next_sync_at`, `@Scheduled` 60s theo khuôn `ConversationServiceApplication`, claim bằng `UPDATE … WHERE status='PENDING'`, rải `next_sync_at` ngẫu nhiên chống bão đồng thời, ngắt mạch sau 3 lần `FAILED`. Không có gì để sửa.

### Thứ tự đề xuất

```
Q1 → Q2 → Q3 → Q4 → Q5   (cổng: đọc chunk bằng mắt; không đạt thì quay lại Q2)
  → R6 → R1 → R2 → R5 → R4 → R3
    → W1 → W3 → W4 → W5 → W6 → W7 → W9 → W11        [W'a: crawl dùng được]
      → (kiểm chứng trên 1 site thật)
      → O1..O5 → W8 → W10                            [W'b: tự động hoá]
        → S1 → S2 → S3
          → F10 (frontend, bám theo như §8 v0.1)
```

---

## 6. Phần v0.1 giữ nguyên, không đề xuất đổi

Ghi rõ để khỏi phải đọc lại v0.1 mà đoán:

- **§3 quyết định #1** — 1 trang = 1 `KnowledgeContent`, khoá `(sourceId, external_ref)`. Đúng: giữ nguyên toàn bộ máy móc search/bulk/folder/event đã có.
- **§3 quyết định #2** — 2 cột nullable thay vì bảng `SourceDocument`. Đúng: bảng riêng buộc mọi query hiện có phải join.
- **§3 quyết định #3** — trạng thái đang-chạy ở bảng mới `SourceSyncRun`, không thêm giá trị vào enum cũ. Đúng, né đúng bẫy CHECK constraint của `ddl-auto=update`.
- **§3 quyết định #4** — crawl chạy trong `knowledge-service`, không tách service. Đúng: `fetchBytesSafely()` (`KnowledgeSourceService.java:167-190`) đã validate SSRF ở **từng hop redirect**, đó là tài sản không nên bỏ lại phía sau.
- **§3 quyết định #5** — không thêm thư viện readability. Đồng ý.
- **§3 quyết định #7** — `pruneMissing` mặc định tắt. Đúng, và quan trọng.
- **§4.1** — luật backfill `external_ref` cho dữ liệu cũ. Viết rất kỹ, giữ nguyên từng dòng.
- **§4.4** — so hash để bỏ qua trang không đổi (`SKIPPED_UNCHANGED`). Đây là thứ khiến auto-sync khả thi về chi phí.
- **§4.6** — robots.txt, nhịp 1 req/s, UA tường minh. Không thương lượng.
- **§6** — outbox sao khuôn `conversation-service`, ghi row trong **chính** transaction nghiệp vụ. Đúng trọng tâm của outbox.
- **§9 rủi ro #1, #5, #6** — backfill nhân đôi content; `@Async` + `@Transactional` self-invocation; `body` trong list/search thành điều kiện cần. Cả ba đều thật.
- **§10 ngoài phạm vi** — không đổi. Đặc biệt: **không render JavaScript**, không né bot protection.

---

## 7. Rủi ro mới (ngoài §9 v0.1)

1. **Đổi chunker làm đổi câu trả lời của Fin.** Sau Q2 + `resync_tenant()`, mọi chunk trong Qdrant/OpenSearch đổi hình dạng. Câu hỏi hôm qua trả lời đúng có thể hôm nay trả lời khác. Cần chốt trước một bộ ~10 câu hỏi mẫu trên KB hiện tại, chạy trước/sau để so — nếu không thì "cải thiện" chỉ là niềm tin.
2. **Tiền tố tiêu đề làm phình chunk.** Tiền tố `# A > ## B` chiếm chỗ trong `max_chars`. Với heading dài, phần nội dung thật bị ép nhỏ lại. Phải tính `target_chars` **sau khi trừ** độ dài tiền tố, không phải trước.
3. **Batch embedding đổi ngữ nghĩa lỗi.** Hôm nay 1 chunk lỗi = 1 chunk thiếu. Batch mà không xử lý lỗi từng phần thì 1 chunk lỗi = mất cả lô. Phải giữ nguyên tắc "lỗi lẻ không làm hỏng cả tài liệu" mà `resync_tenant()` đã áp dụng ở mức content.
4. **Overlap làm tăng số chunk ~15–25%** → tăng chi phí embedding và số point trong Qdrant tương ứng. Chấp nhận được, nhưng phải biết trước để không ngạc nhiên khi nhìn hoá đơn.

---

## 8. Việc còn tồn, không thuộc lát nào

Giữ nguyên ghi chú cuối v0.1: **hồi quy tay F1→F8 và B2 chưa ai bấm thử trên UI thật** (`knowledge-feature-plan-v0.2.md §7` — mọi giai đoạn tự đánh dấu ✅ "chờ kiểm tra tay"). W1 xây trực tiếp lên trang Sources và Manage sources của F2/F8; nếu hai trang đó đang có lỗi chưa phát hiện thì lỗi mới của W sẽ trộn lẫn vào và rất khó tách.
