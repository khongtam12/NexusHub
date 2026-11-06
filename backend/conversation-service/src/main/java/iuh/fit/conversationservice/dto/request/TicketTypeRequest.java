package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Payload tạo/sửa loại ticket. Trường cũ giữ nguyên key; trường mới để key trống, server sẽ sinh. */
@Data
public class TicketTypeRequest {
    private String name;
    private String icon;
    private String description;
    private Boolean active;
    private List<TicketFieldDefinition> fields = new ArrayList<>();
}
