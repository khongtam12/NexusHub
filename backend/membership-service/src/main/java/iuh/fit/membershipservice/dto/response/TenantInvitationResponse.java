package iuh.fit.membershipservice.dto.response;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantInvitationStatus;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TenantInvitationResponse {
    String id;
    String tenantId;
    String email;
    String invitedBy;
    String invitedByName;
    MembershipRole role;
    String customRoleId;
    String customRoleName;
    SeatType seatType;
    TenantInvitationStatus status;
    boolean expired;
    LocalDateTime expiresAt;
    LocalDateTime createdAt;
}
