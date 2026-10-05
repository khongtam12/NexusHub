package iuh.fit.identityservice.dto.request;

import iuh.fit.identityservice.model.enums.SystemRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateAdminAccountRequest {

    @NotBlank
    @Email
    private String email;

    @NotBlank
    @Size(min = 8, message = "INVALID_PASSWORD")
    private String password;

    private String firstName;

    private String lastName;

    @NotNull
    private SystemRole systemRole;

    @NotBlank
    private String reason;
}
