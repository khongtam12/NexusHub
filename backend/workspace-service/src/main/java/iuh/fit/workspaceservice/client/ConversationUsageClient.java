package iuh.fit.workspaceservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "conversationUsageClient", url = "${conversation.service.base-url:http://localhost:8086}")
public interface ConversationUsageClient {

    @GetMapping("/api/v1/inboxes/internal/tenants/{tenantId}/usage")
    Map<String, Long> getUsage(@PathVariable("tenantId") String tenantId);
}

