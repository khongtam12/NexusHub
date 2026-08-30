# Knowledge Hub — W1: Web connector v2 + dọn nợ (v0.1)

> **Trạng thái: 📋 Kế hoạch, chưa code.** Viết sau đợt rà soát 2026-08-26 (đọc code thật `knowledge-service`, `ai-service`, `storage-service`, `frontend/web` — mọi số dòng dưới đây trích từ code tại thời điểm viết, không suy đoán).
>
> **Mục tiêu người dùng đặt ra:** hoàn thiện Knowledge, và **bổ sung năng lực kết nối nguồn công khai / website** bên cạnh 2 nhánh đã có. Tài liệu này lấy đúng đó làm trục chính (§4, §5); phần dọn nợ (§7) là điều kiện cần để trục chính không xây trên nền hỏng.
>
> **Đính chính phạm vi (2026-08-26, người dùng nêu rõ):** manual content và upload PDF **giữ nguyên, không bỏ, không thay thế**. Bản nháp đầu của tài liệu này diễn đạt là "dịch trọng tâm từ viết tay + upload sang kết nối" — đọc dễ nhầm thành thay thế. Xem §1.1.
>
> Quan hệ với tài liệu cũ: nối tiếp `knowledge-feature-plan-v0.2.md` (F1→F5 đã code xong) và `knowledge-epic6-external-sync-plan-v0.1.md` (connector v1). **Không thay thế** tài liệu nào — v1 của connector vẫn đúng với những gì nó đặt ra, chỉ là phạm vi v1 quá hẹp so với mục tiêu mới.

---

## 1. Vì sao có tài liệu này

Connector hiện tại được thiết kế ở `knowledge-epic6-external-sync-plan-v0.1.md` với phạm vi cố ý rất hẹp: **1 nguồn = 1 URL = 1 trang = 1 bài viết**, trigger tay. Ở mức "chứng minh đường ống chạy" thì đủ. Nhưng để **thay thế** việc viết tay bằng việc kết nối nguồn công khai thì mô hình đó không dùng được:

- Một website tài liệu thật có 30–500 trang. Mô hình 1:1 buộc người dùng tạo 500 nguồn bằng tay.
- Sau khi sync, mỗi bài ra ở trạng thái `DRAFT` + `finEnabled=false` → phải mở từng bài, publish, bật Fin. 500 lần.
- Không có lịch → website đổi nội dung, KB đứng im cho tới khi ai đó nhớ bấm Sync.

Nghĩa là: **hạ tầng crawl đã có (SSRF guard, fetch theo từng hop, Jsoup, PDFBox), nhưng mô hình dữ liệu và vòng đời vận hành chưa cho phép dùng nó ở quy mô thật.** Đây là việc phải sửa ở tầng thiết kế, không phải thêm nút bấm.

### 1.1. Ba nhánh nguồn cùng tồn tại — không nhánh nào thay nhánh nào

| Nhánh | Trạng thái sau W1 | Ghi chú |
|---|---|---|
| **Viết tay** (Public article / Internal article / Snippet) | **Giữ nguyên 100%** | `external_ref = NULL`, `source = MANUAL`, `source_id = NULL`. Không một thay đổi nào của W1 chạm vào đường này ngoài R6 (bỏ `body` khỏi response list) và R7 (thêm nút chèn ảnh) — cả hai đều là **cải thiện** cho chính nhánh này |
| **Upload PDF** | **Giữ nguyên**, có cải thiện | Mô hình 1 file = 1 source = 1 content không đổi. W10 chỉ làm text trích ra sạch hơn. `external_ref` được gán = `fileUrl` để dùng chung một cơ chế upsert, hành vi người dùng thấy không đổi |
| **Website / nguồn công khai** | **Mở rộng** | `SINGLE_PAGE` giữ đúng hành vi v1 cho nguồn đã tạo; thêm `SITEMAP` và `CRAWL` |

Ba nhánh này đổ vào **cùng một bảng `knowledge_contents`**, cùng một vòng đời Draft→Published→Archived, cùng một đường đồng bộ sang AI. Đó là lý do thêm nhánh thứ 3 không đòi hỏi phá nhánh nào — và cũng là lý do người dùng trộn lẫn 3 nguồn trong cùng một folder được.

---

## 2. Hiện trạng đã kiểm chứng (2026-08-26)

### 2.0. Cơ chế kết nối: sao chép về server, KHÔNG phải gọi ra ngoài lúc cần

Đây là câu hỏi kiến trúc quan trọng nhất của tài liệu, trả lời dứt điểm trước khi bàn chi tiết.

**Cơ chế hiện tại và sau W1 đều là: sao chép (materialize), không phải tham chiếu (live fetch).** Server tải nội dung về, trích text, lưu lại, và **từ đó không bao giờ gọi ra website nữa cho tới lần sync sau**. Lúc khách hàng đặt câu hỏi, không có một request nào đi ra Internet.

**Ba bản sao của cùng một đoạn text** (đã kiểm chứng trong code):

| Nơi | Lưu gì | Bằng chứng |
|---|---|---|
| Postgres `knowledge_contents.body` | Toàn bộ text đã trích, dạng Markdown | `model/KnowledgeContent.java:45` |
| Qdrant (payload của mỗi point) | `content` = text của từng chunk + vector embedding | `ai-service/app/ingestion/seed.py::_chunk_payload` — `"content": chunk.content` |
| OpenSearch (`_source`) | `content` (raw, `index: false`) + `content_tokenized` (để BM25) | `app/clients/opensearch.py:41-44,77-79` |

**Cái gì KHÔNG được sao chép — chỉ giữ đường dẫn:**

