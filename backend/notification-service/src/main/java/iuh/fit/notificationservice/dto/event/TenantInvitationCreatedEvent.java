package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class TenantInvitationCreatedEvent implements Serializable {
    private String tenantId;
    private String email;
    private String inviteLink;
    private String invitedBy;
    private String nameInvited;
}
