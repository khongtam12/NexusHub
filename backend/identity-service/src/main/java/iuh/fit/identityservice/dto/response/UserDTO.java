package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UserDTO {
    String id;
    String email;
    String firstName;
    String lastName;
    String avatarUrl;
    SystemRole systemRole;
    UserStatus status;
    String lastActiveTenantId;
    String timezone;
    String agentId;
    String tenantRole;
    String conversationAccess;
   String appId;
    List<String> permissions;
    boolean googleLinked;
}