| Thứ | Cách xử lý |
|---|---|
| File PDF gốc | Nằm ở S3, DB chỉ giữ `config.fileUrl`. Server **không** giữ bytes của PDF trong Postgres |
| Ảnh / video / file nhúng trong trang web crawl được | **Không tải về.** Chỉ còn URL tuyệt đối trong Markdown; trình duyệt người đọc tự lấy từ site gốc khi hiển thị |
| HTML gốc của trang | **Không lưu bản nào.** Chỉ lưu text đã trích + `external_ref` (URL) để sync lại và để trích dẫn trỏ về nguồn |
| CSS/JS/tài nguyên phụ của trang | Không chạm tới |

Nói cách khác: **chữ thì sao chép, file nhị phân thì tham chiếu.**

**Vì sao bắt buộc phải sao chép chữ, không thể "khi cần thì kết nối tới"?**

1. **Embedding phải tính trước.** Tìm kiếm ngữ nghĩa hoạt động bằng cách so vector câu hỏi với vector các đoạn đã lưu. Muốn "gọi lúc cần" thì mỗi câu hỏi của khách phải: fetch N trang → trích text → cắt đoạn → gọi API embedding cho từng đoạn → rồi mới so sánh. Với 50 trang, đó là hàng chục giây và hàng chục lời gọi embedding **cho mỗi câu hỏi**.
2. **Ngân sách độ trễ.** Fin trả lời khách trong hội thoại thật; thêm một vòng crawl vào đường đi đó là không khả thi.
3. **Site sập thì AI vẫn phải trả lời được.** Sao chép nghĩa là website gốc down/đổi domain/chặn IP cũng không làm KB ngừng hoạt động.
4. **Không thể "hỏi" một website.** Website không có API tìm kiếm ngữ nghĩa để mình ủy thác. Muốn tìm được thì phải tự dựng chỉ mục — mà dựng chỉ mục chính là sao chép.

**Mô hình "chỉ giữ link, gọi khi cần" đúng ở đâu?** Ở dữ liệu **biến động và có cấu trúc** — trạng thái đơn hàng, số dư, tồn kho: thứ mà bản sao 1 giờ trước đã sai. Đó là mô hình *tool/API call*, đã được phác ở `ai-service/schema-v0.1.md §3.3` (`ToolConnector`) — **hiện chưa có trong code**, và là một hướng riêng, không phải Knowledge. Knowledge là kho tri thức tương đối tĩnh → sao chép + đồng bộ định kỳ là mô hình đúng.

**Hệ quả trực tiếp cần chấp nhận:**

- Dữ liệu **luôn cũ hơn nguồn** một khoảng bằng chu kỳ sync. Đây chính là lý do §5 (auto-sync theo lịch) tồn tại — nó không phải tính năng phụ, nó là thứ bù lại nhược điểm cố hữu của mô hình sao chép.
- **Dung lượng:** chỉ là text. Ước lượng thô: 200 trang × ~15 KB text ≈ 3 MB trong Postgres, cộng vector Qdrant (768 chiều × 4 byte ≈ 3 KB/chunk; 200 trang × ~10 chunk ≈ 6 MB) và bản sao ở OpenSearch. Tổng vài chục MB cho một website cỡ vừa — không đáng lo. Thứ tốn tiền là **số lần gọi API embedding**, và đó là lý do §4.4 (so hash, bỏ qua trang không đổi) quan trọng.
- **Bản quyền/robots:** sao chép text của site người khác về máy chủ mình là hành vi có ý nghĩa pháp lý, khác với việc chỉ link tới. Tôn trọng `robots.txt` (§4.6) là mức tối thiểu; việc tenant có quyền dùng nội dung đó hay không là quyết định của tenant, không phải của hệ thống.

### 2.1. Nơi nội dung thực sự được lưu (trả lời dứt điểm câu hỏi S3 vs DB)

| Thứ | Nơi lưu | Bằng chứng |
|---|---|---|
| Bài viết tay (title + body Markdown) | **Postgres**, cột `TEXT` | `model/KnowledgeContent.java:45` — `@Column(nullable=false, columnDefinition="TEXT")`, cố ý không `@Lob` (`knowledge-schema-v0.1.md §6b`) |
| Version snapshot | Postgres, cột `TEXT` | `model/KnowledgeContentVersion.java` |
| File PDF nguồn | **S3** (prefix `knowledges/`) | `storage-service/S3Service.java::buildObjectKey` (diff chưa commit 2026-08-26) |
| Text trích từ PDF | **Postgres** (`body`) | `service/KnowledgeSourceService.java:83-84,159` — PDFBox `extractPdfText()` → `upsertContent()` |
| File đính kèm trong editor | S3; **chỉ chuỗi `[tên](url)` vào `body`** | `components/editor-commands.tsx::attachmentCommand` |
| Chunk vector/BM25 | Qdrant + OpenSearch, dựng **từ `body` trong DB** | `ai-service/app/ingestion/knowledge_sync.py` — `text=data["body"]` |

**Kết luận:** S3 chưa bao giờ là nơi lưu nội dung. Nó lưu **nguyên liệu** (file gốc để trích text lại, file đính kèm để người đọc tải). Nguồn sự thật của mọi thứ AI dùng là cột `body` trong Postgres.

### 2.2. Ba hệ quả của thiết kế đó, chưa tài liệu nào ghi

1. **File đính kèm trong bài viết vô hình với AI.** `ai-service/app/ingestion/chunker.py` chỉ cắt text theo đoạn, không bao giờ fetch link. Đính kèm 1 PDF vào bài → Fin đọc được đúng chuỗi `[baogia.pdf](https://...)`, không đọc nội dung file. Muốn AI dùng file thì phải đi đường Source (`PDF_UPLOAD`).
2. **Nút "image" mặc định của `@uiw/react-md-editor` không upload gì** — chỉ chèn template `![](url)`. Chỉ `attachmentCommand` upload thật, và nó chèn cú pháp link `[]()` chứ không phải ảnh `![]()`.
3. **`body` bị kéo về trong mọi query list/search.** `dto/response/ContentResponse.java` có `body`; `KnowledgeContentService.searchContent()` map nguyên entity. Bảng "All content" 20 dòng kéo cả 20 body — với content trích từ PDF/website đây là payload nặng vô ích.

