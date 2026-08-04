package iuh.fit.identityservice.client;

import iuh.fit.identityservice.dto.request.CreateTenantMemberRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@FeignClient(name = "membership-service",url = "${member.service.base-url}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/agent")
    String getAgentByUserIdAndTenantId(@RequestParam("userId") String userId, @RequestParam("tenantId") String tenantId);
    @PostMapping("/api/v1/member")
    Optional<?> create(@RequestBody CreateTenantMemberRequest request);


}
