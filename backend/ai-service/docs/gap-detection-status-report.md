# Báo cáo tình trạng tính năng Gap Suggestion

Ngày: 2026-12-16 · Phạm vi: ai-service (`app/application/analytics/gap_detection.py`), dữ liệu kiểm tra trên workspace "Test 1" (production, chỉ đọc).

## 1. Tóm tắt

- Luồng dò gap **chạy đúng về mặt cơ chế** (lấy handoff, chờ cửa sổ 24h, đọc câu trả lời của nhân viên, gom nhóm, tạo suggestion).
- Nhưng **bước kiểm tra kho tri thức (oracle) gần như luôn kết luận `NOT_GAP`** khi kho có tài liệu, nên trên thực tế không sinh ra được gap suggestion nào.
- Nguyên nhân: ngưỡng `ANSWERABILITY = 0.35` không phù hợp với điểm của reranker Cohere `rerank-v4.0-pro`; văn bản không liên quan vẫn đạt ~0.47–0.58.
- Ngưỡng 0.35 đang dùng chung cho Fin (pre-generation answerability) và Copilot, **không được đổi**. Hướng sửa: thay cách kiểm tra riêng trong gap detection.
- Không có thay đổi nào được thực hiện trên production trong quá trình điều tra.

## 2. Luồng hiện tại

1. **Tạo handoff** (`escalation_service.handoff`): ghi vào Mongo `handoffs` ở chế độ LIVE và SHADOW.
   - Lý do được coi là gap: `unanswerable`, `no_chunks_retrieved`, `empty_draft`, `no_supported_sentences`, `tier_a_failed` (lấy theo `handoff.tasks`, nếu không có thì theo `handoff.reason`).
2. **Job hằng giờ** (`gap_detection_jobs.py`): lấy handoff chưa xử lý, tạo trước `now − GAP_REPLY_WINDOW_HOURS` (24h).
3. **Câu trả lời của nhân viên** (`_agent_replies`): `AGENT` / `OUTBOUND`, không phải ghi chú nội bộ, ≥ 40 ký tự, nằm trong `(H, H+24h]`, tối đa 5 câu.
4. **Oracle** (`_oracle_check`): retrieval với nội dung câu trả lời; nếu `chunks[0].rerank_score ≥ 0.35` → `NOT_GAP`.
5. Không câu nào vượt ngưỡng → `GAP` → gom nhóm (cosine ≥ 0.85) → tạo/gộp suggestion qua knowledge-service.

## 3. Kết quả kiểm tra thực tế (Test 1, chỉ đọc)

Đã tạo 3 handoff thật qua Telegram và Zalo (chủ đề: trả góp, lắp đặt tận nhà, thu cũ đổi mới — đều không có trong kho), nhân viên đã trả lời hợp lệ. Chạy thử oracle (chỉ đọc) cho kết quả:

| Văn bản đem kiểm tra | Điểm `rerank_score` | Kết luận của oracle |
|---|---|---|
| Câu trả lời của nhân viên (3 chủ đề) | 0.57 – 0.85 | NOT_GAP |
| "Dạ em đã ghi nhận câu hỏi… sẽ phản hồi sớm nhất ạ" | 0.61 | NOT_GAP |
| "Hôm nay trời Hà Nội nắng đẹp…" | 0.47 | NOT_GAP |
| "Công thức nấu phở bò…" | 0.58 | NOT_GAP |
| "The quick brown fox jumps over the lazy dog…" | 0.50 | NOT_GAP |

`rerank_score` = điểm thô của Cohere + bonus authority (≤ 0.04), nên bonus không phải nguyên nhân.

→ Với kho không rỗng, mọi câu trả lời ≥ 40 ký tự đều ra `NOT_GAP`; câu ngắn hơn ra `NO_REPLY`. Không có đường nào ra `GAP`.

## 4. Các vấn đề phát hiện