### 2.3. Nợ đã xác nhận trong code

| # | Vấn đề | Bằng chứng | Ảnh hưởng tới mục tiêu "kết nối web" |
|---|---|---|---|
| N1 | **1 source chỉ được có tối đa 1 content** | `repository/KnowledgeContentRepository.java` — `Optional<KnowledgeContent> findByTenantIdAndSourceId(...)` | **Chặn cứng** crawl nhiều trang |
| N2 | **Crawl chỉ 1 trang, không sitemap, không đi link** | `KnowledgeSourceService.java:88-95` — `Jsoup.parse(...)` đúng 1 lần | **Chặn cứng** |
| N3 | **`doc.body().text()` nuốt sạch cấu trúc** | cùng chỗ N2 | Xem §4.3 — làm hỏng chất lượng chunk, âm thầm |
| N4 | **Sync là request đồng bộ** | `KnowledgeSourceController.java:32-36` trả `SyncResultResponse` ngay | Crawl 50 trang không thể chạy trong 1 HTTP request |
| N5 | **Không có lịch sync** | không có `@EnableScheduling` trong `knowledge-service` | Nguồn công khai đổi → KB lỗi thời |
| N6 | **Content từ nguồn không bao giờ tự tới AI** | `upsertContent()` tạo `DRAFT` + `finEnabled` mặc định `false` | Publish tay 50 trang = không dùng được |
| N7 | **Không sửa được source** | `KnowledgeSourceController.java` chỉ có `POST/GET/{id}/sync/DELETE` | Gõ sai URL = xoá tạo lại |
| N8 | **Xoá source để lại content mồ côi + file S3 rác** | `KnowledgeSourceService.java:68-71` chỉ `sourceRepository.delete(source)` | Content mồ côi **biến mất khỏi trang Sources** (`use-knowledge-source-groups.ts` không tra được `connectorKind` → không cộng vào nhóm nào) nhưng **vẫn nằm trong AI index** |
| N9 | **Event mất khi RabbitMQ chết** | `event/ContentChangedEventPublisher.java` chỉ `log.error` sau commit | Crawl 50 trang lúc Rabbit chập chờn → DB đúng, index thiếu, không ai biết |
| N10 | Version không restore được | chỉ có `GET /{id}/versions` | Crawl ghi đè nội dung sai → không lùi lại được |
| N11 | Bulk thiếu `SET_HELPCENTER_ENABLED` | `dto/request/BulkActionType.java` | Bật Help Center cho 50 trang phải làm tay |
| N12 | Search không lọc được `reviewStatus` | `buildSearchSpec()` không có nhánh nào | Không dựng được hàng đợi duyệt cho nội dung import |

**Đối chiếu tài liệu:** `knowledge-feature-plan-v0.1.md` ghi Epic 5.3 (frontend Help Center) là ⬜, nhưng code đã có thật — `app/help/[tenantId]/page.tsx` + `[contentId]/page.tsx` + `features/help-center/`. Cần sửa lại trạng thái trong v0.1. Tương tự, có "F9" (preview PDF trong editor, `content-editor-page.tsx:50-104`) đã code xong nhưng **không có tài liệu kế hoạch nào** — F1→F8 đều có, F9 thì không.

---

## 3. Quyết định phạm vi

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | Mô hình 1 source → N content | **1 trang web = 1 `KnowledgeContent`**, khoá theo `(sourceId, externalRef=URL trang)` | Giữ nguyên toàn bộ máy móc đã có (search, bulk, folder, event → index). Quan trọng hơn: **citation của Fin trỏ đúng trang**, không trỏ vào một khối gộp 50 trang. Gộp hết vào 1 content sẽ phá trích dẫn |
| 2 | Thêm bảng mới hay thêm cột? | **Thêm 2 cột vào `KnowledgeContent`** (`external_ref`, `external_hash`), không tạo bảng `SourceDocument` | Bảng riêng buộc mọi truy vấn hiện có phải join; 2 cột nullable thì search/bulk/stats chạy nguyên trạng không sửa dòng nào |
| 3 | Có đổi enum nào đang có dữ liệu không? | **Không.** Trạng thái đang-chạy để ở bảng mới `SourceSyncRun`, không thêm giá trị vào `SourceSyncStatus` | Né đúng rủi ro #1 của `knowledge-feature-plan-v0.2.md §8`: Hibernate sinh CHECK constraint, `ddl-auto=update` không tự cập nhật, phải `ALTER TABLE` tay |
| 4 | Crawl chạy ở đâu? | **Trong `knowledge-service`**, `@Async` + bảng `SourceSyncRun` theo dõi tiến độ; API `POST /sync` trả `202` + `runId` | Toàn bộ hạ tầng crawl (SSRF guard theo từng hop, Jsoup, HttpClient) đã nằm sẵn ở đây. Tách service riêng cho 1 tính năng là chi phí không tương xứng |
| 5 | Thư viện trích xuất nội dung | **Không thêm dependency.** Dùng Jsoup đã có + luật chọn vùng nội dung tường minh | Readability4J/boilerpipe kéo theo phụ thuộc và hành vi khó dự đoán; luật tường minh dễ sửa khi gặp site thật cắt sai |
| 6 | Auto-publish nội dung crawl | **Cho phép, mặc định TẮT**, bật bằng checkbox có cảnh báo rõ ở wizard | Không có nó thì tính năng vô dụng ở quy mô 50 trang (N6). Mặc định tắt vì đây là nội dung không ai đọc trước khi vào miệng Fin |
| 7 | Trang biến mất khỏi website | **Mặc định KHÔNG tự xoá/archive**, chỉ báo cáo; bật bằng `pruneMissing` | Một lần crawl hỏng giữa chừng (site đổi cấu trúc, bị rate-limit) không được phép xoá nội dung thật |
| 8 | Outbox cho event | **Làm**, sao chép khuôn `conversation-service` | Đã có khuôn chạy thật trong repo (`ConversationOutboxEvent` + `ConversationOutboxPublisher` + `ConversationOutboxCleanupJob`), không phát minh lại |
| 9 | RSS/Atom, YouTube transcript, Google Docs công khai | **Ngoài phạm vi W1** | Sitemap + crawl phủ được phần lớn "nguồn công khai" thật. Thêm định dạng khi có nhu cầu cụ thể, không phòng xa |
| 10 | Connector OAuth (Confluence/Notion/Guru/Zendesk) | **Vẫn hoãn** (X.1 của v0.2) | Không đổi. W1 làm đúng phần *công khai, không cần đăng nhập* |

