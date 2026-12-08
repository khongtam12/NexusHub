package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateFolderRequest {
    private String name;
    private String description;
    private String icon;
    private Integer sortOrder;
}
