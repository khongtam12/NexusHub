package iuh.fit.channelservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "conversation-service", url = "${conversation.service.base-url:http://localhost:8086}")
public interface ConversationClient {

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
}
