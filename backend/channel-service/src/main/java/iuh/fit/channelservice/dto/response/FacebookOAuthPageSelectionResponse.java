package iuh.fit.channelservice.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FacebookOAuthPageSelectionResponse {
    private String selectionToken;
    private List<Page> pages;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Page {
        private String id;
        private String name;
        private String connectionStatus;
        private String reason;
    }
}
