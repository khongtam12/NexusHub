package iuh.fit.channelservice.dto.instagram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class InstagramAccountProfile {
    private String id;

    @JsonProperty("user_id")
    private String userId;

    private String username;
    private String name;

    @JsonProperty("profile_picture_url")
    private String profilePictureUrl;

    @JsonProperty("profile_pic")
    private String profilePic;

    /**
     * Instagram Login returns `user_id` (the Instagram Business Account ID that matches webhook `entry[].id`).
     * Fallback to `id` if `user_id` is absent.
     */
    public String effectiveAccountId() {
        if (userId != null && !userId.isBlank()) {
            return userId.trim();
        }
        return id != null ? id.trim() : null;
    }

    public String displayName() {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        if (username != null && !username.isBlank()) {
            return "@" + username.trim();
        }
        return null;
    }

    public String avatarUrl() {
        if (profilePictureUrl != null && !profilePictureUrl.isBlank()) {
            return profilePictureUrl.trim();
        }
        return profilePic != null && !profilePic.isBlank() ? profilePic.trim() : null;
    }
}

