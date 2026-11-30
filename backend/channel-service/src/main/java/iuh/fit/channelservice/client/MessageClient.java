package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@FeignClient(name = "message-service", url = "${message.service.base-url}")
public interface MessageClient {

    @PostMapping("/api/v1/messages")
    Map<String, Object> saveMessage(@RequestBody SaveMessageRequest request);

    @GetMapping("/api/v1/messages/conversation/{conversationId}")
    Map<String, Object> getConversationMessages(@PathVariable("conversationId") String conversationId);
    @GetMapping("/api/v1/messages/conversation/{conversationId}/portal")
    Map<String, Object> getConversationMessagesByContact(
            @PathVariable("conversationId") String conversationId,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "beforeId", required = false) String beforeId);
    @GetMapping("/api/v1/messages/by-id/{messageId}")
    Map<String, Object> getMessageById(@PathVariable("messageId") String messageId);
    @GetMapping("/api/v1/messages/by-channel-message-id")
    Map<String, Object> getMessageByChannelMessageId(
            @RequestParam("tenant_id") String tenantId,
            @RequestParam("channel_message_id") String channelMessageId);
    @PostMapping("/api/v1/messages/{messageId}/reactions")
    Map<String, Object> toggleReaction(@PathVariable("messageId") String messageId, @RequestBody Map<String, Object> body);
    @PostMapping("/api/v1/messages/{messageId}/reactions/set")
    Map<String, Object> setReaction(@PathVariable("messageId") String messageId, @RequestBody Map<String, Object> body);
    @PostMapping("/api/v1/messages/{messageId}/channel-message-id")
    Map<String, Object> updateChannelMessageId(@PathVariable("messageId") String messageId, @RequestBody Map<String, Object> body);

    @PostMapping("/internal/messages/{messageId}/private-parts")
    void rememberPrivatePart(@PathVariable("messageId") String messageId,
            @RequestHeader("X-Internal-Service-Token") String token, @RequestBody Map<String, String> body);
}
