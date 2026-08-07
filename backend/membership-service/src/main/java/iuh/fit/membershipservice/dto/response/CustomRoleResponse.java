package iuh.fit.membershipservice.dto.response;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Setter
@Builder
public class CustomRoleResponse {
    private String id;
    private String name;
    private String description;
    private Map<String, Object> permissions;
    private int memberCount;
    @com.fasterxml.jackson.annotation.JsonProperty("isSystem")
    private boolean isSystem;
    private LocalDateTime createdAt;
}
