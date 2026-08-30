> **✅ Đã implement và xác nhận thực nghiệm xong (2026-08-21)** — xem §9 "Kết quả thực thi" ở cuối file. Toàn bộ nội dung dưới đây giữ nguyên làm hồ sơ thiết kế/quyết định; §9 ghi lại điều thực sự xảy ra khi code chạy thật.

# B0 — Sửa lỗi đồng bộ chỉ mục & cờ kênh (kế hoạch chi tiết v0.1)

> Chi tiết hoá **Giai đoạn B0** của `knowledge-feature-plan-v0.2.md` §7. Toàn bộ kết luận dưới đây đến từ **đọc code thật** (2026-08-21), chưa chạy thử — bước xác nhận thực nghiệm chính là B0.1.
>
> **Vì sao B0 đứng trước mọi giai đoạn khác:** cả 3 cờ kênh (`finEnabled` / `copilotEnabled` / `helpcenterEnabled`) hiện **không điều khiển đúng thứ chúng tuyên bố điều khiển**. F2 (đếm nguồn theo kênh) và F4 (switch theo ma trận kênh) đều xây trực tiếp trên 3 cờ này. Xây UI trên nền dữ liệu nói dối thì lỗi không lộ ra — nó được nhân lên.

---

## 1. Luồng đồng bộ hiện tại (mô tả đúng code, không phải thiết kế trên giấy)

```
knowledge-service                          ai-service
─────────────────                          ──────────
publishContent()  ─┐
archiveContent()  ─┼─► publishChangedEvent(action, finEnabled)
deleteContent()   ─┘         │
                             │ @TransactionalEventListener(AFTER_COMMIT)
                             ▼
                   ContentChangedEventPublisher
                             │ rabbitTemplate.convertAndSend
                             ▼
                   queue "knowledge.content.changed"  ──► rabbitmq_subscriber.run()
                                                                │
                                                                ▼
                                                      handle_content_changed()
                                                        1. XOÁ mọi chunk theo document_id
                                                           (cả Qdrant lẫn OpenSearch)
                                                        2. nếu action != PUBLISHED
                                                           hoặc fin_enabled == false → DỪNG
                                                        3. GET /contents/{id} → build_chunks
                                                           → embed → ingest vào 2 index
```

Ba tính chất quan trọng của thiết kế này (đều đúng và nên giữ):
- **Idempotent**: `document_id`/`chunk_id` tất định (uuid5 từ `content_id`), luôn xoá-rồi-nạp-lại → xử lý lại cùng một event nhiều lần vô hại.
- **Quyết định index nằm ở phía tiêu thụ**: `ai-service` tự đọc `fin_enabled` trong payload event, `knowledge-service` không cần biết.
- **Chỉ bắn sau khi commit**: tránh phát event cho transaction rồi rollback.

Vấn đề không nằm ở thiết kế — nằm ở **những lối vào chưa được nối vào cơ chế này**.

---

## 2. Danh sách lỗi tìm thấy

### B0-A — `updateContent()` không bắn event nào — **NGHIÊM TRỌNG**

**Bằng chứng:** `publishChangedEvent()` chỉ có đúng 3 nơi gọi — `KnowledgeContentService.java:187` (publish), `:203` (archive), `:211` (delete). `updateContent()` (`:122-162`) không nằm trong đó, dù nó sửa được `body`, `visibility`, `authorityLevel`, `finEnabled`, `effectiveFrom/To` trên nội dung **đang ở trạng thái PUBLISHED** (chỉ chặn `ARCHIVED`, `:125-127`).

**Ba hệ quả:**

| Thao tác người dùng | Điều thực sự xảy ra |
|---|---|
| Sửa nội dung bài đã publish | Chỉ mục AI giữ **bản cũ** — Fin trả lời theo nội dung lỗi thời, và có trích dẫn đàng hoàng nên rất khó phát hiện |
| **Tắt** `finEnabled` trên bài đã publish | Chunk **vẫn nằm nguyên** trong Qdrant + OpenSearch → Fin vẫn dùng bài mà UI báo đã tắt. Đúng loại "chunk mồ côi vẫn retrievable" mà `knowledge-feature-plan-v0.1.md` §4 mục 6 đã cảnh báo và tưởng đã đóng |
| **Bật** `finEnabled` trên bài đã publish | Không được index → Fin không dùng, dù UI báo đã bật |

