package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterCategoryResponse {
    private String folderId;
    private String name;
    private int articleCount;
    private String ownerName;
    private String ownerAvatarUrl;
}
