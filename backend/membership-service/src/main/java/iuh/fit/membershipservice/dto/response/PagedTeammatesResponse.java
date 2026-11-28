package iuh.fit.membershipservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PagedTeammatesResponse {
    private List<TeammateResponse> items;
    private long total;
    private int page;
    private int pageSize;
    private long activeCount;
    private long suspendedCount;
}

