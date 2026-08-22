package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkContentActionRequest {
    private List<String> ids;
    private BulkActionType action;
    // Chỉ bắt buộc khi action = MOVE.
    private String targetFolderId;
    // Chỉ bắt buộc khi action = SET_FIN_ENABLED / SET_COPILOT_ENABLED (B0.4).
    private Boolean channelValue;
}