---

## 4. Trọng tâm — Web connector v2

### 4.1. Đổi mô hình: 1 source → N content

**Thay đổi schema (2 cột, 1 unique index, không bảng mới):**

| Bảng | Cột mới | Kiểu | Ý nghĩa |
|---|---|---|---|
| `knowledge_contents` | `external_ref` | String, nullable | URL trang gốc (WEBSITE) hoặc `fileUrl` (PDF). Null = content viết tay |
| `knowledge_contents` | `external_hash` | String(64), nullable | SHA-256 của text đã trích. Dùng để bỏ qua trang không đổi |

**Unique index:** `(tenant_id, source_id, external_ref)` — **tạo tay bằng `psql`**, không giao cho Hibernate: `ddl-auto=update` không đáng tin khi thêm ràng buộc lên bảng đã có dữ liệu (đúng bài học `knowledge-schema-v0.1.md §6b`).

```sql
CREATE UNIQUE INDEX CONCURRENTLY idx_kcontent_source_ref
  ON knowledge_contents (tenant_id, source_id, external_ref)
  WHERE source_id IS NOT NULL AND external_ref IS NOT NULL;
```

**Repository:** `Optional<KnowledgeContent> findByTenantIdAndSourceId(...)` đổi thành

- `List<KnowledgeContent> findByTenantIdAndSourceId(...)` — dùng cho xoá source, đếm
- `Optional<KnowledgeContent> findByTenantIdAndSourceIdAndExternalRef(...)` — dùng cho upsert từng trang

**Xử lý dữ liệu cũ (bắt buộc, dễ quên):** content đã sync trước W1 có `external_ref = NULL`. Nếu upsert chỉ tra theo `external_ref` thì lần sync tiếp theo sẽ **tạo bản trùng** thay vì cập nhật. Luật xử lý:

```
tìm theo (source_id, external_ref)
  → không thấy: tìm bản legacy (source_id, external_ref IS NULL)
      → thấy: gán external_ref cho nó rồi cập nhật (backfill tại chỗ)
      → không thấy: tạo mới
```

Chỉ áp dụng backfill **một lần cho trang đầu tiên** của mỗi source (`ORDER BY created_at LIMIT 1`); các trang sau tạo mới bình thường.

### 4.2. Ba chế độ crawl

`KnowledgeSource.config` (JSON, không thêm cột — đúng lý do đã chốt ở `knowledge-schema-v0.1.md §4.1`):

```json
{
  "url": "https://docs.example.com/",
  "mode": "SINGLE_PAGE | SITEMAP | CRAWL",
  "maxPages": 50,
  "maxDepth": 3,
  "includePatterns": ["/docs/"],
  "excludePatterns": ["/blog/", "?print="],
  "pruneMissing": false
}
```

| Chế độ | Cách lấy danh sách URL |
|---|---|
| `SINGLE_PAGE` | Đúng 1 URL — **hành vi v1, giữ nguyên để không phá nguồn đã tạo** |
| `SITEMAP` | Đọc `robots.txt` lấy dòng `Sitemap:`; không có thì thử `/sitemap.xml`. Parse `<loc>`, **đệ quy vào sitemap index** (tối đa 3 cấp). Jsoup parse XML được, không cần thư viện mới |
| `CRAWL` | BFS từ URL gốc: lấy `<a href>`, chuẩn hoá, giữ **cùng host**, độ sâu ≤ `maxDepth` |

**Chuẩn hoá URL (tránh crawl trùng vô tận):** bỏ fragment `#...`, hạ host về chữ thường, bỏ `/` cuối, bỏ tham số theo dõi (`utm_*`, `fbclid`, `gclid`), giữ nguyên phần query còn lại. Bỏ qua đuôi không phải HTML (`.jpg .png .css .js .zip .mp4` …) và bỏ qua theo `Content-Type` trả về nếu không phải `text/html`.

**Trần cứng an toàn** (không cho config vượt): `maxPages ≤ 200`, `maxDepth ≤ 5`. Vượt → `400` với thông báo rõ, không âm thầm cắt.

**Mọi request đi qua `fetchBytesSafely()`** — hàm này đã validate SSRF **ở từng hop redirect** (`KnowledgeSourceService.java:167-190`); tái dùng nguyên xi, không viết đường fetch thứ hai.

### 4.3. Trích xuất nội dung sạch — và vì sao việc này quan trọng hơn vẻ ngoài

**Lỗi âm thầm đang có:** `doc.body().text()` trả về **một chuỗi duy nhất không có ký tự xuống dòng nào**. Phía `ai-service`, `chunker.py` cắt đoạn bằng `_PARAGRAPH_SPLIT_RE = re.compile(r"\n\s*\n")` — với chuỗi 1 dòng, regex này **không khớp gì cả**, toàn bộ trang rơi vào nhánh dự phòng `_split_oversized()` (gom câu tham lam tới 800 ký tự).

Hệ quả thật, không phải lý thuyết:

