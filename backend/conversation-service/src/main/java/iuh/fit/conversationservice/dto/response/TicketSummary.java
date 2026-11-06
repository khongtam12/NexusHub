package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Tóm tắt ticket gắn vào danh sách và chi tiết hội thoại (mã, trạng thái, ưu tiên, loại). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketSummary {
    private String id;
    private long number;
    private TicketStatus status;
    private TicketPriority priority;
    private String typeId;
    private String typeName;
    private String typeIcon;
    private String title;
}
