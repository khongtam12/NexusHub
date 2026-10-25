package iuh.fit.knowledgeservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcePageResponse {
    private List<SourceResponse> items;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private long allSourceCount;
    private long readySourceCount;
    private long syncingSourceCount;
    private long warningSourceCount;
}
