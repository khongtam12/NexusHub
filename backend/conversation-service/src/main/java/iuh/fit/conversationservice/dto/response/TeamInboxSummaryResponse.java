package iuh.fit.conversationservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeamInboxSummaryResponse {
    private String id;
    private String name;

    @JsonProperty("isArchived")
    private boolean archived;

    private List<MemberRef> members;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MemberRef {
        private String memberId;
    }
}

