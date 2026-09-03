package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateClientResponse {
    private String userId;
    private String name;
    private String avatarUrl;
}
