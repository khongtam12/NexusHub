package iuh.fit.conversationservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContactResponse {
    private String id;
    private String tenantId;
    private String name;
    private String email;
    private String phone;
    private String avatarUrl;
    private String companyName;
    private String notes;
    private String type;
    private String status;
    private LocalDateTime lastActivityAt;
}