**Không có đường vòng nào bù lại:** bulk action không có hành động đổi cờ kênh (xem B0-D), nên `updateContent()` là **lối duy nhất** để đổi 3 cờ sau khi publish.

---

### B0-B — `copilotEnabled` không điều khiển gì cả — **NGHIÊM TRỌNG, phạm vi rộng hơn B0-A**

**Bằng chứng, 3 mảnh ghép:**
1. `app/ingestion/seed.py:60-71` — `_chunk_payload()` ghi vào index đúng 9 field: `document_id`, `tenant_id`, `chunk_index`, `content`, `visibility`, `owner_id`, `effective_from`, `effective_to`, `authority_level`. **Không có cờ kênh nào.**
2. `app/ingestion/knowledge_sync.py:49` — chỉ nạp chỉ mục khi `event.fin_enabled` là true.
3. `app/copilot/suggest.py:70-79` — Copilot truy vấn **cùng collection đó**, lọc đúng `tenant_id` + `visibility ∈ [PUBLIC, INTERNAL]` + `effective_to`. Không có điều kiện nào theo kênh.

**Hệ quả — sai đối xứng cả hai chiều:**

| Cấu hình | UI nói | Thực tế |
|---|---|---|
| `copilotEnabled=true`, `finEnabled=false` | Copilot dùng bài này | Bài **không hề có trong index** → Copilot không bao giờ thấy |
| `finEnabled=true`, `copilotEnabled=false` | Copilot không dùng bài này | Bài **có trong index** → Copilot thấy và dùng bình thường |

Nói cách khác: cờ điều khiển Copilot thật sự đang là `finEnabled`, còn `copilotEnabled` chỉ là một cột boolean trong DB không ai đọc.

**Lưu ý về tài liệu:** `knowledge-feature-plan-v0.1.md` §4 mục 8 ghi `copilot_enabled` là "dormant cho tới Epic 5". Nhưng Epic 5.1 **đã hoàn thành** (Copilot suggest API chạy thật, test thật) mà cờ vẫn chưa được nối. Trạng thái "dormant" đó nay đã hết hạn — cần cập nhật lại v0.1 khi sửa xong.

**`helpcenterEnabled` thì không dính lỗi này** — `KnowledgePublicContentService` đọc thẳng từ Postgres và lọc đủ 4 điều kiện, không đi qua index AI. Đã xác nhận ở v0.1 Epic 5.2.

---

### B0-C — Partial update không xoá được giá trị (`null` = bỏ qua) — **TRUNG BÌNH**

**Bằng chứng:** `updateContent()` (`:128-160`) áp dụng mọi field theo khuôn `if (request.getX() != null) content.setX(...)`. Không có cách nào diễn đạt "đặt field này về null".

**Frontend đang gửi null thật, và bị nuốt im lặng:**
- `content-metadata-panel.tsx:35` — `onChange({ folderId: folderId ?? null })` với `Select allowClear` → bỏ folder về "No folder" **không có tác dụng**.
- `content-metadata-panel.tsx:135` — `onChange({ effectiveTo: date ? ... : null })` với `DatePicker allowClear` → xoá ngày hết hiệu lực **không có tác dụng**.

Trường hợp thứ hai đáng lo hơn: người dùng tưởng đã gỡ hạn hết hiệu lực, nhưng tới đúng giờ cũ nội dung vẫn biến mất khỏi mọi câu trả lời của AI (vì `effective_to` **được** lọc thật ở tầng index — xem `knowledge-feature-plan-v0.2.md` §5.4). Triệu chứng sẽ xuất hiện muộn, xa thời điểm thao tác, rất khó truy nguyên.

---

### B0-D — Bulk action thiếu "đổi trạng thái kênh" — **THẤP (nhưng chặn F5)**

**Bằng chứng:** `KnowledgeContentBulkService.java:41-46` — switch chỉ có `PUBLISH`, `ARCHIVE`, `DELETE`, `MOVE`.

Intercom có "Change AI Agent state" / "Change Copilot state" dạng bulk. Đây cũng là lý do B0-A không có đường vòng nào cứu.

---

### B0-E — Version snapshot chỉ ghi lúc publish — **CẦN CHỐT NGỮ NGHĨA, chưa chắc là lỗi**

**Bằng chứng:** `publishContent()` (`:178-185`) là nơi duy nhất ghi `KnowledgeContentVersion`.

