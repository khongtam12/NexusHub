package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateSavedViewRequest {
    private String name;
    // {type?, status?, folderId?, authorId?, dateFrom?, dateTo?, aiEnabled?}
    // -- shape tối giản đúng knowledge-schema-v0.1.md §2.4, không phải query
    // DSL tổng quát. Lưu nguyên văn, knowledge-service không diễn giải.
    private String filterJson;
    private Boolean shared;
}
