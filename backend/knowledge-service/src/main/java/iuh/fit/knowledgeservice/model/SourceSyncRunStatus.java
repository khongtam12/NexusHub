package iuh.fit.knowledgeservice.model;

// Giai đoạn D5 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
// enum MỚI HOÀN TOÀN trên bảng MỚI (source_sync_runs). Đây là lý do §3
// quyết định #3 của v0.1 chọn bảng mới thay vì thêm giá trị vào
// SourceSyncStatus đang có dữ liệu: enum mới trên bảng mới thì Hibernate
// sinh CHECK constraint lần đầu, KHÔNG phải ALTER TABLE tay như
// VersionTrigger.RESTORE ở Giai đoạn C6.
//
// PARTIAL = chạy xong nhưng có ít nhất 1 trang lỗi; khác FAILED (cả run
// không chạy được, ví dụ site chết/DNS sai) -- người dùng cần phân biệt
// "crawl được 48/50 trang" với "không crawl được gì".
public enum SourceSyncRunStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    PARTIAL,
    FAILED
}
