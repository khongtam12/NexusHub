# Phạm vi v0.2 — AI CSKH + Knowledge Hub

> Kế thừa [scope-v0.1.md](./scope-v0.1.md). **Không thay thế** — v0.1 vẫn là nguồn đúng cho 8 use case gốc, ngành mẫu, và ranh giới track/tier. File này ghi lại **phần phạm vi đã đổi thật** giữa 2026-08-18 và 2026-08-26, khi ai-service được nối vào Knowledge Hub (Epic 2-5 + B0/B1, kế hoạch gốc ở `docs/knowledge/` cấp repo).
>
> **Vì sao phải có file riêng thay vì sửa v0.1:** v0.1 mô tả một hệ thống có *một* loại người dùng (end-user), *một* nguồn tri thức (3 file `.md` giả lập), và *một* lối vào (Redis event). Hệ thống hôm nay có hai loại người dùng, nguồn tri thức thật do người vận hành biên tập, và bốn lối vào. Sửa chồng lên v0.1 sẽ xoá mất dấu vết "phạm vi đã nở ra bao nhiêu, lúc nào" — thứ cần thiết khi rà lại quyết định về sau.

---

## 1. Thay đổi lớn nhất: hai loại người dùng, không phải một

v0.1 §1 giả định ai-service chỉ phục vụ **end-user của tenant**. Không còn đúng.

| Người dùng | Là ai | Lối vào | Đường đi trong code |
|---|---|---|---|
| **End-user** | Khách hàng của tenant | Redis event `conversation:last-message-topic` (bất đồng bộ) | `redis_subscriber` → `orchestrator.handle_turn()` → pipeline đầy đủ → `POST /messages` |
| **Agent** | Nhân viên CSKH của tenant, đang gõ trả lời | HTTP đồng bộ `POST /api/v1/knowledge/ai/copilot/suggest` | `main.py` → `copilot/suggest.py` → pipeline rút gọn → trả JSON, **không gửi message nào** |

**Hệ quả thiết kế đã chốt (không phải tình cờ):** Copilot **tái dùng nguyên độ chặt** của pipeline khách hàng — retrieval + guardrail mid + generation + verify A/B/C, cùng một luật chấp nhận. Lý do: gợi ý Copilot có thể được agent copy thẳng gửi cho khách, nên rủi ro bịa/sai giống hệt track INFO; không có căn cứ nào để verify lỏng hơn.

**Cái Copilot bỏ hẳn, và vì sao:**

| Bỏ | Lý do |
|---|---|
| Guardrail Pre | Input là câu agent tự gõ hoặc trích từ hội thoại đã qua guardrail lúc vào hệ thống — không phải input thô chưa lọc |
| Thang leo escalation | Không có khái niệm "leo thang" cho một API đồng bộ. Không đủ tin cậy → trả `confident=false`, agent tự quyết |
| Gửi message / handoff | Copilot không tự phát ra gì cả |
| `CitationRecord` / `HandoffRecord` | Hai bản ghi đó gắn với `turn_id`/`task_id` của một lượt hội thoại thật; gọi Copilot không có turn nào |

**Giới hạn đã biết:** ràng buộc latency của Copilot **ngược hẳn** với nguyên tắc "chấp nhận 8–15s/lượt" (`design-criteria.md` header). Agent đang gõ và chờ. Hiện chưa xử lý — chạy đồng bộ, chịu đủ chi phí verify. Đây là nợ thiết kế thật, không phải chi tiết triển khai; xem §7.

---

## 2. Nguồn tri thức: từ file demo sang nội dung thật có vòng đời

v0.1 §5 ghi "1 tenant mẫu, dữ liệu giả lập". Vẫn đúng cho **track khách hàng**, không còn đúng cho **tri thức**.

| | v0.1 | v0.2 |
|---|---|---|
| Nguồn | 3 file `seed_data/kb/*.md`, nạp bằng script tay | Nội dung do người vận hành biên tập trong Knowledge Hub, sở hữu bởi `knowledge-service` |
| Nạp vào index | `scripts/seed_kb.py` chạy tay | Sự kiện RabbitMQ `knowledge.content.changed`, xử lý ngay khi publish/archive/delete |
| Vòng đời | Không có — nạp một lần | PUBLISHED / ARCHIVED / DELETED, có sửa và nạp lại |
| Ai sở hữu `KBDocument` | Bảng của ai-service (thiết kế `schema-v0.1.md §5.1`) | **Không phải ai-service.** `KnowledgeContent` thuộc knowledge-service; ai-service chỉ giữ chunk trong Qdrant/OpenSearch, khớp lại bằng id tất định — xem `schema-v0.1.md §5.4` |

