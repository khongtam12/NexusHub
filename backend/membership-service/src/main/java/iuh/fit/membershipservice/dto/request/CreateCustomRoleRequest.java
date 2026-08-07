package iuh.fit.membershipservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
public class CreateCustomRoleRequest {
    @NotBlank(message = "Role name is required")
    private String name;
    private String description;
    private Map<String, Object> permissions;
}
