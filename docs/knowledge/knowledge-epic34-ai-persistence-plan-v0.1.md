# Epic 3 + 4 — Persistence tối thiểu ở ai-service: phân tích + đề xuất (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md) — thay thế nội dung "Epic 0.1" trong bảng WBS gốc (chưa code phần nào, đang chờ bạn review). Đã đọc lại `app/orchestrator.py`, `app/bot_version.py`, `schema-v0.1.md §4/§7/§10` và `design-criteria.md §9.2` (oracle test) của `ai-service` trước khi viết.

**Chưa code phần nào — đang chờ bạn review.**

---

## 1. Thu hẹp phạm vi — phát hiện quan trọng khi đọc lại code

Bảng WBS gốc ghi Epic 0.1 là "persist `Turn`/`Task`/`Citation` ở ai-service" — mô tả theo đúng khối lượng schema đầy đủ mà `schema-v0.1.md` của `ai-service` đã thiết kế. Nhưng đọc lại `orchestrator.py` cho thấy **2 việc khác nhau đang bị gộp làm 1**:

1. **Task sống xuyên lượt** (`open_tasks` luôn `[]`, "task đề xuất câu hỏi lại nhưng câu đó không được gửi → không bao giờ có câu trả lời quay lại" — `orchestrator.py` dòng 11-16, `schema-v0.1.md §4.1.1`). Đây là tính năng hội thoại multi-turn cốt lõi của `ai-service` (bot nhớ được nó đang hỏi dở gì ở lượt trước) — **đã được chính `ai-service` xếp vào M3.2, tách biệt khỏi Knowledge Hub**, cần persist **toàn bộ** `Task` với state machine đầy đủ (`NEEDS_INFO`, `depends_on`...). Việc này lớn, không phải nhu cầu của Knowledge Hub.
2. **Dữ liệu lịch sử cho Gap Detection + Analytics** (Epic 3/4 của Knowledge Hub) — chỉ cần biết "lượt nào bị handoff vì sao, câu nào được trích dẫn với kết quả gì" — **không cần** state machine, không cần `open_tasks`, không cần bot tự nhớ ngữ cảnh xuyên lượt.

**Đề xuất: Epic 3/4 chỉ cần (2), không đụng vào (1).** Phạm vi hẹp hơn nhiều so với "persist Turn/Task đầy đủ" — không viết lại `orchestrator.py`, không đổi hành vi multi-turn, chỉ **thêm 2 điểm ghi log** vào 2 chỗ đã có sẵn trong code hiện tại.

---

## 2. Quyết định đề xuất: KHÔNG thêm Postgres — tái dùng MongoDB đã có

`ai-service` đã kết nối MongoDB thật cho `Trace` (`app/clients/trace.py`, `MONGO_URI_AI_SERVICE`, đã chạy production-ready — xác nhận quyền `readWriteAnyDatabase`, không cần xin thêm). Dữ liệu cần cho Epic 3/4 **cùng hình dạng với Trace**: append-only, ghi 1 lần lúc xảy ra sự kiện, không update, truy vấn chủ yếu theo thời gian/nhóm — không phải dữ liệu quan hệ cần join phức tạp. Thêm Postgres cho đúng 2 collection nhỏ này là thêm hạ tầng không cần thiết — đúng tinh thần đã áp dụng nhất quán ở Epic 2 (không thêm DB nào cho `KBDocument`).

**2 collection mới, cùng database `ai_service_trace_db`, cùng client pattern `trace.py`:**

### 2.1. `handoffs` — ghi tại `orchestrator.py::_handoff()` (điểm ghi đã có sẵn, chỉ thêm 1 dòng insert)

```json
{
  "id": "uuid",
  "turn_id": "uuid",
  "conversation_id": "string",
  "tenant_id": "uuid",
  "query": "text",              // turn_raw_text — câu hỏi gốc của khách
  "reason": "string",           // lý do escalate, đã có sẵn trong _handoff()
  "handoff_message_id": "string | null",  // id message INTERNAL vừa gửi
  "created_at": "datetime"
}
```

### 2.2. `citations` — ghi tại `orchestrator.py::_process_info_task()`, đúng chỗ hàm này build `TaskResultForAssembly` (cả nhánh `DONE` lẫn `ESCALATED`)

```json
{
  "id": "uuid",
  "turn_id": "uuid",
  "task_id": "uuid",
  "tenant_id": "uuid",
  "query": "text",
  "chunk_id": "uuid",
  "document_id": "uuid",        // = knowledge_content_id thật (content_document_id, Epic 2) khi nguồn từ knowledge-service
  "verifier_verdict": "SUPPORTED | UNSUPPORTED | CONFLICTING | NOT_CHECKED",
  "task_status": "DONE | ESCALATED",
  "created_at": "datetime"
}
```

**Vì sao ghi cả câu `ESCALATED`, không chỉ `DONE`:** Epic 4 (analytics "nội dung nào cần cải thiện") và Epic 3 (gap detection) đều cần biết cả trường hợp KHÔNG trả lời được, không chỉ trường hợp thành công — đúng tinh thần "content performance" của Intercom (thấy được bài nào hay bị `UNSUPPORTED`/`CONFLICTING`, không chỉ đếm lượt dùng thành công).

**Việc KHÔNG làm:** không tạo `Turn`/`Task` đầy đủ theo schema gốc, không đụng `open_tasks`, không đổi bất kỳ hành vi routing/escalation nào hiện có trong `orchestrator.py` — chỉ thêm lệnh ghi log tại 2 điểm đã tồn tại.

---

## 3. Epic 3 — Content Gap Detection: nơi chạy job

