package iuh.fit.conversationservice.dto.response;

import lombok.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboxSidebarSummaryResponse {
    @Builder.Default
    private Map<String,Integer> counts=new HashMap<>();
    private List<TenantInboxResponse> teamInboxes;
    public  void addCount(String key, Integer count) {
        if(this.counts==null){
            this.counts=new HashMap<>();
        }
        this.counts.put(key, count);
    }
}
