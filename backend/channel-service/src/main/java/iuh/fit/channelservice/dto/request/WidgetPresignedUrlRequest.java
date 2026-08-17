package iuh.fit.channelservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WidgetPresignedUrlRequest {
    private String channelId;
    private String fileName;
    private Long fileSize;
    private String contentType;
}
