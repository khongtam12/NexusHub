package iuh.fit.channelservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboxResponse {
    private String id;
    private String tenantId;
    private String name;
    private String description;
    private boolean isDefault;
    private boolean isArchived;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
