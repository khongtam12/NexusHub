# Đánh giá ngưỡng answerability của Fin INFO

## Dữ liệu và kết quả đã đo

Ngày 16/12/2026, đọc PostgreSQL Docker local, chỉ lấy các nguồn public đã publish và bật Fin: bảng giá LumaDesk Orbit, chính sách hoàn tiền thử nghiệm và tài liệu kỹ thuật. Từ đó viết 36 câu giả lập trong [bộ ca](answerability_cases.tsv): 20 calibration, 16 holdout; 17 ANSWER, 15 HANDOFF, 4 CLARIFY. Holdout đổi câu và chủ đề con nhưng dùng cùng workspace và một số tài liệu, không phải một miền nghiệp vụ độc lập. Không có hai PDF Minh An production trong truy vấn local; không tính ca đó vào kết quả này.

| Phép đo | Calibration | Holdout |
| --- | --- | --- |
| BM25: nguồn đúng có mặt ở top 5 với câu ANSWER | 5/10 | 5/7 |
| BM25: câu HANDOFF vẫn có ít nhất một kết quả | 8/8 | 7/7 |

Chế độ này gọi OpenSearch local với bộ lọc tenant, Fin, visibility và hiệu lực; dùng cờ active của index, không pin Knowledge generation, không gọi embedding/reranker/generator. “Có kết quả” không đồng nghĩa có đáp án. Điểm BM25 không hiệu chỉnh được ngưỡng hybrid.

Log AI local có hai điểm rerank ghi nhận tại ngưỡng 0.35: **0.5367** và **0.7928**. Cả hai vượt tất cả các ngưỡng 0.30–0.50, chưa có nhãn độc lập và không phân biệt được các lựa chọn. Giữ **0.35** làm baseline, **chưa xác nhận đây là ngưỡng tối ưu**.

## Kết quả hybrid — 16/12/2026

Chạy trên generation `e73247e5-592e-41fe-8ebd-815f9b9d6d7b`, chế độ `hybrid_rerank`, embedding profile `gemini-embedding-2-768-v2`, reranker Cohere `rerank-v4.0-pro`. Lượt đầu hoàn tất 10/36 ca, 26 lỗi HTTP; log có lỗi reranker nhưng không ghi mã HTTP. Chạy lại một ca riêng rồi 25 ca còn lại tuần tự, nghỉ 5,5 giây sau mỗi ca; kết quả dưới đây ghép mỗi ca một kết quả thành công. Lượt chạy lại 25 ca dùng cùng generation và model routes. Không xem 26 lỗi ban đầu là handoff đúng.

| Ngưỡng | Chặn trước sinh | Đúng tiêu chí ANSWER | HANDOFF đúng nhãn | Gắn nhãn HANDOFF nhưng trả outcome ANSWER |
| --- | ---: | ---: | ---: | ---: |
| 0.30 / 0.35 / 0.40 / 0.45 | 0 | 17/17 | 11/15 | 4/15 |
| 0.50 | 3 | 17/17 | 11/15 | 4/15 |

Ba ca bị chặn sớm tại 0.50 vốn đã HANDOFF sau khi xác minh ở baseline. Bốn ca lệch outcome là VAT, SLA, phạt hoàn trễ và chiết khấu ba năm (điểm tương ứng 0.906, 0.731, 0.747, 0.808). Đọc lại text: cả bốn đều nói chưa xác nhận được, không tự đưa ra con số; đây là khác biệt **trả lời từ chối vs chuyển nhân viên**, không phải bốn câu bịa. Tập calibration: 10/10 ANSWER, 5/8 HANDOFF đúng outcome. Tập holdout: 7/7 ANSWER, 6/7 HANDOFF đúng outcome. Bốn ca CLARIFY chỉ quan sát riêng trong preview; Test Lab không tái hiện vòng hỏi lại của Fin live.

**Khuyến nghị giữ 0.35.** Các ngưỡng đã thử không cải thiện quyết định cuối. 0.50 là ứng viên nghiên cứu để giảm gọi model ở các ca bằng chứng yếu, nhưng lần chạy này phát lại quyết định trên kết quả đã sinh, không đo chi phí hay độ trễ end-to-end; chưa đủ dữ liệu để đổi ngưỡng. Nếu nghiệp vụ bắt buộc chuyển người khi không đủ căn cứ, cần đánh giá riêng quyết định chuyển người, không chỉ tăng ngưỡng.

## Chạy lại

Từ `backend/ai-service` với cấu hình local tương ứng:

```sh
python -m scripts.evaluate_answerability <local-tenant-uuid> scripts/answerability_cases.tsv
```

Thêm `--with-providers` **chỉ sau khi đã xác nhận được phép gửi câu hỏi và các đoạn Knowledge truy xuất tới các provider cấu hình và sử dụng quota API**. Chế độ mặc định không gọi provider. Khi provider không ổn định, có thể giảm tốc bằng `--concurrency 1 --case-delay 5.5`; đây là cấu hình runner, không thay đổi runtime Fin.

Chế độ có provider pin Knowledge generation, dùng cùng retrieval và Verify C như Fin INFO, dùng một kết quả retrieval và tối đa một lượt sinh/kiểm tra trong Test Lab trên mỗi ca rồi so sánh các ngưỡng. Không gọi turn handler, không ghi Test Lab run, không phát event và không gửi tin. Đây là replay quyết định qua gate trên câu hỏi cố định, không phải đo end-to-end router, live handoff hoặc rate limiter. CLARIFY được báo riêng và không đưa vào tiêu chí chọn ngưỡng. Bộ chấm ANSWER yêu cầu trích đúng nguồn và có các dữ kiện tối thiểu; cần đọc thủ công để phát hiện câu thêm sai dữ kiện, nhầm điều kiện hoặc trích dẫn không hậu thuẫn.

Chọn ứng viên trên calibration: ít câu ANSWER không khớp nhãn/tiêu chí nhất, rồi nhiều câu đúng nhất, rồi gần 0.35 nhất. Chỉ số này không tự chứng minh câu trả lời thiếu căn cứ: cần đọc các kết quả từ chối được phân loại ANSWER. So sánh ứng viên với baseline trên holdout trước khi quyết định; lỗi provider hoặc thiếu snapshot không được coi là handoff đúng. Không tự áp ngưỡng mới vào runtime.
