package iuh.fit.identityservice.dto.request;

import iuh.fit.identityservice.model.enums.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChangeUserStatusRequest {

    @NotNull
    private UserStatus status;

    @NotBlank
    private String reason;
}
