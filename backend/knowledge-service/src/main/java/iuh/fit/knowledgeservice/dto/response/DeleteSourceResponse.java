package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteSourceResponse {
    private int orphanedContentCount;
    private int deletedContentCount;
}
