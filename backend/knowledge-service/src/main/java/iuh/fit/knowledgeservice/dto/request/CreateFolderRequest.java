package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateFolderRequest {
    private String parentId;
    private String name;
    private String description;
    private String icon;
    private Integer sortOrder;
}