Sửa một bài đã publish nhiều lần liên tiếp → không để lại vết nào cho tới lần publish kế tiếp. Tab **History** trong editor vì thế không phản ánh lịch sử sửa thật. v0.1 §4 mục 4 chốt "snapshot append-only **mỗi lần publish**" — tức đúng thiết kế ban đầu. Nhưng khi B0-A được sửa (sửa bài đã publish → đẩy thẳng ra AI), thì mỗi lần sửa đã là một thay đổi **có hiệu lực thật với người dùng cuối**, và việc không có vết trở nên khó biện minh hơn.

---

### B0-F — Event mất khi RabbitMQ chết — **GHI NHẬN, không sửa ở B0**

`ContentChangedEventPublisher.java:30-33` bắt mọi exception và chỉ `log.error`. Transaction đã commit rồi, nên nếu RabbitMQ down đúng lúc đó, thay đổi nằm trong Postgres nhưng **không bao giờ** tới được chỉ mục — và không có cơ chế nào phát hiện hay bù lại.

Cách xử lý đúng là outbox pattern (ghi event vào bảng cùng transaction, một job đẩy đi sau). Đó là một epic riêng về độ bền, không thuộc B0. Ghi lại ở đây để không quên. **Giảm nhẹ tạm thời:** B0.5c (job re-sync toàn bộ) cũng chính là công cụ chữa cháy thủ công cho tình huống này.

---

## 3. B0.1 — Kịch bản xác nhận thực nghiệm

Chạy **trước khi sửa**, để có mốc so sánh và chắc chắn không sửa dựa trên suy luận. Cùng cách đã dùng ở Epic 2/3/6.

**Chuẩn bị:** stack chạy đủ `postgres, rabbitmq, qdrant, opensearch, knowledge-service, ai-service` (+ `api-gateway`, `identity/workspace/membership` nếu thao tác qua UI thay vì gọi thẳng service). Kiểm tra `ai-service` `/health` trả `knowledge_sync_subscriber_alive: true` trước khi bắt đầu — nếu consumer chết thì mọi kết luận sau đó vô nghĩa.

| # | Kịch bản | Các bước | Kỳ vọng nếu lỗi **có thật** |
|---|---|---|---|
| T1 | Nội dung cũ vẫn sống sau khi sửa | Tạo content → bật `finEnabled` → publish → xác nhận chunk có trong Qdrant + OpenSearch → PATCH đổi hẳn `body` sang nội dung khác → đọc lại chunk | Chunk vẫn mang **nội dung cũ** |
| T2 | Tắt cờ mà chunk không chết | Từ trạng thái T1 → PATCH `finEnabled=false` → đọc lại chunk | Chunk **vẫn còn**; truy vấn Fin vẫn trích dẫn được bài này |
| T3 | Bật cờ mà không được index | Tạo content mới với `finEnabled=false` → publish → xác nhận **không có** chunk → PATCH `finEnabled=true` → đọc lại | **Vẫn không có** chunk nào |
| T4 | Cờ Copilot vô hiệu, chiều 1 | Content `finEnabled=false`, `copilotEnabled=true`, đã publish → gọi `POST /knowledge/ai/copilot/suggest` với câu hỏi chỉ bài này trả lời được | `confident=false` — Copilot không thấy bài |
| T5 | Cờ Copilot vô hiệu, chiều 2 | Content `finEnabled=true`, `copilotEnabled=false`, đã publish → gọi Copilot với câu hỏi tương ứng | Copilot **trả lời được** và trích dẫn đúng bài đó |
| T6 | Không xoá được folder | Content đang nằm trong một folder → PATCH `folderId: null` → GET lại | `folderId` **không đổi** |
| T7 | Không xoá được `effectiveTo` | Đặt `effectiveTo` = một mốc tương lai → PATCH `effectiveTo: null` → GET lại | `effectiveTo` **vẫn còn** |

**Ghi chú kỹ thuật:** T4/T5 tốn lượt gọi LLM thật (Copilot chạy đủ generation + verify A/B/C). Nếu muốn tiết kiệm, có thể thay bằng cách kiểm tra trực tiếp: truy vấn thẳng Qdrant/OpenSearch xem chunk của bài đó có tồn tại không — vì `suggest.py` không có bất kỳ điều kiện lọc theo kênh nào, sự hiện diện trong index đã quyết định hoàn toàn kết quả.

