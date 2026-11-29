package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.response.WidgetAvailability;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "conversation-service", contextId = "inboxAvailability",
        url = "${conversation.service.base-url:http://localhost:8086}")
public interface InboxAvailabilityClient {

    @GetMapping("/api/v1/team-inboxes/channel/{channelId}/availability")
    WidgetAvailability getChannelAvailability(
            @PathVariable("channelId") String channelId,
            @RequestParam("tenantId") String tenantId);
}
