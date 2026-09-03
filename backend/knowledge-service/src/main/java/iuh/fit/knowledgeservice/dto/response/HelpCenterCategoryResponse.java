package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// knowledge-helpcenter-admin-plan-v0.1.md §2 D1/D3/D4, §3.2. folderId = null
// nghia la nhom ao "Uncategorized" (content khong co folder, hoac folder da
// bi xoa sau khi content duoc gan vao).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterCategoryResponse {
    private String folderId;
    private String name;
    private int articleCount;
    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D26/D28 -- dòng
    // "By <tên> · N articles" trên thẻ category, quy đổi từ folder.createdBy.
    // Luôn null với nhóm ảo Uncategorized (không có folder thật nên không có
    // người tạo). Tên đã quy đổi, KHÔNG phải id.
    private String ownerName;
    private String ownerAvatarUrl;
}