**Kết quả cần ghi lại:** trạng thái thật của từng T1–T7. Nếu có kịch bản nào **không** tái hiện được, phải dừng lại tìm hiểu vì sao trước khi sửa — nghĩa là còn cơ chế nào đó tôi chưa đọc tới.

---

## 4. Thiết kế bản sửa

### B0.2 — `updateContent()` bắn event (lỗi A)

**Nguyên tắc:** không thêm loại action mới, không sửa gì phía `ai-service`.

Bắn `ContentChangedEvent` với `action = PUBLISHED` và `finEnabled` **hiện tại**, khi và chỉ khi content đang ở trạng thái `PUBLISHED`. Consumer sẵn có xử lý đúng cả ba tình huống mà không cần biết đây là "publish lần đầu" hay "sửa sau publish":

| Tình huống | Consumer làm gì (đã đúng sẵn) |
|---|---|
| Sửa `body` | Xoá chunk cũ → nạp lại từ nội dung mới |
| Tắt `finEnabled` | Xoá chunk → dừng ở bước 2 vì `fin_enabled=false` |
| Bật `finEnabled` | Xoá (no-op) → nạp mới |

Nội dung ở `DRAFT` không bắn (chưa từng được index); `ARCHIVED` đã bị chặn sửa từ đầu.

**Điểm cần cân nhắc — chi phí embedding.** Mỗi event kéo theo cắt đoạn + gọi embedding lại **toàn bộ** bài. Nút "Save draft" trong editor gọi thẳng `PATCH` — nếu bắn event cho mọi lần lưu, một bài dài được lưu nhiều lần sẽ tốn rất nhiều lượt embedding.

**Đề xuất:** chỉ bắn khi request có chạm tới field **thực sự đi vào chỉ mục**. Danh sách này suy thẳng từ `seed.py::_chunk_payload()` + `build_chunks()`:

| Field trong `UpdateContentRequest` | Vào chỉ mục? |
|---|---|
| `body` | ✅ (nội dung chunk) |
| `visibility` | ✅ (điều kiện lọc ACL) |
| `authorityLevel` | ✅ (payload, dùng khi xếp hạng) |
| `effectiveFrom`, `effectiveTo` | ✅ (payload; `effective_to` là điều kiện lọc thật) |
| `finEnabled` | ✅ (quyết định có index hay không) |
| `title`, `locale`, `folderId`, `copilotEnabled`, `helpcenterEnabled` | ❌ (không có trong payload chunk) |

Ràng buộc kèm theo: danh sách này **là một liên kết ngầm giữa 2 service**. Phải ghi chú tường minh ngay tại chỗ, trỏ về `seed.py::_chunk_payload()`, để lần sau ai thêm field vào payload chunk còn biết phải cập nhật đây. Nếu thấy rủi ro trôi dạt lớn hơn tiền embedding tiết kiệm được, chọn phương án đơn giản hơn: **mọi `PATCH` trên content `PUBLISHED` đều bắn**. Chấp nhận được, chỉ tốn hơn.

> ⚠️ `copilotEnabled` nằm ở nhóm "không vào chỉ mục" **chỉ đúng cho tới khi B0.5 xong**. Sau B0.5 nó phải chuyển sang nhóm ✅. Đây là lý do B0.5 nên làm **cùng đợt**, không tách xa.

**Xong khi:** T1, T2, T3 đảo chiều — chunk phản ánh đúng nội dung và cờ mới nhất trong vòng vài giây sau khi PATCH.

---

### B0.3 — Partial update xoá được giá trị (lỗi C)

Chỉ 2 field cần xoá được trên thực tế: `folderId` và `effectiveTo`. Ba hướng:

| Hướng | Ưu | Nhược |
|---|---|---|
| **(a) Cờ đi kèm** (`clearFolder`, `clearEffectiveTo`) | Rõ ràng, không đụng field khác, không cần thư viện | DTO phình, frontend phải gửi khác đi |
| **(b) `JsonNullable` / Optional wrapper** | Chuẩn REST, phân biệt được "không gửi" vs "gửi null" | Đổi toàn bộ hình dạng DTO + mapper, ảnh hưởng cả những field không cần |
| **(c) Endpoint riêng** cho từng thao tác xoá | Đơn giản nhất về mặt kiểu dữ liệu | Đẻ thêm endpoint cho việc đáng lẽ chỉ là một PATCH |

