package iuh.fit.channelservice.dto.facebook;

import lombok.*;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FacebookOAuthPendingSelection {
    private OAuthState state;
    private List<FacebookPageAccount> pages;
}
