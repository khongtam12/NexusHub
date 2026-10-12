# Quy trình Xử lý AI — Bộ Dữ liệu Chuẩn (Golden Set)

Thư mục này chứa dữ liệu tham chiếu ngoại tuyến (baseline) ổn định, dùng để cải thiện các khâu:
nạp dữ liệu (ingestion), chia nhỏ văn bản (chunking), tạo vector nhúng (embeddings),
truy xuất kết hợp (hybrid retrieval) và tái xếp hạng (reranking).

## Các tệp tin

- `golden_questions.jsonl`: Bộ câu hỏi đã được con người kiểm duyệt. Mỗi dòng là một
  đối tượng JSON độc lập, cho phép mở rộng mà không cần viết lại toàn bộ tệp dữ liệu mẫu (fixture).
- `../tests/unit/test_retrieval_metrics.py`: Kiểm thử việc triển khai các chỉ số
  có kết quả xác định (deterministic metrics) mà không cần gọi mô hình hay dịch vụ bên ngoài.

## Cách mở rộng bộ dữ liệu

1. Thêm một câu hỏi thực tế, đảm bảo tuân thủ quy tắc an toàn dữ liệu khách hàng (tenant-safe).
2. Ghi lại các tham chiếu nguồn kiến ​​thức mong đợi hoặc hành vi phản hồi dự kiến
   trong trường hợp không có câu trả lời.
3. Yêu cầu Chủ sở hữu/Quản trị viên hoặc người đánh giá chuyên môn phê duyệt trường hợp này.
4. Giữ lại trường hợp này sau khi đã khắc phục lỗi hồi quy (regression); không chỉnh sửa
   nội dung chỉ để che giấu lỗi thất bại.

## Các chỉ số tham chiếu (Baseline metrics)

Đối với các trường hợp truy xuất thông tin, cần ghi lại các chỉ số Recall@K, MRR@K và nDCG@K.
Các trường hợp liên quan đến an toàn và chuyển giao tác vụ (handoff) được đánh giá riêng
vì chúng cố ý không có tài liệu kiến ​​thức liên quan.

Không sử dụng tệp dữ liệu mẫu này làm nội dung thực tế trên môi trường vận hành (production).
Đây chỉ là dữ liệu dùng cho mục đích kiểm thử. 