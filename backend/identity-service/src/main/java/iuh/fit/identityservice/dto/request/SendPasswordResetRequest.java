package iuh.fit.identityservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SendPasswordResetRequest {

    @NotBlank
    private String reason;
}
