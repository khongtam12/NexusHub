package iuh.fit.conversationservice.dto.request;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Payload tạo/sửa SLA policy. tenantId và người thao tác lấy từ header do gateway gắn. */
@Data
public class SlaPolicyRequest {
    private String name;
    /** Policy mặc định áp dụng cho team inbox không có policy riêng; khi đó inboxIds bị bỏ qua. */
    private Boolean defaultPolicy;
    /** Đơn vị phút; null là không áp dụng mục tiêu đó. */
    private Integer firstResponseMinutes;
    private Integer nextResponseMinutes;
    private Integer resolutionMinutes;
    private Boolean businessHoursOnly;
    private Boolean active;
    private List<String> inboxIds = new ArrayList<>();
}
