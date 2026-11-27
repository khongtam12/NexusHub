package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.dto.common.MacroActionDto;
import iuh.fit.conversationservice.model.MacroVisibility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MacroResponse {
    private String id;
    private String name;
    private String body;
    private MacroVisibility visibility;
    private String ownerId;
    private List<MacroActionDto> actions;
    private List<String> inboxIds;
    private long usageCount;
    private LocalDateTime lastUsedAt;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