**Hai file demo cũ vẫn còn** (`seed_data/kb/*.md`) và vẫn nạp được — chúng giữ vai trò "vài đoạn KB để chứng minh pipeline chạy", không phải nội dung sản phẩm. Cả hai đường nạp dùng chung `ingestion/seed.py::ingest_chunks()`.

**Không có DB quan hệ nào được thêm cho việc này.** `document_id`/`chunk_id` sinh tất định bằng `uuid5` từ `knowledge_content_id`, nên xử lý lại cùng một event nhiều lần là an toàn (idempotent) mà không cần bảng trạng thái "đã index chưa". Đây là quyết định có chủ đích, đánh đổi: không truy vấn ngược được từ `document_id` về `content_id` (hash một chiều) — Epic 4 phải liệt kê toàn bộ content của tenant rồi băm lại để dựng map ngược.

---

## 3. Khái niệm mới: kênh (channel) — không tồn tại ở v0.1

Một nội dung trong Knowledge Hub bật/tắt độc lập cho từng kênh tiêu thụ:

| Cờ | Kênh | Ai đọc |
|---|---|---|
| `fin_enabled` | Fin AI Agent | Track khách hàng (`orchestrator.py`) |
| `copilot_enabled` | Copilot | `copilot/suggest.py` |

**Lọc tại tầng index, không phải sau khi lấy top-k** — cùng đúng nguyên tắc §6.1 đang áp cho ACL: `qdrant.py`/`opensearch.py::search()` nhận tham số `channel` và thêm điều kiện `{channel}_enabled = true` vào pre-filter. Mỗi chunk tự mang cờ kênh của chính nó (denormalize từ content, giống `visibility`/`effective_to`).

