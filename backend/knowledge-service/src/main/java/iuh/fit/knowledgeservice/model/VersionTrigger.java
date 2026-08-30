package iuh.fit.knowledgeservice.model;

// B0.6 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- phân biệt dòng
// version sinh ra từ publish() lần đầu (PUBLISH) hay từ sửa nội dung đã
// PUBLISHED (EDIT). Trước B0 chỉ có PUBLISH tồn tại.
//
// RESTORE thêm ở Giai đoạn C6 (knowledge-w1-master-execution-plan-v1.0.md,
// N10). Enum ĐANG CÓ DỮ LIỆU thật (PUBLISH/EDIT) -- thêm giá trị mới nghĩa là
// CHECK constraint Postgres sinh bởi Hibernate phải ALTER TABLE tay, KHÔNG
// tự cập nhật qua ddl-auto=update (knowledge-schema-v0.1.md §6b). Đã chạy
// tay trên DB dev khi triển khai — xem ghi chú "Đã thi công" ở Giai đoạn C
// trong tài liệu kế hoạch.
public enum VersionTrigger {
    PUBLISH,
    EDIT,
    RESTORE
}
