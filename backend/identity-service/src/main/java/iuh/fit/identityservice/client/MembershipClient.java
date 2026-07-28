package iuh.fit.identityservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "membership-service",url = "${member.service.base-url}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/agent")
    String getAgentByUserIdAndTenantId(@RequestParam("userId") String userId, @RequestParam("tenantId") String tenantId);
}