- Chunk cắt ngang chủ đề (câu cuối mục A dính câu đầu mục B).
- Mất hoàn toàn ngữ cảnh tiêu đề — chunk không biết nó thuộc mục nào.
- Menu, breadcrumb, footer, banner cookie nằm lẫn trong chunk đầu tiên của **mọi trang**, và đó thường là chunk được embed đầu tiên.

**Cách sửa** — 3 bước trong Jsoup, không thêm dependency:

1. **Chọn vùng nội dung:** thử theo thứ tự `main`, `article`, `[role=main]`, `#content`, `.content`, `.markdown-body`; không thấy thì dùng `body`.
2. **Dọn rác:** `select("script,style,nav,footer,header,aside,form,noscript,iframe,svg,button").remove()`.
3. **Sinh Markdown tối giản** thay vì `.text()` phẳng: `h1..h6` → `#`…`######`, `p` → đoạn cách nhau **1 dòng trống**, `li` → `- `, `pre/code` → khối code rào ba dấu backtick, `a` → `[text](href)` với href **tuyệt đối hoá** (`abs:href`), `table` → giữ text từng hàng.

Đầu ra là Markdown có dòng trống giữa các đoạn → `chunker.py` chạy đúng nhánh chính, chunk khớp ranh giới ngữ nghĩa. **Không cần sửa một dòng nào ở `ai-service`.**

**PDF (mức độ nhẹ hơn, cùng họ):** `PDFTextStripper` mặc định xuống dòng theo dòng vật lý, và lặp lại header/footer ở mọi trang. Cải thiện rẻ: bật `setSortByPosition(true)`, ghép dòng thành đoạn (dòng không kết thúc bằng dấu câu thì nối tiếp), lọc dòng lặp lại trên ≥ 60% số trang. Ưu tiên thấp hơn phần web.

### 4.4. Phát hiện thay đổi & trang biến mất

Với mỗi trang crawl được:

```
hash = sha256(text đã trích)

đã tồn tại && external_hash == hash        -> SKIPPED_UNCHANGED
                                              (không update, KHÔNG bắn event, không re-index)
đã tồn tại && khác hash && status == DRAFT -> UPDATED
đã tồn tại && khác hash && status != DRAFT -> SKIPPED_ALREADY_PUBLISHED (luật v1)
chưa tồn tại                               -> CREATED
```

Nhánh `SKIPPED_UNCHANGED` là thứ khiến auto-sync hàng ngày trở nên khả thi: crawl lại 50 trang mỗi ngày mà chỉ 2 trang đổi thì chỉ 2 lần re-embed, không phải 50. Đây là tiết kiệm chi phí embedding thật, không phải tối ưu sớm.

**Luật `SKIPPED_ALREADY_PUBLISHED` cần xét lại cho chế độ tự động:** với nguồn bật `autoPublish`, giữ nguyên luật này nghĩa là nội dung đã publish **không bao giờ** được cập nhật nữa — đúng ngược với mong muốn "website đổi thì KB đổi theo". Quyết định: **nguồn có `autoPublish=true` được phép ghi đè cả bản PUBLISHED** (và bắn event → re-index), vì người dùng đã chọn tường minh "để nguồn này tự quản". Nguồn `autoPublish=false` giữ nguyên luật cũ.