`channel=None` nghĩa là **cố ý không lọc theo kênh** — chỉ một nơi dùng: oracle test của Gap Detection (§4, use case #10), vì câu hỏi ở đó là "tri thức có tồn tại trong KB không", không phải "Fin có thấy được nó ở cấu hình hiện tại không". Quên bật `finEnabled` cho một bài viết là lỗi vận hành, không phải lỗ hổng tri thức — không được tạo gợi ý nội dung mới cho trường hợp đó.

**Đã nới so với v0.1:** track khách hàng giờ đọc cả `visibility = INTERNAL`, không chỉ `PUBLIC`. Theo đúng ngữ nghĩa Intercom, "Internal" chỉ nghĩa là *không lên Help Center công khai* — bài Internal có bật Fin vẫn được dùng để trả lời khách. Cổng thật chặn/cho là cờ kênh; `visibility` ở tầng này giờ chỉ còn chặn `AGENT_ONLY` lọt vào track khách hàng. **Đây là nới lỏng ACL có chủ đích** — phải nằm trong bộ eval bảo mật khi bộ đó được viết (§7).

---

## 4. Use case mới ngoài 8 use case của v0.1

8 use case gốc giữ nguyên, đánh số tiếp:

| # | Use case | Loại | Lối vào | Trạng thái code |
|---|---|---|---|---|
| 9 | **Copilot gợi ý câu trả lời cho agent** | Đồng bộ, phục vụ agent | `POST /api/v1/knowledge/ai/copilot/suggest` | ✅ Chạy |
| 10 | **Phát hiện lỗ hổng tri thức** (oracle test §9.2) | Job offline, chạy tay | `POST /internal/jobs/gap-detection?tenantId=` | ✅ Chạy, chưa lập lịch tự động |
| 11 | **Thống kê trích dẫn theo tài liệu** | Đọc, phục vụ Knowledge Hub | `GET /api/v1/knowledge/ai/analytics/content-citations` | ✅ Chạy |
| 12 | **Đồng bộ nội dung → index** | Bất đồng bộ, nền | RabbitMQ `knowledge.content.changed` | ✅ Chạy |
| 13 | **Nạp lại toàn bộ index của tenant** | Công cụ vận hành, chạy tay | `POST /internal/jobs/knowledge-resync?tenantId=` | ✅ Chạy |

Use case #10 đáng chú ý: đây là **mắt xích đầu tiên của flywheel (§9.1) thật sự chạy được**. Nó lấy lời giải thật của agent sau một lượt handoff làm truy vấn, chạy lại đúng bộ retrieval (bỏ ACL của end-user, bỏ lọc kênh); tìm thấy ⇒ "retrieval hụt" (bỏ qua), không tìm thấy ⇒ "thiếu tri thức" ⇒ tạo `ContentGapSuggestion` gửi sang knowledge-service.

**Giới hạn đã biết của #10, ghi rõ để không nhầm là đã hoàn chỉnh:**
- Gom nhóm gợi ý theo **query đã chuẩn hoá chữ** (lowercase + strip), không phải clustering ngữ nghĩa. Gộp được câu trùng/gần trùng chữ, chưa gộp được câu cùng ý khác chữ.
- Tìm lời giải agent trong **30 tin gần nhất** của conversation. Agent trả lời sau hơn 30 tin chen giữa thì job bỏ lỡ.
- Chạy tay. Không có lịch, không có retry, không có báo cáo khi thất bại từng phần (chỉ trả danh sách `failed`).

---

## 5. Đa tenant: hệ thống hiện **nửa** đa tenant

Đây là điểm dễ hiểu sai nhất của phạm vi hiện tại, nên tách riêng.

| Đường | Tenant lấy từ đâu | Thật sự đa tenant? |
|---|---|---|
| Track khách hàng (Redis → orchestrator) | `DEMO_TENANT_ID` **hằng số trong code** | ❌ Không. Đúng như v0.1 §5 |
| Copilot suggest | Header `X-Tenant-Id` | ✅ Có |
| Analytics content-citations | Header `X-Tenant-Id` | ✅ Có |
| Đồng bộ RabbitMQ | `tenantId` trong payload event | ✅ Có |
| Gap detection / resync | Query param `tenantId` | ✅ Có |

Nói cách khác: **mọi đường phục vụ Knowledge Hub đã đa tenant thật; riêng đường phục vụ end-user thì chưa.** Nguyên nhân không phải lười — là gap `X-Tenant-Id` đã ghi nợ ở `phase4-orchestrator-plan-v0.1.md §4.2`: `GET /conversations/{id}` và `GET /contacts/{id}` bắt buộc header tenant, nhưng ai-service phải gọi chúng *để biết* tenant là gì. Vòng luẩn quẩn này chỉ giải được khi có một trong hai: đường xác thực service-to-service thật, hoặc event Redis mang tenant context trực tiếp trong payload.

**Hệ quả cần nhớ:** đừng đọc con số "đã đa tenant" ở 4 dòng trên rồi kết luận có thể mở tenant thứ hai. Mở tenant thật đòi đúng đường khách hàng — đường duy nhất chưa xong.

---

## 6. Ngoài phạm vi v0.2 (tường minh, không phải bị quên)

Kế thừa nguyên danh sách v0.1 §4, cộng thêm:

| Mục | Vì sao vẫn ngoài phạm vi | Dự kiến |
|---|---|---|
| Track Read / Action (use case #4–8) | Chưa có executor. Router phân loại đúng thì task bị escalate với lý do `track_{read,action}_not_implemented_v0.1` | M3.2 / M3.3, sau khi có persistence |
| Task sống xuyên lượt, CLARIFY | `open_tasks` luôn `[]` — quyết định (b) đã chốt ở `phase4-orchestrator-plan-v0.1.md §1` | Sau persistence |
| DAG phụ thuộc | `depends_on` được parse rồi bỏ đó; task chạy tuần tự trong vòng lặp | v0.2+ theo `schema-v0.1.md §10.1` |
| `FeedbackSignal` | **Chưa có trong code**, dù `scope-v0.1.md §5b` đã ghi "không còn hoãn được" | Chặn Milestone 4 |
| Phát hiện mâu thuẫn nguồn (§6.3, Case 10) | `authority_level` đi suốt pipeline nhưng chưa nơi nào so sánh | Chưa xếp lịch |
| Bộ eval 3 nhánh (năng lực/tri thức/bảo mật) | Chưa có | Chặn Milestone 4/5 |
| Lập lịch tự động cho Gap Detection | Quyết định có chủ đích cho P1: chạy tay trước, xem heuristic gom nhóm có đủ dùng không rồi mới tự động hoá | Khi có dữ liệu thật |
| Outbox cho event knowledge-service | Event mất nếu RabbitMQ chết đúng lúc publish. Chữa cháy tạm bằng `knowledge-resync` chạy tay | Ngoài scope B0 |

---

## 7. Nợ mà v0.1 đã hứa và v0.2 vẫn chưa trả

Danh sách này tồn tại để không tự ru ngủ bằng những thứ *đã* làm được.

1. **Shadow mode chưa sinh ra nhãn nào.** `scope-v0.1.md §5b` nói giá trị thật của shadow ở v0.1 là "biến việc test tay thành dữ liệu hiệu chuẩn". Không có `FeedbackSignal` thì shadow chạy xong dữ liệu bay mất — đúng thứ mục đó cảnh báo. Điều trớ trêu: đường thu nhãn rẻ nhất hiện đã có sẵn — agent chấp nhận/sửa/bỏ gợi ý Copilot **chính là** nhãn, cùng ngữ nghĩa `ACCEPTED_AS_IS/EDITED/REJECTED` mà `schema-v0.1.md §8.1` đã định nghĩa.
2. **Ngưỡng vẫn là số chọn tay.** `ANSWERABILITY = 0.65` đang so với `relevance_score` của Cohere — thang điểm do nhà cung cấp định nghĩa. Đổi reranker là ngưỡng mất ý nghĩa. Ngưỡng phải gắn với cặp (`bot_version`, reranker), không phải một hằng số tự do.
3. **Ngân sách §4.2 chưa đo được.** `TraceSpan` có sẵn `input_tokens`/`output_tokens`/`cost_estimate`, chưa bao giờ được điền. `turn_timeout_seconds = 30` nằm trong config, không ai đọc. Trần chi phí và ngân sách escalation ≤25% do đó chỉ là chữ.
4. **Nới ACL sang `INTERNAL` chưa có test bảo vệ.** §3 nới có lý do đúng, nhưng `design-criteria.md §9.3` xếp ACL-leak vào loại "trượt = chặn ship tuyệt đối". Hiện chưa có ca test nào cho việc nới này.
5. **Copilot chịu đủ chi phí verify trong một request đồng bộ.** Một gợi ý = 1 embedding + 1 rerank + 1 generation + N lời gọi verifier (một câu một lời gọi). Chưa có cache, chưa có đường trả kết quả nhiều mức.

---

## 8. Ánh xạ use case → service (đóng vòng lại với kiến trúc)

Cập nhật bảng v0.1 §6 với 5 use case mới:

| Service (`design-criteria.md §3`) | v0.1 | v0.2 |
|---|---|---|
| Channel Gateway | ✅ | ✅ không đổi |
| Intent Router (+ coverage) | ✅ | ✅ — Copilot **không** đi qua Router (câu hỏi đã là một truy vấn duy nhất, không cần phân rã) |
| Retrieval / RAG | ✅ | ✅ + lọc kênh + nguồn tri thức thật |
| Tool / Action Service | ✅ (thiết kế) | ❌ vẫn chưa có executor |
| Verification | ✅ | ✅ — dùng chung cho cả 2 loại người dùng |
| Assembler | ✅ | ✅ — Copilot không dùng (một task duy nhất) |
| Human Handoff | ✅ | ✅ + ghi `HandoffRecord` nuôi use case #10 |
| Policy Engine | ⚠️ khung, luôn ALLOW | ⚠️ không đổi |
| **Observability / Eval** | ⚠️ trace có, eval chưa | ⚠️ + 2 collection analytics; eval vẫn chưa |
| **Flywheel (§9)** | ❌ | ⚠️ **một phần** — thu tín hiệu (handoff) + phân loại nguyên nhân (oracle test) + tạo hiện vật (gợi ý nội dung) đã chạy; còn thiếu: gán nhãn, eval gate, publish bot_version, canary |

**Kết luận:** v0.2 không mở rộng track (vẫn chỉ INFO), nhưng đóng được ba mắt xích đầu của vòng ngoài — thứ mà `design-criteria.md §0.4` gọi là điều kiện để hệ thống "lần sau giỏi hơn lần này". Bước có giá trị nhất tiếp theo không phải là mở thêm track, mà là đóng nốt vòng ngoài: nhãn → hiệu chuẩn → eval gate.

---

*Nguồn đúng cho từng loại thông tin không đổi: entity/field → `schema-v0.1.md`; request/response → `api-contract-v0.1.md`; vì sao → `design-criteria.md`; đang ở đâu → `reference/roadmap-status.md`. Kế hoạch chi tiết của Epic 2-5 nằm ở `docs/knowledge/` cấp repo — xem mục "Nguồn ngoài" trong `../README.md`.*
