package iuh.fit.workspaceservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "channelUsageClient", url = "${channel.service.base-url:http://localhost:8084}")
public interface ChannelUsageClient {

    @GetMapping("/api/v1/channels/internal/tenants/{tenantId}/usage")
    Map<String, Long> getUsage(@PathVariable("tenantId") String tenantId);
}