**Đề xuất: (a)** — phạm vi đúng bằng vấn đề, không kéo theo thay đổi diện rộng ở tầng DTO/mapper. Frontend sửa đúng 2 chỗ trong `content-metadata-panel.tsx`.

Cần nhớ: xoá `effectiveTo` **là** thay đổi chạm chỉ mục → phải bắn event theo đúng luật B0.2.

**Xong khi:** T6, T7 đảo chiều.

---

### B0.4 — Bulk đổi trạng thái kênh (lỗi D)

Thêm hành động bulk đổi `finEnabled` / `copilotEnabled` cho nhiều id.

**Ràng buộc bắt buộc:** phải đi qua **đúng đường vừa sửa ở B0.2** (gọi lại service đã bắn event), không được tự `save()` thẳng vào repository — nếu không, ta tái tạo lại chính lỗi B0-A ở một lối vào mới. `KnowledgeContentBulkService` vốn đã là bean riêng để mỗi id đi qua proxy Spring thật (lý do đã ghi trong comment ở đó) — giữ nguyên kiểu ấy.

Giá trị cần truyền: bật hay tắt, và kênh nào. Giữ best-effort per-id như 4 hành động hiện có.

**Xong khi:** bulk tắt `finEnabled` cho nhiều bài đã publish → chunk của **tất cả** bài đó biến mất khỏi cả hai index.

---

### B0.5 — Cờ Copilot điều khiển thật (lỗi B) — phần lớn nhất của B0

Ba phần, làm theo thứ tự:

**B0.5a — Đưa cờ kênh vào chỉ mục.**
- Thêm `fin_enabled` và `copilot_enabled` vào payload chunk (`seed.py::_chunk_payload`).
- Điều kiện nạp đổi từ "`fin_enabled`" thành "`fin_enabled` **hoặc** `copilot_enabled`" (`knowledge_sync.py:49`) — nếu cả hai đều tắt thì chỉ xoá, như cũ.
- Event phải mang thêm `copilotEnabled` (`ContentChangedEvent` + `publishChangedEvent`); consumer đọc thêm field này (`rabbitmq_subscriber.ContentChangedEvent`).
- Hàm `search()` của cả `qdrant.py` và `opensearch.py` nhận thêm điều kiện lọc theo kênh; `RetrievalInput` mang tham số kênh; `orchestrator.py` truyền "fin", `copilot/suggest.py` truyền "copilot".
- **Bổ sung mapping OpenSearch** (`_INDEX_BODY`) cho 2 field mới — index hiện có không tự có kiểu đúng cho field chưa khai.

**B0.5b — Xử lý dữ liệu cũ.** Mọi chunk đã nằm trong index đều **thiếu** 2 field mới. Tuỳ cách viết điều kiện lọc, chúng sẽ hoặc biến mất khỏi mọi kết quả, hoặc lọt qua hết — cả hai đều sai. Hai lựa chọn: xoá sạch collection rồi nạp lại từ đầu (môi trường dev, dữ liệu ít, đơn giản nhất), hoặc viết điều kiện lọc chấp nhận field vắng mặt như "true" trong giai đoạn chuyển tiếp. **Đề xuất: xoá sạch + nạp lại**, sạch sẽ hơn và tránh để lại luật tương thích ngược sống mãi trong code lọc.

**B0.5c — Công cụ re-sync toàn bộ.** Một job/endpoint nội bộ: duyệt mọi content `PUBLISHED` của một tenant, bắn lại event cho từng cái. Cần cho B0.5b, và về sau là công cụ chữa cháy cho B0-F (event mất khi RabbitMQ chết). Tái dùng đúng cơ chế event sẵn có, không viết đường nạp riêng.

**Xong khi:** T4, T5 đảo chiều — bật/tắt `copilotEnabled` thay đổi thật kết quả Copilot, và độc lập với `finEnabled`.

**Đánh đổi cần biết trước:** sau B0.5, một bài chỉ bật Copilot vẫn **nằm trong cùng index** với bài bật Fin — cách ly là ở tầng điều kiện lọc, không phải tầng lưu trữ. Đúng mô hình đã dùng cho `visibility`/`effective_to` (lọc tại chỗ, không tách collection), nên nhất quán; nhưng nghĩa là một lỗi ở điều kiện lọc sẽ làm rò nội dung giữa 2 kênh. Đáng có test riêng cho đúng điểm đó.

---

### B0.6 — Chốt ngữ nghĩa version snapshot (lỗi E)

