package iuh.fit.knowledgeservice.model;

// B0.6 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- phân biệt dòng
// version sinh ra từ publish() lần đầu (PUBLISH) hay từ sửa nội dung đã
// PUBLISHED (EDIT). Trước B0 chỉ có PUBLISH tồn tại.
public enum VersionTrigger {
    PUBLISH,
    EDIT
}
