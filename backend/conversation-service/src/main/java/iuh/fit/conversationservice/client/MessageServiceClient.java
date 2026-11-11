package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@FeignClient(name = "message-service-client", url = "${message.service.base-url}")
public interface MessageServiceClient {

    @PostMapping("/api/v1/messages")
    Map<String, Object> sendMessage(@RequestBody OutboundMessageRequest request);
}
