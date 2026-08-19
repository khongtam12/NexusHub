package iuh.fit.contactservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompanyResponse {
    private String id;
    private String tenantId;
    private String name;
    private String website;
    private String industry;
    private Integer size;
    private Map<String, Object> customAttributes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<TagResponse> tags;
    /** So contact dang gan voi company nay (COUNT that tu ContactRepository, khong phai field tren entity). */
    private Long contactCount;
}
