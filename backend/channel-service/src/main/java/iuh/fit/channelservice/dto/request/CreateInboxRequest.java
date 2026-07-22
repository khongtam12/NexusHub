package iuh.fit.channelservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateInboxRequest {
    private String tenantId;
    private String name;
    private String description;
    private boolean isDefault;
    private String createdBy;
}
