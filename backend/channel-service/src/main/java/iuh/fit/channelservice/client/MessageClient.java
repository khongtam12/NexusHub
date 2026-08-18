package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@FeignClient(name = "message-service", url = "${message.service.base-url}")
public interface MessageClient {

    @PostMapping("/api/v1/messages")
    Map<String, Object> saveMessage(@RequestBody SaveMessageRequest request);

    @GetMapping("/api/v1/messages/conversation/{conversationId}")
    Map<String, Object> getConversationMessages(@PathVariable("conversationId") String conversationId);
    @PostMapping("/api/v1/messages/{messageId}/reactions")
    Map<String, Object> toggleReaction(@PathVariable("messageId") String messageId, @RequestBody Map<String, Object> body);
}
