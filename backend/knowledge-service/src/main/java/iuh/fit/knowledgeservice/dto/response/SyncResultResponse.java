package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// knowledge-epic6-external-sync-plan-v0.1.md §3 -- 3 kết cục có thể của 1
// lần sync, người dùng cần biết rõ cái nào vừa xảy ra (đặc biệt SKIPPED --
// không phải lỗi, mà là "đã publish rồi nên không tự ghi đè").
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SyncResultResponse {
    private String outcome; // CREATED | UPDATED | SKIPPED_ALREADY_PUBLISHED | FAILED
    private String contentId;
    private String message;
}
