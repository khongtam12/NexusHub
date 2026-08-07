package iuh.fit.conversationservice.dto.response;

import jakarta.persistence.Column;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantInboxResponse {
    private String id;
    private String name;


}
