package iuh.fit.identityservice.dto.request;

import iuh.fit.identityservice.model.enums.SystemRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChangeSystemRoleRequest {

    @NotNull
    private SystemRole systemRole;

    @NotBlank
    private String reason;
}
