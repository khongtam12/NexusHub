package iuh.fit.channelservice.dto.request;


import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WidgetMessageRequest {
    private String channelId;
    private String appId;
    private String guestId;
    private String guestName;
    private String guestEmail;
    private String content;
}