`knowledge-schema-v0.1.md §7` để ngỏ câu hỏi "job đặt ở `ai-service` hay `knowledge-service`?" — giờ trả lời được: **`ai-service`**, vì oracle test (`design-criteria.md §9.2`) cần gọi lại chính `retrieval.py` (hàm Python nội bộ, không có API HTTP public), dùng đúng embedding/LLM gateway đã cấu hình sẵn trong `ai-service`. Đặt job ở `knowledge-service` sẽ phải gọi ngược sang `ai-service` qua HTTP cho từng câu — vô lý hơn chạy tại chỗ.

### Luồng job (batch, chạy định kỳ — không phải real-time)

```
1. Đọc `handoffs` (collection mới) trong khung thời gian chưa xử lý
2. Với mỗi handoff: gọi message-service lấy tin nhắn OUTBOUND đầu tiên
   agent gửi SAU handoff_message_id trong cùng conversation (khoảng thời
   gian, giống cơ chế đã có ở FeedbackSignal §8.1) = "lời giải agent"
3. Không thấy trong khung thời gian -> bỏ qua (agent chưa trả lời)
4. Có lời giải -> chạy retrieval.run() với query = lời giải agent, BỎ ACL
   filter end-user (visibility_allowed mở rộng PUBLIC+INTERNAL, đúng oracle
   test §9.2)
5. Tìm thấy chunk chứa câu trả lời (rerank_score đủ cao) -> "retrieval hụt",
   KHÔNG tạo gợi ý (không phải lỗi thiếu nội dung)
6. Không tìm thấy -> "thiếu tri thức" -> gom nhóm theo độ tương đồng cụm
   query gốc (khỏi tạo N gợi ý trùng cho cùng 1 chủ đề) -> POST sang
   knowledge-service tạo/update `ContentGapSuggestion` (entity đã có sẵn,
   knowledge-schema-v0.1.md §3.1), `impact_score` = số lượt trùng cụm
```

**Cần thêm ở `knowledge-service`:** 1 endpoint `POST /api/v1/knowledge/internal/gap-suggestions` (nội bộ, `ai-service` gọi) để job trên ghi kết quả — chưa có controller cho `ContentGapSuggestion` (bảng đã có, đúng trạng thái Reserved).

**Câu hỏi cần bạn xác nhận:** job chạy theo lịch nào — cron trong chính `ai-service` (thêm 1 background task nữa, cùng kiểu 2 task nền đã có) hay trigger thủ công qua 1 endpoint admin? Đề xuất: **endpoint admin trigger tay ở P1** (`POST /internal/jobs/gap-detection`), không tự động theo lịch — dữ liệu `handoffs` ở giai đoạn demo còn ít, chạy tay đủ dùng, tránh thêm 1 lớp lập lịch (cron/APScheduler) chỉ để chạy vài lần.

---

## 4. Epic 4 — Content Performance Analytics: đọc trực tiếp, không đồng bộ ngược

Thay vì đẩy dữ liệu tổng hợp từ `ai-service` sang `knowledge-service` (thêm 1 luồng đồng bộ nữa), đề xuất **`knowledge-service` gọi thẳng 1 endpoint đọc ở `ai-service`** lúc người dùng mở màn hình analytics — dữ liệu tính trực tiếp từ MongoDB aggregation, không cache/đồng bộ:

```
GET /internal/analytics/content-citations?tenantId=...
Response: [
  { "documentId": "...", "totalCitations": 42, "supportedRatio": 0.86,
    "unsupportedCount": 4, "conflictingCount": 2 }
]
```

`knowledge-service` (Epic 4.3, UI bảng hiệu suất) gọi endpoint này, join `documentId` với `KnowledgeContent.id` (chính là `content_document_id` từ Epic 2 — 2 hệ id đã khớp sẵn) để hiển thị tên bài viết.

---

## 5. Việc cụ thể cần code (nếu bạn đồng ý cả 4 mục trên)

| # | Việc | Ở đâu |
|---|---|---|
| 1 | Collection `handoffs` + `citations` (Mongo, cùng DB Trace) | `ai-service`, module mới `app/clients/analytics_store.py` (cùng pattern `trace.py`) |
| 2 | Ghi `handoffs` tại `_handoff()` | `ai-service/app/orchestrator.py` |
| 3 | Ghi `citations` tại `_process_info_task()` (cả DONE + ESCALATED) | `ai-service/app/orchestrator.py` |
| 4 | Job oracle test + endpoint trigger tay | `ai-service`, module mới `app/analytics/gap_detection.py` + 1 route FastAPI |
| 5 | Endpoint đọc tổng hợp citation | `ai-service`, 1 route FastAPI mới |
| 6 | `POST .../internal/gap-suggestions` | `knowledge-service` — controller mới cho `ContentGapSuggestion` |
| 7 | UI gợi ý (Epic 3.3) + UI bảng hiệu suất (Epic 4.3) | Ngoài phạm vi backend — frontend, không thuộc tài liệu này |

---

## 6. Câu hỏi cần bạn xác nhận trước khi code

| # | Câu hỏi | Đề xuất mặc định |
|---|---|---|
| 1 | Đồng ý thu hẹp phạm vi — chỉ 2 collection log nhỏ, KHÔNG đụng `open_tasks`/multi-turn continuity (§1)? | Có |
| 2 | Đồng ý MongoDB (tái dùng kết nối Trace), không Postgres (§2)? | Có |
| 3 | Job Gap Detection: trigger tay hay lập lịch tự động (§3)? | Trigger tay ở P1 |
| 4 | Analytics: đọc trực tiếp lúc mở UI hay đồng bộ định kỳ (§4)? | Đọc trực tiếp, không đồng bộ |

Sau khi bạn xác nhận, tôi code theo đúng bảng §5.