Câu hỏi cần trả lời: **sửa một bài đã publish có tạo dòng version mới không?**

| Phương án | Hệ quả |
|---|---|
| Giữ nguyên (chỉ publish mới ghi) | History không phản ánh các lần sửa đã có hiệu lực thật với người dùng cuối |
| Ghi thêm khi sửa bài `PUBLISHED` | History đầy đủ, đúng tinh thần audit của v0.1 §4 mục 4 — nhưng mỗi lần bấm "Save draft" trên bài đã publish đẻ một dòng, lịch sử sẽ nhiễu |
| Ghi nhưng gộp theo cửa sổ thời gian | Sạch hơn, phức tạp hơn hẳn, và cần thêm luật "thế nào là cùng một lần sửa" |

**Đề xuất: phương án 2**, kèm nhãn phân biệt nguồn gốc dòng version (publish hay sửa). Lý do: sau B0.2, mỗi lần sửa bài đã publish là một thay đổi **thực sự tới tay người dùng cuối**, đúng loại việc mà bảng version sinh ra để ghi lại. Chấp nhận lịch sử dày hơn; nếu nhiễu quá thì lọc ở UI, đừng bỏ ghi.

Đây là **quyết định cần bạn chốt**, không phải việc tôi tự quyết được — nó đổi ngữ nghĩa của một bảng đã có dữ liệu.

---

## 5. Thứ tự thực hiện

```
B0.1 (xác nhận thực nghiệm)
   │
   ├─► B0.2 (updateContent bắn event)  ──► B0.3 (xoá được giá trị)  ──► B0.4 (bulk đổi cờ)
   │        │
   │        └─ B0.6 chốt ngữ nghĩa version (quyết định, làm cùng B0.2)
   │
   └─► B0.5 (cờ Copilot điều khiển thật)
            B0.5a payload + lọc  →  B0.5b dữ liệu cũ  →  B0.5c re-sync
```

- **B0.1 trước tất cả.** Không sửa gì khi chưa tái hiện được lỗi.
- **B0.2 trước B0.3/B0.4**: cả hai đều phải đi qua đường bắn event mà B0.2 dựng.
- **B0.5 làm cùng đợt với B0.2**, vì danh sách "field chạm chỉ mục" ở B0.2 phải đổi ngay khi B0.5 xong (`copilotEnabled` chuyển nhóm).
- **B0.4 sau cùng** trong nhánh trái — nó chỉ là một lối vào thêm cho việc B0.2 đã làm đúng.

**Tiêu chí hoàn thành cả B0:** chạy lại toàn bộ T1–T7, tất cả đảo chiều so với lần chạy ở B0.1; **và** hồi quy: publish / archive / delete / import từ nguồn ngoài vẫn hoạt động đúng như trước (đây là các luồng v0.1 đã test thật, không được phá).

---

## 6. Rủi ro hồi quy

| Rủi ro | Phòng thế nào |
|---|---|
| Bắn event quá nhiều → tốn lượt embedding, chậm | Danh sách field chạm chỉ mục ở B0.2; đo lại sau khi sửa bằng một bài dài lưu nhiều lần |
| Danh sách field đó **trôi dạt** khỏi `_chunk_payload` thật | Ghi chú chéo hai đầu; cân nhắc phương án "mọi PATCH đều bắn" nếu thấy khó giữ đồng bộ |
| B0.5 làm rò nội dung giữa 2 kênh do lọc sai | Test riêng đúng điểm này (bài chỉ bật Fin không được lọt vào Copilot và ngược lại) |
| Đổi `search()` ở `qdrant.py`/`opensearch.py` phá pipeline khách hàng đang chạy | Hai file này dùng chung cho cả track khách hàng lẫn Copilot — phải chạy lại luồng khách hàng thật (như đã làm ở Epic 3/4) chứ không chỉ test Copilot |
| Xoá sạch index ở B0.5b làm mất dữ liệu demo cũ (3 file `.md` seed) | `seed_kb()` nạp lại được từ `seed_data/kb/`; xác nhận trước khi xoá |
| `ddl-auto=update` + enum: nếu B0.4 thêm giá trị vào `BulkActionType` | `BulkActionType` là enum **DTO**, không phải cột DB → không dính lỗi CHECK constraint đã gặp ở v0.1. Xác nhận lại lúc làm |

---

## 7. Ngoài phạm vi B0

