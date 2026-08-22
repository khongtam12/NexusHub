package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

// Epic 5.2 (Help Center) -- CHỈ field an toàn hiển thị công khai. Cố ý
// không dùng chung ContentResponse: field như authorId/reviewStatus/source
// không nên lộ ra khách vãng lai, và giữ 2 DTO riêng khiến việc thêm field
// nội bộ vào ContentResponse sau này không vô tình rò rỉ qua đây.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicContentResponse {
    private String id;
    private String folderId;
    private String title;
    private String body;
    private String locale;
    private String translationGroupId;
    private LocalDateTime publishedAt;
}
