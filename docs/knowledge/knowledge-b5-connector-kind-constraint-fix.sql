-- B5 fix: CHECK constraint knowledge_sources_connector_kind_check thiếu
-- 'GITHUB' (knowledge-b4-github-connector-plan-v0.1.md).
--
-- Nguyên nhân: Hibernate sinh CHECK constraint này đúng 1 LẦN lúc tạo bảng,
-- dựa theo danh sách giá trị của ConnectorKind TẠI THỜI ĐIỂM ĐÓ.
-- ddl-auto=update KHÔNG tự cập nhật CHECK constraint có sẵn khi enum có
-- thêm giá trị mới -- khác với thêm cột/bảng (an toàn, tự động). Hệ quả:
-- POST /api/v1/knowledge/sources với connectorKind=GITHUB ném 500
-- (DataIntegrityViolationException) ở MỌI DB được tạo trước khi GITHUB
-- được thêm vào ConnectorKind.java, kể cả sau khi code đã deploy đúng --
-- phát hiện lúc test tay P3 2026-08-31, không phải lúc review code.
--
-- Chạy đúng 1 lần trên DB knowledge-service của MỖI môi trường (dev/staging/
-- production) đang chạy code từ Giai đoạn B4 trở đi. Idempotent theo nghĩa
-- chạy lại không phá gì (DROP CONSTRAINT IF EXISTS), nhưng không cần chạy
-- 2 lần trên cùng 1 DB.
ALTER TABLE knowledge_sources DROP CONSTRAINT IF EXISTS knowledge_sources_connector_kind_check;
ALTER TABLE knowledge_sources ADD CONSTRAINT knowledge_sources_connector_kind_check
    CHECK (connector_kind::text = ANY (ARRAY[
        'PDF_UPLOAD', 'WEBSITE_CRAWL', 'GITHUB', 'CONFLUENCE', 'NOTION', 'GURU', 'ZENDESK'
    ]::text[]));