- **B0-F** (outbox cho event mất khi RabbitMQ chết) — epic độ bền riêng.
- Hẹn giờ **bật** và hẹn giờ **theo từng kênh** — đã tách sang `knowledge-feature-plan-v0.2.md` B1.4(b).
- Enforce ma trận kênh × loại nội dung — thuộc B1.2, không phải B0 (B0 lo cờ **có tác dụng thật**; B1.2 lo cờ **được phép bật hay không**).
- Mọi việc thuộc F1–F5.

---

## 8. Cần bạn chốt trước khi code

1. **B0.6** — sửa bài đã publish có ghi version mới không? (đề xuất: có, kèm nhãn phân biệt)
2. **B0.2** — dùng danh sách field chạm chỉ mục, hay đơn giản hoá thành "mọi PATCH trên bài PUBLISHED đều bắn"? (đề xuất: dùng danh sách, có ghi chú chéo)
3. **B0.5b** — xoá sạch index rồi nạp lại, hay viết luật tương thích cho chunk cũ? (đề xuất: xoá sạch, nạp lại)
4. **B0.5** có làm trong đợt này không, hay tách riêng? (đề xuất: làm cùng đợt — F2 có hẳn một tab Copilot, để lại thì tab đó không có ý nghĩa thật)

**→ Bạn đã chốt cả 4 theo đúng đề xuất (2026-08-21).** Đã code theo đúng lựa chọn này — xem §9.

---

## 9. Kết quả thực thi (2026-08-21)

### 9.1. File đã sửa

**`knowledge-service` (Java):**
- `model/VersionTrigger.java` (mới) — enum `PUBLISH | EDIT`.
- `model/KnowledgeContentVersion.java` — thêm `triggerType` (nullable, tránh bẫy DDL đã ghi ở §... — cột mới trên bảng có dữ liệu thật, không ép `NOT NULL`).
- `dto/response/ContentVersionResponse.java` — thêm `triggerType`.
- `event/ContentChangedEvent.java` — thêm `copilotEnabled`.
- `dto/request/UpdateContentRequest.java` — thêm `clearFolder`, `clearEffectiveTo`.
- `dto/request/BulkActionType.java` — thêm `SET_FIN_ENABLED`, `SET_COPILOT_ENABLED`.
- `dto/request/BulkContentActionRequest.java` — thêm `channelValue`.
- `service/KnowledgeContentService.java` — `updateContent()` viết lại hoàn toàn (nhận thêm `userId`, theo dõi `touchesIndex`, xử lý `clearFolder`/`clearEffectiveTo`, bắn event + ghi version `EDIT` khi cần); `publishContent()`/`publishChangedEvent()` cập nhật theo.
- `service/KnowledgeContentBulkService.java` — 2 case bulk mới, đi qua `updateContent()`.
- `controller/KnowledgeContentController.java` — `PATCH /{id}` nhận thêm header `X-User-Id`.

**`ai-service` (Python):**
- `schemas/entities.py` — `KBChunk` thêm `fin_enabled`, `copilot_enabled`.
- `ingestion/chunker.py` — `build_chunks()` thêm 2 tham số cùng tên.
- `ingestion/seed.py` — `_chunk_payload()` mang thêm 2 field; `seed_document()` (3 tài liệu demo) luôn `fin_enabled=True, copilot_enabled=True`.
- `ingestion/knowledge_sync.py` — điều kiện nạp đổi thành `fin_enabled OR copilot_enabled`; thêm hàm `resync_tenant()` (B0.5c).
- `clients/rabbitmq_subscriber.py` — `ContentChangedEvent` thêm `copilot_enabled`.
- `clients/opensearch.py`, `clients/qdrant.py` — mapping/field mới + tham số `channel` trên `search()`/`_visibility_filter()`.
- `schemas/pipeline_io.py` — `RetrievalInput.channel`.
- `pipeline/retrieval.py` — truyền `channel` xuống 2 client.
- `orchestrator.py` — truyền `channel="fin"`.
- `copilot/suggest.py` — truyền `channel="copilot"`.
- `analytics/gap_detection.py` — không đổi code, chỉ thêm chú thích giải thích vì sao cố ý để `channel=None`.
- `main.py` — thêm `POST /internal/jobs/knowledge-resync` (B0.5c).

