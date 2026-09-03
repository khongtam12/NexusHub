package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.ChannelEmailResponse;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "channel-service-client", url = "${channel.service.base-url}")
public interface ChannelClient {
        @GetMapping("/api/v1/channels/verify-email")
    ResponseEntity<EmailChannelVerificationResponse> verifyEmailChannel(@RequestParam("email") String email);
}
