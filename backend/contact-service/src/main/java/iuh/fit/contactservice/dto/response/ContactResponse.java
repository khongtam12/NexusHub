package iuh.fit.contactservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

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
    private String companyId;
    private String companyName;
    private String type;
    private String status;
    private Boolean emailSubscribed;
    private LocalDateTime createdAt;
    private LocalDateTime lastActivityAt;
    private Map<String, Object> customAttributes;
    private List<ContactChannelResponse> channels;
    private List<TagResponse> tags;
}