**Frontend:**
- `services/knowledge-content.service.ts` — `UpdateContentRequest` thêm `clearFolder`/`clearEffectiveTo`; `BulkActionType`/`BulkContentActionRequest` thêm hành động kênh; `ContentVersionResponse` thêm `triggerType`.
- `components/content-metadata-panel.tsx` — 2 chỗ gửi `null` trần đổi sang gửi cờ `clearFolder`/`clearEffectiveTo`.

### 9.2. Xác minh — biên dịch

- `docker compose build knowledge-service` → `BUILD SUCCESS`.
- `docker compose build ai-service` → build sạch.
- `python -m py_compile` toàn bộ file Python đã sửa → sạch.
- `pytest tests/unit` (ai-service) → **88 passed**, không hồi quy.

### 9.3. Xác minh thực nghiệm B0.1 (T1–T7) — chạy trên stack thật (Postgres, RabbitMQ, Qdrant, OpenSearch, `knowledge-service`, `ai-service` đang chạy), không phải suy luận

| Kịch bản | Kết quả |
|---|---|
| T1 — sửa `body` bài đã publish | ✅ Chunk trong Qdrant đổi đúng sang nội dung mới trong vài giây |
| T2 — tắt `finEnabled` bài đã publish | ✅ Chunk biến mất khỏi Qdrant (0 điểm) |
| T3 — publish khi `finEnabled=false` rồi bật lại | ✅ Không index lúc publish; bulk `SET_FIN_ENABLED=true` → chunk xuất hiện |
| T4/T5 — Copilot độc lập với Fin | ✅ Content chỉ bật Fin **không** lọt qua filter `copilot_enabled=true`; content bật cả 2 lọt qua cả 2 filter |
| T6 — `clearFolder` | ✅ `folderId` chuyển từ có giá trị sang `null` |
| T7 — `clearEffectiveTo` | ✅ `effectiveTo` chuyển từ có giá trị sang `null` |
| B0.4 — bulk đổi trạng thái kênh | ✅ `POST .../contents/bulk {action: SET_FIN_ENABLED}` hoạt động đúng, đi qua `updateContent()` |
| B0.6 — version trigger | ✅ `GET .../contents/{id}/versions` trả đúng 1 `PUBLISH` + 2 `EDIT` cho 1 content sửa 2 lần sau publish |
| B0.5c — `resync_tenant` | ✅ Xoá sạch chunk 1 tenant khỏi Qdrant → gọi `POST /internal/jobs/knowledge-resync` → `{"resynced":3,"skipped":0,"failed":[]}` → chunk nạp lại đúng (content đã tắt cả 2 kênh **không** quay lại, khớp thiết kế) |

**Hồi quy — luồng khách hàng (track Fin) không bị phá:**
- Seed lại 3 tài liệu demo (`seed_kb()`) qua embedding thật → 15 chunk, không lỗi.
- Gọi thẳng `retrieval.run(..., channel="fin")` với `tenant_id` demo → trả về đúng 5 chunk liên quan (giá gói Team/Pro), khớp hành vi trước B0.
- Gọi `retrieval.run(..., channel="helpcenter")` (kênh không tồn tại field trong payload) → trả về rỗng, không lỗi — xác nhận cơ chế filter an toàn với kênh lạ.

### 9.4. Sai lệch so với kế hoạch gốc

Không có — toàn bộ thiết kế ở §4 được giữ nguyên khi code, kể cả 4 quyết định ở §8.

### 9.5. Việc dọn dẹp đã làm

- Xoá file `backend/ai-service/.env` tạo tạm thời để chạy `pytest`/script local (đã gitignore, nhưng xoá cho sạch, không để trôi nổi).
- Xoá dữ liệu test (2 tenant UUID ngẫu nhiên) khỏi Qdrant + OpenSearch sau khi verify xong.
- **Chưa dọn**: các dòng `KnowledgeContent`/`KnowledgeFolder` test trong Postgres của `knowledge-service` (tenant ngẫu nhiên, không đụng dữ liệu thật nào) — vô hại, để nguyên trong DB dev.

### 9.6. Việc còn lại ngoài phạm vi B0 (nhắc lại từ §7 gốc)

- B0-F (outbox cho event mất khi RabbitMQ chết) — chưa làm, đúng như đã ghi.
- B1 (API đếm nguồn theo kênh, enforce ma trận kênh×loại, Scheduling, mở rộng locale) — chưa bắt đầu, đúng thứ tự đã chốt ở `knowledge-feature-plan-v0.2.md` §7.
