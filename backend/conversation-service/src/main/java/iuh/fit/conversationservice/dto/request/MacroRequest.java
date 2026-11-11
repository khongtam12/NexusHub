package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.dto.common.MacroActionDto;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Payload tạo/sửa macro. tenantId và người thao tác lấy từ header do gateway gắn,
 * không nhận từ body.
 */
@Data
public class MacroRequest {
    private String name;
    private String body;
    private List<MacroActionDto> actions = new ArrayList<>();
    /** Chỉ dùng cho macro SHARED, bị bỏ qua với macro PERSONAL. */
    private List<String> inboxIds = new ArrayList<>();
}
