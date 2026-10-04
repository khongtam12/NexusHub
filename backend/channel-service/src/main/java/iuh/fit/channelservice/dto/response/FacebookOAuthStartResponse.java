package iuh.fit.channelservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FacebookOAuthStartResponse {
    private String authorizationUrl;
    private String state;
}
