package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import iuh.fit.channelservice.dto.response.TeamInboxResponse;

@FeignClient(name = "conversation-service", url = "${conversation.service.base-url:http://localhost:8086}")
public interface ConversationClient {

        /** Dùng để tra kênh gốc của một cuộc hội thoại khi cần gửi tin ra ngoài. */
        @GetMapping("/api/v1/conversations/{id}")
        ApiResponse<ConversationDetailResponse> getConversationById(@PathVariable("id") String id);

        @PostMapping("/api/v1/conversations/public/active")
        String getOrCreateActiveConversation(
                        @RequestParam("contactId") String contactId,
                        @RequestParam("channelType") String channelType,
                        @RequestParam(value = "tenantId", required = false) String tenantId,
                        @RequestParam(value = "channelId", required = false) String channelId
                        );

        @PostMapping("/api/v1/team-inboxes/map-channel")
        void mapChannelToInbox(
                        @RequestParam("tenantId") String tenantId,
                        @RequestParam("inboxId") String inboxId,
                        @RequestParam("channelId") String channelId);

        @GetMapping("/api/v1/team-inboxes/{inboxId}")
        TeamInboxResponse getInboxById(@PathVariable("inboxId") String inboxId);
}
