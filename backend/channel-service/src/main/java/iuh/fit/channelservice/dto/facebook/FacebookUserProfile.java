package iuh.fit.channelservice.dto.facebook;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FacebookUserProfile {
    private String id;
    private String firstName;
    private String lastName;
    private String name;
    private String profilePic;

    public String displayName() {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        String combined = ((firstName != null ? firstName : "") + " " + (lastName != null ? lastName : "")).trim();
        return combined.isBlank() ? null : combined;
    }
}
