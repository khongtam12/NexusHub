package iuh.fit.conversationservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "fin-routing-client", url = "${ai.service.base-url}")
public interface FinRoutingClient {
    record InitialRouting(boolean finLive) {}

    @GetMapping("/internal/fin/initial-routing")
    InitialRouting initialRouting(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("channel_type") String channelType,
            @RequestParam(value = "channel_id", required = false) String channelId);
}
