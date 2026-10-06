package iuh.fit.channelservice.dto.facebook;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FacebookPageAccount {
    private String id;
    private String name;
    private String accessToken;
}
