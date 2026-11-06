package iuh.fit.conversationservice.dto.common;

import iuh.fit.conversationservice.model.TicketFieldType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Định nghĩa một trường tuỳ chỉnh của loại ticket. {@code key} do server sinh và giữ cố định
 * khi sửa, để giá trị đã nhập ở ticket cũ không bị mất. Thứ tự hiển thị là thứ tự trong danh sách.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketFieldDefinition {
    private String key;
    private String label;
    private TicketFieldType type;
    private boolean required;
    /** Chỉ dùng cho SELECT. */
    @Builder.Default
    private List<String> options = new ArrayList<>();
}
