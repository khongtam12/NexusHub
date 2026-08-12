package iuh.fit.conversationservice.dto.response;

import jakarta.persistence.Column;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantInboxResponse {
    private String id;
    private String name;
    private Integer unreadCount;

    public TenantInboxResponse(String id, String name, Long unreadCount) {
        this.id = id;
        this.name = name;
        this.unreadCount = unreadCount != null ? unreadCount.intValue() : 0;
    }
}
