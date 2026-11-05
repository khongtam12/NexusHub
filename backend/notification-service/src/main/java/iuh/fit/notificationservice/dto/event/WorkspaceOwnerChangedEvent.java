package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkspaceOwnerChangedEvent implements Serializable {
    private String tenantId;
    private String workspaceName;
    private String email;
    private String recipientName;
    private String actorName;
    private String targetName;
    private String action;
}