### 4.1. Oracle dùng sai loại tín hiệu (nghiêm trọng)

Điểm rerank đo *mức liên quan* của đoạn tài liệu với câu truy vấn, không đo việc *kho có chứa nội dung* của câu trả lời. Ngưỡng 0.35 lại không được hiệu chỉnh cho `rerank-v4.0-pro`.

### 4.2. Fin trả lời kiểu "xin lỗi, chưa có thông tin" được tính là DONE (che gap)

Với câu hỏi ngoài kho, Fin thường sinh câu trả lời né ("Xin lỗi, hiện tôi chưa có thông tin…"), task được đánh dấu DONE nên không có handoff → gap không bao giờ được ghi nhận. Có khả năng cùng nguyên nhân với 4.1 vì bước answerability trước khi sinh câu trả lời dùng chung ngưỡng 0.35.

### 4.3. Thang làm rõ (clarification) làm khó tạo handoff

Lý do gap thuộc nhóm "có thể hỏi lại", nên Fin hỏi lại khách tới `max_clarification_attempts` lần (Test 1 = 2) trong vòng 1h trước khi handoff với lý do `max_clarification_exceeded`; câu hỏi lưu theo lượt cuối. Đây là hành vi đúng thiết kế, chỉ ảnh hưởng tới việc tạo dữ liệu thử.

## 5. Đề xuất sửa (chỉ trong gap detection, không đổi 0.35)

Thay `_oracle_check` bằng kiểm tra Tier B có sẵn (`verification.verify_b` → `llm.verify_claim`):

1. Retrieval bằng câu trả lời của nhân viên như hiện tại.
2. Không có đoạn nào → coi là gap.
3. Có đoạn → ghép ~3 đoạn đầu, gọi `verify_b(claim=câu trả lời, source_text=các đoạn)`:
   - `SUPPORTED` → `NOT_GAP`.
   - `UNSUPPORTED` / `CONFLICTING` → xét câu tiếp theo; hết câu → `GAP`.
   - `NOT_CHECKED` (lỗi LLM) → báo lỗi để handoff được thử lại (tối đa 3 lần), không đoán.

Ảnh hưởng: chỉ `gap_detection.py` và test; thêm tối đa 5 lần gọi LLM mỗi handoff, chạy mỗi giờ.

Hạn chế đã biết: câu trả lời chung chung của nhân viên (≥ 40 ký tự, không có thông tin) sẽ ra `GAP`; xử lý bằng Dismiss trên UI.

Vấn đề 4.2 **tạm chưa sửa** vì đụng tới luồng Fin đang chạy; có thể cân nhắc sau bằng cách cho gap detection đọc thêm các lượt Fin trả lời né như nguồn phụ.

## 6. Kế hoạch kiểm thử (local)

1. Unit test trong `tests/unit/test_gap_detection.py`: giả lập retrieval và LLM cho các trường hợp `SUPPORTED`, `UNSUPPORTED`, `NOT_CHECKED`, không có đoạn.
2. Build lại ai-service local một lần.
3. Tạo handoff và câu trả lời nhân viên trên stack local, lùi `created_at` trong Mongo local, gọi `POST /internal/jobs/gap-detection?tenantId=…`.
4. Kỳ vọng: câu hỏi ngoài kho → `GAP` và có suggestion; câu hỏi kho đã có → `NOT_GAP`.

## 7. Dữ liệu còn lại trên production

- 3 handoff thử nghiệm của Test 1 vẫn `processed=false`; job hằng giờ sẽ tự xử lý sau 24h (khoảng 13:30 giờ VN ngày 17/12) và với code hiện tại sẽ ra `NOT_GAP`. Không gây hại.
- Hội thoại Zalo thử nghiệm có một tin gửi từ phía nhân viên lúc 13:24:57 (giờ VN) với nội dung câu hỏi của khách, có vẻ gõ nhầm vào Inbox.
