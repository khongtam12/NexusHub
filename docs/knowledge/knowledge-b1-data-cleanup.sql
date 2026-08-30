-- B1.0 data cleanup (knowledge-b1-backend-prep-plan-v0.1.md §11.5 item 3).
--
-- Chạy đúng 1 lần trên DB knowledge-service của MỖI tenant, SAU KHI code
-- widen orchestrator.py::visibility_allowed đã deploy (thứ tự bắt buộc,
-- xem §8 "Rủi ro" của tài liệu trên -- làm ngược lại thì nội dung internal
-- biến mất khỏi Fin trong khoảng thời gian giữa 2 bước).
--
-- Không đụng AGENT_ONLY -- dormant, chỉ có thể bị đặt tay thẳng trong DB,
-- không nên bị cleanup này ghi đè về INTERNAL.
UPDATE knowledge_contents
SET visibility = CASE WHEN type = 'PUBLIC_ARTICLE' THEN 'PUBLIC' ELSE 'INTERNAL' END
WHERE visibility <> 'AGENT_ONLY'
  AND visibility <> CASE WHEN type = 'PUBLIC_ARTICLE' THEN 'PUBLIC' ELSE 'INTERNAL' END;

-- Sau khi chạy UPDATE trên, gọi endpoint re-sync (idempotent, xoá-rồi-nạp-
-- lại từng content PUBLISHED của tenant) để chunk trong Qdrant/OpenSearch
-- khớp lại visibility mới -- CHỈ THẬT SỰ CẦN nếu có row nào đổi giá trị ở
-- UPDATE trên và đang PUBLISHED. Cũng dùng để nạp lại effective_from sau khi
-- đổi mapping OpenSearch (B1.4):
--
--   curl -X POST "http://<ai-service-host>:8000/internal/jobs/knowledge-resync?tenantId=<tenant-id>"
