package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Giai đoạn C3 (knowledge-w1-master-execution-plan-v1.0.md, N8) --
// deleteContents=false (mặc định): source bị xoá, content (nếu có) mồ côi
// -- orphanedContentCount báo UI biết để hỏi lại người dùng.
// deleteContents=true: content bị xoá thật qua service (tự bắn event, tự
// xoá khỏi index) -- deletedContentCount phản ánh số đó.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteSourceResponse {
    private int orphanedContentCount;
    private int deletedContentCount;
}
