package iuh.fit.membershipservice.dto.event;
import lombok.*;
import java.io.Serializable;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class TenantInvitationCreatedEvent implements Serializable {
    private String tenantId;
    private String email;
    private String inviteLink;
    private String invitedBy;
    private String nameInvited;
}