**Trang biến mất:** cuối mỗi lần crawl, so danh sách `external_ref` lấy được với danh sách đang có trong DB của source đó. Chênh lệch → ghi `pagesMissing` vào `SourceSyncRun`. Chỉ khi `pruneMissing=true` mới gọi `archiveContent()` (đi qua đúng service hiện có → tự bắn event → tự xoá khỏi index). Mặc định tắt (§3 quyết định #7).

### 4.5. Chạy nền + theo dõi tiến độ

**Bảng mới `SourceSyncRun`:**

| Field | Kiểu | Ghi chú |
|---|---|---|
| `id` | String (UUID) | PK |
| `tenant_id`, `source_id` | String | Index `(source_id, started_at DESC)` |
| `status` | Enum `PENDING \| RUNNING \| SUCCEEDED \| PARTIAL \| FAILED` | Enum **mới hoàn toàn** trên bảng **mới** → không chạm CHECK constraint cũ |
| `pages_found`, `pages_created`, `pages_updated`, `pages_unchanged`, `pages_skipped`, `pages_failed`, `pages_missing` | Integer | Đủ để UI kể lại chuyện gì đã xảy ra |
| `started_at`, `finished_at` | LocalDateTime | |
| `last_error` | TEXT | |
| `triggered_by` | String | `userId` hoặc `"SCHEDULER"` |

**API:**

| Method | Path | Trả về |
|---|---|---|
| `POST` | `/sources/{id}/sync` | `202` + `{runId}`. Nếu source đã có run `RUNNING` → `409` |
| `GET` | `/sources/{id}/runs?limit=10` | Lịch sử run, mới nhất trước |
| `GET` | `/sources/{id}/runs/{runId}` | 1 run (UI poll 2s khi đang `RUNNING`) |

**Thực thi:** `@Async` với executor riêng (`corePoolSize=2`, `queueCapacity=20`) — **không dùng executor mặc định của Spring** (unbounded; một cú crawl 200 trang có thể chiếm hết luồng của request thường).

**Chống chạy chồng khi scale >1 instance:** dự án chưa có ShedLock. Dùng claim ở tầng DB thay vì khoá phân tán:

```sql
UPDATE source_sync_runs SET status='RUNNING', started_at=now()
 WHERE id=? AND status='PENDING'
```

`UPDATE` trả 0 dòng nghĩa là instance khác đã giành được → instance này bỏ qua, không log lỗi. Đơn giản, không thêm hạ tầng.

### 4.6. Lịch sự với web công khai (bắt buộc, không phải tuỳ chọn)

Crawl website của người khác mà thiếu 3 thứ này là cách nhanh nhất để bị chặn IP:

1. **`robots.txt`** — đọc một lần đầu mỗi lần crawl, tôn trọng `Disallow` cho user-agent của mình. URL bị cấm → bỏ qua, đếm vào `pages_skipped`, không coi là lỗi.
2. **Giới hạn nhịp** — tối thiểu **1 giây giữa 2 request tới cùng host**, tuần tự trong 1 run (không song song trên cùng host). Crawl 50 trang ≈ 1 phút, chấp nhận được vì đã chạy nền.
3. **User-Agent tường minh** — `NexusHubBot/1.0 (+https://<domain>/bot)` thay cho UA mặc định của `java.net.http`. Site chặn bot vẫn chặn được mình một cách minh bạch, và mình không giả dạng trình duyệt.

Thêm: tôn trọng `Retry-After` khi gặp `429`/`503` (đợi tối đa 60s, tối đa 2 lần), timeout mỗi request 20s.

### 4.7. Đưa nội dung crawl tới AI mà không phải bấm publish 50 lần

Ba cờ mới ở `KnowledgeSource` (mặc định `false` — không đổi hành vi nguồn đã tạo):

| Cờ | Tác dụng |
|---|---|
| `auto_publish` | Content sinh ra vào thẳng `PUBLISHED` — đi qua `publishContent()`, **không** tự set field rồi `save()` (làm vậy là tái tạo đúng lỗi B0-A ở một lối vào mới) |
| `default_fin_enabled` | Gán `finEnabled` cho content sinh ra |
| `default_copilot_enabled` | Gán `copilotEnabled` cho content sinh ra |

**Rào an toàn đi kèm (không phải trang trí):**

- Checkbox `auto_publish` trong wizard kèm cảnh báo rõ: *"Nội dung từ nguồn này sẽ được xuất bản và dùng để trả lời khách hàng mà không qua duyệt tay."* — cùng tinh thần cảnh báo bắt buộc của B1.0 khi bật Fin cho nội dung internal.
- `reviewStatus` vẫn là `PENDING_REVIEW` kể cả khi auto-publish → **thêm filter `reviewStatus` vào search** (N12) để dựng được view "Cần duyệt" trong Content. Người dùng vẫn duyệt được, chỉ là duyệt sau chứ không chặn trước.
- Bulk actions đã có sẵn `PUBLISH` / `SET_FIN_ENABLED` / `SET_COPILOT_ENABLED` → đường thủ công cho 50 trang vẫn là 1 thao tác, không phải 50.

---

## 5. Auto-sync theo lịch

**Cột mới ở `KnowledgeSource`:** `auto_sync_enabled` (boolean, default false), `sync_interval_minutes` (Integer, nullable — giá trị gợi ý ở UI: 60 / 360 / 1440 / 10080), `next_sync_at` (LocalDateTime, nullable).

**Bộ quét:** `@Scheduled(fixedDelayString = "${app.source-sync.poll-ms:60000}")`, bật `@EnableScheduling` trên `KnowledgeServiceApplication` — **đúng khuôn `ConversationServiceApplication` đã dùng thật trong repo**, không phải cấu hình mới lạ.

```
mỗi phút: lấy source có auto_sync_enabled = true AND next_sync_at <= now
          (bỏ qua source đang có run RUNNING)
          -> tạo SourceSyncRun(PENDING, triggered_by="SCHEDULER") -> claim -> chạy
          -> xong: next_sync_at = now + sync_interval_minutes
```

**Chống bão đồng thời:** khi bật auto-sync, khởi tạo `next_sync_at = now + random(0, interval)` để nhiều nguồn không cùng nổ vào một phút.

**Ngắt mạch:** source `FAILED` **3 lần liên tiếp** → tự đặt `auto_sync_enabled=false`, `sync_status=BROKEN`, giữ lý do ở `last_error`. Không crawl vô ích vào một site đã chết mãi mãi, và người dùng thấy trạng thái đỏ ở trang Manage sources.

---

## 6. Độ tin cậy: outbox cho `ContentChangedEvent` (N9)

Không phải "làm cho đẹp": một lần crawl sinh 50 event liên tiếp. Rabbit chập chờn 5 giây giữa chừng → vài chục bài nằm trong Postgres mà **không bao giờ** tới index, và không có gì báo. Hôm nay `ContentChangedEventPublisher` chỉ `log.error` rồi đi tiếp.

**Sao chép nguyên khuôn `conversation-service`** (đã chạy thật, không thiết kế mới):

| `conversation-service` | `knowledge-service` (mới) |
|---|---|
| `model/ConversationOutboxEvent` | `model/KnowledgeOutboxEvent` (`aggregate_id` = contentId, `payload` = JSON `ContentChangedEvent`) |
| `model/ConversationOutboxStatus` | `model/OutboxStatus` (`PENDING/PUBLISHED/FAILED`) |
| `service/ConversationOutboxPublisher` (`@Scheduled` 1s, backoff nhân đôi tới 300s, `maxAttempts=5`) | `service/KnowledgeOutboxPublisher` — khác đúng 1 dòng: `rabbitTemplate.convertAndSend(...)` thay cho `redisTemplate.convertAndSend(...)` |
| `service/ConversationOutboxCleanupJob` (cron 3h sáng, giữ 7/30 ngày) | `service/KnowledgeOutboxCleanupJob` |

**Đổi ở chỗ ghi:** `ContentChangedEventPublisher.onContentChanged()` đang chạy `AFTER_COMMIT` → chuyển thành **ghi row outbox trong CHÍNH transaction nghiệp vụ**. Đó mới là điểm mấu chốt của outbox: content và event cùng commit hoặc cùng rollback. Publisher nền lo phần đẩy lên Rabbit.

---

## 7. Dọn nợ còn lại

| # | Việc | Chi tiết |
|---|---|---|
| R1 (N7) | `PATCH /sources/{id}` | Cho sửa `name`, `config`, `folderId`, 3 cờ default, `autoSyncEnabled`, `syncIntervalMinutes`. **Không** cho đổi `contentType` (nhất quán với luật `type` của content không đổi được sau khi tạo) |
| R2 (N8) | `DELETE /sources/{id}?deleteContents=true\|false` | `false` (mặc định) = hành vi hiện tại, nhưng response trả `orphanedContentCount` để UI hỏi lại. `true` = `deleteContent()` từng content (đi qua service → bắn event → xoá khỏi index) + gọi `DELETE /api/v1/storage/delete?key=` cho file PDF (endpoint đã có: `StorageController.java:41-46`; cần thêm Feign client, đã có khuôn `client/TaxonomyServiceClient.java`) |
| R3 (N10) | `POST /contents/{id}/versions/{versionId}/restore` | Ghi đè `title`/`body` từ snapshot + tạo version mới `triggerType=RESTORE`. **`VersionTrigger` là enum có dữ liệu** → thêm `RESTORE` phải `ALTER TABLE ... DROP/ADD CONSTRAINT` tay (§6b) |
| R4 (N11) | Bulk `SET_HELPCENTER_ENABLED` | Đi qua `updateContent()` (B1.2 đã enforce ma trận: chỉ `PUBLIC_ARTICLE`) → item sai loại tự lỗi lẻ, không chặn cả lô |
| R5 (N12) | Filter `reviewStatus` trong `/contents/search` | 1 nhánh trong `buildSearchSpec()` + 1 param + 1 filter ở UI |
| R6 (§2.2 mục 3) | `ContentSummaryResponse` không có `body` cho list/search | `getContent()` giữ nguyên `ContentResponse` đầy đủ. Sửa kèm `services/knowledge-content.service.ts` + `content-table.tsx` |
| R7 (§2.2 mục 2) | Nút chèn ảnh thật trong editor | Lệnh `imageUploadCommand` mới: upload S3 → chèn `![tên](url)`. Giữ `attachmentCommand` cho file không phải ảnh |
| R8 | Cập nhật trạng thái tài liệu | Sửa Epic 5.3 trong `knowledge-feature-plan-v0.1.md` thành ✅; bổ sung mục F9 vào `knowledge-feature-plan-v0.2.md §7` |

---

## 8. WBS

### Giai đoạn R — Dọn nợ (làm trước, không phụ thuộc gì)

| # | Việc | File chính |
|---|---|---|
| R1 | `PATCH /sources/{id}` + `UpdateSourceRequest` | `KnowledgeSourceController`, `KnowledgeSourceService` |
| R2 | Xoá source có lựa chọn + Feign xoá file S3 | `KnowledgeSourceService`, `client/StorageServiceClient` (mới) |
| R3 | Restore version (+ `ALTER TABLE` enum `VersionTrigger`) | `KnowledgeContentService`, `KnowledgeContentController` |
| R4 | Bulk `SET_HELPCENTER_ENABLED` | `BulkActionType`, `KnowledgeContentBulkService` |
| R5 | Filter `reviewStatus` | `KnowledgeContentService`, `KnowledgeContentController` |
| R6 | `ContentSummaryResponse` (bỏ `body` khỏi list/search) | `dto/response`, `KnowledgeMapper`, FE `knowledge-content.service.ts` |
| R7 | Lệnh chèn ảnh có upload | `components/editor-commands.tsx` |
| R8 | Sửa trạng thái 2 tài liệu cũ | `docs/knowledge/` |

### Giai đoạn O — Outbox

| # | Việc |
|---|---|
| O1 | `KnowledgeOutboxEvent` + `OutboxStatus` + repository (sao khuôn `conversation-service`) |
| O2 | `ContentChangedEventPublisher` ghi outbox **trong transaction nghiệp vụ** thay vì gửi Rabbit sau commit |
| O3 | `KnowledgeOutboxPublisher` (`@Scheduled`, backoff, maxAttempts) + `@EnableScheduling` |
| O4 | `KnowledgeOutboxCleanupJob` |
| O5 | Test thật: `docker stop rabbitmq` → sửa & publish 3 bài → `docker start` → xác nhận cả 3 chunk xuất hiện trong Qdrant/OpenSearch mà không thao tác tay |

### Giai đoạn W — Web connector v2

| # | Việc |
|---|---|
| W1 | Schema: 2 cột `external_ref`/`external_hash` + unique index tạo tay + đổi repository sang `List`/`...AndExternalRef` + **luật backfill dữ liệu cũ (§4.1)** |
| W2 | `HtmlContentExtractor` — chọn vùng nội dung, dọn rác, sinh Markdown có dòng trống (§4.3) |
| W3 | `UrlNormalizer` + bộ lọc host/đuôi/pattern |
| W4 | `SitemapReader` — `robots.txt` → `Sitemap:` → `/sitemap.xml`, đệ quy sitemap index |
| W5 | `WebCrawler` — BFS theo `maxDepth`/`maxPages`, nhịp 1 req/s, tôn trọng `robots.txt`, UA riêng, xử lý `429`/`Retry-After` |
| W6 | `SourceSyncRun` (entity + repository + enum mới) |
| W7 | `KnowledgeSourceService.syncSource()` viết lại: `202` + `runId`, `@Async`, upsert theo trang, so hash, đếm số liệu, `pruneMissing` |
| W8 | 3 cờ `auto_publish`/`default_fin_enabled`/`default_copilot_enabled` + luật ghi đè bản PUBLISHED cho nguồn tự quản (§4.4) |
| W9 | API `GET /sources/{id}/runs(/{runId})` |
| W10 | Cải thiện trích xuất PDF (`setSortByPosition`, ghép dòng thành đoạn, lọc header/footer lặp) |

### Giai đoạn S — Auto-sync

| # | Việc |
|---|---|
| S1 | 3 cột `auto_sync_enabled`/`sync_interval_minutes`/`next_sync_at` |
| S2 | `SourceSyncScheduler` (`@Scheduled` 60s, claim qua `UPDATE ... WHERE status='PENDING'`, rải `next_sync_at` ngẫu nhiên lúc bật) |
| S3 | Ngắt mạch sau 3 lần `FAILED` liên tiếp |

### Giai đoạn F10 — Frontend

| # | Việc |
|---|---|
| F10.1 | Wizard nguồn Website: URL → chế độ (Single/Sitemap/Crawl) → giới hạn & pattern → cờ auto-publish/kênh/lịch → Review. Thay modal 1 bước hiện tại cho nhánh `WEBSITE_CRAWL` |
| F10.2 | Trang Manage sources: cột tiến độ (poll `GET /runs/{runId}` khi `RUNNING`), lịch sử run, badge `BROKEN` + `last_error` |
| F10.3 | Sửa nguồn (nối R1) + hộp thoại xoá có lựa chọn "xoá luôn N bài đã tạo" (nối R2) |
| F10.4 | Nút "Restore" ở `content-versions-panel.tsx` (nối R3) kèm xác nhận |
| F10.5 | Bulk "Change Help Center state" (nối R4) + filter "Cần duyệt" `reviewStatus=PENDING_REVIEW` (nối R5) |
| F10.6 | Trang chi tiết nguồn: danh sách trang đã crawl (lọc theo `sourceId`), trạng thái từng trang, link tới URL gốc |

---

## 9. Rủi ro

1. **Backfill `external_ref` cho dữ liệu cũ (W1)** — làm sai thì lần sync đầu sau khi nâng cấp sẽ **nhân đôi** toàn bộ content đã import. Phải thử trên bản sao DB trước, và kiểm chứng bằng 1 source đã có content thật, không chỉ source mới tạo.
2. **`ALTER TABLE` cho `VersionTrigger` (R3)** — đúng bẫy đã ghi ở `knowledge-schema-v0.1.md §6b`. Quên bước này thì restore lỗi ở tầng DB dù code Java đúng hoàn toàn.
3. **`auto_publish` là con dao hai lưỡi** — nội dung crawl từ web công khai vào thẳng miệng Fin. Mặc định tắt + cảnh báo là biện pháp tối thiểu; nếu muốn chắc hơn thì giai đoạn sau thêm "duyệt lô" trước khi publish. Ghi nhận, không tự mở rộng phạm vi ở W1.
4. **Crawl có thể bị chặn** — Cloudflare/bot protection sẽ trả `403` cho `NexusHubBot`. Đây là giới hạn chấp nhận được, không tìm cách né (không giả UA trình duyệt, không giải captcha). Báo lỗi rõ ở `last_error` để người dùng biết site đó không crawl được.
5. **`@Async` + `@Transactional` dễ sai** — hàm `@Async` chạy ở luồng khác; mọi `@Transactional` phải nằm ở bean được gọi vào, không phải ở chính hàm `@Async`. Cùng lớp bẫy self-invocation đã gặp ở Epic 1.7 (giải bằng bean riêng `KnowledgeContentBulkService`) — dùng lại đúng cách giải đó.
6. **Nội dung crawl có thể rất lớn** — 200 trang × vài chục KB text nằm trong `body` TEXT. Postgres chịu được, nhưng R6 (bỏ `body` khỏi list/search) trở thành **điều kiện cần**, không phải tối ưu tuỳ chọn. Làm R6 trước W7.
7. **`ai-service` chưa từng nhận 50 event trong vài giây** — chưa biết consumer `aio-pika` + pipeline embedding hành xử ra sao ở nhịp đó. Cần quan sát khi test W7 với site thật; nếu nghẽn thì thêm nhịp giữa các event ở phía outbox publisher (đã có sẵn chỗ chỉnh: `app.outbox.poll-ms` + số row mỗi lượt).

---

## 10. Ngoài phạm vi (cố ý, ghi để không quên)

- Connector OAuth + wizard 4 bước (X.1 của v0.2) — không đổi.
- RSS/Atom, YouTube transcript, Google Docs/Sheets công khai.
- Render JavaScript (SPA không có SSR sẽ crawl ra trang rỗng) — cần headless browser, chi phí hạ tầng khác hẳn.
- Trích xuất bảng/hình trong PDF thành cấu trúc; OCR cho PDF scan.
- Duyệt lô (batch review) trước khi publish — xem rủi ro #3.
- Đa ngôn ngữ tự động cho nội dung crawl (phát hiện `lang` rồi map sang `locale`) — dừng ở mức dùng `locale` của source.

---

## 11. Thứ tự đề xuất

1. **R6 trước tiên** (bỏ `body` khỏi list/search) — rẻ, và là điều kiện cần của W7 (rủi ro #6).
2. **Giai đoạn R còn lại** — độc lập, mỗi mục 1–3 giờ; làm xong là trang Sources dùng được tử tế ngay cả trước khi có crawler.
3. **Giai đoạn O (outbox)** — trước W, vì W sinh event theo lô 50 và đó chính là lúc lỗi N9 lộ ra.
4. **Giai đoạn W** theo đúng thứ tự W1 → W10 (W1 là schema, mọi thứ sau dựa vào nó).
5. **Giai đoạn S** — chỉ có nghĩa sau khi W chạy đúng.
6. **F10** bám theo: F10.1/F10.2 ngay sau W9; phần còn lại bám theo R tương ứng.

**Việc phải làm song song, không thuộc giai đoạn nào:** hồi quy tay còn tồn của F1→F8 và B2 (`knowledge-feature-plan-v0.2.md §7` — mọi giai đoạn đều tự đánh dấu ✅ "chờ kiểm tra tay", chưa ai bấm thử trên UI thật). W1 xây trực tiếp lên trang Sources và Manage sources của F2/F8; nếu 2 trang đó đang có lỗi chưa phát hiện thì lỗi mới của W sẽ trộn lẫn vào, rất khó tách.
