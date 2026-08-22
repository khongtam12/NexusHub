package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MoveFolderRequest {
    // null = di chuyển ra root
    private String newParentId;
}
