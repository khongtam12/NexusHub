package iuh.fit.conversationservice.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaginatedTeammateWorkload {
    private List<TeammateWorkloadResponse> content;
    private long totalElements;
    private int totalPages;
    private int page;
    private int size;
}
