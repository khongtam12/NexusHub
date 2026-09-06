package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteFolderResponse {
    private int deletedFolderCount;
    private int deletedContentCount;
}
