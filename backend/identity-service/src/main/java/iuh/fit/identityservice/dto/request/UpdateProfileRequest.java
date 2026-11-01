package iuh.fit.identityservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

@Data
@NoArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UpdateProfileRequest {
    @NotBlank(message = "PROFILE_FIRST_NAME_INVALID")
    @Size(max = 120, message = "PROFILE_FIRST_NAME_INVALID")
    String firstName;

    @Size(max = 120, message = "PROFILE_LAST_NAME_INVALID")
    String lastName;

    @Size(max = 500, message = "PROFILE_AVATAR_URL_INVALID")
    @Pattern(regexp = "^(https?://\\S+)?$", message = "PROFILE_AVATAR_URL_INVALID")
    String avatarUrl;
}
