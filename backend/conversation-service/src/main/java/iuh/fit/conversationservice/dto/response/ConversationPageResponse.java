package iuh.fit.conversationservice.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationPageResponse {
    private List<ConversationListResponse> conversations;
    private boolean hasMore;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
}
