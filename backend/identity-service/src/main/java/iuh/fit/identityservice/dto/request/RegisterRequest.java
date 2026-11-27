package iuh.fit.identityservice.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AccessLevel;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

@Data
@NoArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RegisterRequest {
    private String email;
    private String password;
    private String firstName;
    private String lastName;
    private Integer maxAgents;
    private String companySizeBand;
    @JsonAlias("expectedFullMembers")
    private Integer expectedAgents;
    private String companyName;
}
