package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.ChannelEmailResponse;
import iuh.fit.conversationservice.dto.response.ChannelStatusResponse;
import iuh.fit.conversationservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.conversationservice.outbound.dto.ChannelDetail;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "channel-service-client", url = "${channel.service.base-url}")
public interface ChannelClient {
        @GetMapping("/api/v1/channels/verify-email")
    ResponseEntity<EmailChannelVerificationResponse> verifyEmailChannel(@RequestParam("email") String email);

    @GetMapping("/api/v1/channels/email/status")
    ResponseEntity<EmailChannelStatusResponse> getEmailChannelStatus(
            @RequestParam("tenantId") String tenantId,
            @RequestParam("email") String email,
            @RequestParam(value = "targetInboxId", required = false) String targetInboxId
    );

    @GetMapping("/api/v1/channels/{id}/status")
    ResponseEntity<ChannelStatusResponse> getChannelStatus(@PathVariable("id") String id);

    @GetMapping("/api/v1/channels/{id}")
    ChannelDetail getChannel(@RequestHeader("X-Tenant-Id") String tenantId, @PathVariable("id") String id);

    @GetMapping("/api/v1/channel-settings/{tenantId}/{channelType}/auto-reply/enabled")
    Boolean isAutoReplyEnabled(
            @PathVariable("tenantId") String tenantId,
            @PathVariable("channelType") String channelType
    );

}
